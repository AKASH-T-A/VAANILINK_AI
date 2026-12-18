package com.vaanilink.ai.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "transmission_history")
data class TransmissionHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val messageId: String,
    val transport: String,
    val messageSizeBytes: Int,
    val sendDurationMs: Long?,
    val ackLatencyMs: Long?,
    val throughputKbps: Double?,
    val ackStatus: String,
    val deliveryOutcome: String,
    val retryCount: Int,
    val rssiDbm: Int?,
    val timestampMs: Long
)
