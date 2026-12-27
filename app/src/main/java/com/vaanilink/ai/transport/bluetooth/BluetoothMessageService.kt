package com.vaanilink.ai.transport.bluetooth

import android.bluetooth.BluetoothSocket
import com.vaanilink.ai.domain.model.MessageType
import com.vaanilink.ai.domain.model.TransportType
import com.vaanilink.ai.messaging.FramedStreamSession
import com.vaanilink.ai.messaging.MessagePacket
import com.vaanilink.ai.messaging.MessageProtocol
import com.vaanilink.ai.transport.TransportEvent
import kotlinx.coroutines.CoroutineScope
import java.io.IOException

/**
 * Bidirectional framed messaging service over an active BluetoothSocket's
 * InputStream and OutputStream, delegating frame validation, deduplication,
 * and ACK handling to the unified MessageManager via TransportEvent.PacketReceived.
 */
class BluetoothMessageService(
    scope: CoroutineScope,
    private val localDeviceNameProvider: () -> String,
    private val onEvent: suspend (TransportEvent) -> Unit,
    private val onDisconnected: (reason: String) -> Unit
) {
    private val session = FramedStreamSession(
        scope = scope,
        transport = TransportType.BLUETOOTH_CLASSIC,
        onPacketReceived = { packet ->
            onEvent(TransportEvent.PacketReceived(packet))
        },
        onDisconnected = onDisconnected
    )

    fun attachSocket(bluetoothSocket: BluetoothSocket, key: String) {
        try {
            val input = bluetoothSocket.inputStream
            val output = bluetoothSocket.outputStream
            session.attach(input, output, key) {
                runCatching { bluetoothSocket.close() }
            }
        } catch (ioe: IOException) {
            onDisconnected("Failed to open Bluetooth streams: ${ioe.message}")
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
            transport = TransportType.BLUETOOTH_CLASSIC,
            messageType = MessageType.TEXT,
            sequenceNumber = 0L
        )
        return session.writeLine(MessageProtocol.encode(packet))
    }

    fun detach() {
        session.detach()
    }
}
