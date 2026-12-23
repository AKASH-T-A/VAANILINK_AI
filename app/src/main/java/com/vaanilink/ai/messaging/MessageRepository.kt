package com.vaanilink.ai.messaging

import com.vaanilink.ai.data.local.dao.MessageDao
import com.vaanilink.ai.data.local.entity.MessageEntity
import com.vaanilink.ai.domain.model.ChatMessage
import com.vaanilink.ai.domain.model.DeliveryStatus
import com.vaanilink.ai.domain.model.TransportType
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*

/** Serializes persistence and bounds the visible history without deleting stored messages. */
class MessageRepository(
    private val messageDao: MessageDao? = null,
    private val ioScope: CoroutineScope? = null
) {
    companion object { const val RECENT_MESSAGE_LIMIT = 500 }
    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()
    private val _storageError = MutableStateFlow<String?>(null)
    val storageError: StateFlow<String?> = _storageError.asStateFlow()
    private val writes = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    @Volatile private var clearedDuringStartup = false
    private val persistent = messageDao != null && ioScope != null

    init {
        if (persistent) {
            ioScope!!.launch(Dispatchers.IO) {
                try {
                    messageDao!!.markInterruptedMessagesFailed()
                    val persisted = messageDao.getRecent(RECENT_MESSAGE_LIMIT).map { it.toDomainModel() }
                    _messages.update { current ->
                        // New in-memory records and statuses take precedence over the startup snapshot.
                        if (clearedDuringStartup) current
                        else bounded((persisted + current).associateBy { it.id }.values.toList())
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    storageFailure()
                }
                for (write in writes) {
                    try { write() }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { storageFailure() }
                }
            }
        }
    }

    private fun storageFailure() {
        _storageError.value = "Unable to save messages. Check your phone's free storage and reopen the app."
    }

    private fun bounded(messages: List<ChatMessage>): List<ChatMessage> {
        val ordered = messages.sortedBy { it.timestampMs }
        val recentIds = ordered.takeLast(RECENT_MESSAGE_LIMIT).mapTo(HashSet()) { it.id }
        return ordered.filter {
            it.id in recentIds || it.deliveryStatus == DeliveryStatus.SENDING || it.deliveryStatus == DeliveryStatus.SENT
        }
    }

    @Synchronized
    fun addOutgoing(message: ChatMessage): Boolean {
        if (getMessage(message.id) != null) return false
        _messages.update { bounded(it + message) }
        enqueue { messageDao!!.insertIfNew(MessageEntity.fromDomainModel(message)) }
        return true
    }

    /** The receiver only acknowledges after durable insertion (including duplicate detection). */
    suspend fun recordIncomingIfUnique(message: ChatMessage): Boolean {
        if (!persistent) {
            synchronized(this) {
                if (getMessage(message.id) != null) return false
                _messages.update { bounded(it + message) }
                return true
            }
        }
        val result = CompletableDeferred<Boolean>()
        writes.send {
            try {
                val inserted = messageDao!!.insertIfNew(MessageEntity.fromDomainModel(message)) != -1L
                if (inserted) _messages.update { bounded(it + message) }
                result.complete(inserted)
            } catch (e: Exception) {
                result.completeExceptionally(e)
                throw e
            }
        }
        return result.await()
    }

    @Synchronized
    fun updateDeliveryStatus(
        messageId: String,
        status: DeliveryStatus,
        transport: TransportType? = null,
        retryCount: Int? = null,
        ackLatencyMs: Long? = null,
        recoveryNote: String? = null
    ) {
        val existing = getMessage(messageId) ?: return
        // A late send completion or timeout must never undo an acknowledged delivery.
        if (existing.deliveryStatus == DeliveryStatus.DELIVERED && status != DeliveryStatus.DELIVERED) return
        _messages.update { current ->
            current.map { msg ->
                if (msg.id != messageId) msg else msg.copy(
                    transport = transport ?: msg.transport,
                    deliveryStatus = status,
                    retryCount = retryCount ?: msg.retryCount,
                    ackLatencyMs = ackLatencyMs ?: msg.ackLatencyMs,
                    recoveryNote = recoveryNote ?: msg.recoveryNote
                )
            }
        }
        enqueue {
            messageDao!!.updateDeliveryStatus(messageId, transport?.name, status.name, retryCount, ackLatencyMs, recoveryNote)
        }
    }

    fun getMessage(messageId: String): ChatMessage? = _messages.value.firstOrNull { it.id == messageId }

    @Synchronized
    fun clear() {
        clearedDuringStartup = true
        _messages.value = emptyList()
        enqueue { messageDao!!.clearAll() }
    }

    private fun enqueue(write: suspend () -> Unit) {
        if (persistent && writes.trySend(write).isFailure) storageFailure()
    }
}
