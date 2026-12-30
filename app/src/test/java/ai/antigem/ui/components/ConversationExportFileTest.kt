package ai.antigem.ui.components

import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.MessageRole
import ai.antigem.domain.model.ToolCall
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.Date

class ConversationExportFileTest {
    @get:Rule val temp = TemporaryFolder()
    private val now = Date(0)
    private val prompt = ChatMessage(conversationId = "c", role = MessageRole.USER, content = " oldest <&> ")
    private val reply = ChatMessage(
        conversationId = "c", role = MessageRole.ASSISTANT, content = "**second**",
        thoughtText = "  q<&>  ", toolCalls = listOf(
            ToolCall(command = "a`b\n<c>", output = "  " + "a".repeat(8191) + "🔧<&>\"'\nEND  ")
        )
    )

    @Test fun bothFormatsMatchChronologicalExportAcrossPageAndUtf8Boundaries() = runBlocking {
        val last = prompt.copy(content = "newest")
        val all = listOf(prompt, reply, last)
        for (html in listOf(false, true)) {
            val actual = writeConversationExport(temp.root, "Title", "c", html, now, { emit ->
                emit(listOf(last))
                emit(emptyList())
                emit(listOf(prompt, reply))
            }) { write ->
                ByteArrayOutputStream().also(write).toString("UTF-8")
            }
            val expected = if (html) ConversationExportCore.generateHtml("Title", "c", all, now)
                else ConversationExportCore.generateMarkdown("Title", "c", all, now)
            assertEquals(expected, actual)
            assertTrue(actual!!.contains(if (html) "🔧&lt;&amp;&gt;&quot;&#39;\nEND" else "🔧<&>\"'\nEND"))
            assertTrue(actual.indexOf("oldest") < actual.indexOf("second"))
            assertTrue(actual.indexOf("second") < actual.indexOf("newest"))
            assertTrue(temp.root.listFiles()!!.isEmpty())
        }
    }

    @Test fun largeHtmlBodiesStayCompleteAndInert() = runBlocking {
        val text = "<script>".repeat(20_000) + "last"
        val result = writeConversationExport(temp.root, "Title", "c", true, now, { emit ->
            emit(listOf(reply.copy(content = text)))
        }) { write -> ByteArrayOutputStream().also(write).toString("UTF-8") }!!
        assertFalse(result.contains("<script>"))
        assertTrue(result.contains("&lt;script&gt;".repeat(20_000) + "last"))
        assertTrue(result.endsWith("</html>\n"))
    }

    @Test fun pagesLargerThanTheFailedAllocationCopyInSmallWrites() = runBlocking {
        val output = "x".repeat(512 * 1024)
        val message = reply.copy(toolCalls = listOf(ToolCall(command = "read", output = output)))
        for (html in listOf(false, true)) {
            var bytes = 0L
            val sink = object : OutputStream() {
                override fun write(b: Int) { bytes++ }
                override fun write(b: ByteArray, off: Int, len: Int) {
                    assertTrue(len <= 64 * 1024)
                    bytes += len
                }
            }
            writeConversationExport(temp.root, "Title", "c", html, now, { emit ->
                repeat(48) { emit(listOf(message)) }
            }) { write -> write(sink) }
            assertTrue(bytes >= 48L * output.length)
            assertTrue(temp.root.listFiles()!!.isEmpty())
        }
    }

    @Test fun emptyFailedAndCancelledExportsDoNotLeaveFiles() = runBlocking {
        val empty = writeConversationExport<Unit>(temp.root, "Title", "c", false, now, { it(emptyList()) }) {
            error("Empty export was published")
        }
        assertNull(empty)
        for (failure in listOf(IOException("read"), CancellationException("cancel"), IOException("save"))) {
            val thrown = runCatching {
                writeConversationExport<Unit>(temp.root, "Title", "c", true, now, { emit ->
                    emit(listOf(prompt))
                    if (failure.message != "save") throw failure
                }) { write ->
                    write(object : OutputStream() { override fun write(b: Int) { throw failure } })
                }
            }.exceptionOrNull()
            assertSame(failure, thrown)
            assertTrue(temp.root.listFiles()!!.isEmpty())
        }
    }
}
