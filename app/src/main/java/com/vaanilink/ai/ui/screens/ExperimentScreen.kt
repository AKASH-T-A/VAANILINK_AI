package com.vaanilink.ai.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaanilink.ai.data.local.entity.ExperimentEntity
import com.vaanilink.ai.domain.model.ExperimentMode
import com.vaanilink.ai.domain.model.ExperimentTrialRecord
import com.vaanilink.ai.domain.model.TransportType
import com.vaanilink.ai.ui.components.SectionHeader
import com.vaanilink.ai.ui.components.StatusBadge
import com.vaanilink.ai.ui.components.UnavailableStateBanner
import com.vaanilink.ai.ui.components.VaaniCard
import com.vaanilink.ai.ui.theme.StatusError
import com.vaanilink.ai.ui.theme.StatusSuccess
import com.vaanilink.ai.ui.theme.StatusWarning
import com.vaanilink.ai.ui.viewmodel.ExperimentViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExperimentScreen(
    viewModel: ExperimentViewModel
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isRunning = state.runStatus.isRunning

    val payloads = listOf(128, 256, 512, 1024, 4096)
    val trialCounts = listOf(5, 10, 25, 50)
    val durations: List<Int?> = listOf(null, 30, 60, 120)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            SectionHeader(
                title = "Experiment Mode",
                subtitle = "Collect real Bluetooth & Wi-Fi Direct benchmark datasets"
            )
        }

        item {
            VaaniCard {
                Text("Experiment Configuration", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = state.config.experimentId,
                        onValueChange = { viewModel.updateExperimentId(it) },
                        label = { Text("Experiment ID") },
                        singleLine = true,
                        enabled = !isRunning,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { viewModel.generateNewExperimentId() },
                        enabled = !isRunning
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "New Experiment ID")
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text("Connected Target Device", style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(6.dp))
                if (state.connectedPeers.isEmpty()) {
                    Text(
                        text = "No peer currently connected. Connect via Bluetooth Classic or Wi-Fi Direct on Discovery first.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = StatusWarning
                    )
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = state.config.selectedPeerAddress == null,
                            onClick = { viewModel.selectPeer(null) },
                            enabled = !isRunning,
                            label = { Text("Auto (Active Link)") }
                        )
                        state.connectedPeers.forEach { peer ->
                            FilterChip(
                                selected = state.config.selectedPeerAddress == peer.address,
                                onClick = { viewModel.selectPeer(peer) },
                                enabled = !isRunning,
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (peer.transport == TransportType.BLUETOOTH_CLASSIC) {
                                            Icons.Rounded.Bluetooth
                                        } else {
                                            Icons.Rounded.Wifi
                                        },
                                        contentDescription = null
                                    )
                                },
                                label = { Text("${peer.name} (${peer.transport.displayName})") }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text("Experiment Mode", style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExperimentMode.entries.forEach { mode ->
                        FilterChip(
                            selected = state.config.mode == mode,
                            onClick = { viewModel.updateMode(mode) },
                            enabled = !isRunning,
                            label = { Text(mode.label) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text("Message Size", style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    payloads.forEach { bytes ->
                        FilterChip(
                            selected = state.config.payloadBytes == bytes,
                            onClick = { viewModel.updatePayloadBytes(bytes) },
                            enabled = !isRunning,
                            label = { Text("$bytes B") }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text("Number of Trials", style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    trialCounts.forEach { count ->
                        FilterChip(
                            selected = state.config.trialCount == count,
                            onClick = { viewModel.updateTrialCount(count) },
                            enabled = !isRunning,
                            label = { Text("$count trials") }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text("Test Duration Limit", style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    durations.forEach { secs ->
                        FilterChip(
                            selected = state.config.maxDurationSeconds == secs,
                            onClick = { viewModel.updateMaxDurationSeconds(secs) },
                            enabled = !isRunning,
                            label = { Text(secs?.let { "${it}s" } ?: "No Limit") }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (isRunning) {
                        Button(
                            onClick = { viewModel.stopExperiment() },
                            colors = ButtonDefaults.buttonColors(containerColor = StatusError),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Stop Experiment")
                        }
                    } else {
                        Button(
                            onClick = { viewModel.startExperiment() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Start Experiment")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { viewModel.exportDatasetCsv() },
                        enabled = !isRunning,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Export CSV Dataset")
                    }
                    OutlinedButton(
                        onClick = { viewModel.clearHistory() },
                        enabled = !isRunning && (state.trials.isNotEmpty() || state.summaries.isNotEmpty())
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Clear")
                    }
                }

                if (isRunning && state.runStatus.totalTrials > 0) {
                    Spacer(modifier = Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = {
                            state.runStatus.completedTrials.toFloat() /
                                state.runStatus.totalTrials.coerceAtLeast(1)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                state.runStatus.statusMessage?.let { msg ->
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                state.exportStatusMessage?.let { msg ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        if (state.summaries.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Experiment Runs",
                    subtitle = "${state.summaries.size} saved runs"
                )
            }
            items(state.summaries, key = { "sum_${it.experimentId}" }) { summary ->
                ExperimentSummaryCard(summary = summary)
            }
        }

        item {
            SectionHeader(
                title = "Trial History",
                subtitle = "${state.trials.size} recorded dataset rows"
            )
        }

        if (state.trials.isEmpty()) {
            item {
                UnavailableStateBanner(
                    title = "No Experiment Trials Recorded Yet",
                    description = "Connect via Bluetooth Classic or Wi-Fi Direct and start an experiment to collect real pre-transmission features, transmission/ACK durations, throughput, and target labels.",
                    icon = Icons.Rounded.Science
                )
            }
        } else {
            items(state.trials, key = { it.trialId }) { trial ->
                ExperimentTrialCard(trial = trial)
            }
        }
    }
}

@Composable
private fun ExperimentSummaryCard(summary: ExperimentEntity) {
    val badgeColor = when (summary.status) {
        "COMPLETED" -> StatusSuccess
        "RUNNING" -> StatusWarning
        else -> StatusError
    }
    VaaniCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(summary.experimentId, style = MaterialTheme.typography.titleMedium)
            StatusBadge(label = summary.status, color = badgeColor)
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Mode: ${summary.transportMode} • Payload: ${summary.payloadBytes} B • ${summary.successCount}/${summary.trialCount} delivered",
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            text = "Avg Latency: ${
                summary.avgLatencyMs?.let { String.format(Locale.US, "%.1f ms", it) } ?: "Unavailable"
            } • Avg Throughput: ${
                summary.avgThroughputKbps?.let { String.format(Locale.US, "%.1f kbps", it) } ?: "Unavailable"
            }",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ExperimentTrialCard(trial: ExperimentTrialRecord) {
    val formatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    VaaniCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${trial.experimentId} #${trial.trialIndex} • ${trial.transport.displayName}",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            StatusBadge(
                label = if (trial.delivered) "Delivered" else "Failed",
                color = if (trial.delivered) StatusSuccess else StatusError
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Send Time: ${trial.sendDurationMs?.let { "$it ms" } ?: "Unavailable"} • ACK Latency: ${
                trial.ackLatencyMs?.let { "$it ms" } ?: "Unavailable"
            }",
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            text = "Throughput: ${
                trial.throughputKbps?.let { String.format(Locale.US, "%.2f kbps", it) } ?: "Unavailable"
            } • Conn Overhead: ${trial.connectionOverheadMs?.let { "$it ms" } ?: "Unavailable"}",
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            text = "Policy Label: ${trial.preferredLinkLabel} • ${trial.messageSizeBytes} B • ${formatter.format(Date(trial.timestampMs))}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
