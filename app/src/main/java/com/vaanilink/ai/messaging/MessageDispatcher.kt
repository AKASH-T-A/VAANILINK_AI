package com.vaanilink.ai.messaging

import com.vaanilink.ai.data.repository.NetworkPerformanceCalculator
import com.vaanilink.ai.domain.model.TransportConnectionState
import com.vaanilink.ai.domain.model.TransportType
import com.vaanilink.ai.domain.model.recipient
import com.vaanilink.ai.transport.PeerTransportManager

data class DispatchResult(
    val payloadBytes: Int,
    val sendDurationMs: Long
)

/**
 * Dispatches encoded MessageProtocol packets to the appropriate underlying
 * Bluetooth Classic or Wi-Fi Direct transport driver and measures write duration.
 */
class MessageDispatcher(
    private val bluetoothManager: PeerTransportManager? = null,
    private val wifiDirectManager: PeerTransportManager? = null
) {
    private fun driverFor(transport: TransportType): PeerTransportManager? = when (transport) {
        TransportType.BLUETOOTH_CLASSIC -> bluetoothManager
        TransportType.WIFI_DIRECT -> wifiDirectManager
        TransportType.NONE -> null
    }

    fun isTransportConnected(transport: TransportType): Boolean {
        return driverFor(transport)?.state?.value?.connectionState == TransportConnectionState.CONNECTED
    }

    fun connectedPeerId(transport: TransportType): String {
        val state = driverFor(transport)?.state?.value
        return state?.recipient ?: "peer"
    }

    fun resolveRecipient(transport: TransportType, requested: String): String {
        val endpoint = driverFor(transport)?.state?.value ?: return requested
        return if (requested == endpoint.connectedDeviceAddress) endpoint.recipient else requested
    }

    fun connectedDrivers(): List<PeerTransportManager> {
        return listOfNotNull(bluetoothManager, wifiDirectManager)
    }

    suspend fun dispatch(packet: MessagePacket): DispatchResult? {
        val driver = driverFor(packet.transport) ?: return null
        if (driver.state.value.connectionState != TransportConnectionState.CONNECTED) {
            return null
        }
        val encoded = MessageProtocol.encode(packet)
        val payloadBytes = packet.content.toByteArray(Charsets.UTF_8).size
        val startNs = System.nanoTime()
        val ok = driver.sendEncodedFrame(encoded)
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        return if (ok) {
            DispatchResult(
                payloadBytes = payloadBytes.coerceAtLeast(1),
                sendDurationMs = elapsedMs
            )
        } else {
            null
        }
    }

    fun recordAckTelemetry(transport: TransportType, latencyMs: Long, payloadBytes: Int) {
        val driver = driverFor(transport) ?: return
        val kbps = NetworkPerformanceCalculator.calculateThroughputKbps(payloadBytes, latencyMs)
            ?: return
        driver.recordAckTelemetry(latencyMs, kbps)
    }
}
