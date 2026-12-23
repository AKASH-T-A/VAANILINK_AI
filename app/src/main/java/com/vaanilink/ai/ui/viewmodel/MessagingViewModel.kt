package com.vaanilink.ai.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaanilink.ai.adaptive.AdaptiveSelectionResult
import com.vaanilink.ai.adaptive.RecoveryRecord
import com.vaanilink.ai.data.repository.TransportRepository
import com.vaanilink.ai.domain.model.ChatMessage
import com.vaanilink.ai.domain.model.CommunicationMode
import com.vaanilink.ai.domain.model.TransportConnectionState
import com.vaanilink.ai.domain.model.TransportType
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class MessagingUiState(
    val messages: List<ChatMessage>,
    val communicationMode: CommunicationMode,
    val activeSelection: AdaptiveSelectionResult,
    val activeTransport: TransportType,
    val activePeerName: String?,
    val bluetoothConnected: Boolean,
    val wifiDirectConnected: Boolean,
    val latestRecovery: RecoveryRecord?,
    val errorMessage: String?
)

class MessagingViewModel(
    private val repository: TransportRepository
) : ViewModel() {

    val uiState: StateFlow<MessagingUiState> = combine(
        repository.messages,
        repository.communicationMode,
        repository.currentAdaptiveSelection,
        repository.bluetoothState,
        repository.wifiDirectState,
        repository.recoveryHistory,
        repository.lastError
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val messages = values[0] as List<ChatMessage>
        val mode = values[1] as CommunicationMode
        val selection = values[2] as AdaptiveSelectionResult
        val bt = values[3] as com.vaanilink.ai.domain.model.TransportEndpointState
        val wifi = values[4] as com.vaanilink.ai.domain.model.TransportEndpointState
        @Suppress("UNCHECKED_CAST")
        val recoveries = values[5] as List<RecoveryRecord>
        val err = values[6] as String?

        val btConnected = bt.connectionState == TransportConnectionState.CONNECTED
        val wifiConnected = wifi.connectionState == TransportConnectionState.CONNECTED
        val active = selection.selectedTransport
        val peerName = when (active) {
            TransportType.BLUETOOTH_CLASSIC -> bt.connectedDeviceName
            TransportType.WIFI_DIRECT -> wifi.connectedDeviceName
            TransportType.NONE -> null
        }

        MessagingUiState(
            messages = messages,
            communicationMode = mode,
            activeSelection = selection,
            activeTransport = active,
            activePeerName = peerName,
            bluetoothConnected = btConnected,
            wifiDirectConnected = wifiConnected,
            latestRecovery = recoveries.firstOrNull(),
            errorMessage = err
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MessagingUiState(
            messages = emptyList(),
            communicationMode = repository.communicationMode.value,
            activeSelection = repository.currentAdaptiveSelection.value,
            activeTransport = repository.activeTransport.value,
            activePeerName = null,
            bluetoothConnected = false,
            wifiDirectConnected = false,
            latestRecovery = null,
            errorMessage = null
        )
    )

    fun setCommunicationMode(mode: CommunicationMode) = repository.setCommunicationMode(mode)
    fun sendMessage(text: String): Boolean = repository.sendMessage(text)
    fun retryMessage(messageId: String) = repository.retryMessage(messageId)
    fun selectTransport(transport: TransportType) = repository.selectActiveTransport(transport)
    fun dismissError() = repository.clearError()
}
