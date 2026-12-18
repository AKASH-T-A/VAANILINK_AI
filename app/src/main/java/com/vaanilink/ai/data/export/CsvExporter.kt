package com.vaanilink.ai.data.export

import com.vaanilink.ai.data.local.entity.ExperimentTrialEntity
import com.vaanilink.ai.data.local.entity.NetworkMeasurementEntity
import com.vaanilink.ai.data.local.entity.TransmissionHistoryEntity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CsvExportResult(
    val measurementsFile: File,
    val transmissionsFile: File,
    val measurementRows: Int,
    val transmissionRows: Int
)

data class ExperimentCsvExportResult(
    val mlDatasetFile: File,
    val trialsAuditFile: File,
    val rowCount: Int
)

/**
 * Generates RFC-4180 CSV exports for persisted network measurements,
 * transmission history records, and ML-ready experiment datasets without
 * substituting zero for missing values.
 */
object CsvExporter {

    fun formatMeasurementsCsv(records: List<NetworkMeasurementEntity>): String {
        val header = listOf(
            "id",
            "timestamp_ms",
            "bluetooth_available",
            "wifi_direct_available",
            "bluetooth_discovery_time_ms",
            "wifi_direct_discovery_time_ms",
            "bluetooth_connection_time_ms",
            "wifi_direct_connection_time_ms",
            "bluetooth_latency_ms",
            "wifi_direct_latency_ms",
            "bluetooth_throughput_kbps",
            "wifi_direct_throughput_kbps",
            "bluetooth_rssi_dbm",
            "wifi_direct_rssi_dbm",
            "message_size_bytes",
            "selected_transport",
            "ack_status",
            "delivery_outcome",
            "retry_count"
        ).joinToString(",")

        val rows = records.map { r ->
            listOf(
                r.id.toString(),
                r.timestampMs.toString(),
                r.bluetoothAvailable.toString(),
                r.wifiDirectAvailable.toString(),
                nullableCell(r.bluetoothDiscoveryTimeMs),
                nullableCell(r.wifiDirectDiscoveryTimeMs),
                nullableCell(r.bluetoothConnectionTimeMs),
                nullableCell(r.wifiDirectConnectionTimeMs),
                nullableCell(r.bluetoothLatencyMs),
                nullableCell(r.wifiDirectLatencyMs),
                nullableDoubleCell(r.bluetoothThroughputKbps),
                nullableDoubleCell(r.wifiDirectThroughputKbps),
                nullableCell(r.bluetoothRssiDbm),
                nullableCell(r.wifiDirectRssiDbm),
                nullableCell(r.messageSizeBytes),
                escapeCsv(r.selectedTransport),
                escapeCsv(r.ackStatus),
                escapeCsv(r.deliveryOutcome),
                r.retryCount.toString()
            ).joinToString(",")
        }

        return (listOf(header) + rows).joinToString("\n")
    }

    fun formatTransmissionsCsv(records: List<TransmissionHistoryEntity>): String {
        val header = listOf(
            "id",
            "timestamp_ms",
            "message_id",
            "transport",
            "message_size_bytes",
            "send_duration_ms",
            "ack_latency_ms",
            "throughput_kbps",
            "ack_status",
            "delivery_outcome",
            "retry_count",
            "rssi_dbm"
        ).joinToString(",")

        val rows = records.map { r ->
            listOf(
                r.id.toString(),
                r.timestampMs.toString(),
                escapeCsv(r.messageId),
                escapeCsv(r.transport),
                r.messageSizeBytes.toString(),
                nullableCell(r.sendDurationMs),
                nullableCell(r.ackLatencyMs),
                nullableDoubleCell(r.throughputKbps),
                escapeCsv(r.ackStatus),
                escapeCsv(r.deliveryOutcome),
                r.retryCount.toString(),
                nullableCell(r.rssiDbm)
            ).joinToString(",")
        }

        return (listOf(header) + rows).joinToString("\n")
    }

