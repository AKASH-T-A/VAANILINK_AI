package com.vaanilink.ai.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaanilink.ai.domain.model.TransportType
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
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(44.dp).background(
                    Brush.linearGradient(listOf(Color(0xFF3475FF), Color(0xFF4932C9))),
                    RoundedCornerShape(14.dp)
                ), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.GraphicEq, null, tint = Color.White, modifier = Modifier.size(30.dp))
                }
                Column {
                    Text("VaaniLink AI", style = type.headlineMedium)
                    Text("Offline messaging", style = type.labelLarge, color = colors.onSurfaceVariant)
                }
            }
        }
        item {
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(
                Brush.linearGradient(listOf(Color(0xFF112A70), Color(0xFF2148BD), Color(0xFF5843C4)))
            )) {
                SignalArt(peer != null, Modifier.align(Alignment.TopEnd))
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(9.dp).background(if (peer != null) Color(0xFF66F6C4) else Color(0xFFFFD98F), CircleShape))
                        Text(if (peer != null) "Connected" else "Not connected", color = Color.White, style = type.labelLarge)
                    }
                    AnimatedContent(peer, label = "Active phone") { name ->
                        Text(name ?: "Connect a phone", Modifier.fillMaxWidth().padding(end = 54.dp),
                            style = type.headlineMedium, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    Text(if (peer != null) "Using " + state.activeTransport.displayName else "Open VaaniLink on both phones.",
                        color = Color(0xFFE1EBFF), style = type.bodyMedium)
                    Button(
                        onClick = { onNavigate(Screen.Discovery.route) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF193BA1)),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(if (peer == null) Icons.Rounded.Radar else Icons.Rounded.Tune, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (peer != null) "Manage connection" else "Find nearby devices")
                    }
                }
            }
        }
        item {
            Button(
                onClick = {
                    viewModel.openChat(null)
                    onNavigate(if (peer != null) Screen.Messaging.route else Screen.Discovery.route)
                },
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
            ) {
                Icon(Icons.Rounded.Edit, null, Modifier.size(21.dp))
                Spacer(Modifier.width(10.dp))
                Text("Send a message", style = type.titleMedium)
            }
        }
        item { Text("Recent conversations", Modifier.padding(top = 8.dp), style = type.titleLarge) }
        if (recent.isEmpty()) {
            item {
                VaaniCard {
                    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(56.dp).background(colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Forum, null, tint = colors.primary, modifier = Modifier.size(28.dp))
                        }
                        Text("No messages yet", style = type.titleMedium)
                        Text("Your latest chats will appear here.", style = type.bodyMedium, color = colors.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        TextButton(onClick = { onNavigate(Screen.Messaging.route) }) { Text("Open messages") }
                    }
                }
            }
        }
        items(recent, key = { it.id }) { chat ->
            val message = chat.latest ?: return@items
            Surface(onClick = {
                viewModel.openChat(chat.id)
                onNavigate(Screen.Messaging.route)
            }, modifier = Modifier.fillMaxWidth().animateItem(), shape = MaterialTheme.shapes.large) {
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

@Composable
private fun SignalArt(connected: Boolean, modifier: Modifier) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(connected) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(670, easing = FastOutSlowInEasing))
    }
    Box(modifier.size(116.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.width * (.8f + .2f * progress.value)
            for (i in 1..5) {
                val r = radius * i * .18f
                drawCircle(Color.White.copy(alpha = .16f), r, style = Stroke(1.dp.toPx()))
                if (i == 2 || i == 3) {
                    val offset = if (i == 2) Offset(-.8f, -.6f) else Offset(.6f, .8f)
                    drawCircle(Color(0xFF9BE8FF), 3.dp.toPx(), center + offset * r)
                }
            }
            drawCircle(Color.White.copy(alpha = .16f), radius * .18f)
        }
        Icon(if (connected) Icons.Rounded.Link else Icons.Rounded.Radar, null, tint = Color.White)
    }
}
