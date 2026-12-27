package com.vaanilink.ai.ui.screens

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.saveable.rememberSaveable
import com.vaanilink.ai.ui.components.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import com.vaanilink.ai.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaanilink.ai.domain.model.TransportType
import com.vaanilink.ai.ui.navigation.Screen
import com.vaanilink.ai.ui.viewmodel.DashboardViewModel

@Composable
fun DashboardScreen(viewModel: DashboardViewModel, hasSos: Boolean = false, onNavigate: (String) -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val recent by viewModel.recentChats.collectAsStateWithLifecycle()
    val connected = state.activeTransport != TransportType.NONE
    val peer = when (state.activeTransport) {
        TransportType.BLUETOOTH_CLASSIC -> state.bluetooth.connectedDeviceName
        TransportType.WIFI_DIRECT -> state.wifiDirect.connectedDeviceName
        TransportType.NONE -> null
    }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var help by rememberSaveable { mutableStateOf(false) }
    val largeText = LocalDensity.current.fontScale > 1.3f
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).background(colors.primary, MaterialTheme.shapes.medium), Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_launcher_foreground), null,
                        Modifier.requiredSize(49.dp), tint = colors.onPrimary)
                }
                Text("VaaniLink AI", Modifier.weight(1f).padding(start = 10.dp),
                    style = type.titleLarge, fontWeight = FontWeight.Bold, letterSpacing = (-.6).sp)
                IconButton(onClick = { help = !help }) {
                    Icon(if (help) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.HelpOutline,
                        if (help) "Close guide" else "How to connect")
                }
            }
            Spacer(Modifier.height(18.dp))
            com.vaanilink.ai.sos.SosButton(if (hasSos) "SOS  /  View alert" else "SOS  /  Emergency help") {
                onNavigate(Screen.Sos.route)
            }
            Spacer(Modifier.height(14.dp))
            AnimatedVisibility(visible = help) {
                Column(Modifier.padding(bottom = 14.dp).frostedPanel().padding(16.dp)) {
                    Text("How to connect", style = type.titleLarge)
                    listOf("Open VaaniLink on both phones and allow nearby device access.",
                        "For Bluetooth, make one phone visible and scan on the other. For Wi-Fi Direct, scan on both.",
                        "Choose the other phone, accept the invitation, then tap Open chat."
                    ).forEachIndexed { index, line ->
                        Row(Modifier.padding(top = 12.dp)) {
                            Box(Modifier.size(32.dp).background(colors.surfaceVariant, CircleShape), Alignment.Center) {
                                Text((index + 1).toString(), style = type.labelLarge)
                            }
                            Text(line, Modifier.padding(start = 12.dp), style = type.bodyMedium)
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                }
            }
            val featured = if (connected || largeText) FrostLight.Soft else FrostLight.Feature
            Column(Modifier.fillMaxWidth().arrive(35).frostedPanel(light = featured)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 21.dp, vertical = 15.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (connected) Icons.Rounded.Link else Icons.Rounded.LinkOff, null, Modifier.size(18.dp))
                    Text(if (connected) "Connected" else "Not connected", Modifier.padding(start = 8.dp),
                        style = type.labelLarge)
                }
                HorizontalDivider(color = colors.onSurface.copy(alpha = .16f))
                Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.arrive(90, peer)) {
                        Text(if (connected) peer ?: "Connected phone" else "Connect",
                            style = type.displaySmall, fontWeight = FontWeight.Bold,
                            fontSize = if (connected) 28.sp else 36.sp, lineHeight = 40.sp,
                            letterSpacing = (-1.3).sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        if (!connected) Text("nearby.", Modifier.arrive(140), fontWeight = FontWeight.Light,
                            fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = (-1.1).sp)
                    }
                    Text(if (connected) "Connected via " + state.activeTransport.displayName
                        else "Chat offline with Bluetooth or Wi-Fi Direct.",
                        style = type.bodyMedium, color = colors.onSurface.copy(alpha = .90f))
                    ActionButton(onClick = {
                        if (connected) viewModel.openChat(null)
                        onNavigate(if (connected) Screen.Messaging.route else Screen.Discovery.route)
                    }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                        Text(if (connected) "Send a message" else "Find nearby devices",
                            Modifier.weight(1f), style = type.titleMedium)
                        Icon(Icons.Rounded.NorthEast, null)
                    }
                }
            }
            if (connected) TextButton(onClick = { onNavigate(Screen.Discovery.route) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Manage connection") }
            Text("Recent conversations", Modifier.padding(top = 28.dp, bottom = 14.dp).arrive(125),
                style = type.titleLarge, fontWeight = FontWeight.Bold, letterSpacing = (-.5).sp)
            if (recent.isEmpty()) {
                Box(Modifier.arrive(165).frostedPanel(light = FrostLight.Corner)) {
                    Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        ChatMark()
                        Spacer(Modifier.height(12.dp))
                        Text("No messages yet", style = type.titleMedium)
                        Text("Your latest chats will appear here.", Modifier.padding(top = 4.dp),
                            color = colors.onSurfaceVariant, style = type.bodyMedium,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
        }
        items(recent, key = { it.id }) { chat ->
            val message = chat.latest ?: return@items
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).frostedPanel().clickable {
                viewModel.openChat(chat.id)
                onNavigate(Screen.Messaging.route)
            }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(46.dp).background(colors.surfaceVariant, CircleShape), Alignment.Center) {
                    Icon(Icons.Rounded.PersonOutline, null)
                }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(chat.name, style = type.titleMedium)
                    Text(message.content, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        color = colors.onSurfaceVariant, style = type.bodyMedium)
                    if (message.isOutgoing) Text(message.deliveryStatus.label, style = type.labelSmall)
                }
                Icon(Icons.Rounded.ChevronRight, null)
            }
        }
    }
}
