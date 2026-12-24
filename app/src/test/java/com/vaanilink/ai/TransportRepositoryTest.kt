package com.vaanilink.ai

import com.vaanilink.ai.data.repository.TransportRepository
import com.vaanilink.ai.ui.viewmodel.DiscoveryViewModel
import com.vaanilink.ai.ui.viewmodel.DiscoveryUiState
import com.vaanilink.ai.ui.viewmodel.ScanSession
import com.vaanilink.ai.domain.model.DeliveryStatus
import com.vaanilink.ai.domain.model.DiscoveredDevice
import com.vaanilink.ai.domain.model.HardwareAvailability
import com.vaanilink.ai.domain.model.MessageType
import com.vaanilink.ai.domain.model.TransportConnectionState
import com.vaanilink.ai.domain.model.TransportEndpointState
import com.vaanilink.ai.domain.model.TransportType
import com.vaanilink.ai.messaging.MessagePacket
import com.vaanilink.ai.messaging.MessageProtocol
import com.vaanilink.ai.transport.PeerTransportManager
import com.vaanilink.ai.transport.TransportEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TransportRepositoryTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeDriver(
        override val transportType: TransportType
    ) : PeerTransportManager {
        val mutableState = MutableStateFlow(
            TransportEndpointState(
                transport = transportType,
                hardwareAvailability = HardwareAvailability.SUPPORTED_ENABLED,
                connectionState = TransportConnectionState.DISCONNECTED
            )
        )
        override val state: StateFlow<TransportEndpointState> = mutableState.asStateFlow()

        val mutableEvents = MutableSharedFlow<TransportEvent>(extraBufferCapacity = 16)
        override val events: Flow<TransportEvent> = mutableEvents.asSharedFlow()

        val sentFrames = mutableListOf<String>()
        var lastRecordedLatencyMs: Long? = null

        override fun refreshState() = Unit
        var starts = 0
        override fun startDiscovery() {
            starts++
            mutableState.value = mutableState.value.copy(isDiscovering = true)
        }
        override fun stopDiscovery() {
            mutableState.value = mutableState.value.copy(isDiscovering = false)
        }
        override fun connect(device: DiscoveredDevice) = Unit
        override fun disconnect() = Unit

        override suspend fun sendEncodedFrame(encodedFrame: String): Boolean {
            sentFrames += encodedFrame
            return true
        }

        override suspend fun sendTextMessage(messageId: String, text: String): Boolean = true

        override fun recordAckTelemetry(latencyMs: Long, throughputKbps: Double) {
            lastRecordedLatencyMs = latencyMs
        }

        override fun release() = Unit
    }

    @Test
    fun radarIncludesOnlyLiveUniqueEndpointsFromRequestedRadios() {
        val bluetooth = TransportType.BLUETOOTH_CLASSIC
        val wifi = TransportType.WIFI_DIRECT
        val saved = DiscoveredDevice("saved", "saved", "saved", bluetooth, isPairedOrSaved = true)
        val live = saved.copy(address = "live", isLiveNearby = true)
        val bt = TransportEndpointState(bluetooth, discoveredDevices = listOf(saved, live, live, live.copy(address = "")))
        val direct = TransportEndpointState(wifi, discoveredDevices = listOf(live.copy(transport = wifi)))
        val idle = DiscoveryUiState(bt, direct, null)
        assertEquals(0, idle.results.size)
        val one = idle.copy(session = ScanSession(1, bluetooth = true))
        assertEquals(listOf(live), one.results)
        assertEquals(2, one.copy(session = ScanSession(2, true, true)).results.size)
    }

    @Test
    fun scanUsesReadyRadiosAndStopsOnTimeoutOrCancellation() = runTest(testDispatcher) {
        val bt = FakeDriver(TransportType.BLUETOOTH_CLASSIC)
        val wifi = FakeDriver(TransportType.WIFI_DIRECT)
        wifi.mutableState.value = wifi.mutableState.value.copy(hardwareAvailability = HardwareAvailability.SUPPORTED_DISABLED)
        val repo = TransportRepository(bluetoothManager = bt, wifiDirectManager = wifi)
        val vm = DiscoveryViewModel(repo)
        testScheduler.runCurrent()
        vm.scan(true, true)
        testScheduler.runCurrent()
        assertEquals(1, bt.starts)
        assertEquals(0, wifi.starts)
        assertEquals(true, vm.uiState.value.scanning)
        vm.stopScan()
        testScheduler.runCurrent()
        assertEquals(false, bt.state.value.isDiscovering)
        assertEquals("Scanning stopped", vm.uiState.value.status)
        wifi.mutableState.value = wifi.mutableState.value.copy(hardwareAvailability = HardwareAvailability.SUPPORTED_ENABLED)
        testScheduler.runCurrent()
        vm.scan(true, true)
        testScheduler.runCurrent()
        assertEquals(1, wifi.starts)
        bt.stopDiscovery()
        testScheduler.runCurrent()
        assertEquals(true, vm.uiState.value.scanning)
        advanceUntilIdle()
        assertEquals(false, wifi.state.value.isDiscovering)
        assertEquals("Device discovery completed", vm.uiState.value.status)
        repo.release()
    }

    @Test
    fun discoveryAndPairingErrorsReachDevicesScreen() = runTest(testDispatcher) {
        val bt = FakeDriver(TransportType.BLUETOOTH_CLASSIC)
        val wifi = FakeDriver(TransportType.WIFI_DIRECT)
        val repo = TransportRepository(bluetoothManager = bt, wifiDirectManager = wifi)
        advanceUntilIdle()
        val scan = "Wi-Fi Direct scan failed (Framework busy). Turn off Mobile Hotspot."
        wifi.mutableEvents.emit(TransportEvent.ErrorOccurred(wifi.transportType, scan))
        advanceUntilIdle()
        assertEquals(scan, repo.lastError.value)
        repo.startBluetoothDiscovery()
        assertEquals(null, repo.lastError.value)
        val pairing = "Bluetooth pairing with phone was cancelled or rejected."
        bt.mutableEvents.emit(TransportEvent.ErrorOccurred(bt.transportType, pairing))
        advanceUntilIdle()
        assertEquals(pairing, repo.lastError.value)
    }

    @Test
    fun keepsBluetoothAndWifiDirectStatesIndependentAndTracksAckDelivery() = runTest(testDispatcher) {
        val bt = FakeDriver(TransportType.BLUETOOTH_CLASSIC)
        val wifi = FakeDriver(TransportType.WIFI_DIRECT)
        val repo = TransportRepository(bluetoothManager = bt, wifiDirectManager = wifi)

        bt.mutableState.value = bt.mutableState.value.copy(
            connectionState = TransportConnectionState.CONNECTED,
            connectedDeviceName = "BT Peer"
        )
        advanceUntilIdle()

        assertEquals(TransportType.BLUETOOTH_CLASSIC, repo.activeTransport.value)
        assertEquals(TransportConnectionState.DISCONNECTED, repo.wifiDirectState.value.connectionState)

        wifi.mutableState.value = wifi.mutableState.value.copy(
            connectionState = TransportConnectionState.CONNECTED,
            connectedDeviceName = "Wi-Fi Peer"
        )
        repo.selectActiveTransport(TransportType.WIFI_DIRECT)
        advanceUntilIdle()

        assertEquals(TransportType.WIFI_DIRECT, repo.activeTransport.value)

        repo.sendMessage("Ping over Wi-Fi Direct")
        testScheduler.runCurrent()

        assertEquals(1, wifi.sentFrames.size)
        assertEquals(0, bt.sentFrames.size)
        val sentPacket = MessageProtocol.decode(wifi.sentFrames.first(), TransportType.WIFI_DIRECT)
        assertNotNull(sentPacket)
        assertEquals(DeliveryStatus.SENT, repo.messages.value.last().deliveryStatus)

        wifi.mutableEvents.emit(
            TransportEvent.PacketReceived(
                MessagePacket(
                    messageId = sentPacket!!.messageId,
                    senderId = "peer-wifi",
                    receiverId = sentPacket.senderId,
                    senderName = "Wi-Fi Peer",
                    content = "ACK",
                    timestampMs = 2000L,
                    transport = TransportType.WIFI_DIRECT,
                    messageType = MessageType.ACK,
                    sequenceNumber = sentPacket.sequenceNumber
                )
            )
        )
        advanceUntilIdle()

        assertEquals(DeliveryStatus.DELIVERED, repo.messages.value.last().deliveryStatus)
        assertNotNull(wifi.lastRecordedLatencyMs)

        bt.mutableEvents.emit(
            TransportEvent.PacketReceived(
                MessagePacket(
                    messageId = "incoming-bt-1",
                    senderId = "peer-bt",
                    receiverId = "local",
                    senderName = "BT Peer",
                    content = "Hello from BT",
                    timestampMs = 5000L,
                    transport = TransportType.BLUETOOTH_CLASSIC,
                    messageType = MessageType.TEXT,
                    sequenceNumber = 1L
                )
            )
        )
        advanceUntilIdle()

        assertEquals(2, repo.messages.value.size)
        assertEquals(TransportType.BLUETOOTH_CLASSIC, repo.messages.value.first { it.id == "incoming-bt-1" }.transport)
        assertEquals(1, bt.sentFrames.size) // Auto-ACK sent over BT
    }
}
