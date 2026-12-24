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
    private var scanGeneration = 0L
    private var accepted = false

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
                    if (!_isDiscovering.value || !accepted) return
                    if (discoveryState == WifiP2pManager.WIFI_P2P_DISCOVERY_STARTED) {
                        refreshPeers()
                    } else {
                        _isDiscovering.value = false
                        discoveryStartedAtMs = null
                    }
                }
                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    refreshPeers()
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

    @SuppressLint("MissingPermission")
    private fun refreshPeers() {
        if (!_isDiscovering.value || !accepted) return
        val generation = scanGeneration
        val manager = managerProvider()
        val channel = channelProvider()
        if (manager != null && channel != null && hasDiscoveryPermission()) {
            try {
                manager.requestPeers(channel) { peerList ->
                    if (generation != scanGeneration || !_isDiscovering.value) return@requestPeers
                    val list = peerList.deviceList.filter {
                        !it.deviceAddress.isNullOrBlank() && it.status != WifiP2pDevice.UNAVAILABLE
                    }.map { device ->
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
            val generation = ++scanGeneration
            accepted = false
            clearPeers()
            discoveryStartedAtMs = SystemClock.elapsedRealtime()
            _isDiscovering.value = true
            manager.discoverPeers(
                channel,
                object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        if (generation != scanGeneration || !_isDiscovering.value) return
                        accepted = true
                        refreshPeers()
                    }

                    override fun onFailure(reasonCode: Int) {
                        if (generation != scanGeneration || !_isDiscovering.value) return
                        _isDiscovering.value = false
                        discoveryStartedAtMs = null
                        onError("Wi-Fi Direct scan failed (${reasonLabel(reasonCode)}). " +
                            "Turn off Mobile Hotspot, keep Wi-Fi and Location on, then scan on both phones.")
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
        scanGeneration++
        accepted = false
        discoveryStartedAtMs = null
        if (!_isDiscovering.value) return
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
            WifiP2pDevice.CONNECTED -> "Wi-Fi group joined"
            WifiP2pDevice.INVITED -> "Invited"
            WifiP2pDevice.FAILED -> "Failed"
            WifiP2pDevice.AVAILABLE -> "Available"
            WifiP2pDevice.UNAVAILABLE -> "Unavailable"
            else -> "Unknown"
        }
        return DiscoveredDevice(
            id = deviceAddress,
            name = deviceName.orEmpty().ifBlank { "Wi-Fi Peer ($deviceAddress)" },
            address = deviceAddress,
            transport = TransportType.WIFI_DIRECT,
            isLiveNearby = true,
            deviceCategory = "Wi-Fi P2P Peer",
            isConnected = false,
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
