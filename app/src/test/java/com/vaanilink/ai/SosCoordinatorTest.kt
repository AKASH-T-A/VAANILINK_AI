package com.vaanilink.ai

import androidx.room.Room
import com.vaanilink.ai.data.local.*
import com.vaanilink.ai.domain.model.*
import com.vaanilink.ai.messaging.*
import com.vaanilink.ai.sos.*
import com.vaanilink.ai.transport.*
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SosCoordinatorTest {
    private class Pipe(override val transportType: TransportType, peer: String) : PeerTransportManager {
        override val state = MutableStateFlow(TransportEndpointState(transportType,
            connectionState = TransportConnectionState.CONNECTED, peerId = peer,
            sessionId = UUID.randomUUID().toString()))
        override val events = MutableSharedFlow<TransportEvent>(extraBufferCapacity = 16)
        lateinit var other: Pipe
        var dropAck = false
        var corruptAck = false
        var fail = false
        var stall = false
        override suspend fun sendOnSession(key: String, frame: String): Boolean {
            if (stall) delay(2000)
            if (key != state.value.sessionId || fail) return false
            val p = MessageProtocol.decode(frame, transportType)!!
            if (dropAck && p.content == SosProtocol.ACK) return true
            other.events.emit(TransportEvent.PacketReceived(
                if (corruptAck && p.content == SosProtocol.ACK) p.copy(sequenceNumber = 0) else p))
            return true
        }
        override fun refreshState() {}
        override fun startDiscovery() {}
        override fun stopDiscovery() {}
        override fun connect(device: DiscoveredDevice) {}
        override fun disconnect() { state.update { it.copy(sessionId = null) } }
        override suspend fun sendEncodedFrame(encodedFrame: String) = false
        override suspend fun sendTextMessage(messageId: String, text: String) = false
        override fun recordAckTelemetry(latencyMs: Long, throughputKbps: Double) {}
        override fun release() {}
    }

    @Test fun twoStoresFallbackDuplicatesCancellationAndMissingLinks() = runBlocking {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val a = "vl-" + UUID.randomUUID()
        val b = "vl-" + UUID.randomUUID()
        val types = listOf(TransportType.BLUETOOTH_CLASSIC, TransportType.WIFI_DIRECT)
        val left = types.map { Pipe(it, b) }
        val right = types.map { Pipe(it, a) }
        left.zip(right).forEach { (x, y) -> x.other = y; y.other = x }
        fun db() = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), VaaniLinkDatabase::class.java)
            .allowMainThreadQueries().build()
        val first = db()
        val second = db()
        val count = AtomicInteger()
        try {
            withTimeout(15000) {
                val choice = MutableStateFlow(types.first())
                val receiver = SosCoordinator(scope, second.emergencyDao(), b, right, choice, 500) {
                    if (it.deliveryStatus == "Received") count.incrementAndGet()
                }
                val sender = SosCoordinator(scope, first.emergencyDao(), a, left, choice, 500)
                sender.ready.first { it.size == 2 }
                receiver.ready.first { it.size == 2 }
                suspend fun send(status: String): EmergencyAlert {
                    sender.current.value = null
                    sender.start(b, true, null).join()
                    val id = sender.current.value!!
                    return sender.history.mapNotNull { list -> list.find { it.alertId == id && it.deliveryStatus == status } }.first()
                }
                assertEquals(types[0].displayName, send("Acknowledged").transportUsed)
                right[0].corruptAck = true
                val fallback = send("Acknowledged")
                assertEquals(types[1].displayName, fallback.transportUsed)
                assertEquals(2, fallback.attempts)
                assertEquals(2, count.get())
                assertEquals(2, receiver.history.first().size)
                right[1].corruptAck = true
                val unknown = send("Status unknown")
                assertFalse(unknown.acknowledgementStatus)
                assertEquals(2, unknown.attempts)
                sender.retry(unknown.alertId).join()
                sender.history.first { rows -> rows.any { it.alertId == unknown.alertId && it.attempts == 3 } }
                sender.cancel(unknown.alertId).join()
                receiver.history.first { rows -> rows.any { it.alertId == unknown.alertId && it.deliveryStatus == "Cancelled" } }
                assertEquals("Cancelled", first.emergencyDao().get(unknown.alertId)!!.deliveryStatus)
                right[1].corruptAck = false
                left[0].fail = true
                assertEquals(types[1].displayName, send("Acknowledged").transportUsed)
                left[0].disconnect()
                assertEquals(1, send("Acknowledged").attempts)
                right[1].dropAck = true
                val lost = send("Status unknown")
                assertFalse(lost.acknowledgementStatus)
                assertNotNull(second.emergencyDao().get(lost.alertId))
                right[1].dropAck = false
                left[1].stall = true
                assertEquals(2, send("Status unknown").attempts)
                left[1].disconnect()
                assertEquals(0, send("Delivery failed").attempts)
                val ordinary = EmergencyContact("0000000", "Local test")
                val preferred = EmergencyContact("0000001", "Priority test", true)
                sender.save(ordinary).join()
                sender.save(preferred).join()
                assertEquals(listOf(preferred, ordinary), sender.contacts.first())
                sender.remove(preferred).join()
                assertEquals(listOf(ordinary), sender.contacts.first())
            }
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
            first.close()
            second.close()
        }
    }
}
