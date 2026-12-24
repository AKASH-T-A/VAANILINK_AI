package com.vaanilink.ai.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaanilink.ai.domain.model.ChatMessage
import com.vaanilink.ai.domain.model.DeliveryStatus
import com.vaanilink.ai.domain.model.TransportType
import com.vaanilink.ai.ui.components.SectionHeader
import com.vaanilink.ai.ui.components.UnavailableStateBanner
import com.vaanilink.ai.ui.components.VaaniCard
import com.vaanilink.ai.ui.theme.StatusError
import com.vaanilink.ai.ui.viewmodel.MessagingViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MessagingScreen(
    viewModel: MessagingViewModel,
    onOpenDiscovery: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var draftPeer by rememberSaveable { mutableStateOf<String?>(null) }
    var draft by rememberSaveable { mutableStateOf("") }
    val messageInput = if (draftPeer == state.recipient) draft else ""
    var choosing by rememberSaveable { mutableStateOf(false) }
    if (choosing) {
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text("Conversations") },
            text = {
                LazyColumn {
                    items(state.chats, key = { it.id }) { chat ->
                        TextButton(onClick = {
                            viewModel.openChat(chat.id)
                            choosing = false
                        }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(chat.name, style = MaterialTheme.typography.titleMedium)
                                Text(chat.latest?.content ?: "Start a conversation", maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choosing = false }) { Text("Close") } }
        )
    }
    val listState = rememberLazyListState()

    LaunchedEffect(state.messages.lastOrNull()?.id) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(16.dp)
    ) {
        SectionHeader(
            title = state.activePeerName ?: "Messages",
            subtitle = if (state.activeTransport == TransportType.NONE) "Connect to a nearby phone to send messages"
                else "Connected via ${state.activeTransport.displayName}"
        )
        if (state.chats.size > 1) {
            TextButton(onClick = { choosing = true }) { Text("Choose conversation") }
        }
        if (state.messages.isNotEmpty() && state.activeTransport == TransportType.NONE) {
            TextButton(onClick = onOpenDiscovery) { Text("Find nearby devices") }
        }

        state.errorMessage?.let { error ->
            Spacer(modifier = Modifier.height(8.dp))
            VaaniCard(containerColor = StatusError.copy(alpha = 0.10f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { viewModel.dismissError() }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (state.messages.isEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    UnavailableStateBanner(
                        title = if (state.activeTransport == TransportType.NONE) {
                            "Start a conversation"
                        } else {
                            "Ready to send"
                        },
                        description = if (state.activeTransport == TransportType.NONE) {
                            "Open VaaniLink AI on both phones, then find a nearby device."
                        } else {
                            "Messages are delivered when the other phone acknowledges them."
                        },
                        icon = Icons.Rounded.ChatBubbleOutline
                    )
                    if (state.activeTransport == TransportType.NONE) {
                        FilledTonalButton(
                            onClick = onOpenDiscovery,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Find nearby devices")
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(state.messages, key = { it.id }) { msg ->
                        MessageBubble(
                            message = msg,
                            onRetry = { viewModel.retryMessage(msg.id) }
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = messageInput,
                onValueChange = {
                    state.recipient?.let(viewModel::openChat)
                    draftPeer = state.recipient
                    draft = it
                },
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(
                        if (state.activeTransport == TransportType.NONE) {
                            "Connect a phone first"
                        } else {
                            "Type a message"
                        }
                    )
                },
                maxLines = 4,
                shape = RoundedCornerShape(24.dp),
                enabled = state.activeTransport != TransportType.NONE
            )
            Button(
                onClick = {
                    val recipient = state.recipient ?: return@Button
                    if (viewModel.sendMessage(messageInput, recipient)) draft = ""
                },
                enabled = state.activeTransport != TransportType.NONE && messageInput.isNotBlank(),
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text("Send") }
        }
    }
}

@Composable
private fun MessageBubble(
    message: ChatMessage,
    onRetry: () -> Unit
) {
    val alignment = if (message.isOutgoing) Alignment.CenterEnd else Alignment.CenterStart
    val bubbleColor = if (message.isOutgoing) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = if (message.isOutgoing) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val formatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = alignment
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 310.dp),
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (message.isOutgoing) 18.dp else 4.dp,
                bottomEnd = if (message.isOutgoing) 4.dp else 18.dp
            ),
            color = bubbleColor
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                if (!message.isOutgoing) {
                    Text(
                        text = message.senderName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                }
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyLarge,
                    color = contentColor
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = formatter.format(Date(message.timestampMs)),
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor
                )
                if (message.isOutgoing) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val statusIcon = when (message.deliveryStatus) {
                            DeliveryStatus.SENDING -> Icons.Rounded.Schedule
                            DeliveryStatus.SENT -> Icons.Rounded.Check
                            DeliveryStatus.DELIVERED -> Icons.Rounded.DoneAll
                            DeliveryStatus.FAILED -> Icons.Rounded.ErrorOutline
                        }
                        val statusDetail = when (message.deliveryStatus) {
                            DeliveryStatus.SENT -> "Sent - waiting for confirmation"
                            DeliveryStatus.DELIVERED -> "Delivered - acknowledged"
                            else -> message.deliveryStatus.label
                        }
                        Icon(
                            imageVector = statusIcon,
                            contentDescription = message.deliveryStatus.label,
                            tint = contentColor.copy(alpha = 0.92f),
                            modifier = Modifier.height(14.dp)
                        )
                        Text(
                            modifier = Modifier.weight(1f),
                            text = statusDetail,
                            style = MaterialTheme.typography.labelSmall,
                            color = contentColor.copy(alpha = 0.88f)
                        )
                        if (message.deliveryStatus == DeliveryStatus.FAILED) {
                            TextButton(onClick = onRetry) {
                                Text("Retry", color = contentColor)
                            }
                        }
                    }

                }
            }
        }
    }
}