    /**
     * Formats the exact 14-column ML training dataset (13 pre-transmission features + preferred_link).
     * Consistent units: ms, kbps, dBm, bytes, 1/0 availability; missing measurements remain empty cells.
     */
    fun formatExperimentDatasetCsv(trials: List<ExperimentTrialEntity>): String {
        val header = listOf(
            "bluetooth_available",
            "wifi_direct_available",
            "bluetooth_discovery_time",
            "wifi_discovery_time",
            "bluetooth_connection_time",
            "wifi_connection_time",
            "bluetooth_latency",
            "wifi_latency",
            "bluetooth_throughput",
            "wifi_throughput",
            "bluetooth_rssi",
            "wifi_rssi",
            "message_size",
            "preferred_link"
        ).joinToString(",")

        val rows = trials.map { t ->
            listOf(
                if (t.bluetoothAvailable) "1" else "0",
                if (t.wifiDirectAvailable) "1" else "0",
                nullableCell(t.bluetoothDiscoveryTimeMs),
                nullableCell(t.wifiDirectDiscoveryTimeMs),
                nullableCell(t.bluetoothConnectionTimeMs),
                nullableCell(t.wifiDirectConnectionTimeMs),
                nullableCell(t.bluetoothLatencyMs),
                nullableCell(t.wifiDirectLatencyMs),
                nullableDoubleCell(t.bluetoothThroughputKbps),
                nullableDoubleCell(t.wifiDirectThroughputKbps),
                nullableCell(t.bluetoothRssiDbm),
                nullableCell(t.wifiDirectRssiDbm),
                t.messageSizeBytes.toString(),
                escapeCsv(t.preferredLink)
            ).joinToString(",")
        }

        return (listOf(header) + rows).joinToString("\n")
    }

    fun formatExperimentTrialsAuditCsv(trials: List<ExperimentTrialEntity>): String {
        val header = listOf(
            "trial_id",
            "experiment_id",
            "trial_index",
            "experiment_mode",
            "actual_transport",
            "message_size_bytes",
            "send_duration_ms",
            "ack_latency_ms",
            "achieved_throughput_kbps",
            "connection_overhead_ms",
            "retry_count",
            "delivered",
            "preferred_link",
            "timestamp_ms"
        ).joinToString(",")

        val rows = trials.map { t ->
            listOf(
                escapeCsv(t.trialId),
                escapeCsv(t.experimentId),
                t.trialIndex.toString(),
                escapeCsv(t.experimentMode),
                escapeCsv(t.actualTransport),
                t.messageSizeBytes.toString(),
                nullableCell(t.sendDurationMs),
                nullableCell(t.ackLatencyMs),
                nullableDoubleCell(t.achievedThroughputKbps),
                nullableCell(t.connectionOverheadMs),
                t.retryCount.toString(),
                t.delivered.toString(),
                escapeCsv(t.preferredLink),
                t.timestampMs.toString()
            ).joinToString(",")
        }

        return (listOf(header) + rows).joinToString("\n")
    }

    fun exportToDirectory(
        directory: File,
        measurements: List<NetworkMeasurementEntity>,
        transmissions: List<TransmissionHistoryEntity>
    ): CsvExportResult? {
        if (measurements.isEmpty() && transmissions.isEmpty()) return null
        if (!directory.exists()) {
            directory.mkdirs()
        }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val measurementsFile = File(directory, "vaanilink_network_measurements_$stamp.csv")
        val transmissionsFile = File(directory, "vaanilink_transmission_history_$stamp.csv")

        measurementsFile.writeText(formatMeasurementsCsv(measurements), Charsets.UTF_8)
        transmissionsFile.writeText(formatTransmissionsCsv(transmissions), Charsets.UTF_8)

        return CsvExportResult(
            measurementsFile = measurementsFile,
            transmissionsFile = transmissionsFile,
            measurementRows = measurements.size,
            transmissionRows = transmissions.size
        )
    }

    fun exportExperimentDatasetToDirectory(
        directory: File,
        trials: List<ExperimentTrialEntity>
    ): ExperimentCsvExportResult? {
        if (trials.isEmpty()) return null
        if (!directory.exists()) {
            directory.mkdirs()
        }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val datasetFile = File(directory, "vaanilink_ml_dataset_$stamp.csv")
        val auditFile = File(directory, "vaanilink_experiment_trials_$stamp.csv")

        datasetFile.writeText(formatExperimentDatasetCsv(trials), Charsets.UTF_8)
        auditFile.writeText(formatExperimentTrialsAuditCsv(trials), Charsets.UTF_8)

        return ExperimentCsvExportResult(
            mlDatasetFile = datasetFile,
            trialsAuditFile = auditFile,
            rowCount = trials.size
        )
    }

    private fun nullableCell(value: Number?): String = value?.toString() ?: ""

    private fun nullableDoubleCell(value: Double?): String =
        value?.let { String.format(Locale.US, "%.3f", it) } ?: ""

    private fun escapeCsv(value: String): String {
        return if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }
}
