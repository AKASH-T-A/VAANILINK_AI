package com.vaanilink.ai.sos

import android.Manifest.permission.*
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.location.LocationManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaanilink.ai.data.local.EmergencyAlert
import com.vaanilink.ai.ui.components.frostedPanel
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

private val wide = Modifier.fillMaxWidth().heightIn(min = 54.dp)
private val gap = Arrangement.spacedBy(12.dp)

@Composable
fun SosButton(label: String, enabled: Boolean = true, action: () -> Unit) {
    Button(action, wide, enabled, colors = ButtonDefaults.buttonColors(
        containerColor = Color(0xffc62132), contentColor = Color.White)) {
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun Panel(body: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().frostedPanel().padding(18.dp), verticalArrangement = gap, content = body)
}

private fun EmergencyAlert.position() = if (latitude == null) "Location unavailable"
    else "$latitude, $longitude" + (accuracy?.let { " (+/- ${it.toInt()} m)" } ?: "")

@Composable
fun SosDialogs(sos: SosCoordinator) {
    val incoming by sos.incoming.collectAsStateWithLifecycle()
    val error by sos.error.collectAsStateWithLifecycle()
    incoming?.let { a ->
        val dismiss = { sos.incoming.compareAndSet(a, null); Unit }
        AlertDialog(onDismissRequest = dismiss,
            title = { Text(when {
                a.deliveryStatus == "Cancelled" -> "Alert cancelled"
                a.alertType == TEST_TYPE -> "SOS test only"
                else -> "Emergency SOS"
            }) },
            text = { Text("From ${a.senderId.takeLast(8)} via ${a.transportUsed}\n\n" +
                (if (a.deliveryStatus == "Cancelled") "Sender cancelled this alert." else a.message + "\n\n" + a.position())) },
            confirmButton = { TextButton(dismiss) { Text("Close") } })
    }
    error?.let {
        AlertDialog({ sos.error.value = null }, text = { Text(it) },
            confirmButton = { TextButton({ sos.error.value = null }) { Text("Close") } })
    }
}

@Composable
fun SosScreen(sos: SosCoordinator, connect: () -> Unit, contacts: () -> Unit, close: () -> Unit) {
    val id by sos.current.collectAsStateWithLifecycle()
    val history by sos.history.collectAsStateWithLifecycle(emptyList())
    val ready by sos.ready.collectAsStateWithLifecycle()
    val links by sos.links.collectAsStateWithLifecycle()
    val nearby = links.flatMap { it.discoveredDevices }.filter { it.isLiveNearby || it.isConnected }
    val active = history.find { it.alertId == id }
    var peer by rememberSaveable { mutableStateOf<String?>(null) }
    var test by rememberSaveable { mutableStateOf(false) }
    var remaining by remember(id) { mutableIntStateOf(3) }
    var fix by remember(id, test, peer) { mutableStateOf<Position?>(null) }
    val selected = ready.firstOrNull { it.peerId == peer }
    LaunchedEffect(id) {
        if (id == null) while (remaining > 0) { delay(1000); remaining-- }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = gap) {
        if (id == null) {
            item {
                Text(if (test) "Send a test?" else "Ask for help?", style = MaterialTheme.typography.headlineMedium)
                Text(if (test) TEST_TEXT else SOS_TEXT, modifier = Modifier.padding(top = 8.dp))
                TextButton(close, wide) { Text("Cancel") }
            }
            item {
                Panel {
                    Text("Choose one recipient", style = MaterialTheme.typography.titleLarge)
                    if (ready.isEmpty()) Text("No SOS-ready device connected. Connect to a trusted phone running this version of VaaniLink.")
                    ready.distinctBy { it.peerId }.forEach { link ->
                        FilterChip(selected = link.peerId == peer, onClick = { peer = link.peerId },
                            label = { Text((link.connectedDeviceName ?: "Phone") + " / " + link.peerId.orEmpty().takeLast(8)) },
                            modifier = Modifier.heightIn(min = 48.dp))
                    }
                    selected?.let { Text("Using " + it.transport.displayName) }
                    OutlinedButton(connect, wide) { Text("Find nearby devices") }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Send a test instead", Modifier.weight(1f))
                    Switch(test, { test = it })
                }
                if (!test && selected != null) OneTimeLocation(peer) { fix = it }
                Spacer(Modifier.height(8.dp))
                Text("Only the selected phone receives the alert. Emergency services are not contacted.")
                Spacer(Modifier.height(12.dp))
                SosButton(when {
                    remaining > 0 -> "Confirm in $remaining s"
                    test -> "Send test only"
                    else -> "Confirm and send SOS"
                }, selected != null && remaining == 0) {
                    selected?.peerId?.let { sos.start(it, test, fix?.fresh()) }
                }
            }
        } else if (active == null) item { Text("Alert created") }
        else item {
            Panel {
                Text(if (active.alertType == TEST_TYPE) "Test only" else "Emergency SOS",
                    style = MaterialTheme.typography.headlineSmall)
                Text(when (active.deliveryStatus) {
                    "Created" -> "Alert created"
                    "Acknowledged" -> "Acknowledged by receiving device"
                    else -> active.deliveryStatus
                }, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleLarge)
                Text("Recipient ${active.recipientId.takeLast(8)} / ${active.transportUsed ?: "No active link"}")
                Text(active.position())
                Text("Attempts ${active.attempts} of 6. " + if (active.acknowledgementStatus)
                    "Saved on the other phone. A person may not have seen it." else "No acknowledgement.")
                if (active.deliveryStatus != "Cancelled") {
                    if (!active.acknowledgementStatus && active.attempts < 6) {
                        OutlinedButton({ sos.retry(active.alertId) }, wide,
                            active.deliveryStatus in listOf("Delivery failed", "Status unknown") &&
                                ready.any { it.peerId == active.recipientId }) { Text("Retry same alert") }
                        OutlinedButton(connect, wide) { Text("Reconnect to recipient") }
                    }
                    SosButton("Cancel emergency") { sos.cancel(active.alertId) }
                    Text("Cancellation stops retries and tries to notify the recipient. It cannot erase an alert already sent.")
                }
                if (active.deliveryStatus !in listOf("Created", "Sending")) {
                    TextButton({ sos.current.compareAndSet(active.alertId, null); close() }, wide) { Text("Done") }
                }
            }
        }
        item { OutlinedButton(contacts, wide) { Text("Emergency contacts") } }
        item {
            Text("Nearby devices (${nearby.size})", style = MaterialTheme.typography.titleMedium)
            nearby.forEach { Text(it.name + " / " + it.transport.displayName) }
        }
        if (history.isNotEmpty()) item { Text("Alert history", style = MaterialTheme.typography.titleLarge) }
        items(history, key = { it.alertId }) { a ->
            Panel {
                Text((if (a.alertType == TEST_TYPE) "Test" else "SOS") +
                    (if (a.received) " from " + a.senderId.takeLast(8) else " to " + a.recipientId.takeLast(8)),
                    style = MaterialTheme.typography.titleMedium)
                Text(DateFormat.getDateTimeInstance().format(Date(a.timestamp)))
                Text(a.deliveryStatus + " / " + (a.transportUsed ?: "No link"))
                if (a.received && a.deliveryStatus != "Cancelled") Text(a.message)
                Text(a.position())
                Text(a.alertId, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

private data class Position(val fix: Fix, val measured: Long) {
    fun fresh() = fix.takeIf { SystemClock.elapsedRealtimeNanos() - measured in 0L..120000000000L }
}

@Composable
private fun OneTimeLocation(peer: String?, update: (Position?) -> Unit) {
    val context = LocalContext.current
    var enabled by remember(peer) { mutableStateOf(false) }
    var position by remember(peer) { mutableStateOf<Position?>(null) }
    LaunchedEffect(position) {
        position?.let {
            delay(((it.measured + 120000000000L - SystemClock.elapsedRealtimeNanos()) / 1000000L).coerceAtLeast(0L))
            position = null
            update(null)
        }
    }
    val permissions = arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        enabled = it.values.any { granted -> granted }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Include current location", Modifier.weight(1f))
        Switch(enabled, {
            if (it && permissions.none { p -> context.checkSelfPermission(p) == PERMISSION_GRANTED })
                request.launch(permissions)
            else enabled = it
        })
    }
    Text(if (position == null) "Location unavailable" else "Location ready to share")
    DisposableEffect(enabled, peer) {
        val signals = mutableListOf<android.os.CancellationSignal>()
        position = null
        update(null)
        if (enabled) {
            val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).forEach { provider ->
                val signal = android.os.CancellationSignal()
                signals.add(signal)
                runCatching {
                    if (manager.isProviderEnabled(provider))
                        LocationManagerCompat.getCurrentLocation(manager, provider, signal,
                            androidx.core.content.ContextCompat.getMainExecutor(context)) { loc ->
                            if (loc != null && !signal.isCanceled &&
                                SystemClock.elapsedRealtimeNanos() - loc.elapsedRealtimeNanos in 0L..120000000000L) {
                                val result = Fix(loc.latitude, loc.longitude, loc.accuracy.takeIf { loc.hasAccuracy() }?.toDouble())
                                if (result.valid() && (position == null ||
                                    (result.accuracy ?: Double.MAX_VALUE) < (position?.fix?.accuracy ?: Double.MAX_VALUE))) {
                                    position = Position(result, loc.elapsedRealtimeNanos)
                                    update(position)
                                }
                            }
                        }
                }
            }
        }
        onDispose { signals.forEach { it.cancel() }; update(null) }
    }
}
