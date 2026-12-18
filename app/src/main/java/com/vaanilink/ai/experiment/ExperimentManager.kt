package com.vaanilink.ai.experiment

import com.vaanilink.ai.data.export.CsvExporter
import com.vaanilink.ai.data.export.ExperimentCsvExportResult
import com.vaanilink.ai.data.local.dao.ExperimentDao
import com.vaanilink.ai.data.local.dao.ExperimentTrialDao
import com.vaanilink.ai.data.local.entity.ExperimentEntity
import com.vaanilink.ai.data.local.entity.ExperimentTrialEntity
import com.vaanilink.ai.data.repository.NetworkPerformanceCalculator
import com.vaanilink.ai.domain.model.DeliveryStatus
import com.vaanilink.ai.domain.model.ExperimentConfiguration
import com.vaanilink.ai.domain.model.ExperimentMode
import com.vaanilink.ai.domain.model.ExperimentTrialRecord
import com.vaanilink.ai.domain.model.TransportEndpointState
import com.vaanilink.ai.domain.model.TransportType
import com.vaanilink.ai.messaging.MessageManager
import com.vaanilink.ai.ml.LinkSelectionEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class ExperimentRunStatus(
    val isRunning: Boolean = false,
    val activeExperimentId: String? = null,
    val completedTrials: Int = 0,
    val totalTrials: Int = 0,
    val statusMessage: String? = null
)

/**
 * Executes controlled research experiments over real Bluetooth Classic and Wi-Fi Direct
 * links, records pre-transmission features without outcome leakage, persists every trial
 * and summary to Room, and exports ML-ready CSV datasets.
 */
