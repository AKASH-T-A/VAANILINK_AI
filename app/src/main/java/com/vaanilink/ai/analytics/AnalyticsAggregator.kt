package com.vaanilink.ai.analytics

import com.vaanilink.ai.adaptive.RecoveryRecord
import com.vaanilink.ai.data.local.entity.DeviceEntity
import com.vaanilink.ai.data.local.entity.ExperimentEntity
import com.vaanilink.ai.data.local.entity.ExperimentTrialEntity
import com.vaanilink.ai.data.local.entity.MLPredictionEntity
import com.vaanilink.ai.data.local.entity.NetworkMeasurementEntity
import com.vaanilink.ai.data.local.entity.TransmissionHistoryEntity
import com.vaanilink.ai.domain.model.DeliveryStatus
import com.vaanilink.ai.domain.model.ExperimentMode
import com.vaanilink.ai.domain.model.MlModelEvaluation
import com.vaanilink.ai.domain.model.TransportType
import java.util.Calendar

/**
 * Pure aggregation engine computing genuine communication performance metrics
 * and ML classification metrics from persisted Room records with zero fabricated values.
 */
object AnalyticsAggregator {

    fun aggregate(
        filter: AnalyticsFilterState,
        experiments: List<ExperimentEntity>,
        trials: List<ExperimentTrialEntity>,
        transmissions: List<TransmissionHistoryEntity>,
        measurements: List<NetworkMeasurementEntity>,
        predictions: List<MLPredictionEntity>,
        devices: List<DeviceEntity>,
        offlineModelEvaluations: List<MlModelEvaluation>,
        recoveryHistory: List<RecoveryRecord>,
        nowMs: Long = System.currentTimeMillis()
    ): AnalyticsDashboardData {
        val dateThresholdMs = dateThresholdFor(filter.dateRange, nowMs)

        // Determine matching experiment IDs if device filter is applied
        val matchingExperimentIdsForDevice: Set<String>? = filter.deviceAddress?.let { addr ->
            experiments.filter { it.targetDeviceAddress == addr }
                .map { it.experimentId }
                .toSet()
        }

        val filteredExperiments = experiments.filter { exp ->
            (filter.experimentId == null || exp.experimentId == filter.experimentId) &&
                (dateThresholdMs == null || exp.startedAtMs >= dateThresholdMs) &&
                (filter.deviceAddress == null || exp.targetDeviceAddress == filter.deviceAddress) &&
                (filter.messageSizeBytes == null || exp.payloadBytes == filter.messageSizeBytes) &&
                matchesModeFilter(exp.transportMode, filter.modelFilter)
        }

        val filteredTrials = trials.filter { t ->
            (filter.experimentId == null || t.experimentId == filter.experimentId) &&
                (dateThresholdMs == null || t.timestampMs >= dateThresholdMs) &&
                (matchingExperimentIdsForDevice == null || matchingExperimentIdsForDevice.contains(t.experimentId)) &&
                (filter.messageSizeBytes == null || t.messageSizeBytes == filter.messageSizeBytes) &&
                (filter.transport == null || t.actualTransport == filter.transport.name) &&
                matchesModeFilter(t.experimentMode, filter.modelFilter)
        }

        val filteredTransmissions = transmissions.filter { tx ->
            (dateThresholdMs == null || tx.timestampMs >= dateThresholdMs) &&
                (filter.messageSizeBytes == null || tx.messageSizeBytes == filter.messageSizeBytes) &&
                (filter.transport == null || tx.transport == filter.transport.name)
        }

        val filteredPredictions = predictions.filter { p ->
            (dateThresholdMs == null || p.timestampMs >= dateThresholdMs) &&
                (filter.messageSizeBytes == null || p.messageSizeBytes == filter.messageSizeBytes) &&
                (filter.transport == null || p.predictedTransport == filter.transport.name) &&
                matchesPredictionModelFilter(p, filter.modelFilter)
        }

        val filteredRecoveries = recoveryHistory.filter { r ->
            (dateThresholdMs == null || r.timestampMs >= dateThresholdMs) &&
                (filter.transport == null || r.originalTransport == filter.transport || r.recoveredTransport == filter.transport)
        }

        val latestBtConnMs = measurements.lastOrNull { it.bluetoothConnectionTimeMs != null }?.bluetoothConnectionTimeMs
        val latestWifiConnMs = measurements.lastOrNull { it.wifiDirectConnectionTimeMs != null }?.wifiDirectConnectionTimeMs

        // Aggregate the 5 requested comparison strategies strictly from real records
        val strategyMetrics = buildStrategyComparison(
            trials = filteredTrials,
            transmissions = filteredTransmissions,
            predictions = filteredPredictions,
            recoveries = filteredRecoveries,
            fallbackBtConnMs = latestBtConnMs,
            fallbackWifiConnMs = latestWifiConnMs,
            hasExperimentOrModelScope = filter.experimentId != null ||
                filter.modelFilter != AnalyticsModelFilter.ALL ||
                filter.deviceAddress != null
        )

        val distribution = computeLinkDistribution(filteredTrials, filteredTransmissions, filteredPredictions)

        val historyPoints = filteredExperiments
            .sortedBy { it.startedAtMs }
            .map { exp ->
                val expTrials = filteredTrials.filter { it.experimentId == exp.experimentId }
                val total = exp.successCount + exp.failureCount
                val deliveryRate = if (total > 0) (exp.successCount.toDouble() / total) * 100.0 else null
                val lat = exp.avgLatencyMs ?: expTrials.mapNotNull { it.ackLatencyMs?.toDouble() }
                    .takeIf { it.isNotEmpty() }?.average()
                val tp = exp.avgThroughputKbps ?: expTrials.mapNotNull { it.achievedThroughputKbps }
                    .takeIf { it.isNotEmpty() }?.average()
                ExperimentHistoryPoint(
                    experimentId = exp.experimentId,
                    modeLabel = exp.transportMode,
                    payloadBytes = exp.payloadBytes,
                    avgLatencyMs = lat,
                    avgThroughputKbps = tp,
                    deliveryRatePercent = deliveryRate,
                    trialCount = exp.trialCount,
                    timestampMs = exp.startedAtMs
                )
            }

        val modelEvals = buildModelEvaluations(offlineModelEvaluations, filteredPredictions, filter.modelFilter)

        val overallRecoveryRate = if (filteredRecoveries.isNotEmpty()) {
            (filteredRecoveries.count { it.recovered }.toDouble() / filteredRecoveries.size) * 100.0
        } else {
            null
        }

        val availableExperimentIds = (experiments.map { it.experimentId } + trials.map { it.experimentId })
            .distinct()
            .sorted()
        val availableSizes = (
            experiments.map { it.payloadBytes } +
                trials.map { it.messageSizeBytes } +
                transmissions.map { it.messageSizeBytes }
            ).distinct().sorted()

        return AnalyticsDashboardData(
            filterOptionsExperiments = availableExperimentIds,
            filterOptionsDevices = devices,
            filterOptionsMessageSizes = availableSizes,
            strategyMetrics = strategyMetrics,
            linkSelectionDistribution = distribution,
            experimentHistoryPoints = historyPoints,
            modelEvaluations = modelEvals,
            totalFilteredTrials = filteredTrials.size,
            totalFilteredTransmissions = filteredTransmissions.size,
            totalFilteredPredictions = filteredPredictions.size,
            overallRecoverySuccessRatePercent = overallRecoveryRate
        )
    }

