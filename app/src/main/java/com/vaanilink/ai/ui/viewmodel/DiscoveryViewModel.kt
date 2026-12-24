package com.vaanilink.ai.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaanilink.ai.data.repository.TransportRepository
import com.vaanilink.ai.domain.model.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

internal val TransportEndpointState.busy: Boolean
    get() = connectionState == TransportConnectionState.CONNECTING ||
        connectionState == TransportConnectionState.CONNECTED

internal val TransportEndpointState.ready: Boolean
    get() = !busy && hardwareAvailability == HardwareAvailability.SUPPORTED_ENABLED

data class ScanSession(
    val number: Int = 0,
    val bluetooth: Boolean = false,
    val wifi: Boolean = false,
    val stopped: Boolean = false
)

data class DiscoveryUiState(
    val bluetooth: TransportEndpointState,
    val wifiDirect: TransportEndpointState,
    val errorMessage: String?,
    val session: ScanSession = ScanSession()
) {
    val scanning = !session.stopped && ((session.bluetooth && bluetooth.isDiscovering) ||
        (session.wifi && wifiDirect.isDiscovering))
    val results = buildList {
        if (session.bluetooth) addAll(bluetooth.discoveredDevices)
        if (session.wifi) addAll(wifiDirect.discoveredDevices)
    }.filter { it.isLiveNearby && it.address.isNotBlank() }
        .distinctBy { it.transport to it.address }
    val status: String get() = when {
        scanning -> "Scanning for nearby devices..."
        session.number == 0 -> "Ready to discover nearby devices"
        session.stopped -> "Scanning stopped"
        errorMessage != null && results.isEmpty() -> "Scan interrupted"
        else -> "Device discovery completed"
    }
}

class DiscoveryViewModel(private val repository: TransportRepository) : ViewModel() {
    private val session = MutableStateFlow(ScanSession())
    private var deadline: Job? = null
    val uiState = combine(repository.bluetoothState, repository.wifiDirectState,
        repository.lastError, session, ::DiscoveryUiState
    ).stateIn(viewModelScope, SharingStarted.Eagerly, DiscoveryUiState(
        repository.bluetoothState.value, repository.wifiDirectState.value, repository.lastError.value
    ))

    fun refreshStates() = repository.refreshAllTransports()

    fun scan(bluetooth: Boolean, wifi: Boolean) {
        if (uiState.value.scanning) return
        val bt = bluetooth && repository.bluetoothState.value.ready
        val p2p = wifi && repository.wifiDirectState.value.ready
        if (!bt && !p2p) return
        deadline?.cancel()
        repository.startNearbyDiscovery(bt, p2p)
        session.value = ScanSession(session.value.number + 1, bt, p2p)
        // Android may keep P2P discovery active for minutes without a finish event.
        deadline = viewModelScope.launch {
            delay(25_000)
            stopRadios()
        }
    }

    private fun stopRadios() {
        if (session.value.bluetooth) repository.stopBluetoothDiscovery()
        if (session.value.wifi) repository.stopWifiDirectDiscovery()
    }

    fun stopScan() {
        deadline?.cancel()
        if (uiState.value.scanning) session.value = session.value.copy(stopped = true)
        stopRadios()
    }

    fun connect(device: DiscoveredDevice) {
        deadline?.cancel()
        // P2P negotiation takes ownership of discovery. Stopping it first can flush the selected peer.
        if (device.transport == TransportType.WIFI_DIRECT) {
            repository.stopBluetoothDiscovery()
            session.value = session.value.copy(stopped = true)
        } else stopScan()
        if (device.transport == TransportType.BLUETOOTH_CLASSIC && !device.isPairedOrSaved)
            repository.pairAndConnectDevice(device)
        else repository.connectToDevice(device)
    }

    fun disconnect(transport: TransportType) = repository.disconnectTransport(transport)
    fun openChat(recipient: String) = repository.openChat(recipient)
    fun dismissError() = repository.clearError()
    override fun onCleared() = stopScan()
}
