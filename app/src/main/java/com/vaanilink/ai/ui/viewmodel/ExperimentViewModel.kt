package com.vaanilink.ai.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaanilink.ai.data.local.entity.ExperimentEntity
import com.vaanilink.ai.data.repository.TransportRepository
import com.vaanilink.ai.domain.model.ConnectedPeerOption
import com.vaanilink.ai.domain.model.ExperimentConfiguration
import com.vaanilink.ai.domain.model.ExperimentMode
import com.vaanilink.ai.domain.model.ExperimentTrialRecord
import com.vaanilink.ai.domain.model.TransportConnectionState
import com.vaanilink.ai.domain.model.TransportType
import com.vaanilink.ai.experiment.ExperimentManager
import com.vaanilink.ai.experiment.ExperimentRunStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

data class ExperimentUiState(
    val config: ExperimentConfiguration,
    val connectedPeers: List<ConnectedPeerOption>,
    val runStatus: ExperimentRunStatus,
    val summaries: List<ExperimentEntity>,
    val trials: List<ExperimentTrialRecord>,
    val exportStatusMessage: String?
)

class ExperimentViewModel(
    private val repository: TransportRepository,
    private val exportDirectoryProvider: (() -> File)? = null
) : ViewModel() {

    private val _exportMessage = MutableStateFlow<String?>(null)

    private val connectedPeersFlow = combine(
        repository.bluetoothState,
        repository.wifiDirectState
    ) { bt, wifi ->
        buildList {
            if (bt.connectionState == TransportConnectionState.CONNECTED) {
                add(
                    ConnectedPeerOption(
                        name = bt.connectedDeviceName ?: "Bluetooth Peer",
                        address = bt.connectedDeviceAddress ?: "bt-peer",
                        transport = TransportType.BLUETOOTH_CLASSIC
                    )
                )
            }
            if (wifi.connectionState == TransportConnectionState.CONNECTED) {
                add(
                    ConnectedPeerOption(
                        name = wifi.connectedDeviceName ?: "Wi-Fi Direct Peer",
                        address = wifi.connectedDeviceAddress ?: "wifi-peer",
                        transport = TransportType.WIFI_DIRECT
                    )
                )
            }
        }
    }

    val uiState: StateFlow<ExperimentUiState> = combine(
        repository.experimentConfig,
        connectedPeersFlow,
        repository.experimentRunStatus,
        repository.experimentSummaries,
        repository.experimentTrials,
        _exportMessage
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        ExperimentUiState(
            config = values[0] as ExperimentConfiguration,
            connectedPeers = values[1] as List<ConnectedPeerOption>,
            runStatus = values[2] as ExperimentRunStatus,
            summaries = values[3] as List<ExperimentEntity>,
            trials = values[4] as List<ExperimentTrialRecord>,
            exportStatusMessage = values[5] as String?
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ExperimentUiState(
            config = repository.experimentConfig.value,
            connectedPeers = emptyList(),
            runStatus = repository.experimentRunStatus.value,
            summaries = emptyList(),
            trials = emptyList(),
            exportStatusMessage = null
        )
    )

    fun updateExperimentId(id: String) {
        repository.updateExperimentConfig(uiState.value.config.copy(experimentId = id))
    }

    fun generateNewExperimentId() {
        repository.updateExperimentConfig(
            uiState.value.config.copy(experimentId = ExperimentManager.defaultExperimentId())
        )
    }

    fun updateMode(mode: ExperimentMode) {
        repository.updateExperimentConfig(uiState.value.config.copy(mode = mode))
    }

    fun selectPeer(peer: ConnectedPeerOption?) {
        repository.updateExperimentConfig(
            uiState.value.config.copy(
                selectedPeerAddress = peer?.address,
                selectedPeerName = peer?.name
            )
        )
    }

    fun updatePayloadBytes(bytes: Int) {
        repository.updateExperimentConfig(uiState.value.config.copy(payloadBytes = bytes))
    }

    fun updateTrialCount(count: Int) {
        repository.updateExperimentConfig(uiState.value.config.copy(trialCount = count))
    }

    fun updateMaxDurationSeconds(seconds: Int?) {
        repository.updateExperimentConfig(uiState.value.config.copy(maxDurationSeconds = seconds))
    }

    fun startExperiment() {
        _exportMessage.value = null
        repository.startExperiment()
    }

    fun stopExperiment() {
        repository.stopExperiment()
    }

    fun exportDatasetCsv() {
        val dir = exportDirectoryProvider?.invoke()
        if (dir == null) {
            _exportMessage.value = "Export directory unavailable."
            return
        }
        viewModelScope.launch {
            val result = repository.exportExperimentDatasetCsv(dir)
            _exportMessage.value = if (result == null) {
                "No recorded experiment trials available to export yet."
            } else {
                "Exported ${result.rowCount} ML dataset rows to:\n${result.mlDatasetFile.absolutePath}\nAudit log: ${result.trialsAuditFile.name}"
            }
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearExperimentHistory()
            _exportMessage.value = "Cleared saved experiment runs and dataset trials."
        }
    }
}
