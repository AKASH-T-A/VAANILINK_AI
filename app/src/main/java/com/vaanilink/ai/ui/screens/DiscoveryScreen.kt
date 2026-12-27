package com.vaanilink.ai.ui.screens

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaanilink.ai.domain.model.*
import com.vaanilink.ai.ui.components.*
import com.vaanilink.ai.ui.viewmodel.*

private fun locationOn(context: Context) =
    context.getSystemService(LocationManager::class.java)?.let(LocationManagerCompat::isLocationEnabled) == true

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiscoveryScreen(viewModel: DiscoveryViewModel, onRequestPermissions: () -> Unit, onOpenChat: () -> Unit, forSos: Boolean = false) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var location by remember { mutableStateOf(locationOn(context)) }
    var savedOpen by remember { mutableStateOf(false) }
    var launchError by remember { mutableStateOf<String?>(null) }
    val bt = state.bluetooth
    val wifi = state.wifiDirect
    val needsAccess = listOf(bt, wifi).any { it.hardwareAvailability == HardwareAvailability.PERMISSION_REQUIRED }
    val canBt = bt.ready && (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S || location)
    val canWifi = wifi.ready && location
    val saved = bt.discoveredDevices.filter { savedDevice ->
        savedDevice.isPairedOrSaved && !savedDevice.isConnected &&
            state.results.none { it.transport == bt.transport && it.address == savedDevice.address }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        location = locationOn(context)
        viewModel.refreshStates()
    }
    fun launch(intent: Intent) {
        launchError = null
        try {
            launcher.launch(intent)
        } catch (_: android.content.ActivityNotFoundException) {
            launchError = "Open your phone settings to change this option."
        } catch (_: SecurityException) {
            launchError = "Allow nearby device access in app settings."
        }
    }
    DisposableEffect(owner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    location = locationOn(context)
                    viewModel.refreshStates()
                }
                Lifecycle.Event.ON_STOP -> viewModel.stopScan()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            viewModel.stopScan()
        }
    }

    val radios = listOf(bt, wifi)
    val connecting = radios.any { it.connectionState == TransportConnectionState.CONNECTING }
    val list = rememberLazyListState()
    // A peer may have been tapped far down the list. Bring the attempt and Cancel into view.
    LaunchedEffect(connecting) {
        if (connecting) list.scrollToItem(0)
    }
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { SectionHeader("Nearby devices") }
        if (connecting) item(key = "connection-progress") {
            ConnectionBackdrop(radios, onCancel = viewModel::disconnect)
        }
        for (radio in radios) {
            if (radio.connectionState == TransportConnectionState.CONNECTED) item {
                Box(Modifier.frostedPanel()) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(radio.connectedDeviceName ?: "Connected phone", style = MaterialTheme.typography.titleLarge)
                        Text("Connected via " + radio.transport.displayName, style = MaterialTheme.typography.bodyMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ActionButton(onClick = {
                                if (!forSos) viewModel.openChat(radio.recipient)
                                onOpenChat()
                            }) {
                                Text(if (forSos) "Return to SOS" else "Open chat")
                            }
                            TextButton(onClick = { viewModel.disconnect(radio.transport) }) {
                                Text("Disconnect")
                            }
                        }
                    }
                }
            }
        }
        item {
            ScanPanel(state, canBt, canWifi) {
                when {
                    state.scanning -> viewModel.stopScan()
                    canBt || canWifi -> viewModel.scan(canBt, canWifi)
                    needsAccess -> onRequestPermissions()
                    !location -> launch(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                }
            }
        }
        (launchError ?: state.errorMessage)?.let { message ->
            item {
                VaaniCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(message, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                            color = MaterialTheme.colorScheme.onErrorContainer)
                        IconButton(onClick = { launchError = null; viewModel.dismissError() }) {
                            Icon(Icons.Rounded.Close, "Dismiss error")
                        }
                    }
                }
            }
        }
        if (needsAccess) item {
            VaaniCard {
                Text("Discovery permission needed", style = MaterialTheme.typography.titleMedium)
                Text(if (Build.VERSION.SDK_INT >= 33)
                    "Allow Nearby devices so VaaniLink can find and connect to phones."
                    else "Allow precise location for discovery and any requested Bluetooth access.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (canBt || canWifi) Button(onClick = onRequestPermissions) { Text("Allow access") }
                    TextButton(onClick = { launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null))) }) { Text("App settings") }
                }
            }
        }
        if (!location && (wifi.ready || (Build.VERSION.SDK_INT < 31 && bt.ready))) item {
            VaaniCard {
                Text("Turn on Location for nearby discovery.", style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { launch(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }) { Text("Location settings") }
            }
        }
        for (radio in radios) {
            val bluetooth = radio.transport == TransportType.BLUETOOTH_CLASSIC
            if (radio.busy) continue
            if (radio.hardwareAvailability == HardwareAvailability.SUPPORTED_DISABLED) item {
                OutlinedButton(onClick = {
                    launch(Intent(when {
                        bluetooth -> BluetoothAdapter.ACTION_REQUEST_ENABLE
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> Settings.Panel.ACTION_WIFI
                        else -> Settings.ACTION_WIFI_SETTINGS
                    }))
                }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(if (bluetooth) "Enable Bluetooth" else "Enable Wi-Fi")
                }
            }
        }
        if (!state.scanning && state.results.isEmpty() && !bt.busy && !wifi.busy) item {
            Text("For Bluetooth, make one phone visible and scan on the other. For Wi-Fi Direct, turn off Mobile Hotspot and scan on both phones.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (bt.ready && !state.scanning) item {
            OutlinedButton(onClick = {
                if (Build.VERSION.SDK_INT >= 31 && ContextCompat.checkSelfPermission(context,
                        Manifest.permission.BLUETOOTH_ADVERTISE) != PackageManager.PERMISSION_GRANTED) {
                    onRequestPermissions()
                } else launch(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                    putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300)
                })
            }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(Icons.Rounded.Visibility, null)
                Spacer(Modifier.width(8.dp))
                Text("Make visible on Bluetooth")
            }
        }
        if (state.results.isNotEmpty()) item {
            Text("Scan results", style = MaterialTheme.typography.titleLarge)
            Text("A phone may appear under both Bluetooth and Wi-Fi Direct.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(state.results, key = { it.transport.name + it.address }) { device ->
            DeviceResult(device, if (device.transport == bt.transport) bt else wifi,
                Modifier.animateItem()) { viewModel.connect(device) }
        }
        if (saved.isNotEmpty() && bt.ready) {
            item {
                TextButton(onClick = { savedOpen = !savedOpen }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(if (savedOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                    Text(if (savedOpen) "Hide paired devices" else "Show previously paired (${saved.size})")
                }
            }
            if (savedOpen) items(saved, key = { "saved" + it.address }) { device ->
                DeviceResult(device, bt, Modifier) { viewModel.connect(device) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScanPanel(state: DiscoveryUiState, canBt: Boolean, canWifi: Boolean, action: () -> Unit) {
    val needsAccess = listOf(state.bluetooth, state.wifiDirect).any {
        it.hardwareAvailability == HardwareAvailability.PERMISSION_REQUIRED
    }
    val scanning = state.scanning
    val count = state.results.size
    Column(Modifier.fillMaxWidth().frostedPanel(light = FrostLight.Corner).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(when {
                    !scanning && state.session.number == 0 && count == 0 -> "Device discovery"
                    count == 1 -> "1 device found"
                    else -> "$count devices found"
                },
                    modifier = Modifier.arrive(key = count), style = MaterialTheme.typography.headlineSmall)
                Text(when {
                    !scanning && !canBt && !canWifi && needsAccess -> "Allow access to start searching."
                    else -> state.status
                }, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyLarge)
                if (scanning) SearchWave()
                if (count == 0 && state.status == "Device discovery completed") {
                    Text("No nearby devices found")
                }
            }
        }
        for (radio in listOf(state.bluetooth, state.wifiDirect)) {
            val bluetooth = radio.transport == TransportType.BLUETOOTH_CLASSIC
            val found = state.results.count { it.transport == radio.transport }
            val summary = when {
                radio.busy -> radio.connectionState.label
                radio.isDiscovering -> "Searching"
                radio.hardwareAvailability == HardwareAvailability.PERMISSION_REQUIRED -> "Needs access"
                found > 0 -> "$found found"
                radio.ready -> if (if (bluetooth) canBt else canWifi) "Ready" else "Location off"
                else -> radio.hardwareAvailability.label
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically) {
                Icon(if (bluetooth) Icons.Rounded.Bluetooth else Icons.Rounded.Wifi, null)
                Spacer(Modifier.width(12.dp))
                Text(if (bluetooth) "Bluetooth" else "Wi-Fi Direct", Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium)
                Text(summary, Modifier.weight(.85f), textAlign = TextAlign.End,
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider()
        }
        if (scanning || canBt || canWifi || needsAccess) {
            ActionButton(onClick = action, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
                Icon(if (scanning) Icons.Rounded.Stop else Icons.Rounded.Search, null)
                Spacer(Modifier.width(8.dp))
                Text(when {
                    scanning -> "Stop Scanning"
                    !canBt && !canWifi -> "Allow nearby devices"
                    state.session.number > 0 -> "Scan Again"
                    else -> "Scan Nearby Devices"
                }, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun DeviceResult(device: DiscoveredDevice, radio: TransportEndpointState, modifier: Modifier, connect: () -> Unit) {
    val bt = device.transport == TransportType.BLUETOOTH_CLASSIC
    VaaniCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(if (bt) Icons.Rounded.Bluetooth else Icons.Rounded.Wifi, null,
                tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(device.name.ifBlank { device.address }, style = MaterialTheme.typography.titleMedium)
                Text(listOfNotNull(if (bt) "Bluetooth" else "Wi-Fi Direct",
                    device.rssiDbm?.let { "$it dBm" }, device.statusLabel).joinToString("  /  "),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (!radio.busy && radio.ready) {
            FilledTonalButton(onClick = connect, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (bt && !device.isPairedOrSaved) "Pair & Connect" else "Connect")
            }
        }
    }
}
