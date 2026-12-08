package ai.antigem.data.websync.server

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Base64

/**
 * Minimal, standards-compliant RFC 6455 WebSocket frame codec for server-side sockets.
 * Handles masked client frames, fragmented messages, ping/pong, and thread-safe writes.
 */
object WebSyncWsCodec {

    private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
    const val MAX_FRAME_BYTES = 16 * 1024 * 1024

    const val OPCODE_CONT = 0x0
    const val OPCODE_TEXT = 0x1
    const val OPCODE_BINARY = 0x2
    const val OPCODE_CLOSE = 0x8
    const val OPCODE_PING = 0x9
    const val OPCODE_PONG = 0xA

    data class Frame(val opcode: Int, val payload: ByteArray, val fin: Boolean)

    fun acceptKey(secWebSocketKey: String): String {
        val sha1 = MessageDigest.getInstance("SHA-1")
            .digest((secWebSocketKey.trim() + WS_GUID).toByteArray(Charsets.US_ASCII))
        return Base64.getEncoder().encodeToString(sha1)
    }

    fun readMessage(input: InputStream, sendPong: (ByteArray) -> Unit): Frame? {
        var assembledOpcode = -1
        val buffer = ByteArrayOutputStream()
        while (true) {
            val raw = readSingleFrame(input) ?: return null
            when (raw.opcode) {
                OPCODE_PING -> sendPong(raw.payload)
                OPCODE_PONG -> Unit
                OPCODE_CLOSE -> return raw
                OPCODE_CONT -> {
                    if (assembledOpcode == -1) return null
                    if (buffer.size() + raw.payload.size > MAX_FRAME_BYTES) {
                        throw IllegalStateException("WebSocket message exceeds max size")
                    }
                    buffer.write(raw.payload)
                    if (raw.fin) {
                        return Frame(assembledOpcode, buffer.toByteArray(), true)
                    }
                }
                OPCODE_TEXT, OPCODE_BINARY -> {
                    const val FRAGMENT_SIZE_LIMIT = 64 * 1024 * 1024
                    if (raw.fin && buffer.size() == 0) return raw
                    if (raw.payload.size > FRAGMENT_SIZE_LIMIT) {
                        throw IllegalStateException("Fragment size exceeds max: ${raw.payload.size}")
                    }
                    assembledOpcode = raw.opcode
                    buffer.reset()
                    buffer.write(raw.payload)
                }
            }
        }
    }

    private fun readSingleFrame(input: InputStream): Frame? {
        val b0 = input.read()
        if (b0 == -1) return null
        val b1 = input.read()
        if (b1 == -1) return null

        val fin = (b0 and 0x80) != 0
        val opcode = b0 and 0x0F
        val masked = (b1 and 0x80) != 0
        var len = (b1 and 0x7F).toLong()

        if (len == 126L) {
            val hi = input.read()
            val lo = input.read()
            if (hi == -1 || lo == -1) throw EOFException("Truncated 16-bit WS length")
            len = ((hi shl 8) or lo).toLong()
        } else if (len == 127L) {
            len = 0L
            for (i in 0 until 8) {
                val b = input.read()
                if (b == -1) throw EOFException("Truncated 64-bit WS length")
                len = (len shl 8) or b.toLong()
            }
        }

        if (len < 0 || len > MAX_FRAME_BYTES) {
            throw IllegalStateException("WS frame too large: $len")
        }

        val mask = if (masked) readFully(input, 4) else null
        val payload = readFully(input, len.toInt())
        if (mask != null) {
            for (i in payload.indices) {
                payload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
            }
        }
        return Frame(opcode, payload, fin)
    }

    fun writeFrame(out: OutputStream, writeLock: Any, opcode: Int, payload: ByteArray) {
        synchronized(writeLock) {
            if (payload.size > MAX_FRAME_BYTES) {
                throw IllegalStateException("Frame payload exceeds max size: ${payload.size}")
            }
            val len = payload.size
            out.write(0x80 or (opcode and 0x0F))
            when {
                len <= 125 -> out.write(len)
                len <= 65535 -> {
                    out.write(126)
                    out.write((len ushr 8) and 0xFF)
                    out.write(len and 0xFF)
                }
                else -> {
                    out.write(127)
                    val l = len.toLong()
                    for (shift in 56 downTo 0 step 8) {
                        out.write(((l ushr shift) and 0xFF).toInt())
                    }
                }
            }
            if (len > 0) out.write(payload)
            out.flush()
        }
    }

    fun writeText(out: OutputStream, writeLock: Any, text: String) {
        writeFrame(out, writeLock, OPCODE_TEXT, text.toByteArray(Charsets.UTF_8))
    }

    private fun readFully(input: InputStream, count: Int): ByteArray {
        val buf = ByteArray(count)
        var off = 0
        while (off < count) {
            val r = input.read(buf, off, count - off)
            if (r == -1) throw EOFException("Unexpected EOF in WS frame")
            off += r
        }
        return buf
    }
}
