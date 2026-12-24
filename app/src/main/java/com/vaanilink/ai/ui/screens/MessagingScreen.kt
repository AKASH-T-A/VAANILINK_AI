package com.vaanilink.ai.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.text.style.TextAlign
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
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(48.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center) {
                Crossfade(state.activeTransport, label = "Chat connection") { transport ->
                    Icon(when (transport) {
                        TransportType.WIFI_DIRECT -> Icons.Rounded.Wifi
                        TransportType.BLUETOOTH_CLASSIC -> Icons.Rounded.Bluetooth
                        else -> Icons.Rounded.ChatBubbleOutline
                    }, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
            Column(Modifier.weight(1f)) {
                Text(state.activePeerName ?: "Messages", style = MaterialTheme.typography.titleLarge,
                    maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(if (state.activeTransport == TransportType.NONE) "No active connection"
                    else "Connected via ${state.activeTransport.displayName}",
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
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
                val offline = state.activeTransport == TransportType.NONE
                Column(
                    Modifier.align(Alignment.Center).verticalScroll(rememberScrollState()).padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val reveal = remember { Animatable(0f) }
                    LaunchedEffect(Unit) { reveal.animateTo(1f, tween(380)) }
                    Box(Modifier.size(94.dp).graphicsLayer {
                        scaleX = .8f + .2f * reveal.value
                        scaleY = scaleX
                        rotationZ = -10f * (1 - reveal.value)
                    }.background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Forum, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    Text(if (offline) "Start a conversation" else "Ready to send",
                        style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                    Text(if (offline) "Open VaaniLink on both phones, then connect using Bluetooth or Wi-Fi Direct."
                         else "Send your first message directly to this phone.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center)
                    if (offline) {
                        Button(onClick = onOpenDiscovery, modifier = Modifier.heightIn(min = 48.dp)) {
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
                            modifier = Modifier.animateItem(),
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
                shape = RoundedCornerShape(20.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline
                ),
                enabled = state.activeTransport != TransportType.NONE
            )
            val canSend = state.activeTransport != TransportType.NONE && messageInput.isNotBlank()
            val sendScale = animateFloatAsState(if (canSend) 1.04f else 1f,
                spring(stiffness = Spring.StiffnessMedium), label = "Send ready")
            Button(
                onClick = {
                    val recipient = state.recipient ?: return@Button
                    if (viewModel.sendMessage(messageInput, recipient)) draft = ""
                },
                enabled = canSend,
                contentPadding = PaddingValues(horizontal = 14.dp),
                modifier = Modifier.heightIn(min = 52.dp).graphicsLayer {
                    scaleX = sendScale.value
                    scaleY = sendScale.value
                }
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Send")
            }
        }
    }
}

@Composable
private fun MessageBubble(
    modifier: Modifier,
    message: ChatMessage,
    onRetry: () -> Unit
) {
    val alignment = if (message.isOutgoing) Alignment.CenterEnd else Alignment.CenterStart
    val bubbleColor = if (message.isOutgoing) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surface
    }
    val contentColor = if (message.isOutgoing) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val formatter = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = alignment
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 310.dp).animateContentSize(),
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
                            DeliveryStatus.SENT -> "Sent"
                            DeliveryStatus.DELIVERED -> "Delivered"
                            else -> message.deliveryStatus.label
                        }
                        AnimatedContent(statusIcon, transitionSpec = {
                            (scaleIn(initialScale = .6f) + fadeIn()) togetherWith fadeOut(tween(90))
                        }, label = "Delivery receipt") { icon ->
                            Icon(icon, null, tint = contentColor, modifier = Modifier.size(18.dp))
                        }
                        Text(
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
