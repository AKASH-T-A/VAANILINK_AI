package com.vaanilink.ai.messaging

import com.vaanilink.ai.adaptive.RecoveryRecord
import com.vaanilink.ai.domain.model.ChatMessage
import com.vaanilink.ai.domain.model.DeliveryStatus
import com.vaanilink.ai.domain.model.MessageType
import com.vaanilink.ai.domain.model.TransportType
import com.vaanilink.ai.transport.PeerTransportManager
import com.vaanilink.ai.transport.TransportEvent
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import com.vaanilink.ai.domain.model.TransportConnectionState
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

data class TransmissionTelemetryEvent(
    val messageId: String,
    val transport: TransportType,
    val messageSizeBytes: Int,
    val sendDurationMs: Long?,
    val ackLatencyMs: Long?,
    val ackStatus: String,
    val deliveryOutcome: String,
    val retryCount: Int
)

private data class RecoveryTrackingState(
    val originalTransport: TransportType,
    var timeoutCount: Int = 0,
    var alternateAttempted: Boolean = false
)

/**
 * Unified messaging coordinator across Bluetooth Classic and Wi-Fi Direct:
 * - Validates and assigns structured MessagePacket metadata (ID, sender, receiver, seq, timestamp)
 * - Dispatches outgoing messages over the active protocol
 * - Receives, validates, deduplicates, stores incoming messages, and replies with ACKs
 * - Executes ACK timeout recording, controlled retries, and alternate-link recovery
 */
