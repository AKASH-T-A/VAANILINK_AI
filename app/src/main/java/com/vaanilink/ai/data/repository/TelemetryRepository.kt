package com.vaanilink.ai.data.repository

import com.vaanilink.ai.data.export.CsvExportResult
import com.vaanilink.ai.data.export.CsvExporter
import com.vaanilink.ai.data.local.VaaniLinkDatabase
import com.vaanilink.ai.data.local.entity.DeviceEntity
import com.vaanilink.ai.data.local.entity.NetworkMeasurementEntity
import com.vaanilink.ai.data.local.entity.TransmissionHistoryEntity
import com.vaanilink.ai.domain.model.DiscoveredDevice
import com.vaanilink.ai.domain.model.HardwareAvailability
import com.vaanilink.ai.domain.model.TransportEndpointState
import com.vaanilink.ai.domain.model.TransportType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

object NetworkPerformanceCalculator {
    /**
     * Computes effective throughput in kilobits per second (kbps) strictly from
     * actual transferred payload bytes and measured duration in milliseconds.
     * Returns null when either input is absent or non-positive (never returns 0.0 for missing data).
     */
    fun calculateThroughputKbps(payloadBytes: Int?, durationMs: Long?): Double? {
        if (payloadBytes == null || durationMs == null) return null
        if (payloadBytes <= 0 || durationMs <= 0L) return null
        return (payloadBytes * 8.0) / durationMs.toDouble()
    }
}

