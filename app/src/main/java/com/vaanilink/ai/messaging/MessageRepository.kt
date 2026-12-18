package com.vaanilink.ai.messaging

import com.vaanilink.ai.data.local.dao.MessageDao
import com.vaanilink.ai.data.local.entity.MessageEntity
import com.vaanilink.ai.domain.model.ChatMessage
import com.vaanilink.ai.domain.model.DeliveryStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Collections

/**
 * Thread-safe repository storing unified chat messages, enforcing
 * duplicate-message prevention using unique message IDs, and syncing with Room.
 */
class MessageRepository(
    private val messageDao: MessageDao? = null,
    private val ioScope: CoroutineScope? = null
) {

    private val seenMessageIds: MutableSet<String> =
        Collections.synchronizedSet(HashSet())

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    init {
        if (messageDao != null && ioScope != null) {
            ioScope.launch(Dispatchers.IO) {
                val persisted = messageDao.getAllOnce().map { it.toDomainModel() }
                persisted.forEach { seenMessageIds.add(it.id) }
                _messages.update { current ->
                    val existingIds = current.map { it.id }.toHashSet()
                    (persisted + current.filterNot { existingIds.contains(it.id) })
                        .sortedBy { it.timestampMs }
                }
            }
        }
    }

    fun addOutgoing(message: ChatMessage): Boolean {
        if (!seenMessageIds.add(message.id)) {
            return false
        }
        _messages.update { current -> current + message }
        persistInsert(message)
        return true
    }

    /**
     * Records an incoming message only if its messageId has not been processed before.
     * Returns true if inserted, false if it was a duplicate retransmission.
     */
    fun recordIncomingIfUnique(message: ChatMessage): Boolean {
        if (!seenMessageIds.add(message.id)) {
            return false
        }
        _messages.update { current -> current + message }
        persistInsert(message)
        return true
    }

    fun updateDeliveryStatus(
        messageId: String,
        status: DeliveryStatus,
        transport: com.vaanilink.ai.domain.model.TransportType? = null,
        retryCount: Int? = null,
        ackLatencyMs: Long? = null,
        recoveryNote: String? = null
    ) {
        _messages.update { current ->
            current.map { msg ->
                if (msg.id == messageId) {
                    msg.copy(
                        transport = transport ?: msg.transport,
                        deliveryStatus = status,
                        retryCount = retryCount ?: msg.retryCount,
                        ackLatencyMs = ackLatencyMs ?: msg.ackLatencyMs,
                        recoveryNote = recoveryNote ?: msg.recoveryNote
                    )
                } else {
                    msg
                }
            }
        }
        if (messageDao != null && ioScope != null) {
            ioScope.launch(Dispatchers.IO) {
                messageDao.updateDeliveryStatus(
                    messageId = messageId,
                    transport = transport?.name,
                    status = status.name,
                    retryCount = retryCount,
                    ackLatencyMs = ackLatencyMs,
                    recoveryNote = recoveryNote
                )
            }
        }
    }

    fun getMessage(messageId: String): ChatMessage? {
        return _messages.value.firstOrNull { it.id == messageId }
    }

    fun clear() {
        seenMessageIds.clear()
        _messages.value = emptyList()
        if (messageDao != null && ioScope != null) {
            ioScope.launch(Dispatchers.IO) {
                messageDao.clearAll()
            }
        }
    }

    private fun persistInsert(message: ChatMessage) {
        if (messageDao != null && ioScope != null) {
            ioScope.launch(Dispatchers.IO) {
                messageDao.insertIfNew(MessageEntity.fromDomainModel(message))
            }
        }
    }
}
