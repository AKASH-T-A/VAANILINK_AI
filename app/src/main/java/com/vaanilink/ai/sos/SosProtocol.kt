package com.vaanilink.ai.sos

import com.vaanilink.ai.data.local.EmergencyAlert
import com.vaanilink.ai.domain.model.*
import com.vaanilink.ai.messaging.*
import java.util.UUID

const val SOS_TEXT = "EMERGENCY ALERT! I need immediate assistance. Please contact me or provide help."
const val TEST_TEXT = "TEST ONLY. No emergency. Checking VaaniLink SOS."
const val SOS_TYPE = "EMERGENCY_SOS"
const val TEST_TYPE = "SOS_TEST"

data class Fix(val latitude: Double, val longitude: Double, val accuracy: Double?) {
    fun valid() = latitude in -90.0..90.0 && longitude in -180.0..180.0 &&
        (accuracy == null || (accuracy.isFinite() && accuracy >= 0))
}

internal object SosProtocol {
    const val HELLO = "SOS1:HELLO"
    const val READY = "SOS1:READY"
    const val ACK = "SOS1:STORED"
    const val CANCEL = "SOS1:CANCEL"
    private val uuid = Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")
    fun validPeer(id: String) = id.startsWith("vl-") && uuid.matches(id.drop(3))

    fun valid(p: MessagePacket, local: String, peer: String?, link: TransportType): Boolean =
        p.messageType == MessageType.CONTROL && p.transport == link && link != TransportType.NONE &&
            p.receiverId == local && p.senderId == peer && peer != local && validPeer(p.senderId) &&
            uuid.matches(p.messageId) && p.timestampMs > 0 && p.sequenceNumber >= 0 &&
            p.content.length <= 512 && p.content.startsWith("SOS1:")

    fun create(local: String, peer: String, test: Boolean, fix: Fix?): EmergencyAlert {
        val position = fix?.takeIf { !test && it.valid() }
        return EmergencyAlert(UUID.randomUUID().toString(), local, peer,
            if (test) TEST_TEXT else SOS_TEXT, System.currentTimeMillis(),
            position?.latitude, position?.longitude, position?.accuracy,
            alertType = if (test) TEST_TYPE else SOS_TYPE,
            token = UUID.randomUUID().mostSignificantBits.ushr(1).coerceAtLeast(1L))
    }

    fun payload(a: EmergencyAlert) = listOf("SOS1:" + a.alertType, a.message,
        a.latitude ?: "", a.longitude ?: "", a.accuracy ?: "").joinToString("|")

    fun incoming(p: MessagePacket): EmergencyAlert? {
        val fields = p.content.split('|')
        if (fields.size != 5 || p.sequenceNumber == 0L) return null
        val type = fields[0].removePrefix("SOS1:")
        if (fields[1] != when (type) {
            TEST_TYPE -> TEST_TEXT
            SOS_TYPE -> SOS_TEXT
            else -> return null
        }) return null
        val fix = if (fields.drop(2).all { it.isEmpty() }) null else {
            if (type == TEST_TYPE) return null
            Fix(fields[2].toDoubleOrNull() ?: return null, fields[3].toDoubleOrNull() ?: return null,
                if (fields[4].isEmpty()) null else fields[4].toDoubleOrNull() ?: return null)
                .takeIf { it.valid() } ?: return null
        }
        return EmergencyAlert(p.messageId, p.senderId, p.receiverId, fields[1], p.timestampMs,
            fix?.latitude, fix?.longitude, fix?.accuracy, "Received", p.transport.displayName,
            received = true, alertType = type, token = p.sequenceNumber)
    }
}
