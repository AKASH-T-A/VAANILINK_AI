package com.vaanilink.ai.experiment

import com.vaanilink.ai.domain.model.ExperimentMode
import com.vaanilink.ai.domain.model.HardwareAvailability
import com.vaanilink.ai.domain.model.TransportConnectionState
import com.vaanilink.ai.domain.model.TransportEndpointState
import com.vaanilink.ai.domain.model.TransportType

/**
 * Pre-transmission feature snapshot captured strictly BEFORE sending a trial message.
 * Never includes the current transmission's own outcome.
 */
data class PreTransmissionFeatures(
    val bluetoothAvailable: Boolean,
    val wifiDirectAvailable: Boolean,
    val bluetoothDiscoveryTimeMs: Long?,
    val wifiDirectDiscoveryTimeMs: Long?,
    val bluetoothConnectionTimeMs: Long?,
    val wifiDirectConnectionTimeMs: Long?,
    val bluetoothLatencyMs: Long?,
    val wifiDirectLatencyMs: Long?,
    val bluetoothThroughputKbps: Double?,
    val wifiDirectThroughputKbps: Double?,
    val bluetoothRssiDbm: Int?,
    val wifiDirectRssiDbm: Int?,
    val messageSizeBytes: Int
)

/**
 * Documented, deterministic link selection and dataset target-labeling policy:
 * 1. Availability constraint: if only one link is available/connected, select it.
 * 2. Reliability preference: if prior latency/throughput show one link has measurements while the
 *    other has failed or lacks established link readiness, prefer the established link.
 * 3. Payload-aware multi-link policy (when both links are active/measured):
 *    - Small messages (<= 512 bytes): prioritize lower pre-transmission latency (ms), breaking ties
 *      by lower connection setup overhead (ms), favoring Bluetooth Classic for low-overhead bursts.
 *    - Larger messages (> 512 bytes): prioritize higher pre-transmission throughput (kbps),
 *      breaking ties by lower latency, favoring Wi-Fi Direct for higher-bandwidth payloads.
 */
object LinkSelectionPolicy {

    const val SMALL_PAYLOAD_THRESHOLD_BYTES = 512

    fun capturePreTransmissionFeatures(
        bluetoothState: TransportEndpointState,
        wifiDirectState: TransportEndpointState,
        messageSizeBytes: Int
    ): PreTransmissionFeatures {
        val btConnectedOrEnabled =
            bluetoothState.hardwareAvailability == HardwareAvailability.SUPPORTED_ENABLED &&
                bluetoothState.connectionState == TransportConnectionState.CONNECTED
        val wifiConnectedOrEnabled =
            wifiDirectState.hardwareAvailability == HardwareAvailability.SUPPORTED_ENABLED &&
                wifiDirectState.connectionState == TransportConnectionState.CONNECTED

        return PreTransmissionFeatures(
            bluetoothAvailable = btConnectedOrEnabled,
            wifiDirectAvailable = wifiConnectedOrEnabled,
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
            messageSizeBytes = messageSizeBytes
        )
    }

    fun selectTransportForExperiment(
        mode: ExperimentMode,
        features: PreTransmissionFeatures
    ): TransportType {
        return when (mode) {
            ExperimentMode.BLUETOOTH_ONLY ->
                if (features.bluetoothAvailable) TransportType.BLUETOOTH_CLASSIC else TransportType.NONE
            ExperimentMode.WIFI_DIRECT_ONLY ->
                if (features.wifiDirectAvailable) TransportType.WIFI_DIRECT else TransportType.NONE
            ExperimentMode.RULE_BASED -> recommendPreferredLink(features)
            ExperimentMode.ADAPTIVE_ML -> TransportType.NONE
        }
    }

    fun recommendPreferredLink(features: PreTransmissionFeatures): TransportType {
        if (!features.bluetoothAvailable && !features.wifiDirectAvailable) {
            return TransportType.NONE
        }
        if (features.bluetoothAvailable && !features.wifiDirectAvailable) {
            return TransportType.BLUETOOTH_CLASSIC
        }
        if (!features.bluetoothAvailable && features.wifiDirectAvailable) {
            return TransportType.WIFI_DIRECT
        }

        // Both Bluetooth Classic and Wi-Fi Direct are available & connected
        val btLat = features.bluetoothLatencyMs
        val wifiLat = features.wifiDirectLatencyMs
        val btTp = features.bluetoothThroughputKbps
        val wifiTp = features.wifiDirectThroughputKbps

        return if (features.messageSizeBytes <= SMALL_PAYLOAD_THRESHOLD_BYTES) {
            when {
                btLat != null && wifiLat != null && btLat != wifiLat ->
                    if (btLat < wifiLat) TransportType.BLUETOOTH_CLASSIC else TransportType.WIFI_DIRECT
                features.bluetoothConnectionTimeMs != null &&
                    features.wifiDirectConnectionTimeMs != null &&
                    features.bluetoothConnectionTimeMs != features.wifiDirectConnectionTimeMs ->
                    if (features.bluetoothConnectionTimeMs < features.wifiDirectConnectionTimeMs) {
                        TransportType.BLUETOOTH_CLASSIC
                    } else {
                        TransportType.WIFI_DIRECT
                    }
                else -> TransportType.BLUETOOTH_CLASSIC
            }
        } else {
            when {
                btTp != null && wifiTp != null && btTp != wifiTp ->
                    if (wifiTp > btTp) TransportType.WIFI_DIRECT else TransportType.BLUETOOTH_CLASSIC
                wifiTp != null && btTp == null -> TransportType.WIFI_DIRECT
                btTp != null && wifiTp == null && btTp > 500.0 -> TransportType.BLUETOOTH_CLASSIC
                else -> TransportType.WIFI_DIRECT
            }
        }
    }
}
