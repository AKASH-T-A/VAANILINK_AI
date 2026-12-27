package com.vaanilink.ai.messaging

import com.vaanilink.ai.domain.model.MessageType
import com.vaanilink.ai.domain.model.TransportType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.util.Base64

data class MessagePacket(
    val messageId: String,
    val senderId: String,
    val receiverId: String,
    val senderName: String,
    val content: String,
    val timestampMs: Long,
    val transport: TransportType,
    val messageType: MessageType,
    val sequenceNumber: Long
)

sealed interface MessageValidationResult {
    data object Valid : MessageValidationResult
    data class Invalid(val reason: String) : MessageValidationResult
}

/**
 * Unified wire protocol for Bluetooth Classic and Wi-Fi Direct streams.
 * Format: <TYPE>|<MESSAGE_ID>|<SEQ_NUM>|<TIMESTAMP_MS>|<B64_SENDER_ID>|<B64_RECEIVER_ID>|<B64_SENDER_NAME>|<B64_CONTENT>
 */
object MessageProtocol {
    private const val DELIMITER = "|"
    private const val FIELD_COUNT = 8
    const val MAX_CONTENT_LENGTH = 16_384

    fun encode(packet: MessagePacket): String {
        val encoder = Base64.getEncoder()
        return listOf(
            packet.messageType.code,
            packet.messageId,
            packet.sequenceNumber.toString(),
            packet.timestampMs.toString(),
            encoder.encodeToString(packet.senderId.toByteArray(Charsets.UTF_8)),
            encoder.encodeToString(packet.receiverId.toByteArray(Charsets.UTF_8)),
            encoder.encodeToString(packet.senderName.toByteArray(Charsets.UTF_8)),
            encoder.encodeToString(packet.content.toByteArray(Charsets.UTF_8))
        ).joinToString(DELIMITER)
    }

    fun decode(rawLine: String, transport: TransportType): MessagePacket? {
        val parts = rawLine.split(DELIMITER)
        if (parts.size != FIELD_COUNT) return null
        val type = MessageType.fromCode(parts[0]) ?: return null
        val messageId = parts[1].takeIf { it.isNotBlank() } ?: return null
        val sequenceNumber = parts[2].toLongOrNull() ?: return null
        val timestampMs = parts[3].toLongOrNull() ?: return null
        return try {
            val decoder = Base64.getDecoder()
            MessagePacket(
                messageId = messageId,
                senderId = String(decoder.decode(parts[4]), Charsets.UTF_8),
                receiverId = String(decoder.decode(parts[5]), Charsets.UTF_8),
                senderName = String(decoder.decode(parts[6]), Charsets.UTF_8),
                content = String(decoder.decode(parts[7]), Charsets.UTF_8),
                timestampMs = timestampMs,
                transport = transport,
                messageType = type,
                sequenceNumber = sequenceNumber
            )
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun validate(packet: MessagePacket): MessageValidationResult {
        if (packet.messageId.isBlank()) {
            return MessageValidationResult.Invalid("Message ID must not be blank.")
        }
        if (packet.senderId.isBlank()) {
            return MessageValidationResult.Invalid("Sender ID must not be blank.")
        }
        if (packet.receiverId.isBlank()) {
            return MessageValidationResult.Invalid("Receiver ID must not be blank.")
        }
        if (packet.timestampMs <= 0L) {
            return MessageValidationResult.Invalid("Timestamp must be positive.")
        }
        if (packet.sequenceNumber < 0L) {
            return MessageValidationResult.Invalid("Sequence number must be non-negative.")
        }
        if (packet.messageType == MessageType.TEXT) {
            if (packet.content.isBlank()) {
                return MessageValidationResult.Invalid("Text message content must not be blank.")
            }
            if (packet.content.length > MAX_CONTENT_LENGTH) {
                return MessageValidationResult.Invalid("Message exceeds max length of $MAX_CONTENT_LENGTH chars.")
            }
        }
        return MessageValidationResult.Valid
    }
}

/**
 * Shared coroutine stream session for reading and writing newline-delimited
 * MessageProtocol frames over either BluetoothSocket or Wi-Fi Direct TCP Socket.
 */
class FramedStreamSession(
    private val scope: CoroutineScope,
    private val transport: TransportType,
    private val onPacketReceived: suspend (MessagePacket) -> Unit,
    private val onDisconnected: (reason: String) -> Unit
) {
    private val writeMutex = Mutex()
    private var inputStream: InputStream? = null
    @Volatile private var outputStream: Pair<String?, OutputStream>? = null
    private var readerJob: Job? = null
    private var closeHook: (() -> Unit)? = null

    fun attach(
        input: InputStream,
        output: OutputStream,
        sessionKey: String? = null,
        onCloseSocket: () -> Unit
    ) {
        detach()
        inputStream = input
        outputStream = sessionKey to output
        closeHook = onCloseSocket

        readerJob = scope.launch(Dispatchers.IO) {
            try {
                val reader = BufferedReader(InputStreamReader(input, Charsets.UTF_8))
                while (currentCoroutineContext().isActive) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) continue
                    val packet = MessageProtocol.decode(line, transport) ?: continue
                    onPacketReceived(packet)
                }
                onDisconnected("${transport.displayName} peer closed the connection.")
            } catch (ioe: IOException) {
                if (currentCoroutineContext().isActive) {
                    onDisconnected(
                        "${transport.displayName} stream disconnected: ${ioe.message ?: "Closed"}"
                    )
                }
            }
        }
    }

    suspend fun writeLine(encodedFrame: String, expectedSession: String? = null): Boolean = withContext(Dispatchers.IO) {
        val (key, out) = outputStream ?: return@withContext false
        if (expectedSession != null && key != expectedSession) return@withContext false
        writeMutex.withLock {
            try {
                out.write((encodedFrame + "\n").toByteArray(Charsets.UTF_8))
                out.flush()
                true
            } catch (ioe: IOException) {
                onDisconnected("${transport.displayName} write failed: ${ioe.message}")
                false
            }
        }
    }

    fun detach() {
        readerJob?.cancel()
        readerJob = null
        runCatching { inputStream?.close() }
        runCatching { outputStream?.second?.close() }
        runCatching { closeHook?.invoke() }
        inputStream = null
        outputStream = null
        closeHook = null
    }
}
