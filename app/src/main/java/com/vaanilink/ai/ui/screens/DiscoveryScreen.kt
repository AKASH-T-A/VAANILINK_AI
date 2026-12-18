package com.vaanilink.ai.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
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
import com.vaanilink.ai.ui.viewmodel.DiscoveryViewModel

@Composable
fun DiscoveryScreen(
    viewModel: DiscoveryViewModel,
    onRequestPermissions: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.refreshStates()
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
                    title = "Device Discovery",
                    subtitle = "Independent Bluetooth Classic & Wi-Fi Direct peer scanning",
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { viewModel.refreshStates() }) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh adapters"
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
                            color = StatusError,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { viewModel.dismissError() }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss error",
                                tint = StatusError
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
                onRequestPermissions = onRequestPermissions
            )
        }

        if (state.bluetooth.discoveredDevices.isEmpty()) {
            item {
                UnavailableStateBanner(
                    title = "No Bluetooth Devices Discovered",
                    description = state.bluetooth.statusMessage,
                    icon = Icons.Rounded.Bluetooth
                )
            }
        } else {
            items(
                items = state.bluetooth.discoveredDevices,
                key = { "bt_${it.id}" }
            ) { device ->
                DiscoveredDeviceCard(
                    device = device,
                    isConnecting = state.bluetooth.connectionState == TransportConnectionState.CONNECTING,
                    onConnect = { viewModel.connect(device) },
                    onDisconnect = { viewModel.disconnect(TransportType.BLUETOOTH_CLASSIC) }
                )
            }
        }

        // Wi-Fi Direct Section
        item {
            Spacer(modifier = Modifier.height(4.dp))
            TransportSectionHeader(
                title = "Wi-Fi Direct Peers",
                icon = Icons.Rounded.Wifi,
                endpointState = state.wifiDirect,
                onStartScan = { viewModel.startWifiDirectScan() },
                onStopScan = { viewModel.stopWifiDirectScan() },
                onDisconnect = { viewModel.disconnect(TransportType.WIFI_DIRECT) },
                onRequestPermissions = onRequestPermissions
            )
        }

        if (state.wifiDirect.discoveredDevices.isEmpty()) {
            item {
                UnavailableStateBanner(
                    title = "No Wi-Fi Direct Peers Discovered",
                    description = state.wifiDirect.statusMessage,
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
                    onConnect = { viewModel.connect(device) },
                    onDisconnect = { viewModel.disconnect(TransportType.WIFI_DIRECT) }
                )
            }
        }
    }
}

@Composable
private fun TransportSectionHeader(
    title: String,
    icon: ImageVector,
    endpointState: TransportEndpointState,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onDisconnect: () -> Unit,
    onRequestPermissions: () -> Unit
) {
    VaaniCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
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
                append("Hardware: ${endpointState.hardwareAvailability.label}")
                endpointState.roleLabel?.let { append(" • Role: $it") }
                endpointState.connectedDeviceName?.let { append(" • Peer: $it") }
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (endpointState.hardwareAvailability == HardwareAvailability.PERMISSION_REQUIRED) {
                Button(onClick = onRequestPermissions) {
                    Text("Grant Permissions")
                }
            } else {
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
                        Text("Scan Peers")
                    }
                }
            }

            if (endpointState.connectionState == TransportConnectionState.CONNECTED ||
                endpointState.connectionState == TransportConnectionState.CONNECTING
            ) {
                OutlinedButton(onClick = onDisconnect) {
                    Text("Disconnect")
                }
            }
        }
    }
}

@Composable
private fun DiscoveredDeviceCard(
    device: DiscoveredDevice,
    isConnecting: Boolean,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit
) {
    VaaniCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = device.name.ifBlank { "Unnamed Device" },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = buildString {
                        append(device.address)
                        if (device.isPairedOrSaved) append(" • Paired")
                        if (device.isGroupOwner == true) append(" • Group Owner")
                        device.rssiDbm?.let { append(" • $it dBm") }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                StatusBadge(
                    label = if (device.isConnected) "Connected" else device.statusLabel,
                    color = if (device.isConnected) {
                        statusColorFor(TransportConnectionState.CONNECTED)
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            if (device.isConnected) {
                OutlinedButton(onClick = onDisconnect) {
                    Text("Disconnect")
                }
            } else {
                FilledTonalButton(
                    onClick = onConnect,
                    enabled = !isConnecting
                ) {
                    Text(if (isConnecting) "Connecting..." else "Connect")
                }
            }
        }
    }
}
