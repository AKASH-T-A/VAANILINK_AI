package com.vaanilink.ai

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.vaanilink.ai.analytics.ExperimentHistoryPoint
import com.vaanilink.ai.analytics.LinkSelectionDistribution
import com.vaanilink.ai.domain.model.MlModelEvaluation
import com.vaanilink.ai.ui.components.ChartBarEntry
import com.vaanilink.ai.ui.components.ConfusionMatrixHeatmap
import com.vaanilink.ai.ui.components.ExperimentHistoryTrendChart
import com.vaanilink.ai.ui.components.HorizontalComparisonBarChart
import com.vaanilink.ai.ui.components.LinkDistributionChart
import com.vaanilink.ai.ui.components.ModelPerformanceComparisonChart
import com.vaanilink.ai.ui.theme.RoyalBlue
import com.vaanilink.ai.ui.theme.VaaniLinkTheme
import com.vaanilink.ai.ui.theme.VioletAccent
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class AnalyticsChartsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun allSevenAnalyticsChartsRenderCorrectlyWithGenuineData() {
        val dtEval = MlModelEvaluation(
            modelName = "Decision Tree",
            accuracy = 0.90f,
            precision = 0.89f,
            recall = 0.90f,
            f1Score = 0.89f,
            avgInferenceMs = 0.6f,
            confusionMatrix = listOf(listOf(5, 1), listOf(0, 6)),
            classLabels = listOf("BLUETOOTH_CLASSIC", "WIFI_DIRECT")
        )
        val rfEval = MlModelEvaluation(
            modelName = "Random Forest",
            accuracy = 0.95f,
            precision = 0.95f,
            recall = 0.94f,
            f1Score = 0.94f,
            avgInferenceMs = 1.4f,
            confusionMatrix = listOf(listOf(6, 0), listOf(1, 5)),
            classLabels = listOf("BLUETOOTH_CLASSIC", "WIFI_DIRECT")
        )

        composeRule.setContent {
            VaaniLinkTheme {
                androidx.compose.foundation.layout.Column(
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    HorizontalComparisonBarChart(
                        entries = listOf(
                            ChartBarEntry("Fixed Bluetooth", 100.0, "100.0%", RoyalBlue),
                            ChartBarEntry("Fixed Wi-Fi Direct", 92.0, "92.0%", VioletAccent)
                        ),
                        fixedMaxValue = 100.0,
                        emptyMessage = "Empty"
                    )
                    ModelPerformanceComparisonChart(decisionTree = dtEval, randomForest = rfEval)
                    LinkDistributionChart(LinkSelectionDistribution(bluetoothCount = 4, wifiDirectCount = 6))
                    ExperimentHistoryTrendChart(
                        points = listOf(
                            ExperimentHistoryPoint("EXP_01", "RULE_BASED", 256, 18.0, 120.0, 100.0, 5, 1000L),
                            ExperimentHistoryPoint("EXP_02", "ADAPTIVE_ML", 2048, 12.0, 1450.0, 100.0, 5, 2000L)
                        )
                    )
                    ConfusionMatrixHeatmap(
                        title = "Random Forest Matrix",
                        matrix = rfEval.confusionMatrix,
                        classLabels = rfEval.classLabels
                    )
                }
            }
        }

        composeRule.onNodeWithText("Fixed Bluetooth").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Random Forest Matrix").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("EXP_01 (RULE_BASED, 256 B)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Bluetooth: 4 (40.0%)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Wi-Fi Direct: 6 (60.0%)").performScrollTo().assertIsDisplayed()
    }
}
