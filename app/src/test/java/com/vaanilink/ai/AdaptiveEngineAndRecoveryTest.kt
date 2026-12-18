package com.vaanilink.ai

import com.vaanilink.ai.adaptive.AdaptiveCommunicationEngine
import com.vaanilink.ai.adaptive.RecoveryRecord
import com.vaanilink.ai.domain.model.CommunicationMode
import com.vaanilink.ai.domain.model.DeliveryStatus
import com.vaanilink.ai.domain.model.DiscoveredDevice
import com.vaanilink.ai.domain.model.HardwareAvailability
import com.vaanilink.ai.domain.model.LinkMetricsSnapshot
import com.vaanilink.ai.domain.model.MessageType
import com.vaanilink.ai.domain.model.TransportConnectionState
import com.vaanilink.ai.domain.model.TransportEndpointState
import com.vaanilink.ai.domain.model.TransportType
import com.vaanilink.ai.messaging.AcknowledgementManager
import com.vaanilink.ai.messaging.MessageDispatcher
import com.vaanilink.ai.messaging.MessageManager
import com.vaanilink.ai.messaging.MessagePacket
import com.vaanilink.ai.messaging.MessageProtocol
import com.vaanilink.ai.messaging.MessageRepository
import com.vaanilink.ai.ml.LinkSelectionEngine
import com.vaanilink.ai.transport.PeerTransportManager
import com.vaanilink.ai.transport.TransportEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class AdaptiveEngineAndRecoveryTest {

    private class ScenarioDriver(
        override val transportType: TransportType,
        initialConnected: Boolean = true,
        var shouldSendSucceed: Boolean = true,
        var shouldAutoAck: Boolean = true
    ) : PeerTransportManager {
        val mutableState = MutableStateFlow(
            TransportEndpointState(
                transport = transportType,
                hardwareAvailability = if (initialConnected) {
                    HardwareAvailability.SUPPORTED_ENABLED
                } else {
                    HardwareAvailability.SUPPORTED_DISABLED
                },
                connectionState = if (initialConnected) {
                    TransportConnectionState.CONNECTED
                } else {
                    TransportConnectionState.DISCONNECTED
                },
                connectedDeviceName = if (initialConnected) "Peer ${transportType.displayName}" else null,
                connectedDeviceAddress = if (initialConnected) "AA:BB:CC:11:22:33" else null
            )
        )
        override val state: StateFlow<TransportEndpointState> = mutableState.asStateFlow()

        val mutableEvents = MutableSharedFlow<TransportEvent>(extraBufferCapacity = 32)
        override val events: Flow<TransportEvent> = mutableEvents.asSharedFlow()

        val dispatchedPackets = mutableListOf<MessagePacket>()

        override fun refreshState() = Unit
        override fun startDiscovery() = Unit
        override fun stopDiscovery() = Unit
        override fun connect(device: DiscoveredDevice) = Unit
        override fun disconnect() {
            mutableState.value = mutableState.value.copy(
                connectionState = TransportConnectionState.DISCONNECTED
            )
        }

        override suspend fun sendEncodedFrame(encodedFrame: String): Boolean {
            if (!shouldSendSucceed) return false
            val packet = MessageProtocol.decode(encodedFrame, transportType) ?: return false
            dispatchedPackets += packet
            if (shouldAutoAck && packet.messageType == MessageType.TEXT) {
                mutableEvents.emit(
                    TransportEvent.PacketReceived(
                        MessagePacket(
                            messageId = packet.messageId,
                            senderId = "peer",
                            receiverId = packet.senderId,
                            senderName = "Peer",
                            content = "ACK",
                            timestampMs = 1000L,
                            transport = transportType,
                            messageType = MessageType.ACK,
                            sequenceNumber = packet.sequenceNumber
                        )
                    )
                )
            }
            return true
        }

        override suspend fun sendTextMessage(messageId: String, text: String): Boolean = true
        override fun recordAckTelemetry(latencyMs: Long, throughputKbps: Double) = Unit
        override fun release() = Unit
    }

    private fun connectedState(
        transport: TransportType,
        latencyMs: Long? = null,
        throughputKbps: Double? = null,
        connectionTimeMs: Long? = null
    ) = TransportEndpointState(
        transport = transport,
        hardwareAvailability = HardwareAvailability.SUPPORTED_ENABLED,
        connectionState = TransportConnectionState.CONNECTED,
        connectedDeviceName = "Peer",
        connectedDeviceAddress = "AA:BB:CC:DD:EE:FF",
        metrics = LinkMetricsSnapshot(
            transport = transport,
            isAvailable = true,
            latencyMs = latencyMs,
            throughputKbps = throughputKbps,
            connectionTimeMs = connectionTimeMs
        )
    )

    private fun disconnectedState(transport: TransportType) = TransportEndpointState(
        transport = transport,
        hardwareAvailability = HardwareAvailability.SUPPORTED_DISABLED,
        connectionState = TransportConnectionState.UNAVAILABLE
    )

    @Test
    fun decisionWorkflowHandlesAvailabilityModesAndFactualExplanations() {
        val classLoader = javaClass.classLoader!!
        val configJson = classLoader.getResourceAsStream("ml_parity/model_metadata.json")!!
            .bufferedReader().use { it.readText() }
        val dtBytes = classLoader.getResourceAsStream("ml_parity/decision_tree.onnx")!!
            .use { it.readBytes() }
        val rfBytes = classLoader.getResourceAsStream("ml_parity/random_forest.onnx")!!
            .use { it.readBytes() }

        val mlEngine = LinkSelectionEngine()
        mlEngine.loadModelsForTesting(configJson, dtBytes, rfBytes)
        val engine = AdaptiveCommunicationEngine(mlEngine)

        val bt = connectedState(
            TransportType.BLUETOOTH_CLASSIC,
            latencyMs = 20L,
            throughputKbps = 150.0,
            connectionTimeMs = 420L
        )
        val wifi = connectedState(
            TransportType.WIFI_DIRECT,
            latencyMs = 15L,
            throughputKbps = 1600.0,
            connectionTimeMs = 1750L
        )
        val btOff = disconnectedState(TransportType.BLUETOOTH_CLASSIC)
        val wifiOff = disconnectedState(TransportType.WIFI_DIRECT)

        // 1. Neither available
        val neither = engine.selectLink(CommunicationMode.ADAPTIVE_ML, btOff, wifiOff, 256)
        assertEquals(TransportType.NONE, neither.selectedTransport)
        assertTrue(neither.explanation.contains("Neither", ignoreCase = true))

        // 2. Only Bluetooth available
        val btOnlyAvail = engine.selectLink(CommunicationMode.ADAPTIVE_ML, bt, wifiOff, 2048)
        assertEquals(TransportType.BLUETOOTH_CLASSIC, btOnlyAvail.selectedTransport)
        assertFalse(btOnlyAvail.allowAlternateRecovery)
        assertTrue(btOnlyAvail.explanation.contains("only Bluetooth", ignoreCase = true))

        // 3. Only Wi-Fi Direct available (with latency=null -> explanation must NOT mention latency!)
        val wifiNoLatency = connectedState(TransportType.WIFI_DIRECT, latencyMs = null, throughputKbps = null)
        val wifiOnlyAvail = engine.selectLink(CommunicationMode.ADAPTIVE_ML, btOff, wifiNoLatency, 256)
        assertEquals(TransportType.WIFI_DIRECT, wifiOnlyAvail.selectedTransport)
        assertFalse(wifiOnlyAvail.explanation.contains("latency", ignoreCase = true))
        assertTrue(wifiOnlyAvail.explanation.contains("payload: 256 B"))

        // 4. Both available in ADAPTIVE_ML -> validates ML prediction against live availability
        val bothMl = engine.selectLink(CommunicationMode.ADAPTIVE_ML, bt, wifi, 2048)
        assertEquals(TransportType.WIFI_DIRECT, bothMl.selectedTransport)
        assertTrue(bothMl.allowAlternateRecovery)
        assertTrue(bothMl.explanation.contains("Random Forest"))
        assertTrue(bothMl.explanation.contains("throughput: 1600.0 kbps"))

        // 5. Fixed modes ignore other transport and disable alternate recovery
        val forcedBt = engine.selectLink(CommunicationMode.BLUETOOTH_ONLY, bt, wifi, 2048)
        assertEquals(TransportType.BLUETOOTH_CLASSIC, forcedBt.selectedTransport)
        assertFalse(forcedBt.allowAlternateRecovery)

        val forcedWifiMissing = engine.selectLink(CommunicationMode.WIFI_DIRECT_ONLY, bt, wifiOff, 256)
        assertEquals(TransportType.NONE, forcedWifiMissing.selectedTransport)

        // 6. Rule-Based Mode
        val ruleBased = engine.selectLink(CommunicationMode.RULE_BASED, bt, wifi, 256)
        assertEquals(TransportType.WIFI_DIRECT, ruleBased.selectedTransport) // wifi latency 15 < bt 20
        assertTrue(ruleBased.allowAlternateRecovery)

        mlEngine.close()
    }

    @Test
    fun ackTimeoutWithPrimaryDisconnectRecoversViaAlternateTransportWithoutDuplicates() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val wifi = ScenarioDriver(
            transportType = TransportType.WIFI_DIRECT,
            initialConnected = true,
            shouldSendSucceed = true,
            shouldAutoAck = false // Simulate ACK timeout on Wi-Fi Direct
        )
        val bt = ScenarioDriver(
            transportType = TransportType.BLUETOOTH_CLASSIC,
            initialConnected = true,
            shouldSendSucceed = true,
            shouldAutoAck = true // Alternate Bluetooth link responds with ACK
        )
        val repo = MessageRepository()
        val ackMgr = AcknowledgementManager(scope, ackTimeoutMs = 1_000L, maxRetries = 2) {
            testScheduler.currentTime
        }
        val msgManager = MessageManager(
            scope = scope,
            messageRepository = repo,
            dispatcher = MessageDispatcher(bluetoothManager = bt, wifiDirectManager = wifi),
            acknowledgementManager = ackMgr
        )
        val recoveryLog = mutableListOf<RecoveryRecord>()
        val collectJob = scope.launch {
            msgManager.recoveryEvents.collect { recoveryLog += it }
        }

        val msgId = msgManager.sendMessage(
            content = "Critical adaptive payload",
            transport = TransportType.WIFI_DIRECT,
            allowAlternateRecovery = true
        )!!

        // Initial Wi-Fi Direct dispatch
        advanceTimeBy(100L)
        assertEquals(1, wifi.dispatchedPackets.size)
        assertEquals(0, bt.dispatchedPackets.size)

        // Wi-Fi Direct drops while awaiting ACK
        wifi.disconnect()

        // ACK times out -> engine checks status -> sees Wi-Fi Direct disconnected -> recovers via Bluetooth!
        advanceTimeBy(1_100L)
        advanceUntilIdle()

        assertEquals(1, bt.dispatchedPackets.size)
        // Exact same messageId & sequenceNumber preserved to prevent duplicates at receiver!
        assertEquals(wifi.dispatchedPackets[0].messageId, bt.dispatchedPackets[0].messageId)
        assertEquals(wifi.dispatchedPackets[0].sequenceNumber, bt.dispatchedPackets[0].sequenceNumber)

        val stored = repo.getMessage(msgId)!!
        assertEquals(DeliveryStatus.DELIVERED, stored.deliveryStatus)
        assertEquals(TransportType.BLUETOOTH_CLASSIC, stored.transport)
        assertTrue(stored.recoveryNote?.contains("Recovered via Bluetooth Classic") == true)
        assertTrue(recoveryLog.any { it.recovered && it.recoveredTransport == TransportType.BLUETOOTH_CLASSIC })

        // Verify duplicate-prevention if receiver receives same packet on both links
        val receiverRepo = MessageRepository()
        val receiverMgr = MessageManager(
            scope = scope,
            messageRepository = receiverRepo,
            dispatcher = MessageDispatcher(bluetoothManager = bt, wifiDirectManager = wifi),
            acknowledgementManager = ackMgr
        )
        receiverMgr.handleIncomingPacket(wifi.dispatchedPackets[0])
        receiverMgr.handleIncomingPacket(bt.dispatchedPackets[0])
        advanceUntilIdle()
        assertEquals(1, receiverRepo.messages.value.size)

        collectJob.cancel()
        scope.cancel()
    }

    @Test
    fun connectionInterruptionDuringSendImmediatelySwitchesToAlternateLink() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val bt = ScenarioDriver(
            transportType = TransportType.BLUETOOTH_CLASSIC,
            initialConnected = true,
            shouldSendSucceed = false // Connection interrupted mid-send
        )
        val wifi = ScenarioDriver(
            transportType = TransportType.WIFI_DIRECT,
            initialConnected = true,
            shouldSendSucceed = true,
            shouldAutoAck = true
        )
        val repo = MessageRepository()
        val ackMgr = AcknowledgementManager(scope, ackTimeoutMs = 1_000L, maxRetries = 2) {
            testScheduler.currentTime
        }
        val msgManager = MessageManager(
            scope = scope,
            messageRepository = repo,
            dispatcher = MessageDispatcher(bluetoothManager = bt, wifiDirectManager = wifi),
            acknowledgementManager = ackMgr
        )

        val msgId = msgManager.sendMessage(
            content = "Send across interrupted link",
            transport = TransportType.BLUETOOTH_CLASSIC,
            allowAlternateRecovery = true
        )!!

        advanceUntilIdle()

        assertEquals(1, wifi.dispatchedPackets.size)
        val stored = repo.getMessage(msgId)!!
        assertEquals(DeliveryStatus.DELIVERED, stored.deliveryStatus)
        assertEquals(TransportType.WIFI_DIRECT, stored.transport)
        assertTrue(stored.recoveryNote?.contains("Recovered via Wi-Fi Direct") == true)

        scope.cancel()
    }
}