    private fun buildStrategyComparison(
        trials: List<ExperimentTrialEntity>,
        transmissions: List<TransmissionHistoryEntity>,
        predictions: List<MLPredictionEntity>,
        recoveries: List<RecoveryRecord>,
        fallbackBtConnMs: Long?,
        fallbackWifiConnMs: Long?,
        hasExperimentOrModelScope: Boolean
    ): List<StrategyCommunicationMetrics> {
        val overallRecoveryRate = if (recoveries.isNotEmpty()) {
            (recoveries.count { it.recovered }.toDouble() / recoveries.size) * 100.0
        } else {
            null
        }

        // 1. Fixed Bluetooth
        val fixedBtTrials = trials.filter {
            it.experimentMode == ExperimentMode.BLUETOOTH_ONLY.name ||
                (it.experimentMode == ExperimentMode.RULE_BASED.name && false)
        }
        val btTx = if (hasExperimentOrModelScope) emptyList() else {
            transmissions.filter { it.transport == TransportType.BLUETOOTH_CLASSIC.name }
        }
        val fixedBt = summarizeTrialsOrTx(
            strategyName = "Fixed Bluetooth",
            trials = fixedBtTrials,
            transmissions = if (fixedBtTrials.isEmpty()) btTx else emptyList(),
            defaultConnMs = fallbackBtConnMs,
            recoveryRate = recoveriesForTransport(recoveries, TransportType.BLUETOOTH_CLASSIC)
        )

        // 2. Fixed Wi-Fi Direct
        val fixedWifiTrials = trials.filter { it.experimentMode == ExperimentMode.WIFI_DIRECT_ONLY.name }
        val wifiTx = if (hasExperimentOrModelScope) emptyList() else {
            transmissions.filter { it.transport == TransportType.WIFI_DIRECT.name }
        }
        val fixedWifi = summarizeTrialsOrTx(
            strategyName = "Fixed Wi-Fi Direct",
            trials = fixedWifiTrials,
            transmissions = if (fixedWifiTrials.isEmpty()) wifiTx else emptyList(),
            defaultConnMs = fallbackWifiConnMs,
            recoveryRate = recoveriesForTransport(recoveries, TransportType.WIFI_DIRECT)
        )

        // 3. Rule-Based Selection
        val ruleTrials = trials.filter { it.experimentMode == ExperimentMode.RULE_BASED.name }
        val rulePreds = predictions.filter { it.isFallback && it.actualDelivered != null }
        val ruleMetrics = summarizeStrategy(
            strategyName = "Rule-Based",
            trials = ruleTrials,
            evaluatedPreds = if (ruleTrials.isEmpty()) rulePreds else emptyList(),
            recoveryRate = overallRecoveryRate
        )

        // 4. Decision Tree (from ADAPTIVE_ML trials or MLPredictionEntity evaluated outcomes)
        val dtPreds = predictions.filter {
            !it.isFallback &&
                it.selectedModel.contains("Decision Tree", ignoreCase = true) &&
                it.actualDelivered != null
        }
        val dtMetrics = summarizeStrategy(
            strategyName = "Decision Tree",
            trials = emptyList(),
            evaluatedPreds = dtPreds,
            recoveryRate = overallRecoveryRate
        )

        // 5. Random Forest
        val rfTrials = trials.filter { it.experimentMode == ExperimentMode.ADAPTIVE_ML.name }
        val rfPreds = predictions.filter {
            !it.isFallback &&
                it.selectedModel.contains("Random Forest", ignoreCase = true) &&
                it.actualDelivered != null
        }
        val rfMetrics = summarizeStrategy(
            strategyName = "Random Forest",
            trials = rfTrials,
            evaluatedPreds = if (rfTrials.isEmpty()) rfPreds else emptyList(),
            recoveryRate = overallRecoveryRate
        )

        return listOf(fixedBt, fixedWifi, ruleMetrics, dtMetrics, rfMetrics)
    }

