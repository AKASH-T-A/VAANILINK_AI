package com.vaanilink.ai.ml

import android.content.Context
import com.vaanilink.ai.domain.model.HardwareAvailability
import com.vaanilink.ai.domain.model.MlModelEvaluation
import com.vaanilink.ai.domain.model.TransportEndpointState
import com.vaanilink.ai.domain.model.TransportType
import org.json.JSONObject

data class PreprocessingConfig(
    val modelVersion: String,
    val featureColumns: List<String>,
    val imputerMedians: Map<String, Float>,
    val classMapping: Map<Int, TransportType>,
    val offlineEvaluations: List<MlModelEvaluation>
) {
    companion object {
        val DEFAULT_FEATURE_COLUMNS = listOf(
            "bluetooth_available",
            "wifi_direct_available",
            "bluetooth_discovery_time",
            "wifi_discovery_time",
            "bluetooth_connection_time",
            "wifi_connection_time",
            "bluetooth_latency",
            "wifi_latency",
            "bluetooth_throughput",
            "wifi_throughput",
            "bluetooth_rssi",
            "wifi_rssi",
            "message_size"
        )

        val DEFAULT_CLASS_MAPPING = mapOf(
            0 to TransportType.BLUETOOTH_CLASSIC,
            1 to TransportType.WIFI_DIRECT
        )

        fun defaultUnloaded(): PreprocessingConfig = PreprocessingConfig(
            modelVersion = "unavailable",
            featureColumns = DEFAULT_FEATURE_COLUMNS,
            imputerMedians = emptyMap(),
            classMapping = DEFAULT_CLASS_MAPPING,
            offlineEvaluations = emptyList()
        )

        fun fromJson(jsonText: String): PreprocessingConfig {
            val root = JSONObject(jsonText)
            val version = root.optString("generated_at_utc", "unknown")

            val featureCols = mutableListOf<String>()
            val colsJson = root.optJSONArray("feature_columns")
            if (colsJson != null) {
                for (i in 0 until colsJson.length()) {
                    featureCols += colsJson.getString(i)
                }
            } else {
                featureCols += DEFAULT_FEATURE_COLUMNS
            }

            val medians = mutableMapOf<String, Float>()
            val mediansObj = root.optJSONObject("imputer_medians")
            if (mediansObj != null) {
                val keys = mediansObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    medians[key] = mediansObj.getDouble(key).toFloat()
                }
            }

            val classMap = mutableMapOf<Int, TransportType>()
            val classObj = root.optJSONObject("class_mapping")
            if (classObj != null) {
                val keys = classObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val idx = key.toIntOrNull() ?: continue
                    val name = classObj.getString(key)
                    val transport = TransportType.entries.firstOrNull { it.name == name }
                        ?: TransportType.NONE
                    classMap[idx] = transport
                }
            } else {
                classMap.putAll(DEFAULT_CLASS_MAPPING)
            }

            val classLabels = classMap.entries
                .sortedBy { it.key }
                .map { it.value.name }
                .ifEmpty { listOf("BLUETOOTH_CLASSIC", "WIFI_DIRECT") }

            val evals = mutableListOf<MlModelEvaluation>()
            val modelsObj = root.optJSONObject("models")
            if (modelsObj != null) {
                val modelKeys = modelsObj.keys()
                while (modelKeys.hasNext()) {
                    val modelName = modelKeys.next()
                    val m = modelsObj.getJSONObject(modelName)
                    val cmArray = m.optJSONArray("confusion_matrix")
                    val matrix = if (cmArray != null) {
                        buildList<List<Int>> {
                            for (r in 0 until cmArray.length()) {
                                val rowArr = cmArray.optJSONArray(r) ?: continue
                                add(
                                    buildList<Int> {
                                        for (c in 0 until rowArr.length()) {
                                            add(rowArr.optInt(c))
                                        }
                                    }
                                )
                            }
                        }
                    } else {
                        null
                    }
                    evals += MlModelEvaluation(
                        modelName = modelName,
                        accuracy = m.optDouble("accuracy").takeIf { !it.isNaN() }?.toFloat(),
                        precision = m.optDouble("precision").takeIf { !it.isNaN() }?.toFloat(),
                        recall = m.optDouble("recall").takeIf { !it.isNaN() }?.toFloat(),
                        f1Score = m.optDouble("macro_f1").takeIf { !it.isNaN() }?.toFloat(),
                        avgInferenceMs = null,
                        confusionMatrix = matrix,
                        classLabels = classLabels
                    )
                }
            }

            return PreprocessingConfig(
                modelVersion = version,
                featureColumns = featureCols,
                imputerMedians = medians,
                classMapping = classMap,
                offlineEvaluations = evals
            )
        }
    }
}

