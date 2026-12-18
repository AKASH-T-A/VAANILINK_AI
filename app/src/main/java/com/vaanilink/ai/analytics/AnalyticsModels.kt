package com.vaanilink.ai.analytics

import com.vaanilink.ai.data.local.entity.DeviceEntity
import com.vaanilink.ai.data.local.entity.ExperimentEntity
import com.vaanilink.ai.data.local.entity.ExperimentTrialEntity
import com.vaanilink.ai.data.local.entity.MLPredictionEntity
import com.vaanilink.ai.data.local.entity.TransmissionHistoryEntity
import com.vaanilink.ai.domain.model.MlModelEvaluation
import com.vaanilink.ai.domain.model.TransportType

enum class AnalyticsDateRange(val label: String) {
    ALL("All Dates"),
    TODAY("Today"),
    LAST_7_DAYS("Last 7 Days")
}

enum class AnalyticsModelFilter(val label: String) {
    ALL("All Models"),
    DECISION_TREE("Decision Tree"),
    RANDOM_FOREST("Random Forest"),
    RULE_BASED("Rule-Based")
}

data class AnalyticsFilterState(
    val experimentId: String? = null,
    val dateRange: AnalyticsDateRange = AnalyticsDateRange.ALL,
    val deviceAddress: String? = null,
    val messageSizeBytes: Int? = null,
    val transport: TransportType? = null,
    val modelFilter: AnalyticsModelFilter = AnalyticsModelFilter.ALL
)

data class StrategyCommunicationMetrics(
    val strategyName: String,
    val sampleCount: Int,
    val deliverySuccessRatePercent: Double?,
    val avgLatencyMs: Double?,
    val avgThroughputKbps: Double?,
    val avgConnectionTimeMs: Double?,
    val recoverySuccessRatePercent: Double?
)

data class LinkSelectionDistribution(
    val bluetoothCount: Int,
    val wifiDirectCount: Int
) {
    val total: Int get() = bluetoothCount + wifiDirectCount
}

data class ExperimentHistoryPoint(
    val experimentId: String,
    val modeLabel: String,
    val payloadBytes: Int,
    val avgLatencyMs: Double?,
    val avgThroughputKbps: Double?,
    val deliveryRatePercent: Double?,
    val trialCount: Int,
    val timestampMs: Long
)

data class AnalyticsDashboardData(
    val filterOptionsExperiments: List<String>,
    val filterOptionsDevices: List<DeviceEntity>,
    val filterOptionsMessageSizes: List<Int>,
    val strategyMetrics: List<StrategyCommunicationMetrics>,
    val linkSelectionDistribution: LinkSelectionDistribution,
    val experimentHistoryPoints: List<ExperimentHistoryPoint>,
    val modelEvaluations: List<MlModelEvaluation>,
    val totalFilteredTrials: Int,
    val totalFilteredTransmissions: Int,
    val totalFilteredPredictions: Int,
    val overallRecoverySuccessRatePercent: Double?
)
