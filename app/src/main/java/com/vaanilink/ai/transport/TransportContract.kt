package com.vaanilink.ai.transport

import com.vaanilink.ai.domain.model.ChatMessage
import com.vaanilink.ai.domain.model.DiscoveredDevice
import com.vaanilink.ai.domain.model.TransportEndpointState
import com.vaanilink.ai.domain.model.TransportType
import com.vaanilink.ai.messaging.MessagePacket
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Wire payload types shared by Bluetooth Classic and Wi-Fi Direct transport services.
 */
enum class WireFrameType(val code: String) {
    TEXT("MSG"),
    ACK("ACK"),
    PING("PNG"),
    PONG("PON");

    companion object {
        fun fromCode(code: String): WireFrameType? = entries.firstOrNull { it.code == code }
    }
}

data class WireFrame(
    val type: WireFrameType,
    val messageId: String,
    val senderName: String,
    val timestampMs: Long,
    val payload: String
)

/**
 * Line-oriented length/base64-safe framing codec for reliable stream-socket messaging.
 * Uses Base64 for the payload and sender fields so newlines, delimiters, and UTF-8 text
 * never corrupt frame boundaries across InputStream/OutputStream or TCP Sockets.
 */
object MessageFrameCodec {
    private const val DELIMITER = "|"

    fun encode(frame: WireFrame): String {
        val encoder = java.util.Base64.getEncoder()
        val encodedSender = encoder.encodeToString(frame.senderName.toByteArray(Charsets.UTF_8))
        val encodedPayload = encoder.encodeToString(frame.payload.toByteArray(Charsets.UTF_8))
        return listOf(
            frame.type.code,
            frame.messageId,
            frame.timestampMs.toString(),
            encodedSender,
            encodedPayload
        ).joinToString(DELIMITER)
    }

    fun decode(rawLine: String): WireFrame? {
        val parts = rawLine.split(DELIMITER)
        if (parts.size != 5) return null
        val type = WireFrameType.fromCode(parts[0]) ?: return null
        val messageId = parts[1].takeIf { it.isNotBlank() } ?: return null
        val timestampMs = parts[2].toLongOrNull() ?: return null
        return try {
            val decoder = java.util.Base64.getDecoder()
            val sender = String(decoder.decode(parts[3]), Charsets.UTF_8)
            val payload = String(decoder.decode(parts[4]), Charsets.UTF_8)
            WireFrame(
                type = type,
                messageId = messageId,
                senderName = sender,
                timestampMs = timestampMs,
                payload = payload
            )
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}

sealed interface TransportEvent {
    data class PacketReceived(val packet: MessagePacket) : TransportEvent
    data class MessageReceived(val message: ChatMessage) : TransportEvent
    data class AckReceived(
        val messageId: String,
        val transport: TransportType,
        val roundTripMs: Long
    ) : TransportEvent
    data class ErrorOccurred(val transport: TransportType, val message: String) : TransportEvent
}

interface PeerTransportManager {
    val transportType: TransportType
    val state: StateFlow<TransportEndpointState>
    val events: Flow<TransportEvent>

    fun identifyPeer(session: String, id: String) = Unit
    fun refreshState()
    fun startDiscovery()
    fun stopDiscovery()
    fun pairAndConnect(device: DiscoveredDevice) = connect(device)
    fun connect(device: DiscoveredDevice)
    fun disconnect()
    suspend fun sendOnSession(key: String, frame: String): Boolean = false
    suspend fun sendEncodedFrame(encodedFrame: String): Boolean
    suspend fun sendTextMessage(messageId: String, text: String): Boolean
    fun recordAckTelemetry(latencyMs: Long, throughputKbps: Double)
    fun release()
}
