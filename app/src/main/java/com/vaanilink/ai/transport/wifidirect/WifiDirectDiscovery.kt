package com.vaanilink.ai.transport.wifidirect

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.vaanilink.ai.domain.model.DiscoveredDevice
import com.vaanilink.ai.domain.model.TransportType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Handles Wi-Fi Direct peer discovery, BroadcastReceiver lifecycle, hardware/permission
 * checks, and discovery timing measurements independently of Bluetooth.
 */
class WifiDirectDiscovery(
    private val context: Context,
    private val managerProvider: () -> WifiP2pManager?,
    private val channelProvider: () -> WifiP2pManager.Channel?,
    private val onP2pStateChanged: (enabled: Boolean) -> Unit,
    private val onConnectionInfoAvailable: (WifiP2pInfo) -> Unit,
    private val onThisDeviceUpdated: (WifiP2pDevice?) -> Unit,
    private val onGroupPeerResolved: (peerName: String?, peerAddress: String?) -> Unit = { _, _ -> },
    private val onError: (String) -> Unit
) {
    private val _peers = MutableStateFlow<List<DiscoveredDevice>>(emptyList())
    val peers: StateFlow<List<DiscoveredDevice>> = _peers.asStateFlow()

    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()

    private val _lastDiscoveryTimeMs = MutableStateFlow<Long?>(null)
    val lastDiscoveryTimeMs: StateFlow<Long?> = _lastDiscoveryTimeMs.asStateFlow()

    private var discoveryStartedAtMs: Long? = null
    private var receiverRegistered = false

    private val receiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val manager = managerProvider()
            val channel = channelProvider()
            when (intent?.action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val state = intent.getIntExtra(
                        WifiP2pManager.EXTRA_WIFI_STATE,
                        WifiP2pManager.WIFI_P2P_STATE_DISABLED
                    )
                    val enabled = state == WifiP2pManager.WIFI_P2P_STATE_ENABLED
                    if (!enabled) {
                        _isDiscovering.value = false
                    }
                    onP2pStateChanged(enabled)
                }
                WifiP2pManager.WIFI_P2P_DISCOVERY_CHANGED_ACTION -> {
                    val discoveryState = intent.getIntExtra(
                        WifiP2pManager.EXTRA_DISCOVERY_STATE,
                        WifiP2pManager.WIFI_P2P_DISCOVERY_STOPPED
                    )
                    _isDiscovering.value =
                        discoveryState == WifiP2pManager.WIFI_P2P_DISCOVERY_STARTED
                }
                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    if (manager != null && channel != null && hasDiscoveryPermission()) {
                        try {
                            manager.requestPeers(channel) { peerList ->
                                val list = peerList.deviceList.map { device ->
                                    device.toDomainModel()
                                }
                                if (list.isNotEmpty()) {
                                    discoveryStartedAtMs?.let { startedAt ->
                                        _lastDiscoveryTimeMs.value =
                                            (SystemClock.elapsedRealtime() - startedAt)
                                                .coerceAtLeast(1L)
                                        discoveryStartedAtMs = null
                                    }
                                }
                                _peers.value = list
                            }
                        } catch (se: SecurityException) {
                            onError("Wi-Fi Direct peer permission denied: ${se.message}")
                        }
                    }
                }
                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    if (manager != null && channel != null) {
                        try {
                            manager.requestConnectionInfo(channel) { info ->
                                if (info != null) {
                                    onConnectionInfoAvailable(info)
                                }
                            }
                            if (hasDiscoveryPermission()) {
                                manager.requestGroupInfo(channel) { group ->
                                    if (group == null) {
                                        onGroupPeerResolved(null, null)
                                    } else {
                                        val remotePeer = if (group.isGroupOwner) {
                                            group.clientList.firstOrNull()
                                        } else {
                                            group.owner
                                        }
                                        val name = remotePeer?.deviceName?.takeIf { it.isNotBlank() }
                                        val addr = remotePeer?.deviceAddress
                                        onGroupPeerResolved(name, addr)
                                        if (addr != null) {
                                            markConnectedDevice(addr, connected = true)
                                        }
                                    }
                                }
                            }
                        } catch (se: SecurityException) {
                            onError("Wi-Fi Direct connection info permission denied: ${se.message}")
                        }
                    }
                }
                WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION -> {
                    val thisDevice = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(
                            WifiP2pManager.EXTRA_WIFI_P2P_DEVICE,
                            WifiP2pDevice::class.java
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(WifiP2pManager.EXTRA_WIFI_P2P_DEVICE)
                    }
                    onThisDeviceUpdated(thisDevice)
                }
            }
        }
    }

    fun register() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_DISCOVERY_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
        receiverRegistered = true
    }

    fun unregister() {
        if (!receiverRegistered) return
        runCatching { context.unregisterReceiver(receiver) }
        receiverRegistered = false
    }

    @SuppressLint("MissingPermission")
    fun startDiscovery(): Boolean {
        val manager = managerProvider()
        val channel = channelProvider()
        if (manager == null || channel == null) {
            onError("Wi-Fi Direct service is unavailable on this device.")
            return false
        }
        if (!hasDiscoveryPermission()) {
            onError("Nearby Wi-Fi / Location permissions are required for Wi-Fi Direct discovery.")
            return false
        }

        return try {
            discoveryStartedAtMs = SystemClock.elapsedRealtime()
            _isDiscovering.value = true
            manager.discoverPeers(
                channel,
                object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        // Peers arrive asynchronously via WIFI_P2P_PEERS_CHANGED_ACTION
                    }

                    override fun onFailure(reasonCode: Int) {
                        _isDiscovering.value = false
                        discoveryStartedAtMs = null
                        onError("Wi-Fi Direct peer discovery failed (${reasonLabel(reasonCode)}).")
                    }
                }
            )
            true
        } catch (se: SecurityException) {
            _isDiscovering.value = false
            discoveryStartedAtMs = null
            onError("Wi-Fi Direct scan permission denied: ${se.message}")
            false
        }
    }

    fun stopDiscovery() {
        val manager = managerProvider()
        val channel = channelProvider()
        _isDiscovering.value = false
        if (manager != null && channel != null) {
            runCatching {
                manager.stopPeerDiscovery(channel, null)
            }
        }
    }

    fun clearPeers() {
        _peers.value = emptyList()
    }

    fun markConnectedDevice(address: String?, connected: Boolean) {
        _peers.value = _peers.value.map { peer ->
            if (address != null && peer.address == address) {
                peer.copy(
                    isConnected = connected,
                    statusLabel = if (connected) "Connected" else "Available"
                )
            } else if (connected) {
                peer.copy(
                    isConnected = false,
                    statusLabel = "Available"
                )
            } else {
                peer
            }
        }
    }

    fun hasDiscoveryPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.NEARBY_WIFI_DEVICES
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun WifiP2pDevice.toDomainModel(): DiscoveredDevice {
        val statusText = when (status) {
            WifiP2pDevice.CONNECTED -> "Connected"
            WifiP2pDevice.INVITED -> "Invited"
            WifiP2pDevice.FAILED -> "Failed"
            WifiP2pDevice.AVAILABLE -> "Available"
            WifiP2pDevice.UNAVAILABLE -> "Unavailable"
            else -> "Unknown"
        }
        return DiscoveredDevice(
            id = deviceAddress,
            name = deviceName.ifBlank { "Wi-Fi Peer ($deviceAddress)" },
            address = deviceAddress,
            transport = TransportType.WIFI_DIRECT,
            isLiveNearby = true,
            deviceCategory = "Wi-Fi P2P Peer",
            isConnected = status == WifiP2pDevice.CONNECTED,
            isGroupOwner = isGroupOwner,
            statusLabel = statusText
        )
    }

    companion object {
        fun reasonLabel(reasonCode: Int): String = when (reasonCode) {
            WifiP2pManager.P2P_UNSUPPORTED -> "P2P unsupported by hardware/firmware"
            WifiP2pManager.BUSY -> "Framework busy; retry shortly"
            WifiP2pManager.ERROR -> "Internal Wi-Fi P2P error"
            else -> "Code $reasonCode"
        }
    }
}
