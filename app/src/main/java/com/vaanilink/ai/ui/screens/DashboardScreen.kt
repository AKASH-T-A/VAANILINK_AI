package com.vaanilink.ai.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaanilink.ai.domain.model.TransportType
import com.vaanilink.ai.ui.components.SectionHeader
import com.vaanilink.ai.ui.components.VaaniCard
import com.vaanilink.ai.ui.navigation.Screen
import com.vaanilink.ai.ui.viewmodel.DashboardViewModel

@Composable
fun DashboardScreen(viewModel: DashboardViewModel, onNavigate: (String) -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val recent by viewModel.recentChats.collectAsStateWithLifecycle()
    val peer = when (state.activeTransport) {
        TransportType.BLUETOOTH_CLASSIC -> state.bluetooth.connectedDeviceName
        TransportType.WIFI_DIRECT -> state.wifiDirect.connectedDeviceName
        TransportType.NONE -> null
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item { SectionHeader(title = "VaaniLink AI", subtitle = "Stay in touch with people nearby") }
        item {
            VaaniCard {
                Text(if (peer != null) "Connected" else "Not connected", style = MaterialTheme.typography.titleMedium)
                Text(peer ?: "Connect to a nearby phone", style = MaterialTheme.typography.headlineMedium)
                Text(
                    if (peer != null) state.activeTransport.displayName
                    else "Open VaaniLink AI on both phones to get started.",
                    style = MaterialTheme.typography.bodyLarge
                )
                OutlinedButton(onClick = { onNavigate(Screen.Discovery.route) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(if (peer != null) "Manage connection" else "Find nearby devices")
                }
            }
        }
        item {
            Button(
                onClick = {
                    viewModel.openChat(null)
                    onNavigate(if (peer != null) Screen.Messaging.route else Screen.Discovery.route)
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
            ) { Text("Send a message") }
        }
        item { Text("Recent conversations", style = MaterialTheme.typography.titleLarge) }
        if (recent.isEmpty()) {
            item { Text("No messages yet. Connect to someone nearby to start a conversation.", style = MaterialTheme.typography.bodyLarge) }
        }
        items(recent, key = { it.id }) { chat ->
            val message = chat.latest ?: return@items
            OutlinedCard(onClick = {
                viewModel.openChat(chat.id)
                onNavigate(Screen.Messaging.route)
            }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(chat.name, style = MaterialTheme.typography.titleMedium)
                    Text(message.content, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyLarge)
                    if (message.isOutgoing) Text(message.deliveryStatus.label, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        item {
            TextButton(onClick = { onNavigate(Screen.Messaging.route) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Open messages")
            }
        }
    }
}
