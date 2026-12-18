package com.vaanilink.ai.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Stores each individual experiment trial with:
 * - Pre-transmission ML input features (never leaking the trial's own outcome)
 * - Post-transmission observed metrics (transmission time, ACK time, throughput, connection overhead, delivery success)
 * - Target label (preferred_link) derived from LinkSelectionPolicy
 */
@Entity(tableName = "experiment_trials")
data class ExperimentTrialEntity(
    @PrimaryKey val trialId: String,
    val experimentId: String,
    val trialIndex: Int,
    val experimentMode: String,
    val actualTransport: String,
    val bluetoothAvailable: Boolean,
    val wifiDirectAvailable: Boolean,
    val bluetoothDiscoveryTimeMs: Long?,
    val wifiDirectDiscoveryTimeMs: Long?,
    val bluetoothConnectionTimeMs: Long?,
    val wifiDirectConnectionTimeMs: Long?,
    val bluetoothLatencyMs: Long?,
    val wifiDirectLatencyMs: Long?,
    val bluetoothThroughputKbps: Double?,
    val wifiDirectThroughputKbps: Double?,
    val bluetoothRssiDbm: Int?,
    val wifiDirectRssiDbm: Int?,
    val messageSizeBytes: Int,
    val preferredLink: String,
    val sendDurationMs: Long?,
    val ackLatencyMs: Long?,
    val achievedThroughputKbps: Double?,
    val connectionOverheadMs: Long?,
    val retryCount: Int,
    val delivered: Boolean,
    val timestampMs: Long
)
