package com.vaanilink.ai.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaanilink.ai.data.repository.TransportRepository
import com.vaanilink.ai.domain.model.MlEngineState
import com.vaanilink.ai.domain.model.TransportEndpointState
import com.vaanilink.ai.domain.model.TransportType
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class DashboardUiState(
    val bluetooth: TransportEndpointState,
    val wifiDirect: TransportEndpointState,
    val activeTransport: TransportType,
    val nearbyDeviceCount: Int,
    val mlEngineState: MlEngineState
)

class DashboardViewModel(
    private val repository: TransportRepository
) : ViewModel() {

    val uiState: StateFlow<DashboardUiState> = combine(
        repository.bluetoothState,
        repository.wifiDirectState,
        repository.activeTransport,
        repository.mlEngineState
    ) { bt, wifi, active, ml ->
        DashboardUiState(
            bluetooth = bt,
            wifiDirect = wifi,
            activeTransport = active,
            nearbyDeviceCount = bt.discoveredDevices.size + wifi.discoveredDevices.size,
            mlEngineState = ml
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DashboardUiState(
            bluetooth = repository.bluetoothState.value,
            wifiDirect = repository.wifiDirectState.value,
            activeTransport = repository.activeTransport.value,
            nearbyDeviceCount = 0,
            mlEngineState = repository.mlEngineState.value
        )
    )

    val recentChats = combine(repository.messages, repository.bluetoothState, repository.wifiDirectState) { messages, bt, wifi ->
        conversations(messages, listOf(bt, wifi)).filter { it.latest != null }.take(3)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun openChat(id: String?) = repository.openChat(id)

    fun refresh() = repository.refreshAllTransports()
}
