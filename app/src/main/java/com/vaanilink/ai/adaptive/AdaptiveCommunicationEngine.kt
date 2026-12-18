package com.vaanilink.ai.adaptive

import com.vaanilink.ai.domain.model.CommunicationMode
import com.vaanilink.ai.domain.model.HardwareAvailability
import com.vaanilink.ai.domain.model.LinkMetricsSnapshot
import com.vaanilink.ai.domain.model.TransportConnectionState
import com.vaanilink.ai.domain.model.TransportEndpointState
import com.vaanilink.ai.domain.model.TransportType
import com.vaanilink.ai.experiment.LinkSelectionPolicy
import com.vaanilink.ai.ml.LinkRecommendationDecision
import com.vaanilink.ai.ml.LinkSelectionEngine
import java.util.Locale

data class AdaptiveSelectionResult(
    val mode: CommunicationMode,
    val selectedTransport: TransportType,
    val bluetoothAvailable: Boolean,
    val wifiDirectAvailable: Boolean,
    val allowAlternateRecovery: Boolean,
    val explanation: String,
    val mlDecision: LinkRecommendationDecision? = null
)

data class RecoveryRecord(
    val messageId: String,
    val originalTransport: TransportType,
    val recoveredTransport: TransportType?,
    val timeoutCount: Int,
    val recovered: Boolean,
    val summary: String,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Complete Adaptive Communication Engine implementing the end-to-end link selection
 * decision workflow and factual human-readable explanations grounded solely in
 * actual available measurements and model predictions.
 */
class AdaptiveCommunicationEngine(
    private val linkSelectionEngine: LinkSelectionEngine
) {

    fun isLinkConnectedAndAvailable(state: TransportEndpointState): Boolean {
        return state.hardwareAvailability == HardwareAvailability.SUPPORTED_ENABLED &&
            state.connectionState == TransportConnectionState.CONNECTED
    }

    fun selectLink(
        mode: CommunicationMode,
        bluetoothState: TransportEndpointState,
        wifiDirectState: TransportEndpointState,
        messageSizeBytes: Int
    ): AdaptiveSelectionResult {
        val btAvailable = isLinkConnectedAndAvailable(bluetoothState)
        val wifiAvailable = isLinkConnectedAndAvailable(wifiDirectState)

        // Step 3: Neither link available
        if (!btAvailable && !wifiAvailable) {
            return AdaptiveSelectionResult(
                mode = mode,
                selectedTransport = TransportType.NONE,
                bluetoothAvailable = false,
                wifiDirectAvailable = false,
                allowAlternateRecovery = false,
                explanation = "Neither Bluetooth Classic nor Wi-Fi Direct is connected. Connect a peer on the Discovery screen."
            )
        }

        // Fixed protocol modes
        if (mode == CommunicationMode.BLUETOOTH_ONLY) {
            return if (btAvailable) {
                AdaptiveSelectionResult(
                    mode = mode,
                    selectedTransport = TransportType.BLUETOOTH_CLASSIC,
                    bluetoothAvailable = true,
                    wifiDirectAvailable = wifiAvailable,
                    allowAlternateRecovery = false,
                    explanation = buildFactualExplanation(
                        selected = TransportType.BLUETOOTH_CLASSIC,
                        reasonPrefix = "Bluetooth Classic selected (Bluetooth Only mode)",
                        metrics = bluetoothState.metrics,
                        messageSizeBytes = messageSizeBytes
                    )
                )
            } else {
                AdaptiveSelectionResult(
                    mode = mode,
                    selectedTransport = TransportType.NONE,
                    bluetoothAvailable = false,
                    wifiDirectAvailable = wifiAvailable,
                    allowAlternateRecovery = false,
                    explanation = "Bluetooth Only mode is selected, but Bluetooth Classic is not connected."
                )
            }
        }

        if (mode == CommunicationMode.WIFI_DIRECT_ONLY) {
            return if (wifiAvailable) {
                AdaptiveSelectionResult(
                    mode = mode,
                    selectedTransport = TransportType.WIFI_DIRECT,
                    bluetoothAvailable = btAvailable,
                    wifiDirectAvailable = true,
                    allowAlternateRecovery = false,
                    explanation = buildFactualExplanation(
                        selected = TransportType.WIFI_DIRECT,
                        reasonPrefix = "Wi-Fi Direct selected (Wi-Fi Direct Only mode)",
                        metrics = wifiDirectState.metrics,
                        messageSizeBytes = messageSizeBytes
                    )
                )
            } else {
                AdaptiveSelectionResult(
                    mode = mode,
                    selectedTransport = TransportType.NONE,
                    bluetoothAvailable = btAvailable,
                    wifiDirectAvailable = false,
                    allowAlternateRecovery = false,
                    explanation = "Wi-Fi Direct Only mode is selected, but Wi-Fi Direct is not connected."
                )
            }
        }

        // Step 4: Only Bluetooth is available
        if (btAvailable && !wifiAvailable) {
            return AdaptiveSelectionResult(
                mode = mode,
                selectedTransport = TransportType.BLUETOOTH_CLASSIC,
                bluetoothAvailable = true,
                wifiDirectAvailable = false,
                allowAlternateRecovery = false,
                explanation = buildFactualExplanation(
                    selected = TransportType.BLUETOOTH_CLASSIC,
                    reasonPrefix = "Bluetooth Classic selected because only Bluetooth Classic is currently connected",
                    metrics = bluetoothState.metrics,
                    messageSizeBytes = messageSizeBytes
                )
            )
        }

        // Step 5: Only Wi-Fi Direct is available
        if (wifiAvailable && !btAvailable) {
            return AdaptiveSelectionResult(
                mode = mode,
                selectedTransport = TransportType.WIFI_DIRECT,
                bluetoothAvailable = false,
                wifiDirectAvailable = true,
                allowAlternateRecovery = false,
                explanation = buildFactualExplanation(
                    selected = TransportType.WIFI_DIRECT,
                    reasonPrefix = "Wi-Fi Direct selected because only Wi-Fi Direct is currently connected",
                    metrics = wifiDirectState.metrics,
                    messageSizeBytes = messageSizeBytes
                )
            )
        }

        // Steps 6–11: Both Bluetooth Classic and Wi-Fi Direct are available
        if (mode == CommunicationMode.RULE_BASED) {
            val preFeatures = LinkSelectionPolicy.capturePreTransmissionFeatures(
                bluetoothState = bluetoothState,
                wifiDirectState = wifiDirectState,
                messageSizeBytes = messageSizeBytes
            )
            val chosen = LinkSelectionPolicy.recommendPreferredLink(preFeatures)
            val chosenMetrics = if (chosen == TransportType.WIFI_DIRECT) {
                wifiDirectState.metrics
            } else {
                bluetoothState.metrics
            }
            return AdaptiveSelectionResult(
                mode = mode,
                selectedTransport = chosen,
                bluetoothAvailable = true,
                wifiDirectAvailable = true,
                allowAlternateRecovery = true,
                explanation = buildFactualExplanation(
                    selected = chosen,
                    reasonPrefix = "${chosen.displayName} selected by Rule-Based policy",
                    metrics = chosenMetrics,
                    messageSizeBytes = messageSizeBytes
                )
            )
        }

        // ADAPTIVE_ML mode
        val mlDecision = linkSelectionEngine.evaluate(
            bluetoothState = bluetoothState,
            wifiDirectState = wifiDirectState,
            messageSizeBytes = messageSizeBytes
        )
        val predicted = mlDecision.recommendedTransport
        val validatedTransport = when (predicted) {
            TransportType.BLUETOOTH_CLASSIC -> if (btAvailable) predicted else TransportType.WIFI_DIRECT
            TransportType.WIFI_DIRECT -> if (wifiAvailable) predicted else TransportType.BLUETOOTH_CLASSIC
            TransportType.NONE -> TransportType.WIFI_DIRECT
        }
        val chosenMetrics = if (validatedTransport == TransportType.WIFI_DIRECT) {
            wifiDirectState.metrics
        } else {
            bluetoothState.metrics
        }
        val reasonPrefix = if (mlDecision.isMlAvailable && !mlDecision.isFallbackUsed) {
            "${validatedTransport.displayName} selected based on measured network conditions and ${mlDecision.selectedModelLabel} prediction"
        } else {
            "${validatedTransport.displayName} selected via Rule-Based fallback (trained ML models unavailable)"
        }

        return AdaptiveSelectionResult(
            mode = mode,
            selectedTransport = validatedTransport,
            bluetoothAvailable = true,
            wifiDirectAvailable = true,
            allowAlternateRecovery = true,
            explanation = buildFactualExplanation(
                selected = validatedTransport,
                reasonPrefix = reasonPrefix,
                metrics = chosenMetrics,
                messageSizeBytes = messageSizeBytes
            ),
            mlDecision = mlDecision
        )
    }

    /**
     * Builds an honest explanation referencing ONLY non-null measured metrics.
     * Never cites unavailable (null) measurements.
     */
    private fun buildFactualExplanation(
        selected: TransportType,
        reasonPrefix: String,
        metrics: LinkMetricsSnapshot,
        messageSizeBytes: Int
    ): String {
        val observed = mutableListOf<String>()
        metrics.latencyMs?.let { observed += "latency: $it ms" }
        metrics.throughputKbps?.let {
            observed += "throughput: ${String.format(Locale.US, "%.1f kbps", it)}"
        }
        metrics.connectionTimeMs?.let { observed += "setup: $it ms" }
        metrics.signalStrengthDbm?.let { observed += "RSSI: $it dBm" }
        observed += "payload: $messageSizeBytes B"

        return "$reasonPrefix (${observed.joinToString(", ")})."
    }
}
