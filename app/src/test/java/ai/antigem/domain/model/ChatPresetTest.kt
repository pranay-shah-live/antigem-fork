package ai.antigem.domain.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ChatPresetTest {
    private val preset = ChatPreset("id", "Review", AgentKind.CODEX, "model", "owner", "PC",
        "/project", "Inspect the patch", "Only read files", "read-only")

    @Test fun presetRoundTripPreservesTargetAndPromptOrder() {
        val restored = Json.decodeFromString<ChatPreset>(Json.encodeToString(preset))
        assertEquals(preset, restored)
        assertEquals("Inspect the patch\n\nTool preferences: Only read files\n\nLook for leaks",
            restored.compose("Look for leaks"))
    }

    @Test fun emptyTemplateLeavesSharedInputUntouched() {
        val empty = preset.copy(instructions = "", tools = "")
        assertEquals("  code\n", empty.compose("  code\n"))
        assertFalse(empty.copy(name = " ").valid())
        assertFalse(empty.copy(owner = "").valid())
        assertFalse(empty.copy(instructions = "a".repeat(12001)).valid())
    }
}
