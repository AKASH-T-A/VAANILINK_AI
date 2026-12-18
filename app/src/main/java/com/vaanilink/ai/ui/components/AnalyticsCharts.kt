package com.vaanilink.ai.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vaanilink.ai.analytics.ExperimentHistoryPoint
import com.vaanilink.ai.analytics.LinkSelectionDistribution
import com.vaanilink.ai.domain.model.MlModelEvaluation
import com.vaanilink.ai.ui.theme.NavyPrimary
import com.vaanilink.ai.ui.theme.RoyalBlue
import com.vaanilink.ai.ui.theme.RoyalBlueSoft
import com.vaanilink.ai.ui.theme.StatusSuccess
import com.vaanilink.ai.ui.theme.StatusWarning
import com.vaanilink.ai.ui.theme.VioletAccent
import java.util.Locale

data class ChartBarEntry(
    val label: String,
    val value: Double?,
    val formattedValue: String,
    val color: Color
)

@Composable
fun HorizontalComparisonBarChart(
    entries: List<ChartBarEntry>,
    fixedMaxValue: Double? = null,
    emptyMessage: String
) {
    val nonNullValues = entries.mapNotNull { it.value }
    if (nonNullValues.isEmpty()) {
        Text(
            text = emptyMessage,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }

    val maxVal = (fixedMaxValue ?: (nonNullValues.maxOrNull() ?: 1.0)).coerceAtLeast(1.0)
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        entries.forEach { entry ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = entry.label,
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = entry.formattedValue,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (entry.value != null) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(12.dp)
                ) {
                    drawRoundRect(
                        color = trackColor,
                        size = size,
                        cornerRadius = CornerRadius(12f, 12f)
                    )
                    val fraction = entry.value?.let { (it / maxVal).toFloat().coerceIn(0f, 1f) } ?: 0f
                    if (fraction > 0f) {
                        drawRoundRect(
                            color = entry.color,
                            size = Size(size.width * fraction, size.height),
                            cornerRadius = CornerRadius(12f, 12f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ModelPerformanceComparisonChart(
    decisionTree: MlModelEvaluation?,
    randomForest: MlModelEvaluation?
) {
    val metricPairs = listOf(
        "Accuracy" to (decisionTree?.accuracy to randomForest?.accuracy),
        "Precision" to (decisionTree?.precision to randomForest?.precision),
        "Recall" to (decisionTree?.recall to randomForest?.recall),
        "Macro-F1" to (decisionTree?.f1Score to randomForest?.f1Score)
    )
    val hasAny = metricPairs.any { it.second.first != null || it.second.second != null }
    if (!hasAny) {
        Text(
            text = "Genuine ML comparison chart will render once Decision Tree and Random Forest evaluation metrics are available.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LegendDot("Decision Tree", RoyalBlue)
            LegendDot("Random Forest", VioletAccent)
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
        ) {
            val groupWidth = size.width / metricPairs.size.toFloat()
            val barWidth = groupWidth * 0.28f
            val maxH = size.height * 0.88f

            metricPairs.forEachIndexed { idx, (_, scores) ->
                val xStart = idx * groupWidth + groupWidth * 0.16f
                val dtVal = scores.first?.coerceIn(0f, 1f) ?: 0f
                val rfVal = scores.second?.coerceIn(0f, 1f) ?: 0f

                if (scores.first != null) {
                    drawRoundRect(
                        color = RoyalBlue,
                        topLeft = Offset(xStart, size.height - dtVal * maxH),
                        size = Size(barWidth, dtVal * maxH),
                        cornerRadius = CornerRadius(10f, 10f)
                    )
                }
                if (scores.second != null) {
                    drawRoundRect(
                        color = VioletAccent,
                        topLeft = Offset(xStart + barWidth + 8f, size.height - rfVal * maxH),
                        size = Size(barWidth, rfVal * maxH),
                        cornerRadius = CornerRadius(10f, 10f)
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            metricPairs.forEach { (name, scores) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(name, style = MaterialTheme.typography.labelSmall)
                    Text(
                        text = "${scores.first?.let { String.format(Locale.US, "%.0f%%", it * 100f) } ?: "N/A"} / ${
                            scores.second?.let { String.format(Locale.US, "%.0f%%", it * 100f) } ?: "N/A"
                        }",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun LinkDistributionChart(
    distribution: LinkSelectionDistribution
) {
    if (distribution.total == 0) {
        Text(
            text = "No recorded link selections or transmissions match the active filters.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }

    val btFrac = distribution.bluetoothCount.toFloat() / distribution.total.toFloat()
    val wifiFrac = distribution.wifiDirectCount.toFloat() / distribution.total.toFloat()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .clip(RoundedCornerShape(12.dp))
        ) {
            val btWidth = size.width * btFrac
            if (btWidth > 0f) {
                drawRect(color = RoyalBlue, size = Size(btWidth, size.height))
            }
            if (wifiFrac > 0f) {
                drawRect(
                    color = VioletAccent,
                    topLeft = Offset(btWidth, 0f),
                    size = Size(size.width - btWidth, size.height)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            LegendDot(
                "Bluetooth: ${distribution.bluetoothCount} (${String.format(Locale.US, "%.1f%%", btFrac * 100f)})",
                RoyalBlue
            )
            LegendDot(
                "Wi-Fi Direct: ${distribution.wifiDirectCount} (${String.format(Locale.US, "%.1f%%", wifiFrac * 100f)})",
                VioletAccent
            )
        }
    }
}

@Composable
fun ExperimentHistoryTrendChart(
    points: List<ExperimentHistoryPoint>
) {
    if (points.isEmpty()) {
        Text(
            text = "No experiment runs match the current filters.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }

    val latencies = points.mapNotNull { it.avgLatencyMs }
    val maxLat = (latencies.maxOrNull() ?: 1.0).coerceAtLeast(1.0)
    val lineColor = RoyalBlueSoft

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (latencies.isNotEmpty()) {
            Text(
                text = "Average Latency Across Experiment Runs (ms)",
                style = MaterialTheme.typography.labelLarge
            )
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
            ) {
                val validIndices = points.mapIndexedNotNull { idx, pt ->
                    pt.avgLatencyMs?.let { idx to it }
                }
                if (validIndices.size >= 2) {
                    val path = Path()
                    validIndices.forEachIndexed { order, (idx, lat) ->
                        val x = if (points.size <= 1) size.width / 2f else {
                            (idx.toFloat() / (points.size - 1)) * (size.width - 24f) + 12f
                        }
                        val y = size.height - ((lat / maxLat).toFloat() * (size.height - 24f)) - 12f
                        if (order == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path = path, color = lineColor, style = Stroke(width = 5f))
                }
                validIndices.forEach { (idx, lat) ->
                    val x = if (points.size <= 1) size.width / 2f else {
                        (idx.toFloat() / (points.size - 1)) * (size.width - 24f) + 12f
                    }
                    val y = size.height - ((lat / maxLat).toFloat() * (size.height - 24f)) - 12f
                    drawCircle(color = VioletAccent, radius = 9f, center = Offset(x, y))
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            points.takeLast(6).reversed().forEach { pt ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${pt.experimentId} (${pt.modeLabel}, ${pt.payloadBytes} B)",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = buildString {
                            append(pt.deliveryRatePercent?.let {
                                String.format(Locale.US, "%.0f%% ok", it)
                            } ?: "N/A")
                            pt.avgLatencyMs?.let {
                                append(String.format(Locale.US, " • %.1f ms", it))
                            }
                        },
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
fun ConfusionMatrixHeatmap(
    title: String,
    matrix: List<List<Int>>?,
    classLabels: List<String>
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (matrix.isNullOrEmpty()) {
            Text(
                text = "Confusion matrix unavailable until model evaluation metrics are loaded.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return
        }

        val maxCount = matrix.flatten().maxOrNull()?.coerceAtLeast(1) ?: 1
        val shortLabels = classLabels.map {
            when {
                it.contains("BLUETOOTH") -> "BT"
                it.contains("WIFI") -> "Wi-Fi"
                else -> it.take(6)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(modifier = Modifier.size(44.dp))
            shortLabels.forEach { colLabel ->
                Text(
                    text = "Pred $colLabel",
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        matrix.forEachIndexed { rIdx, row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Act ${shortLabels.getOrElse(rIdx) { rIdx.toString() }}",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.size(width = 44.dp, height = 20.dp)
                )
                row.forEachIndexed { cIdx, count ->
                    val intensity = (count.toFloat() / maxCount.toFloat()).coerceIn(0.12f, 1f)
                    val cellColor = if (rIdx == cIdx) {
                        RoyalBlue.copy(alpha = intensity)
                    } else {
                        StatusWarning.copy(alpha = intensity)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(cellColor)
                            .padding(4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = count.toString(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (intensity > 0.45f) Color.White else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(RoundedCornerShape(50))
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
