package com.vaanilink.ai.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "experiments")
data class ExperimentEntity(
    @PrimaryKey val experimentId: String,
    val transportMode: String,
    val targetDeviceName: String?,
    val targetDeviceAddress: String?,
    val payloadBytes: Int,
    val trialCount: Int,
    val maxDurationSeconds: Int?,
    val avgLatencyMs: Double?,
    val avgThroughputKbps: Double?,
    val successCount: Int,
    val failureCount: Int,
    val status: String,
    val startedAtMs: Long,
    val completedAtMs: Long?
)