class ExperimentManager(
    private val scope: CoroutineScope,
    private val messageManager: MessageManager,
    private val bluetoothStateProvider: () -> TransportEndpointState,
    private val wifiDirectStateProvider: () -> TransportEndpointState,
    private val experimentDao: ExperimentDao? = null,
    private val experimentTrialDao: ExperimentTrialDao? = null,
    private val linkSelectionEngine: LinkSelectionEngine? = null,
    private val interTrialDelayMs: Long = 150L,
    private val perTrialTimeoutMs: Long = 20_000L,
    private val timeProviderMs: () -> Long = { System.currentTimeMillis() }
) {
    private val _runStatus = MutableStateFlow(ExperimentRunStatus())
    val runStatus: StateFlow<ExperimentRunStatus> = _runStatus.asStateFlow()

    private val _inMemoryTrials = MutableStateFlow<List<ExperimentTrialEntity>>(emptyList())

    private var runnerJob: Job? = null

    fun observeTrials(): Flow<List<ExperimentTrialRecord>> {
        val source = experimentTrialDao?.observeRecent() ?: _inMemoryTrials
        return source.map { list -> list.map { it.toDomainModel() } }
    }

    fun observeExperiments(): Flow<List<ExperimentEntity>> {
        return experimentDao?.observeAll() ?: MutableStateFlow(emptyList())
    }

    fun startExperiment(config: ExperimentConfiguration) {
        if (_runStatus.value.isRunning) {
            _runStatus.update { it.copy(statusMessage = "An experiment is already running.") }
            return
        }

        if (config.mode == ExperimentMode.ADAPTIVE_ML && linkSelectionEngine?.isAnyModelLoaded != true) {
            _runStatus.update {
                it.copy(
                    statusMessage = "Trained ONNX models are unavailable. Bundle decision_tree.onnx/random_forest.onnx or select Rule-Based Selection."
                )
            }
            return
        }

        val btState = bluetoothStateProvider()
        val wifiState = wifiDirectStateProvider()
        val initialPre = LinkSelectionPolicy.capturePreTransmissionFeatures(
            bluetoothState = btState,
            wifiDirectState = wifiState,
            messageSizeBytes = config.payloadBytes
        )
        val initialTransport = if (config.mode == ExperimentMode.ADAPTIVE_ML && linkSelectionEngine != null) {
            linkSelectionEngine.evaluate(btState, wifiState, config.payloadBytes).recommendedTransport
        } else {
            LinkSelectionPolicy.selectTransportForExperiment(config.mode, initialPre)
        }
        if (initialTransport == TransportType.NONE) {
            _runStatus.update {
                it.copy(
                    statusMessage = "No connected peer satisfies ${config.mode.label}. Connect Bluetooth Classic or Wi-Fi Direct first."
                )
            }
            return
        }

        val expId = config.experimentId.trim().ifBlank { defaultExperimentId() }
        val startedAt = timeProviderMs()

        runnerJob = scope.launch {
            var successCount = 0
            var failureCount = 0
            val latencies = mutableListOf<Long>()
            val throughputs = mutableListOf<Double>()
            var completedCount = 0

            val initialSummary = ExperimentEntity(
                experimentId = expId,
                transportMode = config.mode.name,
                targetDeviceName = config.selectedPeerName,
                targetDeviceAddress = config.selectedPeerAddress,
                payloadBytes = config.payloadBytes,
                trialCount = config.trialCount,
                maxDurationSeconds = config.maxDurationSeconds,
                avgLatencyMs = null,
                avgThroughputKbps = null,
                successCount = 0,
                failureCount = 0,
                status = "RUNNING",
                startedAtMs = startedAt,
                completedAtMs = null
            )
            persistExperiment(initialSummary)

            _runStatus.value = ExperimentRunStatus(
                isRunning = true,
                activeExperimentId = expId,
                completedTrials = 0,
                totalTrials = config.trialCount,
                statusMessage = "Running $expId (${config.mode.label})..."
            )

            var finalStatus = "COMPLETED"
            try {
                for (index in 1..config.trialCount) {
                    if (!currentCoroutineContext().isActive) {
                        finalStatus = "STOPPED"
                        break
                    }
                    val durationLimitMs = config.maxDurationSeconds?.let { it * 1_000L }
                    if (durationLimitMs != null && (timeProviderMs() - startedAt) >= durationLimitMs) {
                        finalStatus = "DURATION_LIMIT_REACHED"
                        break
                    }

                    val preBt = bluetoothStateProvider()
                    val preWifi = wifiDirectStateProvider()
                    val preFeatures = LinkSelectionPolicy.capturePreTransmissionFeatures(
                        bluetoothState = preBt,
                        wifiDirectState = preWifi,
                        messageSizeBytes = config.payloadBytes
                    )
                    val chosenTransport = if (
                        config.mode == ExperimentMode.ADAPTIVE_ML && linkSelectionEngine != null
                    ) {
                        linkSelectionEngine.evaluate(preBt, preWifi, config.payloadBytes)
                            .recommendedTransport
                    } else {
                        LinkSelectionPolicy.selectTransportForExperiment(config.mode, preFeatures)
                    }
                    if (chosenTransport == TransportType.NONE) {
                        failureCount++
                        completedCount++
                        finalStatus = "DISCONNECTED"
                        break
                    }

                    val preferredLabel = LinkSelectionPolicy.recommendPreferredLink(preFeatures).name
                    val receiverId = config.selectedPeerAddress ?: when (chosenTransport) {
                        TransportType.BLUETOOTH_CLASSIC -> preBt.connectedDeviceAddress ?: "bt-peer"
                        TransportType.WIFI_DIRECT -> preWifi.connectedDeviceAddress ?: "wifi-peer"
                        TransportType.NONE -> "peer"
                    }
                    val connectionOverheadMs = when (chosenTransport) {
                        TransportType.BLUETOOTH_CLASSIC -> preBt.metrics.connectionTimeMs
                        TransportType.WIFI_DIRECT -> preWifi.metrics.connectionTimeMs
                        TransportType.NONE -> null
                    }

                    val payload = buildSizedPayload(expId, index, config.payloadBytes)
                    val msgId = messageManager.sendMessage(
                        content = payload,
                        transport = chosenTransport,
                        receiverId = receiverId
                    )

                    val telemetry = if (msgId != null) {
                        withTimeoutOrNull(perTrialTimeoutMs) {
                            messageManager.telemetryEvents.first { it.messageId == msgId }
                        }
                    } else {
                        null
                    }

                    val delivered = telemetry?.deliveryOutcome == DeliveryStatus.DELIVERED.name
                    val ackLatency = telemetry?.ackLatencyMs
                    val sendDuration = telemetry?.sendDurationMs
                    val throughput = NetworkPerformanceCalculator.calculateThroughputKbps(
                        payloadBytes = telemetry?.messageSizeBytes ?: config.payloadBytes,
                        durationMs = ackLatency ?: sendDuration
                    )

                    if (delivered) {
                        successCount++
                        if (ackLatency != null) latencies += ackLatency
                        if (throughput != null) throughputs += throughput
                    } else {
                        failureCount++
                    }
                    completedCount++

                    val trialEntity = ExperimentTrialEntity(
                        trialId = UUID.randomUUID().toString(),
                        experimentId = expId,
                        trialIndex = index,
                        experimentMode = config.mode.name,
                        actualTransport = chosenTransport.name,
                        bluetoothAvailable = preFeatures.bluetoothAvailable,
                        wifiDirectAvailable = preFeatures.wifiDirectAvailable,
                        bluetoothDiscoveryTimeMs = preFeatures.bluetoothDiscoveryTimeMs,
                        wifiDirectDiscoveryTimeMs = preFeatures.wifiDirectDiscoveryTimeMs,
                        bluetoothConnectionTimeMs = preFeatures.bluetoothConnectionTimeMs,
                        wifiDirectConnectionTimeMs = preFeatures.wifiDirectConnectionTimeMs,
                        bluetoothLatencyMs = preFeatures.bluetoothLatencyMs,
                        wifiDirectLatencyMs = preFeatures.wifiDirectLatencyMs,
                        bluetoothThroughputKbps = preFeatures.bluetoothThroughputKbps,
                        wifiDirectThroughputKbps = preFeatures.wifiDirectThroughputKbps,
                        bluetoothRssiDbm = preFeatures.bluetoothRssiDbm,
                        wifiDirectRssiDbm = preFeatures.wifiDirectRssiDbm,
                        messageSizeBytes = config.payloadBytes,
                        preferredLink = preferredLabel,
                        sendDurationMs = sendDuration,
                        ackLatencyMs = ackLatency,
                        achievedThroughputKbps = throughput,
                        connectionOverheadMs = connectionOverheadMs,
                        retryCount = telemetry?.retryCount ?: 0,
                        delivered = delivered,
                        timestampMs = timeProviderMs()
                    )
                    persistTrial(trialEntity)

                    _runStatus.update {
                        it.copy(
                            completedTrials = completedCount,
                            statusMessage = "Running $expId: $completedCount/${config.trialCount} trials ($successCount delivered)"
                        )
                    }

                    if (index < config.trialCount && interTrialDelayMs > 0L) {
                        delay(interTrialDelayMs)
                    }
                }
            } catch (_: CancellationException) {
                finalStatus = "STOPPED"
            } finally {
                val avgLat = latencies.takeIf { it.isNotEmpty() }?.average()
                val avgTp = throughputs.takeIf { it.isNotEmpty() }?.average()
                persistExperiment(
                    initialSummary.copy(
                        avgLatencyMs = avgLat,
                        avgThroughputKbps = avgTp,
                        successCount = successCount,
                        failureCount = failureCount,
                        status = finalStatus,
                        completedAtMs = timeProviderMs()
                    )
                )
                _runStatus.value = ExperimentRunStatus(
                    isRunning = false,
                    activeExperimentId = expId,
                    completedTrials = completedCount,
                    totalTrials = config.trialCount,
                    statusMessage = "Experiment $expId $finalStatus ($successCount delivered, $failureCount failed)."
                )
            }
        }
    }

    fun stopExperiment() {
        runnerJob?.cancel()
        runnerJob = null
    }

    suspend fun exportDatasetCsv(directory: File): ExperimentCsvExportResult? {
        val trials = withContext(Dispatchers.IO) {
            experimentTrialDao?.getAllForExport() ?: _inMemoryTrials.value
        }
        return withContext(Dispatchers.IO) {
            CsvExporter.exportExperimentDatasetToDirectory(directory, trials)
        }
    }

    suspend fun clearAll() {
        _inMemoryTrials.value = emptyList()
        withContext(Dispatchers.IO) {
            experimentTrialDao?.clearAll()
            experimentDao?.clearAll()
        }
    }

    private suspend fun persistExperiment(entity: ExperimentEntity) {
        if (experimentDao != null) {
            withContext(Dispatchers.IO) {
                experimentDao.upsert(entity)
            }
        }
    }

    private suspend fun persistTrial(entity: ExperimentTrialEntity) {
        if (experimentTrialDao != null) {
            withContext(Dispatchers.IO) {
                experimentTrialDao.insert(entity)
            }
        } else {
            _inMemoryTrials.update { listOf(entity) + it }
        }
    }

    companion object {
        fun defaultExperimentId(): String {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            return "EXP_$stamp"
        }

        fun buildSizedPayload(experimentId: String, trialIndex: Int, targetBytes: Int): String {
            val prefix = "[$experimentId#$trialIndex]"
            val prefixBytes = prefix.toByteArray(Charsets.UTF_8).size
            if (targetBytes <= prefixBytes) {
                return prefix.take(targetBytes.coerceAtLeast(1))
            }
            val padding = "X".repeat(targetBytes - prefixBytes)
            return prefix + padding
        }
    }
}

private fun ExperimentTrialEntity.toDomainModel(): ExperimentTrialRecord = ExperimentTrialRecord(
    trialId = trialId,
    experimentId = experimentId,
    trialIndex = trialIndex,
    transport = TransportType.entries.firstOrNull { it.name == actualTransport } ?: TransportType.NONE,
    messageSizeBytes = messageSizeBytes,
    timestampMs = timestampMs,
    sendDurationMs = sendDurationMs,
    ackLatencyMs = ackLatencyMs,
    throughputKbps = achievedThroughputKbps,
    connectionOverheadMs = connectionOverheadMs,
    delivered = delivered,
    preferredLinkLabel = preferredLink
)
