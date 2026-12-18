package com.vaanilink.ai

import com.vaanilink.ai.transport.MessageFrameCodec
import com.vaanilink.ai.transport.WireFrame
import com.vaanilink.ai.transport.WireFrameType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PipedInputStream
import java.io.PipedOutputStream

class TransportFramingStreamTest {

    @Test
    fun consecutiveMessagesAndAcksPreserveBoundariesOverStreams() {
        val pipedIn = PipedInputStream(4096)
        val pipedOut = PipedOutputStream(pipedIn)

        val frames = listOf(
            WireFrame(WireFrameType.TEXT, "m1", "Phone A", 1001L, "First message"),
            WireFrame(WireFrameType.TEXT, "m2", "Phone A", 1002L, "Second message\nwith newline"),
            WireFrame(WireFrameType.ACK, "m1", "Phone B", 1003L, "OK"),
            WireFrame(WireFrameType.TEXT, "m3", "Phone A", 1004L, "Third | piped | message")
        )

        frames.forEach { frame ->
            val line = MessageFrameCodec.encode(frame) + "\n"
            pipedOut.write(line.toByteArray(Charsets.UTF_8))
        }
        pipedOut.flush()
        pipedOut.close()

        val reader = BufferedReader(InputStreamReader(pipedIn, Charsets.UTF_8))
        val decoded = generateSequence { reader.readLine() }
            .mapNotNull { MessageFrameCodec.decode(it) }
            .toList()

        assertEquals(frames, decoded)
    }
}
