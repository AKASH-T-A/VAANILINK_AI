package com.vaanilink.ai

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.vaanilink.ai.data.local.VaaniLinkDatabase
import com.vaanilink.ai.data.local.entity.DeviceEntity
import com.vaanilink.ai.data.local.entity.ExperimentEntity
import com.vaanilink.ai.data.local.entity.MLPredictionEntity
import com.vaanilink.ai.data.local.entity.MessageEntity
import com.vaanilink.ai.data.repository.NetworkPerformanceCalculator
import com.vaanilink.ai.data.repository.TelemetryRepository
import com.vaanilink.ai.domain.model.DeliveryStatus
import com.vaanilink.ai.domain.model.HardwareAvailability
import com.vaanilink.ai.domain.model.LinkMetricsSnapshot
import com.vaanilink.ai.domain.model.MessageType
import com.vaanilink.ai.domain.model.TransportConnectionState
import com.vaanilink.ai.domain.model.TransportEndpointState
import com.vaanilink.ai.domain.model.TransportType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.io.path.createTempDirectory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class RoomTelemetryAndCsvTest {

    private lateinit var db: VaaniLinkDatabase
    private lateinit var telemetryRepository: TelemetryRepository
    private lateinit var tempExportDir: File

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = VaaniLinkDatabase.inMemory(context)
        telemetryRepository = TelemetryRepository(db)
        tempExportDir = createTempDirectory("vaanilink_csv_test").toFile()
    }

    @After
    fun tearDown() {
        db.close()
        tempExportDir.deleteRecursively()
    }

    @Test
    fun messageStartupKeepsNewMessagesAndPersistsStatusInOrder() = runBlocking<Unit> {
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
        val repo = com.vaanilink.ai.messaging.MessageRepository(db.messageDao(), scope)
        val outgoing = com.vaanilink.ai.domain.model.ChatMessage(
            id = "startup-new", senderName = "You", content = "During startup", timestampMs = 100L,
            isOutgoing = true, transport = TransportType.BLUETOOTH_CLASSIC, deliveryStatus = DeliveryStatus.SENDING
        )
        repo.addOutgoing(outgoing)
        repo.updateDeliveryStatus(outgoing.id, DeliveryStatus.SENT)
        repo.updateDeliveryStatus(outgoing.id, DeliveryStatus.DELIVERED)
        repo.updateDeliveryStatus(outgoing.id, DeliveryStatus.FAILED)
        // Awaiting a durable incoming insertion also drains all preceding writes.
        val incoming = outgoing.copy(id = "barrier", isOutgoing = false, deliveryStatus = DeliveryStatus.DELIVERED)
        assertTrue(repo.recordIncomingIfUnique(incoming))
        assertTrue(!repo.recordIncomingIfUnique(incoming))
        assertEquals(2, repo.messages.value.size)
        assertEquals(DeliveryStatus.DELIVERED, repo.getMessage(outgoing.id)?.deliveryStatus)
        assertEquals("DELIVERED", db.messageDao().getAllOnce().first { it.messageId == outgoing.id }.deliveryStatus)
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }

    @Test
    fun interruptedMessagesBecomeRetryableAndRecentQueryIsBounded() = runBlocking {
        val original = com.vaanilink.ai.domain.model.ChatMessage(
            id = "old", senderName = "You", content = "Saved", timestampMs = 1L,
            isOutgoing = true, transport = TransportType.BLUETOOTH_CLASSIC, deliveryStatus = DeliveryStatus.SENT
        )
        db.messageDao().insertIfNew(MessageEntity.fromDomainModel(original))
        db.messageDao().insertIfNew(MessageEntity.fromDomainModel(original.copy(id = "new", timestampMs = 2L)))
        db.messageDao().markInterruptedMessagesFailed()
        assertEquals("new", db.messageDao().getRecent(1).single().messageId)
        assertTrue(db.messageDao().getAllOnce().all { it.deliveryStatus == "FAILED" })
    }

    @Test
    fun throughputCalculatorNeverSubstitutesZeroForMissingMeasurements() {
        assertNull(NetworkPerformanceCalculator.calculateThroughputKbps(null, 25L))
        assertNull(NetworkPerformanceCalculator.calculateThroughputKbps(100, null))
        assertNull(NetworkPerformanceCalculator.calculateThroughputKbps(100, 0L))
        assertNull(NetworkPerformanceCalculator.calculateThroughputKbps(0, 10L))

        // 250 bytes in 10 ms = 2000 bits / 10 ms = 200.0 kbps
        val kbps = NetworkPerformanceCalculator.calculateThroughputKbps(250, 10L)
        assertNotNull(kbps)
        assertEquals(200.0, kbps!!, 0.001)
    }

    @Test
    fun roomPersistsAllSixEntitiesAndExportsValidCsvWithoutFakeZeros() = runBlocking {
        // 1. MessageEntity
        val msg = MessageEntity(
            messageId = "msg-101",
            senderId = "PhoneA",
            receiverId = "PhoneB",
            senderName = "PhoneA",
            content = "Hello Room",
            timestampMs = 1734521000000L,
            isOutgoing = true,
            transport = TransportType.BLUETOOTH_CLASSIC.name,
            messageType = MessageType.TEXT.name,
            sequenceNumber = 1L,
            deliveryStatus = DeliveryStatus.SENT.name,
            retryCount = 0,
            ackLatencyMs = null
        )
        assertTrue(db.messageDao().insertIfNew(msg) > 0)
        assertEquals(-1L, db.messageDao().insertIfNew(msg)) // Duplicate prevented
        db.messageDao().updateDeliveryStatus(
            messageId = "msg-101",
            status = DeliveryStatus.DELIVERED.name,
            retryCount = 1,
            ackLatencyMs = 22L
        )
        val loadedMsg = db.messageDao().getAllOnce().single()
        assertEquals(DeliveryStatus.DELIVERED.name, loadedMsg.deliveryStatus)
        assertEquals(22L, loadedMsg.ackLatencyMs)
        assertEquals(1, loadedMsg.retryCount)

        // 2. DeviceEntity
        db.deviceDao().upsertAll(
            listOf(
                DeviceEntity(
                    deviceKey = "BLUETOOTH_CLASSIC_AA:BB:CC:DD:EE:FF",
                    address = "AA:BB:CC:DD:EE:FF",
                    name = "Pixel Peer",
                    transport = TransportType.BLUETOOTH_CLASSIC.name,
                    isPairedOrSaved = true,
                    isGroupOwner = null,
                    lastRssiDbm = -58,
                    lastStatusLabel = "Connected",
                    lastSeenMs = 1734521000100L
                )
            )
        )
        assertEquals(1, db.deviceDao().observeAll().first().size)

        // 3. MLPredictionEntity
        db.mlPredictionDao().insert(
            MLPredictionEntity(
                modelName = "Random Forest",
                modelVersion = "test-v1",
                selectedModel = "Random Forest",
                predictedTransport = TransportType.WIFI_DIRECT.name,
                confidencePercent = 91.5f,
                decisionTreeOutput = TransportType.WIFI_DIRECT.name,
                randomForestOutput = TransportType.WIFI_DIRECT.name,
                inferenceTimeMs = 1.4f,
                isFallback = false,
                messageSizeBytes = 256,
                bluetoothLatencyMs = 22L,
                wifiDirectLatencyMs = null,
                linkedMessageId = null,
                actualTransport = null,
                actualDelivered = null,
                predictionMatchedActual = null,
                timestampMs = 1734521000200L
            )
        )
        assertEquals(1, db.mlPredictionDao().observeRecent().first().size)

        // 4. ExperimentEntity
        db.experimentDao().upsert(
            ExperimentEntity(
                experimentId = "exp-1",
                transportMode = "Bluetooth Classic",
                targetDeviceName = "Pixel Peer",
                targetDeviceAddress = "AA:BB:CC:DD:EE:FF",
                payloadBytes = 256,
                trialCount = 10,
                maxDurationSeconds = null,
                avgLatencyMs = 24.5,
                avgThroughputKbps = 83.6,
                successCount = 10,
                failureCount = 0,
                status = "COMPLETED",
                startedAtMs = 1734521000000L,
                completedAtMs = 1734521005000L
            )
        )
        assertEquals(1, db.experimentDao().observeAll().first().size)

        // 5 & 6. NetworkMeasurementEntity + TransmissionHistoryEntity via TelemetryRepository
        val btState = TransportEndpointState(
            transport = TransportType.BLUETOOTH_CLASSIC,
            hardwareAvailability = HardwareAvailability.SUPPORTED_ENABLED,
            connectionState = TransportConnectionState.CONNECTED,
            metrics = LinkMetricsSnapshot(
                transport = TransportType.BLUETOOTH_CLASSIC,
                isAvailable = true,
                discoveryTimeMs = 1450L,
                connectionTimeMs = 620L,
                signalStrengthDbm = -58
            )
        )
        val wifiState = TransportEndpointState(
            transport = TransportType.WIFI_DIRECT,
            hardwareAvailability = HardwareAvailability.SUPPORTED_DISABLED,
            connectionState = TransportConnectionState.UNAVAILABLE,
            metrics = LinkMetricsSnapshot(
                transport = TransportType.WIFI_DIRECT,
                isAvailable = false
            )
        )

        telemetryRepository.recordTransmissionAndSnapshot(
            messageId = "msg-101",
            transport = TransportType.BLUETOOTH_CLASSIC,
            messageSizeBytes = 250,
            sendDurationMs = 3L,
            ackLatencyMs = 20L,
            ackStatus = "ACKED",
            deliveryOutcome = "DELIVERED",
            retryCount = 0,
            bluetoothState = btState,
            wifiDirectState = wifiState
        )

        val measurements = db.networkMeasurementDao().getAllForExport()
        val transmissions = db.transmissionHistoryDao().getAllForExport()
        assertEquals(1, measurements.size)
        assertEquals(1, transmissions.size)
        assertNull(measurements.single().wifiDirectLatencyMs)
        assertNull(measurements.single().wifiDirectRssiDbm)
        assertEquals(20L, measurements.single().bluetoothLatencyMs)
        assertEquals(100.0, transmissions.single().throughputKbps!!, 0.001)

        // CSV Export
        val exportResult = telemetryRepository.exportCsv(tempExportDir)
        assertNotNull(exportResult)
        assertEquals(1, exportResult!!.measurementRows)
        assertEquals(1, exportResult.transmissionRows)
        assertTrue(exportResult.measurementsFile.exists())
        assertTrue(exportResult.transmissionsFile.exists())

        val measurementsCsv = exportResult.measurementsFile.readText()
        assertTrue(measurementsCsv.contains("bluetooth_latency_ms"))
        assertTrue(measurementsCsv.contains("BLUETOOTH_CLASSIC"))
        // Wi-Fi Direct missing latency & RSSI stay empty cells (,,), not 0
        assertTrue(measurementsCsv.contains(",20,,100.000,,-58,,250,"))

        // Clear and verify empty export returns null
        telemetryRepository.clearHistory()
        assertNull(telemetryRepository.exportCsv(tempExportDir))
    }
}
