package com.vaanilink.ai.domain.model

enum class TransportType(val displayName: String) {
    BLUETOOTH_CLASSIC("Bluetooth Classic"),
    WIFI_DIRECT("Wi-Fi Direct"),
    NONE("No Active Link")
}

enum class TransportConnectionState(val label: String) {
    UNAVAILABLE("Unavailable"),
    DISCONNECTED("Disconnected"),
    DISCOVERING("Discovering"),
    CONNECTING("Connecting"),
    CONNECTED("Connected"),
    ERROR("Error")
}

enum class HardwareAvailability(val label: String) {
    UNKNOWN("Not Checked"),
    SUPPORTED_ENABLED("Enabled"),
    SUPPORTED_DISABLED("Disabled"),
    NOT_SUPPORTED("Not Supported"),
    PERMISSION_REQUIRED("Permission Required"),
    PENDING_IMPLEMENTATION("Pending Integration")
}

data class DiscoveredDevice(
    val id: String,
    val name: String,
    val address: String,
    val transport: TransportType,
    val isPairedOrSaved: Boolean = false,
    val isLiveNearby: Boolean = false,
    val deviceCategory: String? = null,
    val isConnected: Boolean = false,
    val isGroupOwner: Boolean? = null,
    val rssiDbm: Int? = null,
    val statusLabel: String = "Available"
)

enum class MessageType(val code: String) {
    TEXT("MSG"),
    ACK("ACK"),
    CONTROL("CTL"),
    PING("PNG"),
    PONG("PON");

    companion object {
        fun fromCode(code: String): MessageType? = entries.firstOrNull { it.code == code }
    }
}

enum class CommunicationMode(val label: String) {
    ADAPTIVE_ML("Adaptive ML"),
    BLUETOOTH_ONLY("Bluetooth Only"),
    WIFI_DIRECT_ONLY("Wi-Fi Direct Only"),
    RULE_BASED("Rule-Based")
}

enum class DeliveryStatus(val label: String) {
    SENDING("Sending"),
    SENT("Sent"),
    DELIVERED("Delivered"),
    FAILED("Failed")
}

data class ChatMessage(
    val id: String,
    val senderId: String = "local",
    val receiverId: String = "peer",
    val senderName: String,
    val content: String,
    val timestampMs: Long,
    val isOutgoing: Boolean,
    val transport: TransportType,
    val messageType: MessageType = MessageType.TEXT,
    val sequenceNumber: Long = 0L,
    val deliveryStatus: DeliveryStatus,
    val retryCount: Int = 0,
    val ackLatencyMs: Long? = null,
    val recoveryNote: String? = null
)

data class LinkMetricsSnapshot(
    val transport: TransportType,
    val isAvailable: Boolean = false,
    val latencyMs: Long? = null,
    val throughputKbps: Double? = null,
    val discoveryTimeMs: Long? = null,
    val connectionTimeMs: Long? = null,
    val signalStrengthDbm: Int? = null,
    val lastMessageSizeBytes: Int? = null,
    val lastAckStatus: String? = null,
    val lastDeliveryOutcome: String? = null,
    val lastRetryCount: Int? = null,
    val statusNote: String = "No active measurement"
)

data class MlEngineState(
    val isLoaded: Boolean = false,
    val statusLabel: String = "Model Not Loaded",
    val detail: String = "On-device ML inference will be enabled in the ML phase.",
    val predictedTransport: TransportType? = null,
    val confidencePercent: Float? = null
)

data class MlModelEvaluation(
    val modelName: String,
    val accuracy: Float?,
    val precision: Float?,
    val recall: Float?,
    val f1Score: Float?,
    val avgInferenceMs: Float?,
    val confusionMatrix: List<List<Int>>? = null,
    val classLabels: List<String> = listOf("BLUETOOTH_CLASSIC", "WIFI_DIRECT")
)

enum class ExperimentMode(val label: String, val isOperational: Boolean) {
    BLUETOOTH_ONLY("Bluetooth Only", true),
    WIFI_DIRECT_ONLY("Wi-Fi Direct Only", true),
    RULE_BASED("Rule-Based Selection", true),
    ADAPTIVE_ML("Adaptive ML (Pending ML)", false)
}

data class ConnectedPeerOption(
    val name: String,
    val address: String,
    val transport: TransportType
)

data class ExperimentConfiguration(
    val experimentId: String = "",
    val mode: ExperimentMode = ExperimentMode.RULE_BASED,
    val selectedPeerAddress: String? = null,
    val selectedPeerName: String? = null,
    val payloadBytes: Int = 256,
    val trialCount: Int = 10,
    val maxDurationSeconds: Int? = null
)

data class ExperimentTrialRecord(
    val trialId: String,
    val experimentId: String,
    val trialIndex: Int,
    val transport: TransportType,
    val messageSizeBytes: Int,
    val timestampMs: Long,
    val sendDurationMs: Long?,
    val ackLatencyMs: Long?,
    val throughputKbps: Double?,
    val connectionOverheadMs: Long?,
    val delivered: Boolean,
    val preferredLinkLabel: String
)

enum class ThemeMode(val label: String) {
    SYSTEM("System Default"),
    LIGHT("Light Mode"),
    DARK("Dark Mode")
}

data class PermissionStatusItem(
    val name: String,
    val manifestPermission: String,
    val isGranted: Boolean,
    val description: String
)

data class TransportEndpointState(
    val transport: TransportType,
    val hardwareAvailability: HardwareAvailability = HardwareAvailability.PENDING_IMPLEMENTATION,
    val connectionState: TransportConnectionState = TransportConnectionState.UNAVAILABLE,
    val isDiscovering: Boolean = false,
    val connectedDeviceName: String? = null,
    val connectedDeviceAddress: String? = null,
    val roleLabel: String? = null,
    val sessionId: String? = null,
    val peerId: String? = null,
    val statusMessage: String = "Not initialized",
    val discoveredDevices: List<DiscoveredDevice> = emptyList(),
    val metrics: LinkMetricsSnapshot = LinkMetricsSnapshot(transport = transport)
)

val TransportEndpointState.recipient: String
    get() = peerId ?: connectedDeviceAddress ?: connectedDeviceName ?: "peer"

val ChatMessage.conversationId: String
    get() = if (isOutgoing) receiverId else senderId
