package ai.antigem.data.agent.agy

import ai.antigem.domain.model.McpServerSpec
import ai.antigem.domain.model.McpServerState
import ai.antigem.domain.model.McpToolInfo
import org.junit.Assert.*
import org.junit.Test

class McpServerMergeTest {
    private val spec = McpServerSpec("example", command = "npx", args = listOf("mcp-remote"))
    private val live = McpServerState("example", spec, tools = listOf(McpToolInfo("query")))

    @Test
    fun disabledCommandRemainsEditableWithoutLiveTools() {
        val saved = spec.copy(disabled = true)
        for (state in listOf(live, null)) {
            val merged = mergedMcpServer(saved, state)
            assertEquals(saved, merged.spec)
            assertFalse(merged.isEnabled)
            assertTrue(merged.tools.isEmpty())
        }
    }

    @Test
    fun enabledServerKeepsToolsAndUsesCurrentConfig() {
        val edited = spec.copy(args = listOf("new"))
        val merged = mergedMcpServer(edited, live)
        assertEquals(edited, merged.spec)
        assertEquals(live.tools, merged.tools)
        assertTrue(merged.isEnabled)
    }
}
