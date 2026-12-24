package com.vaanilink.ai.ml

import android.content.Context
import com.vaanilink.ai.domain.model.MlEngineState
import com.vaanilink.ai.domain.model.MlModelEvaluation
import com.vaanilink.ai.domain.model.TransportEndpointState
import com.vaanilink.ai.domain.model.TransportType
import com.vaanilink.ai.experiment.LinkSelectionPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class PreferredMlModel(val displayName: String) {
    RANDOM_FOREST("Random Forest"),
    DECISION_TREE("Decision Tree")
}

data class LinkRecommendationDecision(
    val isMlAvailable: Boolean,
    val isFallbackUsed: Boolean,
    val selectedModelLabel: String,
    val modelVersion: String,
    val recommendedTransport: TransportType,
    val confidencePercent: Float?,
    val decisionTreePrediction: ModelPredictionResult,
    val randomForestPrediction: ModelPredictionResult,
    val extractedFeatures: ExtractedFeatureVector,
    val statusDetail: String,
    val timestampMs: Long
)

/**
 * Coordinates preprocessing config loading, Decision Tree + Random Forest ONNX inference,
 * and honest labelled rule-based fallback when trained ONNX models are not yet available.
 */
class LinkSelectionEngine(
    private val decisionTreeModel: DecisionTreeModel = DecisionTreeModel(),
    private val randomForestModel: RandomForestModel = RandomForestModel()
) {
    @Volatile
    var preprocessingConfig: PreprocessingConfig = PreprocessingConfig.defaultUnloaded()
        private set

    private val _modelEpoch = MutableStateFlow(0)
    val modelEpoch: StateFlow<Int> = _modelEpoch.asStateFlow()

    val featureExtractor = FeatureExtractor(configProvider = { preprocessingConfig })

    var preferredModel: PreferredMlModel = PreferredMlModel.RANDOM_FOREST

    val isAnyModelLoaded: Boolean
        get() = decisionTreeModel.isLoaded || randomForestModel.isLoaded

    fun initializeFromAssets(context: Context) {
        val loadedConfig = featureExtractor.loadConfigFromAssets(context)
        if (loadedConfig != null &&
            loadedConfig.featureColumns == PreprocessingConfig.DEFAULT_FEATURE_COLUMNS &&
            loadedConfig.classMapping.keys == setOf(0, 1) &&
            loadedConfig.classMapping.values.toSet() == PreprocessingConfig.DEFAULT_CLASS_MAPPING.values.toSet()
        ) {
            preprocessingConfig = loadedConfig
            decisionTreeModel.loadFromAssets(context, loadedConfig.modelVersion)
            randomForestModel.loadFromAssets(context, loadedConfig.modelVersion)
        } else {
            preprocessingConfig = PreprocessingConfig.defaultUnloaded()
            decisionTreeModel.close()
            randomForestModel.close()
        }
        _modelEpoch.value += 1
    }

    fun loadModelsForTesting(
        configJson: String,
        decisionTreeBytes: ByteArray?,
        randomForestBytes: ByteArray?
    ) {
        val parsed = PreprocessingConfig.fromJson(configJson)
        preprocessingConfig = parsed
        if (decisionTreeBytes != null) {
            decisionTreeModel.loadFromBytes(decisionTreeBytes, parsed.modelVersion)
        } else {
            decisionTreeModel.close()
        }
        if (randomForestBytes != null) {
            randomForestModel.loadFromBytes(randomForestBytes, parsed.modelVersion)
        } else {
            randomForestModel.close()
        }
        _modelEpoch.value += 1
    }

    fun evaluate(
        bluetoothState: TransportEndpointState,
        wifiDirectState: TransportEndpointState,
        messageSizeBytes: Int
    ): LinkRecommendationDecision {
        val extracted = featureExtractor.extract(
            bluetoothState = bluetoothState,
            wifiDirectState = wifiDirectState,
            messageSizeBytes = messageSizeBytes,
            passNanForMissing = true
        )

        val dtResult = decisionTreeModel.predict(
            features = extracted.values,
            classMapping = preprocessingConfig.classMapping
        )
        val rfResult = randomForestModel.predict(
            features = extracted.values,
            classMapping = preprocessingConfig.classMapping
        )

        val activeModelResult = when (preferredModel) {
            PreferredMlModel.RANDOM_FOREST -> (rfResult as? ModelPredictionResult.Predicted)
                ?: (dtResult as? ModelPredictionResult.Predicted)
            PreferredMlModel.DECISION_TREE -> (dtResult as? ModelPredictionResult.Predicted)
                ?: (rfResult as? ModelPredictionResult.Predicted)
        }

        val now = System.currentTimeMillis()
        if (activeModelResult != null) {
            return LinkRecommendationDecision(
                isMlAvailable = true,
                isFallbackUsed = false,
                selectedModelLabel = activeModelResult.modelName,
                modelVersion = activeModelResult.modelVersion,
                recommendedTransport = activeModelResult.predictedTransport,
                confidencePercent = activeModelResult.confidencePercent,
                decisionTreePrediction = dtResult,
                randomForestPrediction = rfResult,
                extractedFeatures = extracted,
                statusDetail = "On-device ONNX inference (${activeModelResult.modelName}, " +
                    String.format(Locale.US, "%.2f ms", activeModelResult.inferenceTimeMs) + ").",
                timestampMs = now
            )
        }

        // Trained ONNX models unavailable -> honest labelled rule-based fallback (no dummy ML predictions)
        val preFeatures = LinkSelectionPolicy.capturePreTransmissionFeatures(
            bluetoothState = bluetoothState,
            wifiDirectState = wifiDirectState,
            messageSizeBytes = messageSizeBytes
        )
        val fallbackTransport = LinkSelectionPolicy.recommendPreferredLink(preFeatures)
        return LinkRecommendationDecision(
            isMlAvailable = false,
            isFallbackUsed = true,
            selectedModelLabel = "Rule-Based Fallback (ML Unavailable)",
            modelVersion = "fallback-policy-v1",
            recommendedTransport = fallbackTransport,
            confidencePercent = null, // Not supported/applicable for deterministic fallback
            decisionTreePrediction = dtResult,
            randomForestPrediction = rfResult,
            extractedFeatures = extracted,
            statusDetail = "Trained ONNX models not bundled; using labelled rule-based policy.",
            timestampMs = now
        )
    }

    fun toMlEngineState(decision: LinkRecommendationDecision): MlEngineState {
        return MlEngineState(
            isLoaded = decision.isMlAvailable,
            statusLabel = if (decision.isMlAvailable) {
                "ONNX Ready (${decision.selectedModelLabel})"
            } else {
                "ML Unavailable (Rule-Based Fallback)"
            },
            detail = decision.statusDetail,
            predictedTransport = decision.recommendedTransport.takeIf { it != TransportType.NONE },
            confidencePercent = decision.confidencePercent
        )
    }

    fun offlineEvaluations(): List<MlModelEvaluation> = preprocessingConfig.offlineEvaluations

    fun close() {
        decisionTreeModel.close()
        randomForestModel.close()
    }
}
