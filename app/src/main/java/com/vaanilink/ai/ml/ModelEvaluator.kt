package com.vaanilink.ai.ml

import com.vaanilink.ai.data.local.dao.MLPredictionDao
import com.vaanilink.ai.data.local.entity.MLPredictionEntity
import com.vaanilink.ai.domain.model.DeliveryStatus
import com.vaanilink.ai.domain.model.MlModelEvaluation
import com.vaanilink.ai.domain.model.TransportType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

data class LiveMlOutcomeSummary(
    val totalPredictionsLogged: Int = 0,
    val evaluatedAgainstOutcomeCount: Int = 0,
    val agreementRatePercent: Float? = null,
    val deliveredWhenFollowedRatePercent: Float? = null,
    val fallbackPredictionCount: Int = 0
)

/**
 * Persists ML & fallback link predictions to Room, links them to actual transmission
 * outcomes, and computes real observed agreement/evaluation metrics.
 */
class ModelEvaluator(
    private val predictionDao: MLPredictionDao? = null
) {
    fun observeRecentPredictions(): Flow<List<MLPredictionEntity>> {
        return predictionDao?.observeRecent() ?: MutableStateFlow(emptyList())
    }

    fun observeOutcomeSummary(): Flow<LiveMlOutcomeSummary> {
        return observeRecentPredictions().map { records ->
            summarize(records)
        }
    }

    suspend fun recordDecision(
        decision: LinkRecommendationDecision,
        bluetoothLatencyMs: Long?,
        wifiDirectLatencyMs: Long?,
        linkedMessageId: String? = null
    ) {
        val dtLabel = (decision.decisionTreePrediction as? ModelPredictionResult.Predicted)
            ?.predictedTransport?.name
        val rfLabel = (decision.randomForestPrediction as? ModelPredictionResult.Predicted)
            ?.predictedTransport?.name
        val activeInferenceMs = when (decision.selectedModelLabel) {
            "Decision Tree" ->
                (decision.decisionTreePrediction as? ModelPredictionResult.Predicted)?.inferenceTimeMs
            "Random Forest" ->
                (decision.randomForestPrediction as? ModelPredictionResult.Predicted)?.inferenceTimeMs
            else -> null
        }

        val entity = MLPredictionEntity(
            modelName = decision.selectedModelLabel,
            modelVersion = decision.modelVersion,
            selectedModel = decision.selectedModelLabel,
            predictedTransport = decision.recommendedTransport.name,
            confidencePercent = decision.confidencePercent,
            decisionTreeOutput = dtLabel,
            randomForestOutput = rfLabel,
            inferenceTimeMs = activeInferenceMs,
            isFallback = decision.isFallbackUsed,
            messageSizeBytes = decision.extractedFeatures.messageSizeBytes,
            bluetoothLatencyMs = bluetoothLatencyMs,
            wifiDirectLatencyMs = wifiDirectLatencyMs,
            linkedMessageId = linkedMessageId,
            actualTransport = null,
            actualDelivered = null,
            predictionMatchedActual = null,
            timestampMs = decision.timestampMs
        )

        if (predictionDao != null) {
            withContext(Dispatchers.IO) {
                predictionDao.insert(entity)
            }
        }
    }

    suspend fun recordActualTransmissionOutcome(
        messageId: String,
        actualTransport: TransportType,
        deliveryOutcome: String
    ) {
        if (predictionDao == null) return
        val delivered = deliveryOutcome == DeliveryStatus.DELIVERED.name
        withContext(Dispatchers.IO) {
            predictionDao.updateActualOutcome(
                messageId = messageId,
                actualTransport = actualTransport.name,
                actualDelivered = delivered
            )
        }
    }

    suspend fun clearPredictions() {
        if (predictionDao != null) {
            withContext(Dispatchers.IO) {
                predictionDao.clearAll()
            }
        }
    }

    fun combineEvaluationsWithObservedInference(
        offlineEvaluations: List<MlModelEvaluation>,
        recentRecords: List<MLPredictionEntity>
    ): List<MlModelEvaluation> {
        if (offlineEvaluations.isEmpty()) return emptyList()
        return offlineEvaluations.map { eval ->
            val matchingTimes = recentRecords
                .filter { !it.isFallback && it.modelName.equals(eval.modelName, ignoreCase = true) }
                .mapNotNull { it.inferenceTimeMs }
            val avgInference = matchingTimes.takeIf { it.isNotEmpty() }?.average()?.toFloat()
            eval.copy(avgInferenceMs = avgInference ?: eval.avgInferenceMs)
        }
    }

    companion object {
        fun summarize(records: List<MLPredictionEntity>): LiveMlOutcomeSummary {
            val evaluated = records.filter { it.actualTransport != null }
            val matched = evaluated.count { it.predictionMatchedActual == true }
            val followedAndEvaluated = evaluated.filter { it.predictionMatchedActual == true }
            val followedDelivered = followedAndEvaluated.count { it.actualDelivered == true }

            return LiveMlOutcomeSummary(
                totalPredictionsLogged = records.size,
                evaluatedAgainstOutcomeCount = evaluated.size,
                agreementRatePercent = if (evaluated.isNotEmpty()) {
                    (matched.toFloat() / evaluated.size) * 100f
                } else {
                    null
                },
                deliveredWhenFollowedRatePercent = if (followedAndEvaluated.isNotEmpty()) {
                    (followedDelivered.toFloat() / followedAndEvaluated.size) * 100f
                } else {
                    null
                },
                fallbackPredictionCount = records.count { it.isFallback }
            )
        }
    }
}
