package com.vaanilink.ai.ui.screens

import com.vaanilink.ai.ui.components.respondToPointer
import com.vaanilink.ai.ui.components.reveal
import com.vaanilink.ai.ui.components.SignalOrb
import androidx.compose.foundation.border
import androidx.compose.ui.text.style.TextAlign
import com.vaanilink.ai.ui.theme.OceanBlue

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaanilink.ai.domain.model.TransportType
import com.vaanilink.ai.ui.components.VaaniCard
import com.vaanilink.ai.ui.navigation.Screen
import com.vaanilink.ai.ui.viewmodel.DashboardViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(viewModel: DashboardViewModel, onNavigate: (String) -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val recent by viewModel.recentChats.collectAsStateWithLifecycle()
    val peer = when (state.activeTransport) {
        TransportType.BLUETOOTH_CLASSIC -> state.bluetooth.connectedDeviceName
        TransportType.WIFI_DIRECT -> state.wifiDirect.connectedDeviceName
        TransportType.NONE -> null
    }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val chat = {
        viewModel.openChat(null)
        onNavigate(if (peer != null) Screen.Messaging.route else Screen.Discovery.route)
    }
    val discover = { onNavigate(Screen.Discovery.route) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Box(Modifier.size(36.dp).background(Brush.linearGradient(listOf(OceanBlue, Color(0xFF183860), Color(0xFF030B18))),
                        RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.GraphicEq, null, tint = Color.White, modifier = Modifier.size(25.dp))
                    }
                    Text("VaaniLink AI", Modifier.reveal(), style = type.titleLarge)
                }
                Row(Modifier.heightIn(min = 36.dp).background(colors.surface.copy(alpha = .76f), CircleShape)
                    .border(1.dp, colors.outline, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Box(Modifier.size(7.dp).background(if (peer != null) Color(0xFF22CA92) else Color(0xFF8398B2), CircleShape))
                    Text(if (peer != null) "Connected" else "Not connected", style = type.labelSmall)
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                SignalOrb(Modifier.fillMaxWidth().height(212.dp).reveal(12), connected = peer != null)
                AnimatedContent(peer, label = "Active phone") { name ->
                    Text(name ?: "Connect a phone", textAlign = TextAlign.Center, style = type.displaySmall,
                        maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(6.dp))
                Text(if (peer != null) "Using " + state.activeTransport.displayName
                    else "Chat nearby without the internet.", textAlign = TextAlign.Center,
                    color = colors.onSurfaceVariant, style = type.bodyMedium)
            }
        }
        item {
            val shape = RoundedCornerShape(18.dp)
            val dark = colors.background.luminance() < .5f
            val brush = remember(dark) {
                Brush.horizontalGradient(if (dark) listOf(Color.White, Color(0xFFDDEBFF))
                    else listOf(Color(0xFF04080E), Color(0xFF102E56)))
            }
            Button(onClick = if (peer == null) discover else chat, shape = shape,
                modifier = Modifier.padding(top = 6.dp).fillMaxWidth().heightIn(min = 56.dp)
                    .respondToPointer().background(brush, shape).border(1.dp, Color.White.copy(.24f), shape),
                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = if (dark) Color(0xFF061326) else Color.White)) {
                Icon(if (peer == null) Icons.Rounded.Radar else Icons.Rounded.Edit, null)
                Spacer(Modifier.width(10.dp))
                Text(if (peer == null) "Find nearby devices" else "Send a message", style = type.titleMedium)
            }
        }
        item {
            OutlinedButton(onClick = if (peer == null) chat else discover,
                colors = ButtonDefaults.outlinedButtonColors(containerColor = colors.surface.copy(.70f), contentColor = colors.onSurface),
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).respondToPointer(),
                shape = RoundedCornerShape(18.dp)) {
                Icon(if (peer == null) Icons.Rounded.Edit else Icons.Rounded.Tune, null, Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(if (peer == null) "Send a message" else "Manage connection", style = type.titleMedium)
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Recent conversations", Modifier.weight(1f).reveal(), style = type.titleLarge)
                IconButton(onClick = { onNavigate(Screen.Messaging.route) }) {
                    Icon(Icons.Rounded.ChevronRight, "Open messages", tint = colors.primary)
                }
            }
        }
        if (recent.isEmpty()) {
            item {
                VaaniCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(Modifier.size(46.dp).background(colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Forum, null, tint = colors.primary)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("No messages yet", style = type.titleMedium)
                            Text("Your chats will appear here.", style = type.bodyMedium, color = colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        items(recent, key = { it.id }) { chat ->
            val message = chat.latest ?: return@items
            Surface(onClick = {
                viewModel.openChat(chat.id)
                onNavigate(Screen.Messaging.route)
            }, modifier = Modifier.fillMaxWidth().animateItem().respondToPointer(card = true), shape = MaterialTheme.shapes.large) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(46.dp).background(colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                        Text(chat.name.take(1).uppercase(), color = colors.primary, style = type.titleLarge)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(chat.name, style = type.titleMedium)
                        Text(message.content, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            color = colors.onSurfaceVariant, style = type.bodyMedium)
                        if (message.isOutgoing) Text(message.deliveryStatus.label, color = colors.primary, style = type.labelSmall)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = colors.onSurfaceVariant)
                }
            }
        }
    }
}
