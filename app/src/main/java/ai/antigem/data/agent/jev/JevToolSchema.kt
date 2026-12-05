package ai.antigem.data.agent.jev

import org.json.JSONArray
import org.json.JSONObject
import ai.antigem.data.jev.JevMcp

/**
 * JevToolSchema provides Jev tool definitions in a format that agent backends
 * can inject into their tool schema when sending messages to agents.
 *
 * Each tool schema includes name, description, and inputSchema (JSON Schema).
 * Agent backends can convert these to their native tool format (Claude, OpenCode, Codex, etc.).
 */
object JevToolSchema {

    /** All Jev tool names. */
    val TOOL_NAMES = listOf(
        "jev_health",
        "jev_yes_no",
        "jev_choice",
        "jev_rate",
        "jev_ask",
        "jev_batch"
    )

    /**
     * Get all Jev tool schemas as a JSONArray.
     * Each element is a tool schema object with name, description, inputSchema.
     */
    fun getSchemas(): JSONArray = JevMcp.tools()

    /**
     * Get Jev tool schemas formatted for injection into agent tool lists.
     * Returns a list of maps with "name", "description", "inputSchema" keys.
     * Agent backends can convert these to their native format.
     */
    fun getAgentToolList(): List<Map<String, Any?>> {
        val tools = JevMcp.tools()
        val result = mutableListOf<Map<String, Any?>>()
        for (i in 0 until tools.length()) {
            val tool = tools.optJSONObject(i) ?: continue
            result.add(mapOf(
                "name" to tool.optString("name", ""),
                "description" to tool.optString("description", ""),
                "inputSchema" to (tool.optJSONObject("inputSchema") ?: JSONObject())
            ))
        }
        return result
    }

    /**
     * Check if a tool name belongs to Jev.
     */
    fun isJevTool(toolName: String): Boolean {
        return toolName.startsWith("jev_") || toolName.startsWith("mcp__jev_mcp__") ||
            toolName.startsWith("mcp_jev_mcp_")
    }

    /**
     * Strip MCP prefix from a Jev tool name to get the base Jev tool name.
     * e.g. "mcp__jev_mcp__jev_yes_no" -> "jev_yes_no"
     */
    fun stripMcpPrefix(toolName: String): String {
        return when {
            toolName.startsWith("mcp__jev_mcp__") -> toolName.removePrefix("mcp__jev_mcp__")
            toolName.startsWith("mcp_jev_mcp_") -> toolName.removePrefix("mcp_jev_mcp_")
            toolName.startsWith("jev_mcp__") -> toolName.removePrefix("jev_mcp__")
            toolName.startsWith("jev_mcp_") -> toolName.removePrefix("jev_mcp_")
            toolName.startsWith("jev_mcp/") -> toolName.removePrefix("jev_mcp/")
            toolName.startsWith("jev_mcp.") -> toolName.removePrefix("jev_mcp.")
            else -> toolName
        }
    }
}
