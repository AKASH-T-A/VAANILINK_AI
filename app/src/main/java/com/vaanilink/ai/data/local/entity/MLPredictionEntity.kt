package com.vaanilink.ai.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "ml_predictions")
data class MLPredictionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val modelName: String,
    val modelVersion: String,
    val selectedModel: String,
    val predictedTransport: String,
    val confidencePercent: Float?,
    val decisionTreeOutput: String?,
    val randomForestOutput: String?,
    val inferenceTimeMs: Float?,
    val isFallback: Boolean,
    val messageSizeBytes: Int,
    val bluetoothLatencyMs: Long?,
    val wifiDirectLatencyMs: Long?,
    val linkedMessageId: String?,
    val actualTransport: String?,
    val actualDelivered: Boolean?,
    val predictionMatchedActual: Boolean?,
    val timestampMs: Long
)