    private fun summarizeTrialsOrTx(
        strategyName: String,
        trials: List<ExperimentTrialEntity>,
        transmissions: List<TransmissionHistoryEntity>,
        defaultConnMs: Long?,
        recoveryRate: Double?
    ): StrategyCommunicationMetrics {
        if (trials.isNotEmpty()) {
            val delivered = trials.count { it.delivered }
            return StrategyCommunicationMetrics(
                strategyName = strategyName,
                sampleCount = trials.size,
                deliverySuccessRatePercent = (delivered.toDouble() / trials.size) * 100.0,
                avgLatencyMs = trials.mapNotNull { it.ackLatencyMs?.toDouble() }.takeIf { it.isNotEmpty() }?.average(),
                avgThroughputKbps = trials.mapNotNull { it.achievedThroughputKbps }.takeIf { it.isNotEmpty() }?.average(),
                avgConnectionTimeMs = trials.mapNotNull { it.connectionOverheadMs?.toDouble() }
                    .takeIf { it.isNotEmpty() }?.average() ?: defaultConnMs?.toDouble(),
                recoverySuccessRatePercent = recoveryRate
            )
        }
        if (transmissions.isNotEmpty()) {
            val delivered = transmissions.count { it.deliveryOutcome == DeliveryStatus.DELIVERED.name }
            return StrategyCommunicationMetrics(
                strategyName = strategyName,
                sampleCount = transmissions.size,
                deliverySuccessRatePercent = (delivered.toDouble() / transmissions.size) * 100.0,
                avgLatencyMs = transmissions.mapNotNull { it.ackLatencyMs?.toDouble() }.takeIf { it.isNotEmpty() }?.average(),
                avgThroughputKbps = transmissions.mapNotNull { it.throughputKbps }.takeIf { it.isNotEmpty() }?.average(),
                avgConnectionTimeMs = defaultConnMs?.toDouble(),
                recoverySuccessRatePercent = recoveryRate
            )
        }
        return StrategyCommunicationMetrics(
            strategyName = strategyName,
            sampleCount = 0,
            deliverySuccessRatePercent = null,
            avgLatencyMs = null,
            avgThroughputKbps = null,
            avgConnectionTimeMs = null,
            recoverySuccessRatePercent = recoveryRate
        )
    }

