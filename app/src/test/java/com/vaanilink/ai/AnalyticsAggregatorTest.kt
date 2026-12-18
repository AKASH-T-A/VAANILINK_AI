package com.vaanilink.ai

import com.vaanilink.ai.adaptive.RecoveryRecord
import com.vaanilink.ai.analytics.AnalyticsAggregator
import com.vaanilink.ai.analytics.AnalyticsDateRange
import com.vaanilink.ai.analytics.AnalyticsFilterState
import com.vaanilink.ai.analytics.AnalyticsModelFilter
import com.vaanilink.ai.data.local.entity.DeviceEntity
import com.vaanilink.ai.data.local.entity.ExperimentEntity
import com.vaanilink.ai.data.local.entity.ExperimentTrialEntity
import com.vaanilink.ai.data.local.entity.MLPredictionEntity
import com.vaanilink.ai.domain.model.ExperimentMode
import com.vaanilink.ai.domain.model.TransportType
import com.vaanilink.ai.ml.PreprocessingConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class AnalyticsAggregatorTest {

    private fun sampleTrial(
        id: String,
        expId: String,
        mode: ExperimentMode,
        transport: TransportType,
        sizeBytes: Int,
        ackLatencyMs: Long?,
        throughputKbps: Double?,
        connMs: Long?,
        delivered: Boolean,
        timestampMs: Long
    ) = ExperimentTrialEntity(
        trialId = id,
        experimentId = expId,
        trialIndex = 1,
        experimentMode = mode.name,
        actualTransport = transport.name,
        bluetoothAvailable = true,
        wifiDirectAvailable = true,
        bluetoothDiscoveryTimeMs = 1100L,
        wifiDirectDiscoveryTimeMs = 1400L,
        bluetoothConnectionTimeMs = 450L,
        wifiDirectConnectionTimeMs = 1800L,
        bluetoothLatencyMs = null,
        wifiDirectLatencyMs = null,
        bluetoothThroughputKbps = null,
        wifiDirectThroughputKbps = null,
        bluetoothRssiDbm = -60,
        wifiDirectRssiDbm = null,
        messageSizeBytes = sizeBytes,
        preferredLink = transport.name,
        sendDurationMs = 3L,
        ackLatencyMs = ackLatencyMs,
        achievedThroughputKbps = throughputKbps,
        connectionOverheadMs = connMs,
        retryCount = 0,
        delivered = delivered,
        timestampMs = timestampMs
    )

    @Test
    fun emptyDatabaseProducesZeroFabricatedValues() {
        val data = AnalyticsAggregator.aggregate(
            filter = AnalyticsFilterState(),
            experiments = emptyList(),
            trials = emptyList(),
            transmissions = emptyList(),
            measurements = emptyList(),
            predictions = emptyList(),
            devices = emptyList(),
            offlineModelEvaluations = emptyList(),
            recoveryHistory = emptyList()
        )
        assertEquals(5, data.strategyMetrics.size)
        data.strategyMetrics.forEach { m ->
            assertEquals(0, m.sampleCount)
            assertNull(m.deliverySuccessRatePercent)
            assertNull(m.avgLatencyMs)
            assertNull(m.avgThroughputKbps)
        }
        assertEquals(0, data.linkSelectionDistribution.total)
        assertTrue(data.modelEvaluations.isEmpty())
    }

    @Test
    fun aggregatesAllFiveStrategiesAndAppliesAllSixFilters() {
        val now = 1_734_550_000_000L
        val oldTs = now - 14L * 24L * 60L * 60L * 1000L

        val devices = listOf(
            DeviceEntity("BT_1", "11:11", "Phone Alpha", TransportType.BLUETOOTH_CLASSIC.name, true, null, -58, "Connected", now),
            DeviceEntity("WF_2", "22:22", "Phone Beta", TransportType.WIFI_DIRECT.name, false, true, null, "Connected", now)
        )
        val experiments = listOf(
            ExperimentEntity("EXP_BT", ExperimentMode.BLUETOOTH_ONLY.name, "Phone Alpha", "11:11", 256, 2, null, 20.0, 100.0, 2, 0, "COMPLETED", now, now + 500),
            ExperimentEntity("EXP_WF", ExperimentMode.WIFI_DIRECT_ONLY.name, "Phone Beta", "22:22", 2048, 2, null, 12.0, 1400.0, 1, 1, "COMPLETED", now, now + 500),
            ExperimentEntity("EXP_RULE", ExperimentMode.RULE_BASED.name, "Phone Beta", "22:22", 2048, 1, null, 14.0, 1200.0, 1, 0, "COMPLETED", oldTs, oldTs + 500)
        )
        val trials = listOf(
            sampleTrial("t1", "EXP_BT", ExperimentMode.BLUETOOTH_ONLY, TransportType.BLUETOOTH_CLASSIC, 256, 18L, 110.0, 450L, true, now),
            sampleTrial("t2", "EXP_BT", ExperimentMode.BLUETOOTH_ONLY, TransportType.BLUETOOTH_CLASSIC, 256, 22L, 90.0, 450L, true, now),
            sampleTrial("t3", "EXP_WF", ExperimentMode.WIFI_DIRECT_ONLY, TransportType.WIFI_DIRECT, 2048, 12L, 1400.0, 1800L, true, now),
            sampleTrial("t4", "EXP_WF", ExperimentMode.WIFI_DIRECT_ONLY, TransportType.WIFI_DIRECT, 2048, null, null, 1800L, false, now),
            sampleTrial("t5", "EXP_RULE", ExperimentMode.RULE_BASED, TransportType.WIFI_DIRECT, 2048, 14L, 1200.0, 1800L, true, oldTs),
            sampleTrial("t6", "EXP_ML", ExperimentMode.ADAPTIVE_ML, TransportType.WIFI_DIRECT, 2048, 11L, 1500.0, 1750L, true, now)
        )
        val predictions = listOf(
            MLPredictionEntity(
                modelName = "Decision Tree",
                modelVersion = "v1",
                selectedModel = "Decision Tree",
                predictedTransport = TransportType.BLUETOOTH_CLASSIC.name,
                confidencePercent = 88f,
                decisionTreeOutput = TransportType.BLUETOOTH_CLASSIC.name,
                randomForestOutput = TransportType.WIFI_DIRECT.name,
                inferenceTimeMs = 0.8f,
                isFallback = false,
                messageSizeBytes = 256,
                bluetoothLatencyMs = 20L,
                wifiDirectLatencyMs = 15L,
                linkedMessageId = "m1",
                actualTransport = TransportType.BLUETOOTH_CLASSIC.name,
                actualDelivered = true,
                predictionMatchedActual = true,
                timestampMs = now
            )
        )
        val recoveries = listOf(
            RecoveryRecord("m-rec", TransportType.WIFI_DIRECT, TransportType.BLUETOOTH_CLASSIC, 1, true, "Recovered", now)
        )

        val classLoader = javaClass.classLoader!!
        val configJson = classLoader.getResourceAsStream("ml_parity/model_metadata.json")!!
            .bufferedReader().use { it.readText() }
        val offlineEvals = PreprocessingConfig.fromJson(configJson).offlineEvaluations

        val full = AnalyticsAggregator.aggregate(
            filter = AnalyticsFilterState(),
            experiments = experiments,
            trials = trials,
            transmissions = emptyList(),
            measurements = emptyList(),
            predictions = predictions,
            devices = devices,
            offlineModelEvaluations = offlineEvals,
            recoveryHistory = recoveries,
            nowMs = now
        )

        val bt = full.strategyMetrics.first { it.strategyName == "Fixed Bluetooth" }
        assertEquals(2, bt.sampleCount)
        assertEquals(100.0, bt.deliverySuccessRatePercent!!, 0.01)
        assertEquals(20.0, bt.avgLatencyMs!!, 0.01)
        assertEquals(100.0, bt.avgThroughputKbps!!, 0.01)

        val wf = full.strategyMetrics.first { it.strategyName == "Fixed Wi-Fi Direct" }
        assertEquals(2, wf.sampleCount)
        assertEquals(50.0, wf.deliverySuccessRatePercent!!, 0.01)
        assertEquals(100.0, wf.recoverySuccessRatePercent!!, 0.01)

        val dt = full.strategyMetrics.first { it.strategyName == "Decision Tree" }
        assertEquals(1, dt.sampleCount)
        assertEquals(100.0, dt.deliverySuccessRatePercent!!, 0.01)

        val rf = full.strategyMetrics.first { it.strategyName == "Random Forest" }
        assertEquals(1, rf.sampleCount)
        assertEquals(11.0, rf.avgLatencyMs!!, 0.01)

        assertEquals(2, full.linkSelectionDistribution.bluetoothCount)
        assertEquals(4, full.linkSelectionDistribution.wifiDirectCount)
        assertEquals(2, full.modelEvaluations.size)
        assertNotNull(full.modelEvaluations.first().confusionMatrix)

        // Filter by Date (LAST_7_DAYS excludes oldTs EXP_RULE)
        val recentOnly = AnalyticsAggregator.aggregate(
            filter = AnalyticsFilterState(dateRange = AnalyticsDateRange.LAST_7_DAYS),
            experiments = experiments,
            trials = trials,
            transmissions = emptyList(),
            measurements = emptyList(),
            predictions = predictions,
            devices = devices,
            offlineModelEvaluations = offlineEvals,
            recoveryHistory = recoveries,
            nowMs = now
        )
        assertEquals(5, recentOnly.totalFilteredTrials)

        // Filter by Experiment ID, Device, Message Size, Transport, Model
        val byExp = AnalyticsAggregator.aggregate(
            filter = AnalyticsFilterState(experimentId = "EXP_BT", deviceAddress = "11:11", messageSizeBytes = 256, transport = TransportType.BLUETOOTH_CLASSIC),
            experiments = experiments,
            trials = trials,
            transmissions = emptyList(),
            measurements = emptyList(),
            predictions = predictions,
            devices = devices,
            offlineModelEvaluations = offlineEvals,
            recoveryHistory = recoveries,
            nowMs = now
        )
        assertEquals(2, byExp.totalFilteredTrials)

        val byModel = AnalyticsAggregator.aggregate(
            filter = AnalyticsFilterState(modelFilter = AnalyticsModelFilter.DECISION_TREE),
            experiments = experiments,
            trials = trials,
            transmissions = emptyList(),
            measurements = emptyList(),
            predictions = predictions,
            devices = devices,
            offlineModelEvaluations = offlineEvals,
            recoveryHistory = recoveries,
            nowMs = now
        )
        assertEquals(1, byModel.modelEvaluations.size)
        assertTrue(byModel.modelEvaluations.single().modelName.contains("Decision Tree"))
    }
}
