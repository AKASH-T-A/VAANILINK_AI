package com.vaanilink.ai.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaanilink.ai.data.repository.TransportRepository
import com.vaanilink.ai.domain.model.*
import kotlinx.coroutines.flow.*

data class Conversation(val id: String, val name: String, val latest: ChatMessage?)

internal fun conversations(messages: List<ChatMessage>, links: List<TransportEndpointState>): List<Conversation> {
    val names = mutableMapOf<String, String>()
    messages.forEach { if (!it.isOutgoing) names[it.senderId] = it.senderName }
    val latest = messages.asReversed().distinctBy { it.conversationId }
    val connected = links.filter { it.connectionState == TransportConnectionState.CONNECTED }
    connected.forEach { link -> link.connectedDeviceName?.let { names[link.recipient] = it } }
    val result = latest.map {
        val id = it.conversationId
        Conversation(id, names[id] ?: if (id.startsWith("vl-")) "Phone " + id.takeLast(6) else id, it)
    }
    val all = result + connected.distinctBy { it.recipient }.filter { link -> result.none { it.id == link.recipient } }
        .map { Conversation(it.recipient, names[it.recipient] ?: "Nearby phone", null) }
    val counts = all.groupingBy { it.name }.eachCount()
    return all.map { chat ->
        if (counts[chat.name] == 1) chat else chat.copy(name = "${chat.name} (${chat.id.takeLast(6)})")
    }
}

data class MessagingUiState(
    val messages: List<ChatMessage> = emptyList(),
    val activeTransport: TransportType = TransportType.NONE,
    val activePeerName: String? = null,
    val errorMessage: String? = null,
    val recipient: String? = null,
    val chats: List<Conversation> = emptyList()
)

class MessagingViewModel(private val repository: TransportRepository) : ViewModel() {
    private val conversation = combine(
        repository.messages, repository.bluetoothState, repository.wifiDirectState,
        repository.currentAdaptiveSelection, repository.selectedChat
    ) { messages, bt, wifi, selection, selected ->
        val links = listOf(bt, wifi)
        val chats = conversations(messages, links)
        val primary = links.find {
            it.transport == selection.selectedTransport && it.connectionState == TransportConnectionState.CONNECTED
        }
        val id = selected ?: primary?.recipient ?: chats.firstOrNull()?.id
        val link = primary?.takeIf { it.recipient == id }
            ?: links.firstOrNull { it.recipient == id && it.connectionState == TransportConnectionState.CONNECTED &&
                selection.mode in listOf(CommunicationMode.ADAPTIVE_ML, CommunicationMode.RULE_BASED) }
        MessagingUiState(
            messages = messages.filter { it.conversationId == id },
            activeTransport = link?.transport ?: TransportType.NONE,
            activePeerName = chats.find { it.id == id }?.name,
            recipient = id,
            chats = chats
        )
    }

    val uiState = combine(conversation, repository.lastError) { chat, error -> chat.copy(errorMessage = error) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MessagingUiState())

    fun openChat(id: String) = repository.openChat(id)
    fun sendMessage(text: String, recipient: String): Boolean = repository.sendMessage(text, recipient)
    fun retryMessage(messageId: String) = repository.retryMessage(messageId)
    fun dismissError() = repository.clearError()
}
