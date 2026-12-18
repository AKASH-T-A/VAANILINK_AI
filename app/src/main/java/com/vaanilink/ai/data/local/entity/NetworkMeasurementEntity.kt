package com.vaanilink.ai.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "network_measurements")
data class NetworkMeasurementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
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
    val messageSizeBytes: Int?,
    val selectedTransport: String,
    val ackStatus: String,
    val deliveryOutcome: String,
    val retryCount: Int,
    val timestampMs: Long
)
