package com.vaanilink.ai.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaanilink.ai.adaptive.RecoveryRecord
import com.vaanilink.ai.analytics.AnalyticsAggregator
import com.vaanilink.ai.analytics.AnalyticsDashboardData
import com.vaanilink.ai.analytics.AnalyticsDateRange
import com.vaanilink.ai.analytics.AnalyticsFilterState
import com.vaanilink.ai.analytics.AnalyticsModelFilter
import com.vaanilink.ai.data.local.entity.DeviceEntity
import com.vaanilink.ai.data.local.entity.ExperimentEntity
import com.vaanilink.ai.data.local.entity.ExperimentTrialEntity
import com.vaanilink.ai.data.local.entity.MLPredictionEntity
import com.vaanilink.ai.data.local.entity.NetworkMeasurementEntity
import com.vaanilink.ai.data.local.entity.TransmissionHistoryEntity
import com.vaanilink.ai.data.repository.TransportRepository
import com.vaanilink.ai.domain.model.MlEngineState
import com.vaanilink.ai.domain.model.MlModelEvaluation
import com.vaanilink.ai.domain.model.TransportType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

data class MlAnalyticsUiState(
    val engineState: MlEngineState,
    val filter: AnalyticsFilterState,
    val dashboard: AnalyticsDashboardData
)

class MlAnalyticsViewModel(
    repository: TransportRepository
) : ViewModel() {

    private val _filter = MutableStateFlow(AnalyticsFilterState())

    private val roomRecordsFlow = combine(
        repository.experimentSummaries,
        repository.allExperimentTrials,
        repository.recentTransmissions,
        repository.recentMeasurements,
        repository.recentMlPredictions
    ) { exps, trials, txs, meas, preds ->
        RoomBundle(exps, trials, txs, meas, preds)
    }

    val uiState: StateFlow<MlAnalyticsUiState> = combine(
        _filter,
        repository.mlEngineState,
        repository.mlEvaluations,
        repository.persistedDevices,
        repository.recoveryHistory,
        roomRecordsFlow
    ) { values ->
        val filter = values[0] as AnalyticsFilterState
        val engine = values[1] as MlEngineState
        @Suppress("UNCHECKED_CAST")
        val evals = values[2] as List<MlModelEvaluation>
        @Suppress("UNCHECKED_CAST")
        val devices = values[3] as List<DeviceEntity>
        @Suppress("UNCHECKED_CAST")
        val recoveries = values[4] as List<RecoveryRecord>
        val bundle = values[5] as RoomBundle

        val dashboard = AnalyticsAggregator.aggregate(
            filter = filter,
            experiments = bundle.experiments,
            trials = bundle.trials,
            transmissions = bundle.transmissions,
            measurements = bundle.measurements,
            predictions = bundle.predictions,
            devices = devices,
            offlineModelEvaluations = evals,
            recoveryHistory = recoveries
        )

        MlAnalyticsUiState(
            engineState = engine,
            filter = filter,
            dashboard = dashboard
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MlAnalyticsUiState(
            engineState = repository.mlEngineState.value,
            filter = AnalyticsFilterState(),
            dashboard = AnalyticsAggregator.aggregate(
                filter = AnalyticsFilterState(),
                experiments = emptyList(),
                trials = emptyList(),
                transmissions = emptyList(),
                measurements = emptyList(),
                predictions = emptyList(),
                devices = emptyList(),
                offlineModelEvaluations = repository.mlEvaluations.value,
                recoveryHistory = emptyList()
            )
        )
    )

    fun setExperimentId(experimentId: String?) {
        _filter.update { it.copy(experimentId = experimentId) }
    }

    fun setDateRange(range: AnalyticsDateRange) {
        _filter.update { it.copy(dateRange = range) }
    }

    fun setDeviceAddress(address: String?) {
        _filter.update { it.copy(deviceAddress = address) }
    }

    fun setMessageSize(bytes: Int?) {
        _filter.update { it.copy(messageSizeBytes = bytes) }
    }

    fun setTransport(transport: TransportType?) {
        _filter.update { it.copy(transport = transport) }
    }

    fun setModelFilter(modelFilter: AnalyticsModelFilter) {
        _filter.update { it.copy(modelFilter = modelFilter) }
    }

    fun clearFilters() {
        _filter.value = AnalyticsFilterState()
    }
}

private data class RoomBundle(
    val experiments: List<ExperimentEntity>,
    val trials: List<ExperimentTrialEntity>,
    val transmissions: List<TransmissionHistoryEntity>,
    val measurements: List<NetworkMeasurementEntity>,
    val predictions: List<MLPredictionEntity>
)
