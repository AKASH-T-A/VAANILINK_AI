package com.vaanilink.ai.ui.screens

import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaanilink.ai.domain.model.DiscoveredDevice
import com.vaanilink.ai.domain.model.HardwareAvailability
import com.vaanilink.ai.domain.model.TransportConnectionState
import com.vaanilink.ai.domain.model.TransportEndpointState
import com.vaanilink.ai.domain.model.TransportType
import com.vaanilink.ai.ui.components.SectionHeader
import com.vaanilink.ai.ui.components.StatusBadge
import com.vaanilink.ai.ui.components.UnavailableStateBanner
import com.vaanilink.ai.ui.components.VaaniCard
import com.vaanilink.ai.ui.components.statusColorFor
import com.vaanilink.ai.ui.theme.StatusError
import com.vaanilink.ai.ui.theme.StatusSuccess
import com.vaanilink.ai.ui.theme.StatusWarning
import com.vaanilink.ai.ui.viewmodel.DiscoveryViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiscoveryScreen(
    viewModel: DiscoveryViewModel,
    onRequestPermissions: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isLocationEnabled by remember { mutableStateOf(checkLocationEnabled(context)) }
    var showSavedBtDevices by remember { mutableStateOf(false) }

    val liveBtDevices = state.bluetooth.discoveredDevices.filter { it.isLiveNearby || it.isConnected }
    val savedOnlyBtDevices = state.bluetooth.discoveredDevices.filter { !it.isLiveNearby && !it.isConnected }
    val isBtBusy = state.bluetooth.connectionState == TransportConnectionState.CONNECTING ||
        state.bluetooth.connectionState == TransportConnectionState.CONNECTED
    val isWifiBusy = state.wifiDirect.connectionState == TransportConnectionState.CONNECTING ||
        state.wifiDirect.connectionState == TransportConnectionState.CONNECTED

    val settingsResultLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        isLocationEnabled = checkLocationEnabled(context)
        viewModel.refreshStates()
    }

    LaunchedEffect(Unit) {
        isLocationEnabled = checkLocationEnabled(context)
        viewModel.refreshStates()
    }

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.stopBluetoothScan()
                viewModel.stopWifiDirectScan()
            }
            if (event == Lifecycle.Event.ON_RESUME) {
                isLocationEnabled = checkLocationEnabled(context)
                viewModel.refreshStates()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.stopBluetoothScan()
            viewModel.stopWifiDirectScan()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionHeader(
                    title = "Nearby devices",
                    subtitle = "Connect using Bluetooth or Wi-Fi Direct",
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        isLocationEnabled = checkLocationEnabled(context)
                        viewModel.refreshStates()
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh adapters"
                    )
                }
            }
        }

        if (!isLocationEnabled) {
            item {
                VaaniCard(containerColor = StatusWarning.copy(alpha = 0.12f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocationOn,
                            contentDescription = null,
                            tint = StatusWarning
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Location Services Turned Off",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Android requires system Location ON for Wi-Fi Direct and nearby Bluetooth scanning.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilledTonalButton(
                            onClick = {
                                settingsResultLauncher.launch(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                            }
                        ) {
                            Text("Enable")
                        }
                    }
                }
            }
        }

        item {
            VaaniCard(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Open VaaniLink AI on both phones and keep them nearby. Headphones and speakers cannot receive messages.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        state.errorMessage?.let { error ->
            item {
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
                                contentDescription = "Dismiss error",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }

        // Bluetooth Classic Section
        item {
            TransportSectionHeader(
                title = "Bluetooth Classic",
                icon = Icons.Rounded.Bluetooth,
                endpointState = state.bluetooth,
                onStartScan = { viewModel.startBluetoothScan() },
                onStopScan = { viewModel.stopBluetoothScan() },
                onDisconnect = { viewModel.disconnect(TransportType.BLUETOOTH_CLASSIC) },
                onRequestPermissions = onRequestPermissions,
                onEnableRadio = {
                    settingsResultLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                },
                enableRadioLabel = "Enable Bluetooth",
                onSecondaryAction = {
                    val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                        putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300)
                    }
                    settingsResultLauncher.launch(intent)
                },
                secondaryActionLabel = "Discoverable"
            )
        }

        if (liveBtDevices.isEmpty() && !isBtBusy && state.bluetooth.hardwareAvailability == HardwareAvailability.SUPPORTED_ENABLED) {
            item {
                UnavailableStateBanner(
                    title = if (state.bluetooth.isDiscovering) {
                        "Searching for nearby phones..."
                    } else {
                        "No nearby Bluetooth devices found"
                    },
                    description = if (state.bluetooth.isDiscovering) {
                        "Ensure the target smartphone has Bluetooth ON and Discoverable enabled."
                    } else {
                        "Keep both phones nearby and try searching again."
                    },
                    icon = Icons.Rounded.Bluetooth
                )
            }
        } else {
            items(
                items = liveBtDevices,
                key = { "bt_live_${it.id}" }
            ) { device ->
                DiscoveredDeviceCard(
                    device = device,
                    isConnecting = state.bluetooth.connectionState == TransportConnectionState.CONNECTING,
                    isOtherDeviceLocked = isBtBusy && !device.isConnected,
                    onConnect = { viewModel.connect(device) },
                    onPairAndConnect = if (!device.isPairedOrSaved) {
                        { viewModel.pairAndConnect(device) }
                    } else {
                        null
                    },
                    onDisconnect = { viewModel.disconnect(TransportType.BLUETOOTH_CLASSIC) }
                )
            }
        }

        if (savedOnlyBtDevices.isNotEmpty()) {
            item {
                FilterChip(
                    selected = showSavedBtDevices,
                    onClick = { showSavedBtDevices = !showSavedBtDevices },
                    label = {
                        Text(
                            if (showSavedBtDevices) {
                                "Hide Previously Paired (${savedOnlyBtDevices.size})"
                            } else {
                                "Show Previously Paired (${savedOnlyBtDevices.size})"
                            }
                        )
                    }
                )
            }
            if (showSavedBtDevices) {
                items(
                    items = savedOnlyBtDevices,
                    key = { "bt_saved_${it.id}" }
                ) { device ->
                    DiscoveredDeviceCard(
                        device = device,
                        isConnecting = state.bluetooth.connectionState == TransportConnectionState.CONNECTING,
                        isOtherDeviceLocked = isBtBusy && !device.isConnected,
                        onConnect = { viewModel.connect(device) },
                        onDisconnect = { viewModel.disconnect(TransportType.BLUETOOTH_CLASSIC) }
                    )
                }
            }
        }

        // Wi-Fi Direct Section
        item {
            Spacer(modifier = Modifier.height(4.dp))
            TransportSectionHeader(
                title = "Wi-Fi Direct",
                icon = Icons.Rounded.Wifi,
                endpointState = state.wifiDirect,
                onStartScan = { viewModel.startWifiDirectScan() },
                onStopScan = { viewModel.stopWifiDirectScan() },
                onDisconnect = { viewModel.disconnect(TransportType.WIFI_DIRECT) },
                onRequestPermissions = onRequestPermissions,
                onEnableRadio = {
                    val wifiIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        Intent(Settings.Panel.ACTION_WIFI)
                    } else {
                        Intent(Settings.ACTION_WIFI_SETTINGS)
                    }
                    settingsResultLauncher.launch(wifiIntent)
                },
                enableRadioLabel = "Enable Wi-Fi"
            )
        }

        if (state.wifiDirect.discoveredDevices.isEmpty() && !isWifiBusy && state.wifiDirect.hardwareAvailability == HardwareAvailability.SUPPORTED_ENABLED) {
            item {
                UnavailableStateBanner(
                    title = if (state.wifiDirect.isDiscovering) "Searching nearby..." else "No Wi-Fi Direct devices found",
                    description = "Turn on Wi-Fi on both phones, then search again.",
                    icon = Icons.Rounded.Wifi
                )
            }
        } else {
            items(
                items = state.wifiDirect.discoveredDevices,
                key = { "wifi_${it.id}" }
            ) { device ->
                DiscoveredDeviceCard(
                    device = device,
                    isConnecting = state.wifiDirect.connectionState == TransportConnectionState.CONNECTING,
                    isOtherDeviceLocked = isWifiBusy && !device.isConnected,
                    onConnect = { viewModel.connect(device) },
                    onDisconnect = { viewModel.disconnect(TransportType.WIFI_DIRECT) }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TransportSectionHeader(
    title: String,
    icon: ImageVector,
    endpointState: TransportEndpointState,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onDisconnect: () -> Unit,
    onRequestPermissions: () -> Unit,
    onEnableRadio: (() -> Unit)? = null,
    enableRadioLabel: String = "Enable",
    onSecondaryAction: (() -> Unit)? = null,
    secondaryActionLabel: String? = null
) {
    VaaniCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            StatusBadge(
                label = endpointState.connectionState.label,
                color = statusColorFor(endpointState.connectionState)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = buildString {
                append(endpointState.hardwareAvailability.label)
                endpointState.connectedDeviceName?.let { append(" • Peer: $it") }
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(10.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (endpointState.hardwareAvailability) {
                HardwareAvailability.PERMISSION_REQUIRED -> {
                    Button(onClick = onRequestPermissions) {
                        Text("Grant Permissions")
                    }
                }
                HardwareAvailability.SUPPORTED_DISABLED -> {
                    if (onEnableRadio != null) {
                        Button(onClick = onEnableRadio) {
                            Text(enableRadioLabel)
                        }
                    }
                }
                else -> {
                    Button(
                        onClick = if (endpointState.isDiscovering) onStopScan else onStartScan,
                        enabled = endpointState.hardwareAvailability != HardwareAvailability.NOT_SUPPORTED &&
                            endpointState.hardwareAvailability != HardwareAvailability.PENDING_IMPLEMENTATION
                    ) {
                        if (endpointState.isDiscovering) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Stop Scan")
                        } else {
                            Text("Find nearby devices")
                        }
                    }
                    if (endpointState.hardwareAvailability == HardwareAvailability.SUPPORTED_ENABLED &&
                        onSecondaryAction != null &&
                        secondaryActionLabel != null
                    ) {
                        FilledTonalButton(onClick = onSecondaryAction) {
                            Icon(
                                imageVector = Icons.Rounded.Visibility,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(secondaryActionLabel)
                        }
                    }
                }
            }

            if (endpointState.connectionState == TransportConnectionState.CONNECTED ||
                endpointState.connectionState == TransportConnectionState.CONNECTING
            ) {
                OutlinedButton(onClick = onDisconnect) {
                    Text(
                        if (endpointState.connectionState == TransportConnectionState.CONNECTING) {
                            "Cancel"
                        } else {
                            "Disconnect"
                        }
                    )
                }
            }
        }
    }
}

private fun checkLocationEnabled(context: Context): Boolean {
    val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        ?: return true
    return LocationManagerCompat.isLocationEnabled(locationManager)
}

@Composable
private fun DiscoveredDeviceCard(
    device: DiscoveredDevice,
    isConnecting: Boolean,
    isOtherDeviceLocked: Boolean = false,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onPairAndConnect: (() -> Unit)? = null
) {
    VaaniCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = device.name.ifBlank { "Unnamed Device" },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (device.isPairedOrSaved) "Previously paired phone" else "Nearby device",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                StatusBadge(
                    label = if (device.isConnected) "Connected" else device.statusLabel,
                    color = when {
                        device.isConnected -> statusColorFor(TransportConnectionState.CONNECTED)
                        device.isLiveNearby -> StatusSuccess
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            when {
                device.isConnected -> {
                    OutlinedButton(onClick = onDisconnect) {
                        Text("Disconnect")
                    }
                }
                onPairAndConnect != null -> {
                    FilledTonalButton(
                        onClick = onPairAndConnect,
                        enabled = !isConnecting && !isOtherDeviceLocked
                    ) {
                        Text(if (isConnecting) "Pairing..." else "Pair & Connect")
                    }
                }
                else -> {
                    FilledTonalButton(
                        onClick = onConnect,
                        enabled = !isConnecting && !isOtherDeviceLocked
                    ) {
                        Text(if (isConnecting) "Connecting..." else "Connect")
                    }
                }
            }
        }
    }
}
