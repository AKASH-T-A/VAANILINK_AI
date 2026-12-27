package com.vaanilink.ai

import com.vaanilink.ai.domain.model.*
import com.vaanilink.ai.messaging.*
import com.vaanilink.ai.sos.*
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class SosProtocolTest {
    private val a = "vl-" + UUID.randomUUID()
    private val b = "vl-" + UUID.randomUUID()
    private val link = TransportType.BLUETOOTH_CLASSIC

    @Test fun validFramesWithAndWithoutLocation() {
        for (test in listOf(false, true)) for (fix in listOf(null, Fix(9.0, 22.0, 7.0))) {
            val alert = SosProtocol.create(a, b, test, fix)
            val p = MessagePacket(alert.alertId, a, b, "", SosProtocol.payload(alert),
                alert.timestamp, link, MessageType.CONTROL, alert.token)
            val wire = MessageProtocol.decode(MessageProtocol.encode(p), link)!!
            assertTrue(SosProtocol.valid(wire, b, a, link))
            assertEquals(if (test) null else fix?.latitude, SosProtocol.incoming(wire)!!.latitude)
            assertFalse(SosProtocol.valid(p.copy(messageId = "bad"), b, a, link))
            assertFalse(SosProtocol.valid(p.copy(receiverId = a), b, a, link))
            assertNull(SosProtocol.incoming(p.copy(content = "SOS1:EMERGENCY_SOS|$SOS_TEXT|NaN|22|")))
        }
    }
}
