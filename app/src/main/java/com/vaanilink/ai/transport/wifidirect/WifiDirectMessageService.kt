package com.vaanilink.ai.transport.wifidirect

import com.vaanilink.ai.domain.model.MessageType
import com.vaanilink.ai.domain.model.TransportType
import com.vaanilink.ai.messaging.FramedStreamSession
import com.vaanilink.ai.messaging.MessagePacket
import com.vaanilink.ai.messaging.MessageProtocol
import com.vaanilink.ai.transport.TransportEvent
import kotlinx.coroutines.CoroutineScope
import java.io.IOException
import java.net.Socket

/**
 * Bidirectional framed messaging service over an active Wi-Fi Direct TCP Socket,
 * delegating frame validation, deduplication, and ACK handling to MessageManager.
 */
class WifiDirectMessageService(
    scope: CoroutineScope,
    private val localDeviceNameProvider: () -> String,
    private val onEvent: suspend (TransportEvent) -> Unit,
    private val onDisconnected: (reason: String) -> Unit
) {
    private val session = FramedStreamSession(
        scope = scope,
        transport = TransportType.WIFI_DIRECT,
        onPacketReceived = { packet ->
            onEvent(TransportEvent.PacketReceived(packet))
        },
        onDisconnected = onDisconnected
    )

    fun attachSocket(tcpSocket: Socket, key: String) {
        try {
            val input = tcpSocket.getInputStream()
            val output = tcpSocket.getOutputStream()
            session.attach(input, output, key) {
                runCatching { tcpSocket.close() }
            }
        } catch (ioe: IOException) {
            onDisconnected("Failed to open Wi-Fi Direct socket streams: ${ioe.message}")
        }
    }

    suspend fun sendOnSession(key: String, frame: String) = session.writeLine(frame, key)

    suspend fun sendEncodedFrame(encodedFrame: String): Boolean {
        return session.writeLine(encodedFrame)
    }

    suspend fun sendTextMessage(messageId: String, text: String): Boolean {
        val packet = MessagePacket(
            messageId = messageId,
            senderId = localDeviceNameProvider(),
            receiverId = "peer",
            senderName = localDeviceNameProvider(),
            content = text,
            timestampMs = System.currentTimeMillis(),
            transport = TransportType.WIFI_DIRECT,
            messageType = MessageType.TEXT,
            sequenceNumber = 0L
        )
        return session.writeLine(MessageProtocol.encode(packet))
    }

    fun detach() {
        session.detach()
    }
}
