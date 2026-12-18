package com.vaanilink.ai.messaging

import com.vaanilink.ai.domain.model.TransportType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

data class AckReceipt(
    val messageId: String,
    val transport: TransportType,
    val roundTripMs: Long,
    val payloadBytes: Int,
    val sendDurationMs: Long,
    val retryCount: Int
)

/**
 * Tracks unacknowledged outgoing messages, triggers ACK timeout failures,
 * and orchestrates controlled retries up to maxRetries.
 */
class AcknowledgementManager(
    private val scope: CoroutineScope,
    private val ackTimeoutMs: Long = DEFAULT_ACK_TIMEOUT_MS,
    private val maxRetries: Int = DEFAULT_MAX_RETRIES,
    private val timeProviderMs: () -> Long = { System.currentTimeMillis() }
) {
    companion object {
        const val DEFAULT_ACK_TIMEOUT_MS = 5_000L
        const val DEFAULT_MAX_RETRIES = 2
    }

    private data class PendingAck(
        val packet: MessagePacket,
        val attempt: Int,
        val dispatchedAtMs: Long,
        val payloadBytes: Int,
        val sendDurationMs: Long,
        val timerJob: Job
    )

    private val pendingAcks = ConcurrentHashMap<String, PendingAck>()

    fun trackPendingAck(
        packet: MessagePacket,
        payloadBytes: Int,
        sendDurationMs: Long,
        attempt: Int = 0,
        onTimeoutRetry: suspend (packet: MessagePacket, nextAttempt: Int) -> Unit,
        onPermanentFailure: suspend (packet: MessagePacket, reason: String) -> Unit
    ) {
        pendingAcks.remove(packet.messageId)?.timerJob?.cancel()
        val dispatchedAt = timeProviderMs()
        val job = scope.launch {
            delay(ackTimeoutMs)
            val removed = pendingAcks.remove(packet.messageId) ?: return@launch
            if (removed.attempt < maxRetries) {
                onTimeoutRetry(removed.packet, removed.attempt + 1)
            } else {
                onPermanentFailure(
                    removed.packet,
                    "ACK timed out after ${removed.attempt + 1} attempts (${ackTimeoutMs} ms window)."
                )
            }
        }
        pendingAcks[packet.messageId] = PendingAck(
            packet = packet,
            attempt = attempt,
            dispatchedAtMs = dispatchedAt,
            payloadBytes = payloadBytes,
            sendDurationMs = sendDurationMs,
            timerJob = job
        )
    }

    suspend fun handleTransmitFailure(
        packet: MessagePacket,
        attempt: Int,
        onRetry: suspend (packet: MessagePacket, nextAttempt: Int) -> Unit,
        onPermanentFailure: suspend (packet: MessagePacket, reason: String) -> Unit
    ) {
        pendingAcks.remove(packet.messageId)?.timerJob?.cancel()
        if (attempt < maxRetries) {
            delay(minOf(400L * (attempt + 1), ackTimeoutMs))
            onRetry(packet, attempt + 1)
        } else {
            onPermanentFailure(
                packet,
                "Transmission failed after ${attempt + 1} attempts over ${packet.transport.displayName}."
            )
        }
    }

    fun onAckReceived(messageId: String, transport: TransportType): AckReceipt? {
        val pending = pendingAcks.remove(messageId) ?: return null
        pending.timerJob.cancel()
        val rtt = (timeProviderMs() - pending.dispatchedAtMs).coerceAtLeast(1L)
        return AckReceipt(
            messageId = messageId,
            transport = transport,
            roundTripMs = rtt,
            payloadBytes = pending.payloadBytes,
            sendDurationMs = pending.sendDurationMs,
            retryCount = pending.attempt
        )
    }

    fun pendingCount(): Int = pendingAcks.size

    fun cancelAll() {
        pendingAcks.values.forEach { it.timerJob.cancel() }
        pendingAcks.clear()
    }
}
