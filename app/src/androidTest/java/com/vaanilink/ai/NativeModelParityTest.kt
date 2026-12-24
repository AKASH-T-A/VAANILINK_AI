package com.vaanilink.ai

import androidx.test.platform.app.InstrumentationRegistry
import com.vaanilink.ai.ml.ModelPredictionResult
import com.vaanilink.ai.ml.OnnxTreeModelRunner
import com.vaanilink.ai.ml.PreprocessingConfig
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class NativeModelParityTest {
    @Test
    fun packagedRuntimeMatchesBothModels() {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        fun bytes(file: String) = assets.open("ml_parity/$file").use { it.readBytes() }
        val config = PreprocessingConfig.fromJson(bytes("model_metadata.json").decodeToString())
        val vectors = JSONArray(bytes("parity_test_vectors.json").decodeToString())
        assertEquals(8, vectors.length())
        for (model in listOf("decision_tree", "random_forest")) {
            val runner = OnnxTreeModelRunner(model, "ml_parity/$model.onnx")
            try {
                val loaded = runner.loadFromBytes(bytes("$model.onnx"), config.modelVersion)
                assertTrue(runner.unavailableReason, loaded)
                for (index in 0 until vectors.length()) {
                    val vector = vectors.getJSONObject(index)
                    val features = vector.getJSONObject("features")
                    val input = FloatArray(config.featureColumns.size) {
                        features.optDouble(config.featureColumns[it], Double.NaN).toFloat()
                    }
                    val result = runner.predict(input, config.classMapping) as ModelPredictionResult.Predicted
                    assertEquals(vector.getString("${model}_label"), result.predictedTransport.name)
                    val expected = vector.getJSONArray("${model}_probs")
                    assertArrayEquals(FloatArray(expected.length()) { expected.getDouble(it).toFloat() },
                        result.probabilities, 0.0001f)
                }
            } finally {
                runner.close()
            }
        }
    }
}
