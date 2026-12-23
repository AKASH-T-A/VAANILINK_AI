package com.vaanilink.ai.messaging

import com.vaanilink.ai.domain.model.TransportType
import kotlinx.coroutines.CoroutineStart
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
        startTimerImmediately: Boolean = true,
        onTimeoutRetry: suspend (packet: MessagePacket, nextAttempt: Int) -> Unit,
        onPermanentFailure: suspend (packet: MessagePacket, reason: String) -> Unit
    ) {
        pendingAcks.remove(packet.messageId)?.timerJob?.cancel()
        val dispatchedAt = timeProviderMs()
        val job = scope.launch(start = CoroutineStart.LAZY) {
            delay(ackTimeoutMs)
            val removed = pendingAcks.remove(packet.messageId) ?: return@launch
            if (removed.attempt < maxRetries) {
                onTimeoutRetry(removed.packet, removed.attempt + 1)
            } else {
                onPermanentFailure(
                    removed.packet,
                    "Delivery was not confirmed. Keep both phones nearby and tap Retry."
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
        if (startTimerImmediately) job.start()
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
                "Unable to send. Reconnect the other phone and tap Retry."
            )
        }
    }

    fun onAckReceived(messageId: String, transport: TransportType): AckReceipt? {
        val pending = pendingAcks[messageId] ?: return null
        if (pending.packet.transport != transport || !pendingAcks.remove(messageId, pending)) return null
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

    fun startTimeout(messageId: String) {
        pendingAcks[messageId]?.timerJob?.start()
    }

    fun cancelPending(messageId: String) {
        pendingAcks.remove(messageId)?.timerJob?.cancel()
    }

    fun updateDispatchMetadata(messageId: String, result: DispatchResult) {
        pendingAcks.computeIfPresent(messageId) { _, pending ->
            pending.copy(payloadBytes = result.payloadBytes, sendDurationMs = result.sendDurationMs)
        }
    }

    fun pendingCount(): Int = pendingAcks.size

    fun cancelAll() {
        pendingAcks.values.forEach { it.timerJob.cancel() }
        pendingAcks.clear()
    }
}
