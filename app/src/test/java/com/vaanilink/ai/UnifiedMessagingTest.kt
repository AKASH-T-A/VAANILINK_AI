package com.vaanilink.ai

import com.vaanilink.ai.domain.model.DeliveryStatus
import com.vaanilink.ai.domain.model.DiscoveredDevice
import com.vaanilink.ai.domain.model.HardwareAvailability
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
import com.vaanilink.ai.messaging.MessageValidationResult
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
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UnifiedMessagingTest {

    private class MockTransportDriver(
        override val transportType: TransportType
    ) : PeerTransportManager {
        val mutableState = MutableStateFlow(
            TransportEndpointState(
                transport = transportType,
                hardwareAvailability = HardwareAvailability.SUPPORTED_ENABLED,
                connectionState = TransportConnectionState.CONNECTED,
                connectedDeviceName = "Remote Peer",
                connectedDeviceAddress = "AA:BB:CC:DD:EE:FF"
            )
        )
        override val state: StateFlow<TransportEndpointState> = mutableState.asStateFlow()

        val mutableEvents = MutableSharedFlow<TransportEvent>(extraBufferCapacity = 32)
        override val events: Flow<TransportEvent> = mutableEvents.asSharedFlow()

        val outboundPackets = mutableListOf<MessagePacket>()
        var telemetryCalls = 0
        var duringSend: (suspend (MessagePacket) -> Unit)? = null

        override fun identifyPeer(session: String, id: String) {
            if (mutableState.value.sessionId == session) mutableState.value = mutableState.value.copy(peerId = id)
        }

        override fun refreshState() = Unit
        override fun startDiscovery() = Unit
        override fun stopDiscovery() = Unit
        override fun connect(device: DiscoveredDevice) = Unit
        override fun disconnect() = Unit

        override suspend fun sendEncodedFrame(encodedFrame: String): Boolean {
            val packet = MessageProtocol.decode(encodedFrame, transportType) ?: return false
            outboundPackets += packet
            duringSend?.invoke(packet)
            return true
        }

        override suspend fun sendTextMessage(messageId: String, text: String): Boolean = true

        override fun recordAckTelemetry(latencyMs: Long, throughputKbps: Double) {
            telemetryCalls++
        }

        override fun release() = Unit
    }

    @Test
    fun acknowledgementDuringWriteCannotBeOverwrittenOrRetried() = runTest {
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val bt = MockTransportDriver(TransportType.BLUETOOTH_CLASSIC)
        val repo = MessageRepository()
        val acknowledgements = AcknowledgementManager(scope, 100L, 2) { testScheduler.currentTime }
        val manager = MessageManager(scope, repo, MessageDispatcher(bluetoothManager = bt), acknowledgements)
        bt.duringSend = { packet ->
            manager.handleIncomingPacket(packet.copy(
                senderId = packet.receiverId, receiverId = packet.senderId,
                messageType = MessageType.ACK, content = "ACK"
            ))
        }
        val id = manager.sendMessage("Fast receiver", TransportType.BLUETOOTH_CLASSIC)!!
        advanceUntilIdle()
        assertEquals(DeliveryStatus.DELIVERED, repo.getMessage(id)?.deliveryStatus)
        assertEquals(1, bt.outboundPackets.size)
        assertEquals(0, acknowledgements.pendingCount())
        assertEquals(null, manager.telemetryEvents.replayCache.single().sendDurationMs)
        scope.cancel()
    }

    @Test
    fun acknowledgementOnWrongTransportDoesNotConfirmDelivery() = runTest {
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val bt = MockTransportDriver(TransportType.BLUETOOTH_CLASSIC)
        val repo = MessageRepository()
        val manager = MessageManager(scope, repo, MessageDispatcher(bluetoothManager = bt), AcknowledgementManager(scope, 100L, 0))
        val id = manager.sendMessage("Confirm on correct link", TransportType.BLUETOOTH_CLASSIC)!!
        advanceTimeBy(1L)
        val packet = bt.outboundPackets.single()
        manager.handleIncomingPacket(packet.copy(
            receiverId = packet.senderId, senderId = packet.receiverId,
            transport = TransportType.WIFI_DIRECT, messageType = MessageType.ACK, content = "ACK"
        ))
        assertEquals(DeliveryStatus.SENT, repo.getMessage(id)?.deliveryStatus)
        advanceUntilIdle()
        assertEquals(DeliveryStatus.FAILED, repo.getMessage(id)?.deliveryStatus)
        scope.cancel()
    }

    @Test
    fun alternateRecoveryNeverSendsToAnotherRecipient() = runTest {
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val bt = MockTransportDriver(TransportType.BLUETOOTH_CLASSIC)
        val wifi = MockTransportDriver(TransportType.WIFI_DIRECT)
        wifi.mutableState.value = wifi.mutableState.value.copy(connectedDeviceAddress = "different-phone")
        val repo = MessageRepository()
        val manager = MessageManager(scope, repo, MessageDispatcher(bt, wifi), AcknowledgementManager(scope, 100L, 0))
        val id = manager.sendMessage("Private recipient", TransportType.BLUETOOTH_CLASSIC, allowAlternateRecovery = true)!!
        advanceUntilIdle()
        assertTrue(wifi.outboundPackets.isEmpty())
        assertEquals(DeliveryStatus.FAILED, repo.getMessage(id)?.deliveryStatus)
        manager.retryFailedMessage(id, TransportType.WIFI_DIRECT)
        advanceUntilIdle()
        assertTrue(wifi.outboundPackets.isEmpty())
        scope.cancel()
    }

    @Test
    fun sessionReplyBindsDifferentRadioAddressesAndRejectsStaleOrWrongPeer() = runTest {
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val bt = MockTransportDriver(TransportType.BLUETOOTH_CLASSIC)
        val wifi = MockTransportDriver(TransportType.WIFI_DIRECT)
        bt.mutableState.value = bt.state.value.copy(sessionId = "bt-session")
        wifi.mutableState.value = wifi.state.value.copy(sessionId = "wifi-session", connectedDeviceAddress = "192.168.49.1")
        val peer = "vl-00000000-0000-4000-8000-000000000001"
        val repo = MessageRepository()
        val manager = MessageManager(scope, repo, MessageDispatcher(bt, wifi), AcknowledgementManager(scope, 100, 0))
        testScheduler.runCurrent()
        for (driver in listOf(bt, wifi)) {
            val ping = driver.outboundPackets.single()
            assertEquals(MessageType.PING, ping.messageType)
            val reply = ping.copy(senderId = peer, receiverId = ping.senderId, messageType = MessageType.PONG)
            driver.mutableEvents.emit(TransportEvent.PacketReceived(reply.copy(messageId = "old")))
            testScheduler.runCurrent()
            assertEquals(null, driver.state.value.peerId)
            driver.mutableEvents.emit(TransportEvent.PacketReceived(reply))
            testScheduler.runCurrent()
            assertEquals(peer, driver.state.value.peerId)
        }
        val id = manager.sendMessage("Across radios", bt.transportType, allowAlternateRecovery = true)!!
        advanceTimeBy(101)
        val retry = wifi.outboundPackets.last()
        assertEquals(id, retry.messageId)
        assertEquals(peer, retry.receiverId)
        val ack = retry.copy(senderId = peer, receiverId = retry.senderId, messageType = MessageType.ACK, content = "ACK")
        manager.handleIncomingPacket(ack.copy(senderId = "another-phone"))
        assertEquals(DeliveryStatus.SENT, repo.getMessage(id)?.deliveryStatus)
        manager.handleIncomingPacket(ack)
        assertEquals(DeliveryStatus.DELIVERED, repo.getMessage(id)?.deliveryStatus)
        val incoming = retry.copy(messageId = "response", senderId = peer, receiverId = retry.senderId)
        manager.handleIncomingPacket(incoming)
        val other = incoming.copy(messageId = "other", senderId = peer.dropLast(1) + "2")
        manager.handleIncomingPacket(other)
        assertEquals(null, repo.getMessage(other.messageId))
        wifi.mutableState.value = wifi.state.value.copy(sessionId = "next-session", peerId = null)
        testScheduler.runCurrent()
        val nextPing = wifi.outboundPackets.last()
        assertEquals("next-session", nextPing.messageId)
        wifi.mutableEvents.emit(TransportEvent.PacketReceived(nextPing.copy(
            senderId = other.senderId, receiverId = nextPing.senderId, messageType = MessageType.PONG
        )))
        testScheduler.runCurrent()
        assertEquals(other.senderId, wifi.state.value.peerId)
        manager.handleIncomingPacket(other)
        val chats = com.vaanilink.ai.ui.viewmodel.conversations(repo.messages.value, emptyList())
        assertEquals(2, chats.size)
        assertEquals(2, chats.map { it.name }.distinct().size)
        assertEquals("response", chats.single { it.id == peer }.latest?.id)
        scope.cancel()
    }

    @Test
    fun protocolValidatesFieldsAndRejectsInvalidPackets() {
        val valid = MessagePacket(
            messageId = "id-1",
            senderId = "phone-a",
            receiverId = "phone-b",
            senderName = "Phone A",
            content = "Hello\nWorld | pipe",
            timestampMs = 1734520000000L,
            transport = TransportType.BLUETOOTH_CLASSIC,
            messageType = MessageType.TEXT,
            sequenceNumber = 1L
        )
        val encoded = MessageProtocol.encode(valid)
        val decoded = MessageProtocol.decode(encoded, TransportType.BLUETOOTH_CLASSIC)

        assertEquals(valid, decoded)
        assertEquals(MessageValidationResult.Valid, MessageProtocol.validate(valid))
        assertTrue(
            MessageProtocol.validate(valid.copy(content = "   ")) is MessageValidationResult.Invalid
        )
        assertTrue(
            MessageProtocol.validate(valid.copy(sequenceNumber = -1L)) is MessageValidationResult.Invalid
        )
    }

    @Test
    fun ackTimeoutTriggersControlledRetriesAndPermanentFailureWhenUnacknowledged() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val bt = MockTransportDriver(TransportType.BLUETOOTH_CLASSIC)
        val repo = MessageRepository()
        val ackMgr = AcknowledgementManager(
            scope = scope,
            ackTimeoutMs = 1_000L,
            maxRetries = 2,
            timeProviderMs = { testScheduler.currentTime }
        )
        val manager = MessageManager(
            scope = scope,
            messageRepository = repo,
            dispatcher = MessageDispatcher(bluetoothManager = bt),
            acknowledgementManager = ackMgr
        )

        val messageId = manager.sendMessage("Test timeout retry", TransportType.BLUETOOTH_CLASSIC)
        assertNotNull(messageId)

        // Initial send
        advanceTimeBy(100L)
        assertEquals(1, bt.outboundPackets.size)
        assertEquals(DeliveryStatus.SENT, repo.getMessage(messageId!!)?.deliveryStatus)

        // Retry #1 after 1000 ms timeout
        advanceTimeBy(1_000L)
        assertEquals(2, bt.outboundPackets.size)
        assertEquals(1, repo.getMessage(messageId)?.retryCount)

        // Retry #2 after another 1000 ms timeout
        advanceTimeBy(1_000L)
        assertEquals(3, bt.outboundPackets.size)
        assertEquals(2, repo.getMessage(messageId)?.retryCount)

        // Final timeout transitions to FAILED
        advanceTimeBy(1_000L)
        assertEquals(DeliveryStatus.FAILED, repo.getMessage(messageId)?.deliveryStatus)
        assertEquals(0, ackMgr.pendingCount())
        scope.cancel()
    }

    @Test
    fun duplicateIncomingMessageIsIgnoredInDisplayWhileStillSendingAck() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val wifi = MockTransportDriver(TransportType.WIFI_DIRECT)
        val repo = MessageRepository()
        val ackMgr = AcknowledgementManager(
            scope = scope,
            ackTimeoutMs = 1_000L,
            maxRetries = 2,
            timeProviderMs = { testScheduler.currentTime }
        )
        val manager = MessageManager(
            scope = scope,
            messageRepository = repo,
            dispatcher = MessageDispatcher(wifiDirectManager = wifi),
            acknowledgementManager = ackMgr
        )

        val incoming = MessagePacket(
            messageId = "dup-msg-42",
            senderId = "peer-1",
            receiverId = "local",
            senderName = "Peer 1",
            content = "Unique payload",
            timestampMs = 123456L,
            transport = TransportType.WIFI_DIRECT,
            messageType = MessageType.TEXT,
            sequenceNumber = 7L
        )

        manager.handleIncomingPacket(incoming)
        manager.handleIncomingPacket(incoming) // Duplicate retransmission
        advanceUntilIdle()

        // Stored only once
        assertEquals(1, repo.messages.value.size)
        assertEquals("dup-msg-42", repo.messages.value.first().id)

        // Sent ACK for both arrivals so sender stops retrying
        assertEquals(2, wifi.outboundPackets.size)
        assertTrue(wifi.outboundPackets.all { it.messageType == MessageType.ACK })
        scope.cancel()
    }
}