data class ExtractedFeatureVector(
    val values: FloatArray,
    val featureMap: Map<String, Float>,
    val bluetoothAvailable: Boolean,
    val wifiDirectAvailable: Boolean,
    val messageSizeBytes: Int
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ExtractedFeatureVector) return false
        return values.contentEquals(other.values) &&
            bluetoothAvailable == other.bluetoothAvailable &&
            wifiDirectAvailable == other.wifiDirectAvailable &&
            messageSizeBytes == other.messageSizeBytes
    }

    override fun hashCode(): Int {
        var result = values.contentHashCode()
        result = 31 * result + bluetoothAvailable.hashCode()
        result = 31 * result + wifiDirectAvailable.hashCode()
        result = 31 * result + messageSizeBytes
        return result
    }
}

/**
 * Extracts and aligns live Bluetooth Classic + Wi-Fi Direct measurements into the exact
 * 13-feature float32 vector expected by the Python-exported ONNX pipelines.
 */
class FeatureExtractor(
    private val configProvider: () -> PreprocessingConfig = { PreprocessingConfig.defaultUnloaded() }
) {
    fun loadConfigFromAssets(context: Context, assetPath: String = "ml/model_metadata.json"): PreprocessingConfig? {
        return runCatching {
            context.assets.open(assetPath).bufferedReader().use { reader ->
                PreprocessingConfig.fromJson(reader.readText())
            }
        }.getOrNull()
    }

    /**
     * Builds a 13-element FloatArray matching VaaniLink_ML FEATURE_COLUMNS order.
     * When passNanForMissing=true, missing numeric measurements remain Float.NaN so the
     * embedded ONNX SimpleImputer executes identically to Python's inference pipeline.
     */
    fun extract(
        bluetoothState: TransportEndpointState,
        wifiDirectState: TransportEndpointState,
        messageSizeBytes: Int,
        passNanForMissing: Boolean = true
    ): ExtractedFeatureVector {
        val btAvail = bluetoothState.hardwareAvailability == HardwareAvailability.SUPPORTED_ENABLED
        val wifiAvail = wifiDirectState.hardwareAvailability == HardwareAvailability.SUPPORTED_ENABLED

        return extractFromRaw(
            bluetoothAvailable = btAvail,
            wifiDirectAvailable = wifiAvail,
            bluetoothDiscoveryTimeMs = bluetoothState.metrics.discoveryTimeMs,
            wifiDiscoveryTimeMs = wifiDirectState.metrics.discoveryTimeMs,
            bluetoothConnectionTimeMs = bluetoothState.metrics.connectionTimeMs,
            wifiConnectionTimeMs = wifiDirectState.metrics.connectionTimeMs,
            bluetoothLatencyMs = bluetoothState.metrics.latencyMs,
            wifiLatencyMs = wifiDirectState.metrics.latencyMs,
            bluetoothThroughputKbps = bluetoothState.metrics.throughputKbps,
            wifiThroughputKbps = wifiDirectState.metrics.throughputKbps,
            bluetoothRssiDbm = bluetoothState.metrics.signalStrengthDbm,
            wifiRssiDbm = wifiDirectState.metrics.signalStrengthDbm,
            messageSizeBytes = messageSizeBytes,
            passNanForMissing = passNanForMissing
        )
    }

    fun extractFromRaw(
        bluetoothAvailable: Boolean,
        wifiDirectAvailable: Boolean,
        bluetoothDiscoveryTimeMs: Long?,
        wifiDiscoveryTimeMs: Long?,
        bluetoothConnectionTimeMs: Long?,
        wifiConnectionTimeMs: Long?,
        bluetoothLatencyMs: Long?,
        wifiLatencyMs: Long?,
        bluetoothThroughputKbps: Double?,
        wifiThroughputKbps: Double?,
        bluetoothRssiDbm: Int?,
        wifiRssiDbm: Int?,
        messageSizeBytes: Int,
        passNanForMissing: Boolean = true
    ): ExtractedFeatureVector {
        val cfg = configProvider()
        val rawMap = mapOf(
            "bluetooth_available" to if (bluetoothAvailable) 1.0f else 0.0f,
            "wifi_direct_available" to if (wifiDirectAvailable) 1.0f else 0.0f,
            "bluetooth_discovery_time" to toFloatOrMissing(bluetoothDiscoveryTimeMs?.toDouble(), "bluetooth_discovery_time", cfg, passNanForMissing),
            "wifi_discovery_time" to toFloatOrMissing(wifiDiscoveryTimeMs?.toDouble(), "wifi_discovery_time", cfg, passNanForMissing),
            "bluetooth_connection_time" to toFloatOrMissing(bluetoothConnectionTimeMs?.toDouble(), "bluetooth_connection_time", cfg, passNanForMissing),
            "wifi_connection_time" to toFloatOrMissing(wifiConnectionTimeMs?.toDouble(), "wifi_connection_time", cfg, passNanForMissing),
            "bluetooth_latency" to toFloatOrMissing(bluetoothLatencyMs?.toDouble(), "bluetooth_latency", cfg, passNanForMissing),
            "wifi_latency" to toFloatOrMissing(wifiLatencyMs?.toDouble(), "wifi_latency", cfg, passNanForMissing),
            "bluetooth_throughput" to toFloatOrMissing(bluetoothThroughputKbps, "bluetooth_throughput", cfg, passNanForMissing),
            "wifi_throughput" to toFloatOrMissing(wifiThroughputKbps, "wifi_throughput", cfg, passNanForMissing),
            "bluetooth_rssi" to toFloatOrMissing(bluetoothRssiDbm?.toDouble(), "bluetooth_rssi", cfg, passNanForMissing),
            "wifi_rssi" to toFloatOrMissing(wifiRssiDbm?.toDouble(), "wifi_rssi", cfg, passNanForMissing),
            "message_size" to messageSizeBytes.coerceAtLeast(1).toFloat()
        )

        val orderedCols = cfg.featureColumns.ifEmpty { PreprocessingConfig.DEFAULT_FEATURE_COLUMNS }
        val vector = FloatArray(orderedCols.size) { index ->
            rawMap[orderedCols[index]] ?: Float.NaN
        }

        return ExtractedFeatureVector(
            values = vector,
            featureMap = rawMap,
            bluetoothAvailable = bluetoothAvailable,
            wifiDirectAvailable = wifiDirectAvailable,
            messageSizeBytes = messageSizeBytes
        )
    }

    private fun toFloatOrMissing(
        value: Double?,
        columnName: String,
        cfg: PreprocessingConfig,
        passNanForMissing: Boolean
    ): Float {
        if (value != null && !value.isNaN()) {
            return value.toFloat()
        }
        return if (passNanForMissing) {
            Float.NaN
        } else {
            cfg.imputerMedians[columnName] ?: Float.NaN
        }
    }
}
