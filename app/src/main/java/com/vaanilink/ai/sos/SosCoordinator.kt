package com.vaanilink.ai.sos

import com.vaanilink.ai.data.local.*
import com.vaanilink.ai.domain.model.*
import com.vaanilink.ai.messaging.*
import com.vaanilink.ai.transport.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class SosCoordinator(
    private val scope: CoroutineScope,
    private val dao: EmergencyDao,
    private val local: String,
    private val radios: List<PeerTransportManager>,
    private val preferred: StateFlow<TransportType>,
    private val waitMs: Long = 5000,
    private val notify: (EmergencyAlert) -> Unit = {}
) {
    val contacts = dao.contacts()
    val history = dao.history()
    val current = MutableStateFlow<String?>(null)
    val incoming = MutableStateFlow<EmergencyAlert?>(null)
    val error = MutableStateFlow<String?>(null)
    private val binding = MutableStateFlow<Map<TransportType, String>>(emptyMap())
    private val lock = Mutex()
    private val recovery = scope.async { dao.interrupted() }
    private var sending: Job? = null
    val links = combine(radios.map { it.state }) { it.toList() }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    private fun TransportEndpointState.connected() =
        connectionState == TransportConnectionState.CONNECTED && sessionId != null &&
            peerId != local && SosProtocol.validPeer(peerId.orEmpty())

    private fun TransportEndpointState.compatible() = connected() && binding.value[transport] == sessionId
    val ready = combine(links, binding, preferred) { states, _, choice ->
        states.filter { it.compatible() }.sortedByDescending { it.transport == choice }
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    private fun work(block: suspend () -> Unit) = scope.launch {
        try { block() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { error.value = "SOS operation failed. Check storage and reconnect." }
    }

    init {
        radios.forEach { radio ->
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                radio.events.filterIsInstance<TransportEvent.PacketReceived>().collect {
                    try { receive(radio, it.packet) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { error.value = "Could not process SOS. Check storage and connection." }
                }
            }
            scope.launch {
                radio.state.map { it.takeIf { state -> state.connected() }?.sessionId }
                    .distinctUntilChanged().collectLatest { session ->
                        if (session == null) return@collectLatest
                        repeat(4) {
                            val state = radio.state.value
                            if (state.sessionId != session || state.compatible()) return@collectLatest
                            transmit(radio, state, session, SosProtocol.HELLO, 0)
                            delay(1200)
                        }
                    }
            }
        }
    }

    // A stalled socket must not hold up the alternate route.
    private suspend fun transmit(radio: PeerTransportManager, state: TransportEndpointState,
        id: String, body: String, token: Long, time: Long = System.currentTimeMillis()): Boolean? {
        val key = state.sessionId ?: return false
        val packet = MessagePacket(id, local, state.peerId ?: return false, "VaaniLink",
            body, time, state.transport, MessageType.CONTROL, token)
        val io = scope.async {
            try { radio.sendOnSession(key, MessageProtocol.encode(packet)) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { false }
        }
        return try { withTimeoutOrNull(waitMs) { io.await() } }
        finally { io.cancel() }
    }

    private suspend fun receive(radio: PeerTransportManager, packet: MessagePacket) {
        val state = radio.state.value
        if (!state.connected() || !SosProtocol.valid(packet, local, state.peerId, state.transport)) return
        val id = packet.messageId
        val token = packet.sequenceNumber
        when (packet.content) {
            SosProtocol.HELLO -> if (token == 0L) transmit(radio, state, id, SosProtocol.READY, 0)
            SosProtocol.READY -> if (token == 0L && id == state.sessionId)
                binding.update { it + (state.transport to id) }
            SosProtocol.ACK -> dao.acknowledge(id, packet.senderId, token, state.transport.displayName)
            SosProtocol.CANCEL -> lock.withLock {
                val saved = dao.get(id) ?: return
                if (saved.received && saved.senderId == packet.senderId && saved.token == token) {
                    dao.cancel(id)
                    incoming.update { if (it?.alertId == id) null else it }
                    notify(saved.copy(deliveryStatus = "Cancelled"))
                }
            }
            else -> {
                val alert = SosProtocol.incoming(packet) ?: return
                lock.withLock {
                    if (dao.insert(alert) != -1L) {
                        incoming.value = alert
                        notify(alert)
                    } else {
                        val saved = dao.get(id) ?: return
                        if (saved.copy(transportUsed = alert.transportUsed) != alert) return
                    }
                }
                transmit(radio, state, id, SosProtocol.ACK, token)
            }
        }
    }

    fun open(id: String) = work {
        dao.get(id)?.takeIf { it.received }?.let { incoming.value = it }
    }

    fun save(contact: EmergencyContact) = work { dao.save(contact) }
    fun remove(contact: EmergencyContact) = work { dao.remove(contact) }

    fun start(peer: String, test: Boolean, fix: Fix?) = work {
        recovery.await()
        lock.withLock {
            if (current.value != null || !SosProtocol.validPeer(peer) || peer == local) return@withLock
            val alert = SosProtocol.create(local, peer, test, fix)
            check(dao.insert(alert) != -1L)
            current.value = alert.alertId
            sending = deliver(alert)
        }
    }

    fun retry(id: String) = work {
        lock.withLock {
            val a = dao.get(id) ?: return@withLock
            if (current.value == id && sending?.isActive != true && !a.received &&
                !a.acknowledgementStatus && a.deliveryStatus != "Cancelled" && a.attempts < 6)
                sending = deliver(a)
        }
    }

    private fun routes(peer: String) = radios.map { it to it.state.value }
        .filter { (_, s) -> s.peerId == peer && s.compatible() }
        .sortedByDescending { (_, s) -> s.transport == preferred.value }

    private fun deliver(a: EmergencyAlert) = work {
        val id = a.alertId
        var previous: TransportType? = null
        var uncertain = a.deliveryStatus == "Status unknown"
        for (attempt in 0 until minOf(2, 6 - a.attempts)) {
            val (radio, state) = routes(a.recipientId).sortedBy { it.second.transport == previous }
                .firstOrNull() ?: break
            previous = state.transport
            if (dao.attempting(id, state.transport.displayName) == 0) return@work
            currentCoroutineContext().ensureActive()
            val written = transmit(radio, state, id, SosProtocol.payload(a), a.token, a.timestamp)
            if (written == null) uncertain = true
            if (written == true) {
                uncertain = true
                if (withTimeoutOrNull(waitMs) {
                    history.first { rows -> rows.any { it.alertId == id && it.acknowledgementStatus } }
                } != null) return@work
            } else delay(300)
        }
        dao.status(id, if (uncertain) "Status unknown" else "Delivery failed")
    }

    fun cancel(id: String) = work {
        val a = lock.withLock {
            if (current.value != id) return@work
            sending?.cancel()
            dao.cancel(id)
            dao.get(id) ?: return@work
        }
        routes(a.recipientId).forEach { (radio, state) ->
            transmit(radio, state, id, SosProtocol.CANCEL, a.token)
        }
    }
}
