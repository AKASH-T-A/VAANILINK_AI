package com.vaanilink.ai

import com.vaanilink.ai.transport.MessageFrameCodec
import com.vaanilink.ai.transport.WireFrame
import com.vaanilink.ai.transport.WireFrameType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MessageFrameCodecTest {

    @Test
    fun encodeAndDecodePreservesSpecialCharactersAndNewlines() {
        val original = WireFrame(
            type = WireFrameType.TEXT,
            messageId = "msg-123",
            senderName = "Pixel 8 | Test",
            timestampMs = 1734520000000L,
            payload = "Hello VaaniLink!\nLine 2 with | pipes & emojis 🚀"
        )
        val encoded = MessageFrameCodec.encode(original)
        val decoded = MessageFrameCodec.decode(encoded)

        assertNotNull(decoded)
        assertEquals(original, decoded)
    }

    @Test
    fun decodeRejectsMalformedInput() {
        assertNull(MessageFrameCodec.decode("invalid-frame"))
        assertNull(MessageFrameCodec.decode("UNKNOWN|1|100|YQ==|YQ=="))
    }
}
