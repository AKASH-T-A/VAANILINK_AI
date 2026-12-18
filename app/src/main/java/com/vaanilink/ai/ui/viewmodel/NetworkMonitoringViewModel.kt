package com.vaanilink.ai.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaanilink.ai.data.local.entity.NetworkMeasurementEntity
import com.vaanilink.ai.data.local.entity.TransmissionHistoryEntity
import com.vaanilink.ai.data.repository.TelemetryRepository
import com.vaanilink.ai.data.repository.TransportRepository
import com.vaanilink.ai.domain.model.HardwareAvailability
import com.vaanilink.ai.domain.model.LinkMetricsSnapshot
import com.vaanilink.ai.domain.model.TransportConnectionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

data class NetworkMonitoringUiState(
    val bluetoothMetrics: LinkMetricsSnapshot,
    val wifiDirectMetrics: LinkMetricsSnapshot,
    val bluetoothAvailable: Boolean,
    val wifiDirectAvailable: Boolean,
    val bluetoothState: TransportConnectionState,
    val wifiDirectState: TransportConnectionState,
    val recentMeasurements: List<NetworkMeasurementEntity>,
    val recentTransmissions: List<TransmissionHistoryEntity>,
    val exportStatusMessage: String?
)

class NetworkMonitoringViewModel(
    repository: TransportRepository,
    private val telemetryRepository: TelemetryRepository? = null,
    private val exportDirectoryProvider: (() -> File)? = null
) : ViewModel() {

    private val _exportStatus = MutableStateFlow<String?>(null)

    val uiState: StateFlow<NetworkMonitoringUiState> = combine(
        repository.bluetoothState,
        repository.wifiDirectState,
        repository.recentMeasurements,
        repository.recentTransmissions,
        _exportStatus
    ) { bt, wifi, measurements, transmissions, exportStatus ->
        NetworkMonitoringUiState(
            bluetoothMetrics = bt.metrics,
            wifiDirectMetrics = wifi.metrics,
            bluetoothAvailable = bt.hardwareAvailability == HardwareAvailability.SUPPORTED_ENABLED,
            wifiDirectAvailable = wifi.hardwareAvailability == HardwareAvailability.SUPPORTED_ENABLED,
            bluetoothState = bt.connectionState,
            wifiDirectState = wifi.connectionState,
            recentMeasurements = measurements,
            recentTransmissions = transmissions,
            exportStatusMessage = exportStatus
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = NetworkMonitoringUiState(
            bluetoothMetrics = repository.bluetoothState.value.metrics,
            wifiDirectMetrics = repository.wifiDirectState.value.metrics,
            bluetoothAvailable = repository.bluetoothState.value.hardwareAvailability ==
                HardwareAvailability.SUPPORTED_ENABLED,
            wifiDirectAvailable = repository.wifiDirectState.value.hardwareAvailability ==
                HardwareAvailability.SUPPORTED_ENABLED,
            bluetoothState = repository.bluetoothState.value.connectionState,
            wifiDirectState = repository.wifiDirectState.value.connectionState,
            recentMeasurements = emptyList(),
            recentTransmissions = emptyList(),
            exportStatusMessage = null
        )
    )

    fun exportMeasurementsCsv() {
        val telemetry = telemetryRepository
        val dir = exportDirectoryProvider?.invoke()
        if (telemetry == null || dir == null) {
            _exportStatus.value = "Telemetry storage is not available."
            return
        }
        viewModelScope.launch {
            val result = telemetry.exportCsv(dir)
            _exportStatus.value = if (result == null) {
                "No persisted measurements or transmissions available to export yet."
            } else {
                "Exported ${result.measurementRows} snapshots & ${result.transmissionRows} transmissions to:\n${result.measurementsFile.absolutePath}"
            }
        }
    }

    fun clearHistory() {
        val telemetry = telemetryRepository ?: return
        viewModelScope.launch {
            telemetry.clearHistory()
            _exportStatus.value = "Cleared persisted measurement and transmission history."
        }
    }

    fun dismissExportStatus() {
        _exportStatus.value = null
    }
}