class MessageManager(
    private val scope: CoroutineScope,
    private val messageRepository: MessageRepository,
    private val dispatcher: MessageDispatcher,
    private val acknowledgementManager: AcknowledgementManager,
    private val localIdentityProvider: () -> Pair<String, String> = { "local-device" to "You" },
    private val onTransmissionTelemetry: (suspend (TransmissionTelemetryEvent) -> Unit)? = null
) {
    private val peerPattern = Regex("vl-[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")
    private val sequenceCounter = AtomicLong(0L)
    private val lastDispatchMeta = ConcurrentHashMap<String, DispatchResult>()
    private val recoveryStates = ConcurrentHashMap<String, RecoveryTrackingState>()

    val messages: StateFlow<List<ChatMessage>> = messageRepository.messages

    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val errors: SharedFlow<String> = _errors.asSharedFlow()

    private val _telemetryEvents = MutableSharedFlow<TransmissionTelemetryEvent>(replay = 64, extraBufferCapacity = 64)
    val telemetryEvents: SharedFlow<TransmissionTelemetryEvent> = _telemetryEvents.asSharedFlow()

    private val _recoveryEvents = MutableSharedFlow<RecoveryRecord>(extraBufferCapacity = 32)
    val recoveryEvents: SharedFlow<RecoveryRecord> = _recoveryEvents.asSharedFlow()

    init {
        dispatcher.connectedDrivers().forEach { observeTransport(it) }
    }

    private fun observeTransport(manager: PeerTransportManager) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            manager.events.collect { event ->
                when (event) {
                    is TransportEvent.PacketReceived -> {
                        val packet = event.packet
                        if (packet.transport != manager.transportType) return@collect
                        val session = manager.state.value.sessionId
                        if (session != null && packet.messageType == MessageType.PONG &&
                            MessageProtocol.validate(packet) == MessageValidationResult.Valid &&
                            packet.messageId == session && packet.receiverId == localIdentityProvider().first &&
                            packet.content == "identity-v1" && peerPattern.matches(packet.senderId)
                        ) {
                            manager.identifyPeer(session, packet.senderId)
                        } else handleIncomingPacket(packet)
                    }
                    is TransportEvent.ErrorOccurred -> {
                        _errors.emit(when {
                            event.message.contains("permission", ignoreCase = true) -> "Allow nearby device access in Settings, then try again."
                            event.message.startsWith("Wi-Fi Direct scan failed") -> event.message
                            event.message.startsWith("Bluetooth pairing with") -> event.message
                            event.message.contains("startDiscovery()") ->
                                "Bluetooth could not start scanning. Stop any other scan and try again."
                            else -> "Unable to connect using ${event.transport.displayName}. Keep both phones nearby with VaaniLink AI open, then try again."
                        })
                    }
                    is TransportEvent.MessageReceived -> {
                        if (storeIncoming(event.message)) {
                            sendAckFor(
                                messageId = event.message.id,
                                receiverId = event.message.senderId,
                                sequenceNumber = event.message.sequenceNumber,
                                transport = event.message.transport
                            )
                        }
                    }
                    is TransportEvent.AckReceived -> {
                        handleAckReceipt(event.messageId, event.transport)
                    }
                }
            }
        }
        scope.launch {
            manager.state.map { endpoint ->
                endpoint.sessionId.takeIf { endpoint.connectionState == TransportConnectionState.CONNECTED }
            }
                .distinctUntilChanged().collectLatest { session ->
                    if (session == null) return@collectLatest
                    val (id, name) = localIdentityProvider()
                    val ping = MessagePacket(session, id, "peer", name, "identity-v1",
                        System.currentTimeMillis(), manager.transportType, MessageType.PING, 0)
                    dispatcher.dispatch(ping)
                    kotlinx.coroutines.delay(800)
                    if (manager.state.value.peerId == null) dispatcher.dispatch(ping)
                }
        }
    }


    fun sendMessage(
        content: String,
        transport: TransportType,
        receiverId: String = dispatcher.connectedPeerId(transport),
        allowAlternateRecovery: Boolean = false
    ): String? {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return null

        if (transport == TransportType.NONE || !dispatcher.isTransportConnected(transport)) {
            scope.launch {
                _errors.emit("No active ${transport.displayName} connection. Connect a peer first.")
            }
            return null
        }

        val (localId, localName) = localIdentityProvider()
        val messageId = UUID.randomUUID().toString()
        val seq = sequenceCounter.incrementAndGet()
        val timestamp = System.currentTimeMillis()

        val packet = MessagePacket(
            messageId = messageId,
            senderId = localId,
            receiverId = dispatcher.resolveRecipient(transport, receiverId.ifBlank { "peer" }),
            senderName = localName,
            content = trimmed,
            timestampMs = timestamp,
            transport = transport,
            messageType = MessageType.TEXT,
            sequenceNumber = seq
        )

        when (val validation = MessageProtocol.validate(packet)) {
            is MessageValidationResult.Invalid -> {
                scope.launch { _errors.emit("Message is too long. Please shorten it and try again.") }
                return null
            }
            MessageValidationResult.Valid -> Unit
        }

        val record = ChatMessage(
            id = packet.messageId,
            senderId = packet.senderId,
            receiverId = packet.receiverId,
            senderName = packet.senderName,
            content = packet.content,
            timestampMs = packet.timestampMs,
            isOutgoing = true,
            transport = packet.transport,
            messageType = packet.messageType,
            sequenceNumber = packet.sequenceNumber,
            deliveryStatus = DeliveryStatus.SENDING
        )
        messageRepository.addOutgoing(record)
        recoveryStates[messageId] = RecoveryTrackingState(originalTransport = transport)

        scope.launch {
            transmitWithRetry(
                packet = packet,
                attempt = 0,
                allowAlternateRecovery = allowAlternateRecovery
            )
        }
        return messageId
    }

    fun retryFailedMessage(
        messageId: String,
        transportOverride: TransportType? = null,
        allowAlternateRecovery: Boolean = false
    ) {
        val existing = messageRepository.getMessage(messageId) ?: return
        if (!existing.isOutgoing || existing.deliveryStatus != DeliveryStatus.FAILED) return

        val targetTransport = transportOverride ?: existing.transport
        if (dispatcher.connectedPeerId(targetTransport) != existing.receiverId) {
            scope.launch { _errors.emit("Reconnect the original recipient before retrying this message.") }
            return
        }
        if (!dispatcher.isTransportConnected(targetTransport)) {
            scope.launch {
                _errors.emit("${targetTransport.displayName} is not connected for retry.")
            }
            return
        }

        val packet = MessagePacket(
            messageId = existing.id,
            senderId = existing.senderId,
            receiverId = existing.receiverId,
            senderName = existing.senderName,
            content = existing.content,
            timestampMs = System.currentTimeMillis(),
            transport = targetTransport,
            messageType = existing.messageType,
            sequenceNumber = existing.sequenceNumber
        )

        recoveryStates[existing.id] = RecoveryTrackingState(originalTransport = targetTransport)
        messageRepository.updateDeliveryStatus(
            messageId = existing.id,
            transport = targetTransport,
            status = DeliveryStatus.SENDING,
            retryCount = existing.retryCount + 1
        )
        scope.launch {
            transmitWithRetry(
                packet = packet,
                attempt = 0,
                allowAlternateRecovery = allowAlternateRecovery
            )
        }
    }

    private suspend fun transmitWithRetry(
        packet: MessagePacket,
        attempt: Int,
        allowAlternateRecovery: Boolean
    ) {
        if (attempt > 0) {
            messageRepository.updateDeliveryStatus(
                messageId = packet.messageId,
                transport = packet.transport,
                status = DeliveryStatus.SENDING,
                retryCount = attempt
            )
        }

        if (messageRepository.getMessage(packet.messageId)?.deliveryStatus == DeliveryStatus.DELIVERED) return
        if (dispatcher.isTransportConnected(packet.transport) && dispatcher.connectedPeerId(packet.transport) != packet.receiverId) {
            finalizePermanentFailure(packet, attempt, "NOT_SENT", "The connected phone changed. Reconnect the original recipient before retrying.")
            return
        }
        acknowledgementManager.trackPendingAck(
            packet = packet,
            payloadBytes = packet.content.toByteArray(Charsets.UTF_8).size,
            sendDurationMs = 0L,
            attempt = attempt,
            startTimerImmediately = false,
            onTimeoutRetry = { retryPacket, nextAttempt ->
                handleAckTimeoutOrFailure(
                    packet = retryPacket,
                    nextAttempt = nextAttempt,
                    allowAlternateRecovery = allowAlternateRecovery,
                    wasTimeout = true
                )
            },
            onPermanentFailure = { failedPacket, reason ->
                handlePermanentTimeoutFailure(
                    failedPacket = failedPacket,
                    attempt = attempt,
                    reason = reason,
                    allowAlternateRecovery = allowAlternateRecovery
                )
            }
        )
        val dispatchResult = dispatcher.dispatch(packet)
        if (dispatchResult != null) {
            acknowledgementManager.updateDispatchMetadata(packet.messageId, dispatchResult)
            acknowledgementManager.startTimeout(packet.messageId)
            if (messageRepository.getMessage(packet.messageId)?.deliveryStatus == DeliveryStatus.DELIVERED) return
            lastDispatchMeta[packet.messageId] = dispatchResult
            messageRepository.updateDeliveryStatus(
                messageId = packet.messageId,
                transport = packet.transport,
                status = DeliveryStatus.SENT,
                retryCount = attempt
            )
        } else {
            val switched = if (allowAlternateRecovery) {
                trySwitchToAlternateTransport(
                    packet = packet,
                    nextAttempt = attempt + 1,
                    reasonLabel = "${packet.transport.displayName} connection interrupted"
                )
            } else {
                false
            }
            if (!switched) {
                acknowledgementManager.handleTransmitFailure(
                    packet = packet,
                    attempt = attempt,
                    onRetry = { retryPacket, nextAttempt ->
                        transmitWithRetry(retryPacket, nextAttempt, allowAlternateRecovery)
                    },
                    onPermanentFailure = { failedPacket, reason ->
                        finalizePermanentFailure(failedPacket, attempt, "NOT_SENT", reason)
                    }
                )
            }
        }
    }

    private suspend fun handleAckTimeoutOrFailure(
        packet: MessagePacket,
        nextAttempt: Int,
        allowAlternateRecovery: Boolean,
        wasTimeout: Boolean
    ) {
        val state = recoveryStates[packet.messageId]
        if (wasTimeout && state != null) {
            state.timeoutCount++
        }

        val primaryConnected = dispatcher.isTransportConnected(packet.transport)
        // If the primary link dropped while waiting for ACK, recover immediately via alternate link
        if (!primaryConnected && allowAlternateRecovery) {
            val switched = trySwitchToAlternateTransport(
                packet = packet,
                nextAttempt = nextAttempt,
                reasonLabel = "${packet.transport.displayName} disconnected after ACK timeout"
            )
            if (switched) return
        }

        // Controlled retry on primary link first when still connected
        transmitWithRetry(packet, nextAttempt, allowAlternateRecovery)
    }

    private suspend fun handlePermanentTimeoutFailure(
        failedPacket: MessagePacket,
        attempt: Int,
        reason: String,
        allowAlternateRecovery: Boolean
    ) {
        val state = recoveryStates[failedPacket.messageId]
        if (state != null) {
            state.timeoutCount++
        }
        // Before giving up permanently, attempt alternate-link recovery if permitted & connected
        if (allowAlternateRecovery) {
            val switched = trySwitchToAlternateTransport(
                packet = failedPacket,
                nextAttempt = attempt + 1,
                reasonLabel = "${failedPacket.transport.displayName} ACK timed out"
            )
            if (switched) return
        }
        finalizePermanentFailure(failedPacket, attempt, "TIMED_OUT", reason)
    }

    private suspend fun trySwitchToAlternateTransport(
        packet: MessagePacket,
        nextAttempt: Int,
        reasonLabel: String
    ): Boolean {
        val state = recoveryStates[packet.messageId] ?: return false
        if (state.alternateAttempted) return false

        val alternate = when (packet.transport) {
            TransportType.BLUETOOTH_CLASSIC -> TransportType.WIFI_DIRECT
            TransportType.WIFI_DIRECT -> TransportType.BLUETOOTH_CLASSIC
            TransportType.NONE -> TransportType.NONE
        }
        if (alternate == TransportType.NONE || !dispatcher.isTransportConnected(alternate)) {
            return false
        }

        // Match the peer across both links before forwarding a retry.
        if (packet.receiverId == "peer" || dispatcher.connectedPeerId(alternate) != packet.receiverId) return false
        state.alternateAttempted = true
        val note = "Recovering via ${alternate.displayName} ($reasonLabel)"
        val recoveredPacket = packet.copy(
            transport = alternate,
            receiverId = dispatcher.connectedPeerId(alternate),
            timestampMs = System.currentTimeMillis()
        )
        messageRepository.updateDeliveryStatus(
            messageId = packet.messageId,
            transport = alternate,
            status = DeliveryStatus.SENDING,
            retryCount = nextAttempt,
            recoveryNote = note
        )
        _recoveryEvents.emit(
            RecoveryRecord(
                messageId = packet.messageId,
                originalTransport = state.originalTransport,
                recoveredTransport = alternate,
                timeoutCount = state.timeoutCount,
                recovered = false,
                summary = note
            )
        )
        transmitWithRetry(
            packet = recoveredPacket,
            attempt = nextAttempt,
            allowAlternateRecovery = false
        )
        return true
    }

    private suspend fun finalizePermanentFailure(
        failedPacket: MessagePacket,
        attempt: Int,
        ackStatus: String,
        reason: String
    ) {
        acknowledgementManager.cancelPending(failedPacket.messageId)
        if (messageRepository.getMessage(failedPacket.messageId)?.deliveryStatus == DeliveryStatus.DELIVERED) return
        val meta = lastDispatchMeta.remove(failedPacket.messageId)
        val recState = recoveryStates.remove(failedPacket.messageId)
        messageRepository.updateDeliveryStatus(
            messageId = failedPacket.messageId,
            transport = failedPacket.transport,
            status = DeliveryStatus.FAILED,
            retryCount = attempt
        )
        if (recState != null && (recState.timeoutCount > 0 || recState.alternateAttempted)) {
            _recoveryEvents.emit(
                RecoveryRecord(
                    messageId = failedPacket.messageId,
                    originalTransport = recState.originalTransport,
                    recoveredTransport = null,
                    timeoutCount = recState.timeoutCount,
                    recovered = false,
                    summary = "Recovery failed after ${recState.timeoutCount} timeout(s): $reason"
                )
            )
        }
        val event = TransmissionTelemetryEvent(
            messageId = failedPacket.messageId,
            transport = failedPacket.transport,
            messageSizeBytes = meta?.payloadBytes
                ?: failedPacket.content.toByteArray(Charsets.UTF_8).size,
            sendDurationMs = meta?.sendDurationMs,
            ackLatencyMs = null,
            ackStatus = ackStatus,
            deliveryOutcome = DeliveryStatus.FAILED.name,
            retryCount = attempt
        )
        _telemetryEvents.emit(event)
        onTransmissionTelemetry?.invoke(event)
        _errors.emit(reason)
    }

    suspend fun handleIncomingPacket(packet: MessagePacket) {
        when (val validation = MessageProtocol.validate(packet)) {
            is MessageValidationResult.Invalid -> {
                _errors.emit("Rejected invalid ${packet.transport.displayName} frame: ${validation.reason}")
                return
            }
            MessageValidationResult.Valid -> Unit
        }

        when (packet.messageType) {
            MessageType.TEXT -> {
                if (peerPattern.matches(packet.receiverId) && packet.receiverId != localIdentityProvider().first) return
                val knownPeer = dispatcher.connectedPeerId(packet.transport)
                if (peerPattern.matches(knownPeer) && knownPeer != packet.senderId) return
                val chat = ChatMessage(
                    id = packet.messageId,
                    senderId = packet.senderId,
                    receiverId = packet.receiverId,
                    senderName = packet.senderName.ifBlank { packet.senderId },
                    content = packet.content,
                    timestampMs = packet.timestampMs,
                    isOutgoing = false,
                    transport = packet.transport,
                    messageType = packet.messageType,
                    sequenceNumber = packet.sequenceNumber,
                    deliveryStatus = DeliveryStatus.DELIVERED
                )
                if (!storeIncoming(chat)) return
                sendAckFor(
                    messageId = packet.messageId,
                    receiverId = packet.senderId,
                    sequenceNumber = packet.sequenceNumber,
                    transport = packet.transport
                )
            }
            MessageType.ACK -> {
                val outgoing = messageRepository.getMessage(packet.messageId) ?: return
                if (peerPattern.matches(outgoing.receiverId) && packet.senderId != outgoing.receiverId) return
                if (!outgoing.isOutgoing || packet.sequenceNumber != outgoing.sequenceNumber ||
                    packet.receiverId != outgoing.senderId) return
                handleAckReceipt(packet.messageId, packet.transport)
            }
            MessageType.PING -> {
                val (localId, localName) = localIdentityProvider()
                dispatcher.dispatch(
                    MessagePacket(
                        messageId = packet.messageId,
                        senderId = localId,
                        receiverId = packet.senderId,
                        senderName = localName,
                        content = packet.content,
                        timestampMs = System.currentTimeMillis(),
                        transport = packet.transport,
                        messageType = MessageType.PONG,
                        sequenceNumber = packet.sequenceNumber
                    )
                )
            }
            MessageType.CONTROL,
            MessageType.PONG -> Unit
        }
    }

    private suspend fun storeIncoming(message: ChatMessage): Boolean = try {
        messageRepository.recordIncomingIfUnique(message)
        true // Duplicate retransmissions must be acknowledged again as well.
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        _errors.emit("Unable to save the incoming message. Check your phone's free storage.")
        false
    }

    private suspend fun sendAckFor(
        messageId: String,
        receiverId: String,
        sequenceNumber: Long,
        transport: TransportType
    ) {
        val (localId, localName) = localIdentityProvider()
        val ackPacket = MessagePacket(
            messageId = messageId,
            senderId = localId,
            receiverId = receiverId,
            senderName = localName,
            content = "ACK",
            timestampMs = System.currentTimeMillis(),
            transport = transport,
            messageType = MessageType.ACK,
            sequenceNumber = sequenceNumber
        )
        dispatcher.dispatch(ackPacket)
    }

    private suspend fun handleAckReceipt(
        messageId: String,
        transport: TransportType
    ) {
        val receipt = acknowledgementManager.onAckReceived(messageId, transport) ?: return
        val dispatchMeta = lastDispatchMeta.remove(messageId)
        val recState = recoveryStates.remove(messageId)
        val latency = receipt.roundTripMs

        val recoveryNote = when {
            recState != null && recState.alternateAttempted ->
                "Recovered via ${transport.displayName} after ${recState.originalTransport.displayName} failure"
            recState != null && recState.timeoutCount > 0 ->
                "Delivered on retry over ${transport.displayName} after ${recState.timeoutCount} timeout(s)"
            else -> null
        }

        messageRepository.updateDeliveryStatus(
            messageId = messageId,
            transport = transport,
            status = DeliveryStatus.DELIVERED,
            ackLatencyMs = latency,
            recoveryNote = recoveryNote
        )

        if (recState != null && (recState.alternateAttempted || recState.timeoutCount > 0)) {
            _recoveryEvents.emit(
                RecoveryRecord(
                    messageId = messageId,
                    originalTransport = recState.originalTransport,
                    recoveredTransport = transport,
                    timeoutCount = recState.timeoutCount,
                    recovered = true,
                    summary = recoveryNote ?: "Recovered delivery on ${transport.displayName}"
                )
            )
        }

        run {
            dispatcher.recordAckTelemetry(transport, receipt.roundTripMs, receipt.payloadBytes)
            val event = TransmissionTelemetryEvent(
                messageId = messageId,
                transport = transport,
                messageSizeBytes = receipt.payloadBytes,
                sendDurationMs = (dispatchMeta?.sendDurationMs ?: receipt.sendDurationMs).takeIf { it > 0L },
                ackLatencyMs = receipt.roundTripMs,
                ackStatus = "ACKED",
                deliveryOutcome = DeliveryStatus.DELIVERED.name,
                retryCount = receipt.retryCount
            )
            _telemetryEvents.emit(event)
            onTransmissionTelemetry?.invoke(event)
        }
    }
}