class TelemetryRepository(
    private val database: VaaniLinkDatabase
) {
    private val measurementDao = database.networkMeasurementDao()
    private val transmissionDao = database.transmissionHistoryDao()
    private val deviceDao = database.deviceDao()

    fun observeRecentMeasurements(): Flow<List<NetworkMeasurementEntity>> =
        measurementDao.observeRecent()

    fun observeRecentTransmissions(): Flow<List<TransmissionHistoryEntity>> =
        transmissionDao.observeRecent()

    suspend fun persistDiscoveredDevices(devices: List<DiscoveredDevice>) {
        if (devices.isEmpty()) return
        val now = System.currentTimeMillis()
        val entities = devices.map { DeviceEntity.fromDomainModel(it, now) }
        withContext(Dispatchers.IO) {
            deviceDao.upsertAll(entities)
        }
    }

    suspend fun recordTransmissionAndSnapshot(
        messageId: String,
        transport: TransportType,
        messageSizeBytes: Int,
        sendDurationMs: Long?,
        ackLatencyMs: Long?,
        ackStatus: String,
        deliveryOutcome: String,
        retryCount: Int,
        bluetoothState: TransportEndpointState,
        wifiDirectState: TransportEndpointState
    ) {
        val throughputKbps = NetworkPerformanceCalculator.calculateThroughputKbps(
            payloadBytes = messageSizeBytes,
            durationMs = ackLatencyMs ?: sendDurationMs
        )
        val rssiForTransport = when (transport) {
            TransportType.BLUETOOTH_CLASSIC -> bluetoothState.metrics.signalStrengthDbm
            TransportType.WIFI_DIRECT -> wifiDirectState.metrics.signalStrengthDbm
            TransportType.NONE -> null
        }
        val now = System.currentTimeMillis()

        val transmissionEntity = TransmissionHistoryEntity(
            messageId = messageId,
            transport = transport.name,
            messageSizeBytes = messageSizeBytes,
            sendDurationMs = sendDurationMs,
            ackLatencyMs = ackLatencyMs,
            throughputKbps = throughputKbps,
            ackStatus = ackStatus,
            deliveryOutcome = deliveryOutcome,
            retryCount = retryCount,
            rssiDbm = rssiForTransport,
            timestampMs = now
        )

        val snapshotEntity = NetworkMeasurementEntity(
            bluetoothAvailable = bluetoothState.hardwareAvailability == HardwareAvailability.SUPPORTED_ENABLED,
            wifiDirectAvailable = wifiDirectState.hardwareAvailability == HardwareAvailability.SUPPORTED_ENABLED,
            bluetoothDiscoveryTimeMs = bluetoothState.metrics.discoveryTimeMs,
            wifiDirectDiscoveryTimeMs = wifiDirectState.metrics.discoveryTimeMs,
            bluetoothConnectionTimeMs = bluetoothState.metrics.connectionTimeMs,
            wifiDirectConnectionTimeMs = wifiDirectState.metrics.connectionTimeMs,
            bluetoothLatencyMs = if (transport == TransportType.BLUETOOTH_CLASSIC) {
                ackLatencyMs ?: bluetoothState.metrics.latencyMs
            } else {
                bluetoothState.metrics.latencyMs
            },
            wifiDirectLatencyMs = if (transport == TransportType.WIFI_DIRECT) {
                ackLatencyMs ?: wifiDirectState.metrics.latencyMs
            } else {
                wifiDirectState.metrics.latencyMs
            },
            bluetoothThroughputKbps = if (transport == TransportType.BLUETOOTH_CLASSIC) {
                throughputKbps ?: bluetoothState.metrics.throughputKbps
            } else {
                bluetoothState.metrics.throughputKbps
            },
            wifiDirectThroughputKbps = if (transport == TransportType.WIFI_DIRECT) {
                throughputKbps ?: wifiDirectState.metrics.throughputKbps
            } else {
                wifiDirectState.metrics.throughputKbps
            },
            bluetoothRssiDbm = bluetoothState.metrics.signalStrengthDbm,
            wifiDirectRssiDbm = wifiDirectState.metrics.signalStrengthDbm,
            messageSizeBytes = messageSizeBytes,
            selectedTransport = transport.name,
            ackStatus = ackStatus,
            deliveryOutcome = deliveryOutcome,
            retryCount = retryCount,
            timestampMs = now
        )

        withContext(Dispatchers.IO) {
            transmissionDao.insert(transmissionEntity)
            measurementDao.insert(snapshotEntity)
        }
    }

    suspend fun recordLinkSnapshot(
        bluetoothState: TransportEndpointState,
        wifiDirectState: TransportEndpointState,
        selectedTransport: TransportType,
        ackStatus: String,
        deliveryOutcome: String
    ) {
        val snapshotEntity = NetworkMeasurementEntity(
            bluetoothAvailable = bluetoothState.hardwareAvailability == HardwareAvailability.SUPPORTED_ENABLED,
            wifiDirectAvailable = wifiDirectState.hardwareAvailability == HardwareAvailability.SUPPORTED_ENABLED,
            bluetoothDiscoveryTimeMs = bluetoothState.metrics.discoveryTimeMs,
            wifiDirectDiscoveryTimeMs = wifiDirectState.metrics.discoveryTimeMs,
            bluetoothConnectionTimeMs = bluetoothState.metrics.connectionTimeMs,
            wifiDirectConnectionTimeMs = wifiDirectState.metrics.connectionTimeMs,
            bluetoothLatencyMs = bluetoothState.metrics.latencyMs,
            wifiDirectLatencyMs = wifiDirectState.metrics.latencyMs,
            bluetoothThroughputKbps = bluetoothState.metrics.throughputKbps,
            wifiDirectThroughputKbps = wifiDirectState.metrics.throughputKbps,
            bluetoothRssiDbm = bluetoothState.metrics.signalStrengthDbm,
            wifiDirectRssiDbm = wifiDirectState.metrics.signalStrengthDbm,
            messageSizeBytes = bluetoothState.metrics.lastMessageSizeBytes
                ?: wifiDirectState.metrics.lastMessageSizeBytes,
            selectedTransport = selectedTransport.name,
            ackStatus = ackStatus,
            deliveryOutcome = deliveryOutcome,
            retryCount = 0,
            timestampMs = System.currentTimeMillis()
        )
        withContext(Dispatchers.IO) {
            measurementDao.insert(snapshotEntity)
        }
    }

    suspend fun exportCsv(outputDirectory: File): CsvExportResult? = withContext(Dispatchers.IO) {
        val measurements = measurementDao.getAllForExport()
        val transmissions = transmissionDao.getAllForExport()
        CsvExporter.exportToDirectory(outputDirectory, measurements, transmissions)
    }

    suspend fun clearHistory() = withContext(Dispatchers.IO) {
        measurementDao.clearAll()
        transmissionDao.clearAll()
    }
}
