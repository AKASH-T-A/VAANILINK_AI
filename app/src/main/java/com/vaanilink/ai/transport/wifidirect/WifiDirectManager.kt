package com.vaanilink.ai.transport.wifidirect

import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Looper
import com.vaanilink.ai.domain.model.DiscoveredDevice
import com.vaanilink.ai.domain.model.HardwareAvailability
import com.vaanilink.ai.domain.model.LinkMetricsSnapshot
import com.vaanilink.ai.domain.model.TransportConnectionState
import com.vaanilink.ai.domain.model.TransportEndpointState
import com.vaanilink.ai.domain.model.TransportType
import com.vaanilink.ai.transport.PeerTransportManager
import com.vaanilink.ai.transport.TransportEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Coordinates Wi-Fi Direct hardware/API checks, WifiP2pManager & Channel lifecycle,
 * peer discovery, group formation, Group Owner vs Client TCP sockets, and messaging.
 */
class WifiDirectManager(
    private val context: Context
) : PeerTransportManager {

    override val transportType: TransportType = TransportType.WIFI_DIRECT

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val wifiP2pManager: WifiP2pManager? =
        context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private val wifiManager: WifiManager? =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private var channel: WifiP2pManager.Channel? = null
    private var localDeviceName: String = Build.MODEL ?: "Android Peer"
    private var pendingPeerName: String? = null
    private var resolvedGroupPeerName: String? = null
    private var resolvedGroupPeerAddress: String? = null
    private var groupFormed = false

    private val _state = MutableStateFlow(
        TransportEndpointState(transport = TransportType.WIFI_DIRECT)
    )
    override val state: StateFlow<TransportEndpointState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<TransportEvent>(extraBufferCapacity = 64)
    override val events: Flow<TransportEvent> = _events.asSharedFlow()

    private val discovery = WifiDirectDiscovery(
        context = context,
        managerProvider = { wifiP2pManager },
        channelProvider = { channel },
        onP2pStateChanged = { enabled ->
            if (!enabled) handleGroupDisconnected("Wi-Fi Direct disabled on device.")
            refreshState()
        },
        onConnectionInfoAvailable = { info ->
            handleConnectionInfo(info)
        },
        onThisDeviceUpdated = { device ->
            updateLocalDeviceInfo(device)
        },
        onGroupPeerResolved = { peerName, peerAddress ->
            resolvedGroupPeerName = peerName
            resolvedGroupPeerAddress = peerAddress
            if (peerName != null && _state.value.connectionState == TransportConnectionState.CONNECTED) {
                _state.update { current ->
                    current.copy(
                        connectedDeviceName = peerName,
                        connectedDeviceAddress = peerAddress ?: current.connectedDeviceAddress,
                        discoveredDevices = current.discoveredDevices.map {
                            it.copy(isConnected = it.address == peerAddress)
                        },
                        statusMessage = "Connected to $peerName (${current.roleLabel ?: "Wi-Fi Direct"})"
                    )
                }
            }
        },
        onError = { msg ->
            scope.launch {
                _events.emit(TransportEvent.ErrorOccurred(TransportType.WIFI_DIRECT, msg))
            }
            _state.update { it.copy(statusMessage = msg) }
        }
    )

    private val messageService = WifiDirectMessageService(
        scope = scope,
        localDeviceNameProvider = { localDeviceName },
        onEvent = { event -> _events.emit(event) },
        onDisconnected = { reason ->
            handleGroupDisconnected(reason)
        }
    )

    private val connection = WifiDirectConnection(
        scope = scope,
        managerProvider = { wifiP2pManager },
        channelProvider = { channel },
        hasDiscoveryPermission = discovery::hasDiscoveryPermission,
        onConnecting = { peerName ->
            pendingPeerName = peerName
            _state.update {
                it.copy(
                    connectionState = TransportConnectionState.CONNECTING,
                    statusMessage = "Negotiating Wi-Fi Direct group with $peerName..."
                )
            }
        },
        onSocketEstablished = { socket, roleLabel, peerAddress, connectionTimeMs ->
            val connectedPeer = resolvedGroupPeerName
                ?: pendingPeerName
                ?: peerAddress
            val resolvedMacOrIp = resolvedGroupPeerAddress ?: peerAddress
            val session = java.util.UUID.randomUUID().toString()
            messageService.attachSocket(socket, session)
            _state.update { current ->
                current.copy(
                    connectionState = TransportConnectionState.CONNECTED,
                    isDiscovering = false,
                    connectedDeviceName = connectedPeer,
                    connectedDeviceAddress = resolvedMacOrIp,
                    discoveredDevices = current.discoveredDevices.map {
                        it.copy(isConnected = it.address == resolvedMacOrIp)
                    },
                    roleLabel = roleLabel,
                    sessionId = session,
                    peerId = null,
                    statusMessage = "Connected to $connectedPeer ($roleLabel)",
                    metrics = current.metrics.copy(
                        isAvailable = true,
                        discoveryTimeMs = discovery.lastDiscoveryTimeMs.value,
                        connectionTimeMs = connectionTimeMs,
                        statusNote = "Connected ($roleLabel) in $connectionTimeMs ms"
                    )
                )
            }
        },
        onError = { msg ->
            scope.launch {
                _events.emit(TransportEvent.ErrorOccurred(TransportType.WIFI_DIRECT, msg))
            }
            _state.update {
                it.copy(
                    connectionState = TransportConnectionState.ERROR,
                    statusMessage = msg
                )
            }
        }
    )

    init {
        initializeChannel()
        discovery.register()
        observeDiscoveryFlows()
        refreshState()
    }

    private fun initializeChannel() {
        val manager = wifiP2pManager ?: return
        if (!hasWifiDirectHardware()) return
        channel = runCatching {
            manager.initialize(context, Looper.getMainLooper()) {
                channel = null
                handleGroupDisconnected("Wi-Fi Direct framework channel lost. Reinitializing...")
                initializeChannel()
            }
        }.getOrNull()
    }

    private fun observeDiscoveryFlows() {
        scope.launch {
            discovery.peers.collect { peers ->
                _state.update { current ->
                    current.copy(discoveredDevices = peers.map { peer ->
                        val linked = current.connectionState == TransportConnectionState.CONNECTED &&
                            peer.address == current.connectedDeviceAddress
                        peer.copy(isConnected = linked)
                    })
                }
            }
        }
        scope.launch {
            discovery.isDiscovering.collect { scanning ->
                _state.update { current ->
                    val nextConnState = when {
                        current.connectionState == TransportConnectionState.CONNECTED ||
                            current.connectionState == TransportConnectionState.CONNECTING ->
                            current.connectionState
                        scanning -> TransportConnectionState.DISCOVERING
                        current.hardwareAvailability == HardwareAvailability.SUPPORTED_ENABLED ->
                            TransportConnectionState.DISCONNECTED
                        else -> current.connectionState
                    }
                    current.copy(
                        isDiscovering = scanning,
                        connectionState = nextConnState
                    )
                }
            }
        }
        scope.launch {
            discovery.lastDiscoveryTimeMs.collect { discoveryTime ->
                if (discoveryTime != null) {
                    _state.update { current ->
                        current.copy(
                            metrics = current.metrics.copy(
                                isAvailable = true,
                                discoveryTimeMs = discoveryTime
                            )
                        )
                    }
                }
            }
        }
    }

    override fun refreshState() {
        if (channel == null && wifiP2pManager != null && hasWifiDirectHardware()) {
            initializeChannel()
        }
        val wifiEnabled = wifiManager?.isWifiEnabled ?: true
        val availability = when {
            !hasWifiDirectHardware() || wifiP2pManager == null -> HardwareAvailability.NOT_SUPPORTED
            channel == null -> HardwareAvailability.NOT_SUPPORTED
            !discovery.hasDiscoveryPermission() -> HardwareAvailability.PERMISSION_REQUIRED
            wifiEnabled -> HardwareAvailability.SUPPORTED_ENABLED
            else -> HardwareAvailability.SUPPORTED_DISABLED
        }
        if (availability == HardwareAvailability.SUPPORTED_ENABLED) {
            runCatching {
                wifiP2pManager?.requestConnectionInfo(channel) { info ->
                    if (info != null && info.groupFormed) {
                        handleConnectionInfo(info)
                    }
                }
            }
        }

        _state.update { current ->
            val nextConnection = when {
                availability != HardwareAvailability.SUPPORTED_ENABLED ->
                    TransportConnectionState.UNAVAILABLE
                current.connectionState == TransportConnectionState.CONNECTED ||
                    current.connectionState == TransportConnectionState.CONNECTING ->
                    current.connectionState
                current.isDiscovering -> TransportConnectionState.DISCOVERING
                else -> TransportConnectionState.DISCONNECTED
            }
            val msg = when (availability) {
                HardwareAvailability.NOT_SUPPORTED ->
                    "Wi-Fi Direct hardware or P2P channel is not supported on this device."
                HardwareAvailability.PERMISSION_REQUIRED ->
                    "Grant Nearby Wi-Fi / Location permission to discover Wi-Fi Direct peers."
                HardwareAvailability.SUPPORTED_DISABLED ->
                    "Wi-Fi is disabled. Enable Wi-Fi to use Wi-Fi Direct peer discovery."
                HardwareAvailability.SUPPORTED_ENABLED ->
                    if (nextConnection == TransportConnectionState.CONNECTED ||
                        nextConnection == TransportConnectionState.CONNECTING) {
                        current.statusMessage
                    } else {
                        "Wi-Fi Direct ready. Tap Scan Peers to discover nearby devices."
                    }
                else -> current.statusMessage
            }
            current.copy(
                hardwareAvailability = availability,
                connectionState = nextConnection,
                statusMessage = msg
            )
        }
    }

    override fun startDiscovery() {
        refreshState()
        discovery.startDiscovery()
    }

    override fun stopDiscovery() {
        discovery.stopDiscovery()
    }

    override fun connect(device: DiscoveredDevice) {
        val current = _state.value
        if (current.connectionState == TransportConnectionState.CONNECTING) {
            scope.launch {
                _events.emit(
                    TransportEvent.ErrorOccurred(
                        TransportType.WIFI_DIRECT,
                        "Already connecting to a single Wi-Fi Direct peer. Cancel or wait first."
                    )
                )
            }
            return
        }
        if (current.connectionState == TransportConnectionState.CONNECTED &&
            current.connectedDeviceAddress != device.address
        ) {
            scope.launch {
                _events.emit(
                    TransportEvent.ErrorOccurred(
                        TransportType.WIFI_DIRECT,
                        "Already connected to ${current.connectedDeviceName ?: "a peer"}. Disconnect first to connect another Wi-Fi Direct peer."
                    )
                )
            }
            return
        }
        // Let Android stop discovery during negotiation. Explicitly stopping here
        // can flush the peer list before connect() resolves the selected device.
        connection.connectToPeer(device.address, device.name)
    }

    override fun disconnect() {
        connection.disconnectP2pGroup()
        handleGroupDisconnected("Disconnected from Wi-Fi Direct group.")
    }

    override fun identifyPeer(session: String, id: String) {
        _state.update { current ->
            if (current.sessionId == session && current.peerId == null) current.copy(peerId = id)
            else current
        }
    }

    override suspend fun sendOnSession(key: String, frame: String) = messageService.sendOnSession(key, frame)

    override suspend fun sendEncodedFrame(encodedFrame: String): Boolean {
        if (_state.value.connectionState != TransportConnectionState.CONNECTED) {
            return false
        }
        return messageService.sendEncodedFrame(encodedFrame)
    }

    override suspend fun sendTextMessage(messageId: String, text: String): Boolean {
        if (_state.value.connectionState != TransportConnectionState.CONNECTED) {
            return false
        }
        return messageService.sendTextMessage(messageId, text)
    }

    override fun recordAckTelemetry(latencyMs: Long, throughputKbps: Double) {
        _state.update { current ->
            current.copy(
                metrics = current.metrics.copy(
                    isAvailable = true,
                    latencyMs = latencyMs,
                    throughputKbps = throughputKbps,
                    statusNote = "Live Wi-Fi Direct ACK telemetry measured"
                )
            )
        }
    }

    override fun release() {
        messageService.detach()
        connection.closeSocketsOnly()
        discovery.stopDiscovery()
        discovery.unregister()
        scope.cancel()
    }

    private fun handleConnectionInfo(info: WifiP2pInfo) {
        if (info.groupFormed) {
            groupFormed = true
            connection.handleConnectionInfo(info)
        } else if (groupFormed) {
            // A negative snapshot during invitation is normal. Keep the negotiation timer alive.
            handleGroupDisconnected("Wi-Fi Direct group dissolved.")
        }
    }

    private fun handleGroupDisconnected(reason: String) {
        scope.launch {
            groupFormed = false
            pendingPeerName = null
            resolvedGroupPeerName = null
            resolvedGroupPeerAddress = null
            discovery.clearPeers()
            messageService.detach()
            connection.closeSocketsOnly()
            _state.update { current ->
                current.copy(
                    connectionState = if (current.hardwareAvailability == HardwareAvailability.SUPPORTED_ENABLED) {
                        TransportConnectionState.DISCONNECTED
                    } else {
                        TransportConnectionState.UNAVAILABLE
                    },
                    connectedDeviceName = null,
                    connectedDeviceAddress = null,
                    discoveredDevices = current.discoveredDevices.map { it.copy(isConnected = false) },
                    sessionId = null,
                    peerId = null,
                    roleLabel = null,
                    statusMessage = reason,
                    metrics = LinkMetricsSnapshot(
                        transport = TransportType.WIFI_DIRECT,
                        isAvailable = discovery.lastDiscoveryTimeMs.value != null,
                        discoveryTimeMs = discovery.lastDiscoveryTimeMs.value,
                        statusNote = reason
                    )
                )
            }
        }
    }

    private fun updateLocalDeviceInfo(device: WifiP2pDevice?) {
        val name = device?.deviceName?.takeIf { it.isNotBlank() }
        if (name != null) {
            localDeviceName = name
        }
    }

    private fun hasWifiDirectHardware(): Boolean {
        return context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)
    }
}
