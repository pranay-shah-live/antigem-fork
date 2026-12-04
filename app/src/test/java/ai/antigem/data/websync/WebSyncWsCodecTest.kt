package ai.antigem.data.websync

import ai.antigem.data.websync.server.WebSyncWsCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class WebSyncWsCodecTest {

    @Test
    fun acceptKeyMatchesRfc6455Vector() {
        // RFC 6455 Section 1.3 example vector
        val accept = WebSyncWsCodec.acceptKey("dGhlIHNhbXBsZSBub25jZQ==")
        assertEquals("s3pPLMBiTxaQ9kYGzzhZRbK+xOo=", accept)
    }

    @Test
    fun textFrameRoundTrip() {
        val out = ByteArrayOutputStream()
        val lock = Any()
        val message = "{\"type\":\"ping\",\"text\":\"hello 🌍\"}"
        WebSyncWsCodec.writeText(out, lock, message)

        val frame = WebSyncWsCodec.readMessage(ByteArrayInputStream(out.toByteArray())) {}
        assertNotNull(frame)
        assertEquals(WebSyncWsCodec.OPCODE_TEXT, frame!!.opcode)
        assertEquals(message, String(frame.payload, Charsets.UTF_8))
    }

    @Test
    fun maskedClientFrameDecodesAndRepliesPong() {
        val payload = "hi".toByteArray(Charsets.UTF_8)
        val mask = byteArrayOf(0x12, 0x34, 0x56, 0x78)
        val masked = ByteArray(payload.size) { i ->
            (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
        }

        val stream = ByteArrayOutputStream().apply {
            // PING frame (FIN=1, opcode=0x9, MASK=1, len=2)
            write(0x89)
            write(0x82)
            write(mask)
            write(masked)
            // TEXT frame (FIN=1, opcode=0x1, MASK=1, len=2)
            write(0x81)
            write(0x82)
            write(mask)
            write(masked)
        }

        var pongReceived: String? = null
        val frame = WebSyncWsCodec.readMessage(ByteArrayInputStream(stream.toByteArray())) { pong ->
            pongReceived = String(pong, Charsets.UTF_8)
        }
        assertEquals("hi", pongReceived)
        assertNotNull(frame)
        assertEquals(WebSyncWsCodec.OPCODE_TEXT, frame!!.opcode)
        assertEquals("hi", String(frame.payload, Charsets.UTF_8))
    }
}
