package com.vaanilink.ai.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaanilink.ai.data.repository.TransportRepository
import com.vaanilink.ai.domain.model.DiscoveredDevice
import com.vaanilink.ai.domain.model.TransportEndpointState
import com.vaanilink.ai.domain.model.TransportType
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class DiscoveryUiState(
    val bluetooth: TransportEndpointState,
    val wifiDirect: TransportEndpointState,
    val errorMessage: String?
)

class DiscoveryViewModel(
    private val repository: TransportRepository
) : ViewModel() {

    val uiState: StateFlow<DiscoveryUiState> = combine(
        repository.bluetoothState,
        repository.wifiDirectState,
        repository.lastError
    ) { bt, wifi, err ->
        DiscoveryUiState(
            bluetooth = bt,
            wifiDirect = wifi,
            errorMessage = err
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DiscoveryUiState(
            bluetooth = repository.bluetoothState.value,
            wifiDirect = repository.wifiDirectState.value,
            errorMessage = repository.lastError.value
        )
    )

    fun refreshStates() = repository.refreshAllTransports()
    fun startBluetoothScan() = repository.startBluetoothDiscovery()
    fun stopBluetoothScan() = repository.stopBluetoothDiscovery()
    fun startWifiDirectScan() = repository.startWifiDirectDiscovery()
    fun stopWifiDirectScan() = repository.stopWifiDirectDiscovery()
    fun connect(device: DiscoveredDevice) = repository.connectToDevice(device)
    fun pairAndConnect(device: DiscoveredDevice) = repository.pairAndConnectDevice(device)
    fun disconnect(transport: TransportType) = repository.disconnectTransport(transport)
    fun dismissError() = repository.clearError()
}
