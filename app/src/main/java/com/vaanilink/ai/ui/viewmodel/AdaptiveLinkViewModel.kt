package com.vaanilink.ai.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaanilink.ai.adaptive.AdaptiveSelectionResult
import com.vaanilink.ai.adaptive.RecoveryRecord
import com.vaanilink.ai.data.local.entity.MLPredictionEntity
import com.vaanilink.ai.data.repository.TransportRepository
import com.vaanilink.ai.domain.model.CommunicationMode
import com.vaanilink.ai.domain.model.HardwareAvailability
import com.vaanilink.ai.domain.model.LinkMetricsSnapshot
import com.vaanilink.ai.domain.model.MlEngineState
import com.vaanilink.ai.domain.model.TransportType
import com.vaanilink.ai.ml.LinkRecommendationDecision
import com.vaanilink.ai.ml.LiveMlOutcomeSummary
import com.vaanilink.ai.ml.PreferredMlModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class AdaptiveLinkUiState(
    val communicationMode: CommunicationMode,
    val adaptiveSelection: AdaptiveSelectionResult,
    val bluetoothAvailable: Boolean,
    val wifiDirectAvailable: Boolean,
    val bluetoothMetrics: LinkMetricsSnapshot,
    val wifiDirectMetrics: LinkMetricsSnapshot,
    val activeTransport: TransportType,
    val messageSizeBytes: Int,
    val preferredModel: PreferredMlModel,
    val decision: LinkRecommendationDecision,
    val mlEngineState: MlEngineState,
    val recentPredictions: List<MLPredictionEntity>,
    val outcomeSummary: LiveMlOutcomeSummary,
    val recoveryHistory: List<RecoveryRecord>
)

class AdaptiveLinkViewModel(
    private val repository: TransportRepository
) : ViewModel() {

    private val configAndRecoveryFlow = combine(
        repository.communicationMode,
        repository.currentAdaptiveSelection,
        repository.referenceMessageSizeBytes,
        repository.preferredMlModel,
        repository.recoveryHistory
    ) { mode, selection, msgSize, model, recovery ->
        Tuple5(mode, selection, msgSize, model, recovery)
    }

    val uiState: StateFlow<AdaptiveLinkUiState> = combine(
        repository.bluetoothState,
        repository.wifiDirectState,
        repository.activeTransport,
        repository.currentLinkRecommendation,
        repository.mlEngineState,
        repository.recentMlPredictions,
        repository.mlOutcomeSummary,
        configAndRecoveryFlow
    ) { values ->
        val bt = values[0] as com.vaanilink.ai.domain.model.TransportEndpointState
        val wifi = values[1] as com.vaanilink.ai.domain.model.TransportEndpointState
        val active = values[2] as TransportType
        val decision = values[3] as LinkRecommendationDecision
        val mlEngine = values[4] as MlEngineState
        @Suppress("UNCHECKED_CAST")
        val preds = values[5] as List<MLPredictionEntity>
        val summary = values[6] as LiveMlOutcomeSummary
        @Suppress("UNCHECKED_CAST")
        val cfg = values[7] as Tuple5<CommunicationMode, AdaptiveSelectionResult, Int, PreferredMlModel, List<RecoveryRecord>>

        AdaptiveLinkUiState(
            communicationMode = cfg.a,
            adaptiveSelection = cfg.b,
            bluetoothAvailable = bt.hardwareAvailability == HardwareAvailability.SUPPORTED_ENABLED,
            wifiDirectAvailable = wifi.hardwareAvailability == HardwareAvailability.SUPPORTED_ENABLED,
            bluetoothMetrics = bt.metrics,
            wifiDirectMetrics = wifi.metrics,
            activeTransport = active,
            messageSizeBytes = cfg.c,
            preferredModel = cfg.d,
            decision = decision,
            mlEngineState = mlEngine,
            recentPredictions = preds,
            outcomeSummary = summary,
            recoveryHistory = cfg.e
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AdaptiveLinkUiState(
            communicationMode = repository.communicationMode.value,
            adaptiveSelection = repository.currentAdaptiveSelection.value,
            bluetoothAvailable = repository.bluetoothState.value.hardwareAvailability ==
                HardwareAvailability.SUPPORTED_ENABLED,
            wifiDirectAvailable = repository.wifiDirectState.value.hardwareAvailability ==
                HardwareAvailability.SUPPORTED_ENABLED,
            bluetoothMetrics = repository.bluetoothState.value.metrics,
            wifiDirectMetrics = repository.wifiDirectState.value.metrics,
            activeTransport = repository.activeTransport.value,
            messageSizeBytes = repository.referenceMessageSizeBytes.value,
            preferredModel = repository.preferredMlModel.value,
            decision = repository.currentLinkRecommendation.value,
            mlEngineState = repository.mlEngineState.value,
            recentPredictions = emptyList(),
            outcomeSummary = LiveMlOutcomeSummary(),
            recoveryHistory = emptyList()
        )
    )

    fun setCommunicationMode(mode: CommunicationMode) = repository.setCommunicationMode(mode)
    fun setReferenceMessageSize(bytes: Int) = repository.updateReferenceMessageSize(bytes)
    fun selectPreferredModel(model: PreferredMlModel) = repository.selectPreferredMlModel(model)
    fun evaluateAndSave() = repository.evaluateAndPersistAdaptivePrediction()
}

private data class Tuple5<A, B, C, D, E>(
    val a: A,
    val b: B,
    val c: C,
    val d: D,
    val e: E
)