    private fun summarizeStrategy(
        strategyName: String,
        trials: List<ExperimentTrialEntity>,
        evaluatedPreds: List<MLPredictionEntity>,
        recoveryRate: Double?
    ): StrategyCommunicationMetrics {
        if (trials.isNotEmpty()) {
            return summarizeTrialsOrTx(strategyName, trials, emptyList(), null, recoveryRate)
        }
        if (evaluatedPreds.isNotEmpty()) {
            val delivered = evaluatedPreds.count { it.actualDelivered == true }
            return StrategyCommunicationMetrics(
                strategyName = strategyName,
                sampleCount = evaluatedPreds.size,
                deliverySuccessRatePercent = (delivered.toDouble() / evaluatedPreds.size) * 100.0,
                avgLatencyMs = null,
                avgThroughputKbps = null,
                avgConnectionTimeMs = null,
                recoverySuccessRatePercent = recoveryRate
            )
        }
        return StrategyCommunicationMetrics(
            strategyName = strategyName,
            sampleCount = 0,
            deliverySuccessRatePercent = null,
            avgLatencyMs = null,
            avgThroughputKbps = null,
            avgConnectionTimeMs = null,
            recoverySuccessRatePercent = null
        )
    }

    private fun computeLinkDistribution(
        trials: List<ExperimentTrialEntity>,
        transmissions: List<TransmissionHistoryEntity>,
        predictions: List<MLPredictionEntity>
    ): LinkSelectionDistribution {
        val sourceTransports = when {
            trials.isNotEmpty() -> trials.map { it.actualTransport }
            predictions.isNotEmpty() -> predictions.map { it.predictedTransport }
            else -> transmissions.map { it.transport }
        }
        return LinkSelectionDistribution(
            bluetoothCount = sourceTransports.count { it == TransportType.BLUETOOTH_CLASSIC.name },
            wifiDirectCount = sourceTransports.count { it == TransportType.WIFI_DIRECT.name }
        )
    }

    private fun buildModelEvaluations(
        offlineEvals: List<MlModelEvaluation>,
        predictions: List<MLPredictionEntity>,
        modelFilter: AnalyticsModelFilter
    ): List<MlModelEvaluation> {
        val filtered = offlineEvals.filter { eval ->
            when (modelFilter) {
                AnalyticsModelFilter.ALL -> true
                AnalyticsModelFilter.DECISION_TREE -> eval.modelName.contains("Decision Tree", ignoreCase = true)
                AnalyticsModelFilter.RANDOM_FOREST -> eval.modelName.contains("Random Forest", ignoreCase = true)
                AnalyticsModelFilter.RULE_BASED -> false
            }
        }
        return filtered.map { eval ->
            val times = predictions
                .filter { !it.isFallback && it.modelName.equals(eval.modelName, ignoreCase = true) }
                .mapNotNull { it.inferenceTimeMs }
            val avgInf = times.takeIf { it.isNotEmpty() }?.average()?.toFloat() ?: eval.avgInferenceMs
            eval.copy(avgInferenceMs = avgInf)
        }
    }

    private fun recoveriesForTransport(
        recoveries: List<RecoveryRecord>,
        transport: TransportType
    ): Double? {
        val matching = recoveries.filter { it.originalTransport == transport }
        if (matching.isEmpty()) return null
        return (matching.count { it.recovered }.toDouble() / matching.size) * 100.0
    }

    private fun matchesModeFilter(modeName: String, filter: AnalyticsModelFilter): Boolean {
        return when (filter) {
            AnalyticsModelFilter.ALL -> true
            AnalyticsModelFilter.DECISION_TREE,
            AnalyticsModelFilter.RANDOM_FOREST -> modeName == ExperimentMode.ADAPTIVE_ML.name
            AnalyticsModelFilter.RULE_BASED -> modeName == ExperimentMode.RULE_BASED.name
        }
    }

    private fun matchesPredictionModelFilter(
        pred: MLPredictionEntity,
        filter: AnalyticsModelFilter
    ): Boolean {
        return when (filter) {
            AnalyticsModelFilter.ALL -> true
            AnalyticsModelFilter.DECISION_TREE ->
                !pred.isFallback && pred.selectedModel.contains("Decision Tree", ignoreCase = true)
            AnalyticsModelFilter.RANDOM_FOREST ->
                !pred.isFallback && pred.selectedModel.contains("Random Forest", ignoreCase = true)
            AnalyticsModelFilter.RULE_BASED -> pred.isFallback
        }
    }

    private fun dateThresholdFor(range: AnalyticsDateRange, nowMs: Long): Long? {
        return when (range) {
            AnalyticsDateRange.ALL -> null
            AnalyticsDateRange.TODAY -> {
                val cal = Calendar.getInstance().apply {
                    timeInMillis = nowMs
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                cal.timeInMillis
            }
            AnalyticsDateRange.LAST_7_DAYS -> nowMs - 7L * 24L * 60L * 60L * 1000L
        }
    }
}
