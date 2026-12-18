package com.vaanilink.ai.ml

import android.content.Context
import com.vaanilink.ai.domain.model.TransportType

/**
 * On-device ONNX inference wrapper for the Random Forest link-selection classifier.
 */
class RandomForestModel {
    private val runner = OnnxTreeModelRunner(
        modelName = "Random Forest",
        defaultAssetPath = "ml/random_forest.onnx"
    )

    val isLoaded: Boolean get() = runner.isLoaded
    val modelVersion: String get() = runner.modelVersion
    val unavailableReason: String? get() = runner.unavailableReason

    fun loadFromAssets(context: Context, version: String): Boolean =
        runner.loadFromAssets(context, version)

    fun loadFromBytes(bytes: ByteArray, version: String): Boolean =
        runner.loadFromBytes(bytes, version)

    fun predict(
        features: FloatArray,
        classMapping: Map<Int, TransportType> = PreprocessingConfig.DEFAULT_CLASS_MAPPING
    ): ModelPredictionResult = runner.predict(features, classMapping)

    fun close() = runner.close()
}
