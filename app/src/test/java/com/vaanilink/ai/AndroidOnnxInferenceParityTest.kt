package com.vaanilink.ai

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.vaanilink.ai.data.local.VaaniLinkDatabase
import com.vaanilink.ai.domain.model.DeliveryStatus
import com.vaanilink.ai.domain.model.HardwareAvailability
import com.vaanilink.ai.domain.model.LinkMetricsSnapshot
import com.vaanilink.ai.domain.model.TransportConnectionState
import com.vaanilink.ai.domain.model.TransportEndpointState
import com.vaanilink.ai.domain.model.TransportType
import com.vaanilink.ai.ml.LinkSelectionEngine
import com.vaanilink.ai.ml.ModelEvaluator
import com.vaanilink.ai.ml.ModelPredictionResult
import com.vaanilink.ai.ml.PreferredMlModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class AndroidOnnxInferenceParityTest {

    private lateinit var context: Context
    private lateinit var db: VaaniLinkDatabase

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = VaaniLinkDatabase.inMemory(context)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun unloadedProductionAssetsReportMlUnavailableAndUseLabelledRuleBasedFallback() {
        val engine = LinkSelectionEngine()
        engine.initializeFromAssets(context)

        assertFalse(engine.isAnyModelLoaded)

        val btState = TransportEndpointState(
            transport = TransportType.BLUETOOTH_CLASSIC,
            hardwareAvailability = HardwareAvailability.SUPPORTED_ENABLED,
            connectionState = TransportConnectionState.CONNECTED,
            metrics = LinkMetricsSnapshot(
                transport = TransportType.BLUETOOTH_CLASSIC,
                isAvailable = true,
                latencyMs = 18L,
                connectionTimeMs = 450L
            )
        )
        val wifiState = TransportEndpointState(
            transport = TransportType.WIFI_DIRECT,
            hardwareAvailability = HardwareAvailability.SUPPORTED_ENABLED,
            connectionState = TransportConnectionState.CONNECTED,
            metrics = LinkMetricsSnapshot(
                transport = TransportType.WIFI_DIRECT,
                isAvailable = true,
                latencyMs = 24L,
                connectionTimeMs = 1800L,
                throughputKbps = 1200.0
            )
        )

        val smallDecision = engine.evaluate(btState, wifiState, messageSizeBytes = 256)
        assertFalse(smallDecision.isMlAvailable)
        assertTrue(smallDecision.isFallbackUsed)
        assertNull(smallDecision.confidencePercent)
        assertTrue(smallDecision.decisionTreePrediction is ModelPredictionResult.Unavailable)
        assertTrue(smallDecision.randomForestPrediction is ModelPredictionResult.Unavailable)
        assertEquals(TransportType.BLUETOOTH_CLASSIC, smallDecision.recommendedTransport)
        assertTrue(smallDecision.selectedModelLabel.contains("Fallback", ignoreCase = true))

        val largeDecision = engine.evaluate(btState, wifiState, messageSizeBytes = 2048)
        assertEquals(TransportType.WIFI_DIRECT, largeDecision.recommendedTransport)
        engine.close()
    }

    @Test
    fun androidOnnxModelsMatchPythonPredictionsAndProbabilitiesAcrossAllTestVectors() {
        val classLoader = javaClass.classLoader!!
        val configJson = classLoader.getResourceAsStream("ml_parity/model_metadata.json")!!
            .bufferedReader().use { it.readText() }
        val dtBytes = classLoader.getResourceAsStream("ml_parity/decision_tree.onnx")!!
            .use { it.readBytes() }
        val rfBytes = classLoader.getResourceAsStream("ml_parity/random_forest.onnx")!!
            .use { it.readBytes() }
        val vectorsJson = classLoader.getResourceAsStream("ml_parity/parity_test_vectors.json")!!
            .bufferedReader().use { it.readText() }

        val tree = com.vaanilink.ai.ml.DecisionTreeModel()
        val forest = com.vaanilink.ai.ml.RandomForestModel()
        val engine = LinkSelectionEngine(tree, forest)
        engine.loadModelsForTesting(configJson, dtBytes, rfBytes)
        assertTrue(tree.unavailableReason, tree.isLoaded)
        assertTrue(forest.unavailableReason, forest.isLoaded)

        val vectors = JSONArray(vectorsJson)
        assertEquals(8, vectors.length())

        for (i in 0 until vectors.length()) {
            val item = vectors.getJSONObject(i)
            val f = item.getJSONObject("features")

            val btState = TransportEndpointState(
                transport = TransportType.BLUETOOTH_CLASSIC,
                hardwareAvailability = if (f.getDouble("bluetooth_available") >= 0.5) {
                    HardwareAvailability.SUPPORTED_ENABLED
                } else {
                    HardwareAvailability.SUPPORTED_DISABLED
                },
                connectionState = TransportConnectionState.CONNECTED,
                metrics = LinkMetricsSnapshot(
                    transport = TransportType.BLUETOOTH_CLASSIC,
                    isAvailable = true,
                    discoveryTimeMs = f.optNullableLong("bluetooth_discovery_time"),
                    connectionTimeMs = f.optNullableLong("bluetooth_connection_time"),
                    latencyMs = f.optNullableLong("bluetooth_latency"),
                    throughputKbps = f.optNullableDouble("bluetooth_throughput"),
                    signalStrengthDbm = f.optNullableInt("bluetooth_rssi")
                )
            )
            val wifiState = TransportEndpointState(
                transport = TransportType.WIFI_DIRECT,
                hardwareAvailability = if (f.getDouble("wifi_direct_available") >= 0.5) {
                    HardwareAvailability.SUPPORTED_ENABLED
                } else {
                    HardwareAvailability.SUPPORTED_DISABLED
                },
                connectionState = TransportConnectionState.CONNECTED,
                metrics = LinkMetricsSnapshot(
                    transport = TransportType.WIFI_DIRECT,
                    isAvailable = true,
                    discoveryTimeMs = f.optNullableLong("wifi_discovery_time"),
                    connectionTimeMs = f.optNullableLong("wifi_connection_time"),
                    latencyMs = f.optNullableLong("wifi_latency"),
                    throughputKbps = f.optNullableDouble("wifi_throughput"),
                    signalStrengthDbm = f.optNullableInt("wifi_rssi")
                )
            )
            val messageSize = f.getDouble("message_size").toInt()

            engine.preferredModel = PreferredMlModel.RANDOM_FOREST
            val decision = engine.evaluate(btState, wifiState, messageSize)
            assertTrue(decision.isMlAvailable)
            assertFalse(decision.isFallbackUsed)
            assertNotNull(decision.confidencePercent)

            val dtPred = decision.decisionTreePrediction as ModelPredictionResult.Predicted
            val rfPred = decision.randomForestPrediction as ModelPredictionResult.Predicted

            assertEquals(
                "Decision Tree mismatch on vector $i",
                item.getString("decision_tree_label"),
                dtPred.predictedTransport.name
            )
            assertEquals(
                "Random Forest mismatch on vector $i",
                item.getString("random_forest_label"),
                rfPred.predictedTransport.name
            )

            val expectedDtProbs = item.getJSONArray("decision_tree_probs")
            val expectedRfProbs = item.getJSONArray("random_forest_probs")
            for (c in 0 until expectedDtProbs.length()) {
                assertTrue(
                    abs(dtPred.probabilities!![c] - expectedDtProbs.getDouble(c).toFloat()) < 1e-4f
                )
                assertTrue(
                    abs(rfPred.probabilities!![c] - expectedRfProbs.getDouble(c).toFloat()) < 1e-4f
                )
            }
        }
        engine.close()
    }

    @Test
    fun modelEvaluatorPersistsPredictionsAndComparesAgainstActualTransmissionOutcomes() = runBlocking {
        val evaluator = ModelEvaluator(db.mlPredictionDao())
        val engine = LinkSelectionEngine()
        val btState = TransportEndpointState(
            transport = TransportType.BLUETOOTH_CLASSIC,
            hardwareAvailability = HardwareAvailability.SUPPORTED_ENABLED,
            connectionState = TransportConnectionState.CONNECTED,
            metrics = LinkMetricsSnapshot(
                transport = TransportType.BLUETOOTH_CLASSIC,
                isAvailable = true,
                latencyMs = 15L,
                connectionTimeMs = 400L
            )
        )
        val wifiState = TransportEndpointState(
            transport = TransportType.WIFI_DIRECT,
            hardwareAvailability = HardwareAvailability.SUPPORTED_ENABLED,
            connectionState = TransportConnectionState.CONNECTED,
            metrics = LinkMetricsSnapshot(
                transport = TransportType.WIFI_DIRECT,
                isAvailable = true,
                latencyMs = 22L,
                connectionTimeMs = 1700L
            )
        )

        val d1 = engine.evaluate(btState, wifiState, 256)
        evaluator.recordDecision(d1, btState.metrics.latencyMs, wifiState.metrics.latencyMs, "msg-match")
        evaluator.recordActualTransmissionOutcome(
            messageId = "msg-match",
            actualTransport = TransportType.BLUETOOTH_CLASSIC,
            deliveryOutcome = DeliveryStatus.DELIVERED.name
        )

        val d2 = engine.evaluate(btState, wifiState, 2048)
        evaluator.recordDecision(d2, btState.metrics.latencyMs, wifiState.metrics.latencyMs, "msg-override")
        evaluator.recordActualTransmissionOutcome(
            messageId = "msg-override",
            actualTransport = TransportType.BLUETOOTH_CLASSIC, // different from WIFI_DIRECT prediction
            deliveryOutcome = DeliveryStatus.DELIVERED.name
        )

        val summary = evaluator.observeOutcomeSummary().first()
        assertEquals(2, summary.totalPredictionsLogged)
        assertEquals(2, summary.evaluatedAgainstOutcomeCount)
        assertEquals(50.0f, summary.agreementRatePercent!!, 0.1f)
        assertEquals(100.0f, summary.deliveredWhenFollowedRatePercent!!, 0.1f)
        engine.close()
    }

    private fun JSONObject.optNullableLong(key: String): Long? =
        if (isNull(key)) null else getDouble(key).toLong()

    private fun JSONObject.optNullableDouble(key: String): Double? =
        if (isNull(key)) null else getDouble(key)

    private fun JSONObject.optNullableInt(key: String): Int? =
        if (isNull(key)) null else getDouble(key).toInt()
}
