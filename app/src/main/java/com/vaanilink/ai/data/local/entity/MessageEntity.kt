package com.vaanilink.ai.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.vaanilink.ai.domain.model.ChatMessage
import com.vaanilink.ai.domain.model.DeliveryStatus
import com.vaanilink.ai.domain.model.MessageType
import com.vaanilink.ai.domain.model.TransportType

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey val messageId: String,
    val senderId: String,
    val receiverId: String,
    val senderName: String,
    val content: String,
    val timestampMs: Long,
    val isOutgoing: Boolean,
    val transport: String,
    val messageType: String,
    val sequenceNumber: Long,
    val deliveryStatus: String,
    val retryCount: Int,
    val ackLatencyMs: Long?,
    val recoveryNote: String? = null
) {
    fun toDomainModel(): ChatMessage = ChatMessage(
        id = messageId,
        senderId = senderId,
        receiverId = receiverId,
        senderName = senderName,
        content = content,
        timestampMs = timestampMs,
        isOutgoing = isOutgoing,
        transport = TransportType.entries.firstOrNull { it.name == transport } ?: TransportType.NONE,
        messageType = MessageType.entries.firstOrNull { it.name == messageType } ?: MessageType.TEXT,
        sequenceNumber = sequenceNumber,
        deliveryStatus = DeliveryStatus.entries.firstOrNull { it.name == deliveryStatus }
            ?: DeliveryStatus.SENT,
        retryCount = retryCount,
        ackLatencyMs = ackLatencyMs,
        recoveryNote = recoveryNote
    )

    companion object {
        fun fromDomainModel(msg: ChatMessage): MessageEntity = MessageEntity(
            messageId = msg.id,
            senderId = msg.senderId,
            receiverId = msg.receiverId,
            senderName = msg.senderName,
            content = msg.content,
            timestampMs = msg.timestampMs,
            isOutgoing = msg.isOutgoing,
            transport = msg.transport.name,
            messageType = msg.messageType.name,
            sequenceNumber = msg.sequenceNumber,
            deliveryStatus = msg.deliveryStatus.name,
            retryCount = msg.retryCount,
            ackLatencyMs = msg.ackLatencyMs,
            recoveryNote = msg.recoveryNote
        )
    }
}
