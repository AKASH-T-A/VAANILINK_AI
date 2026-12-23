package com.vaanilink.ai.ml

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import com.vaanilink.ai.domain.model.TransportType

sealed interface ModelPredictionResult {
    data class Predicted(
        val modelName: String,
        val modelVersion: String,
        val predictedTransport: TransportType,
        val confidencePercent: Float?,
        val probabilities: FloatArray?,
        val inferenceTimeMs: Float
    ) : ModelPredictionResult

    data class Unavailable(
        val modelName: String,
        val reason: String
    ) : ModelPredictionResult
}

/**
 * Shared ONNX Runtime inference runner for Scikit-learn classifiers exported via skl2onnx.
 * Loads model bytes from Android assets or raw ByteArray and verifies probability/class outputs.
 */
class OnnxTreeModelRunner(
    private val modelName: String,
    private val defaultAssetPath: String
) {
    private var ortEnv: OrtEnvironment? = null
    private var session: OrtSession? = null
    var modelVersion: String = "unavailable"
        private set
    var unavailableReason: String? = "Model asset not loaded yet."
        private set

    val isLoaded: Boolean
        get() = session != null

    @Synchronized
    fun loadFromAssets(context: Context, version: String, assetPath: String = defaultAssetPath): Boolean {
        return try {
            val bytes = context.assets.open(assetPath).use { it.readBytes() }
            loadFromBytes(bytes, version)
        } catch (_: Exception) {
            close()
            unavailableReason = "Trained ONNX asset '$assetPath' is not bundled yet."
            false
        }
    }

    @Synchronized
    fun loadFromBytes(modelBytes: ByteArray, version: String): Boolean {
        close()
        return try {
            val env = OrtEnvironment.getEnvironment()
            val createdSession = OrtSession.SessionOptions().use { options ->
                options.setIntraOpNumThreads(1)
                options.setInterOpNumThreads(1)
                env.createSession(modelBytes, options)
            }
            ortEnv = env
            session = createdSession
            modelVersion = version
            unavailableReason = null
            true
        } catch (t: Throwable) {
            close()
            unavailableReason = "Failed to initialize ONNX Runtime session: ${t.message}"
            false
        }
    }

    @Synchronized
    fun predict(
        features: FloatArray,
        classMapping: Map<Int, TransportType>
    ): ModelPredictionResult {
        val activeSession = session
        val activeEnv = ortEnv
        if (activeSession == null || activeEnv == null) {
            return ModelPredictionResult.Unavailable(
                modelName = modelName,
                reason = unavailableReason ?: "Model not loaded."
            )
        }

        val inputName = activeSession.inputNames.firstOrNull()
            ?: return ModelPredictionResult.Unavailable(modelName, "ONNX model has no input tensor.")

        return try {
            val startNs = System.nanoTime()
            val tensor = OnnxTensor.createTensor(activeEnv, arrayOf(features))
            tensor.use { inputTensor ->
                activeSession.run(mapOf(inputName to inputTensor)).use { results ->
                    val elapsedMs = (System.nanoTime() - startNs) / 1_000_000f

                    val rawLabels = results[0].value
                    val classIdx = when (rawLabels) {
                        is LongArray -> rawLabels.firstOrNull()?.toInt()
                        is IntArray -> rawLabels.firstOrNull()
                        is Array<*> -> (rawLabels.firstOrNull() as? Number)?.toInt()
                        else -> null
                    } ?: return ModelPredictionResult.Unavailable(
                        modelName,
                        "Unsupported ONNX label output type."
                    )

                    val predictedTransport = classMapping[classIdx] ?: return ModelPredictionResult.Unavailable(
                        modelName,
                        "Unknown class index $classIdx in class mapping."
                    )

                    val probs: FloatArray? = if (results.size() > 1) {
                        when (val rawProbs = results[1].value) {
                            is Array<*> -> (rawProbs.firstOrNull() as? FloatArray)
                            is FloatArray -> rawProbs
                            else -> null
                        }
                    } else {
                        null
                    }

                    val confidencePercent = probs
                        ?.getOrNull(classIdx)
                        ?.takeIf { !it.isNaN() && it in 0f..1f }
                        ?.let { it * 100f }

                    ModelPredictionResult.Predicted(
                        modelName = modelName,
                        modelVersion = modelVersion,
                        predictedTransport = predictedTransport,
                        confidencePercent = confidencePercent,
                        probabilities = probs,
                        inferenceTimeMs = elapsedMs
                    )
                }
            }
        } catch (t: Throwable) {
            ModelPredictionResult.Unavailable(
                modelName = modelName,
                reason = "ONNX inference error: ${t.message}"
            )
        }
    }

    @Synchronized
    fun close() {
        runCatching { session?.close() }
        session = null
        ortEnv = null
        modelVersion = "unavailable"
    }
}
