package ai.antigem.domain.model

import kotlinx.serialization.Serializable

/** Client-owned draft template. A preset never carries grants, credentials, or an executable action. */
@Serializable
data class ChatPreset(
    val id: String,
    val name: String,
    val agent: AgentKind,
    val model: String,
    val owner: String,
    val hostName: String,
    val project: String?,
    val instructions: String,
    val tools: String = "",
    val permissionMode: String = ""
) {
    fun compose(userText: String) = listOf(instructions.trim(), tools.trim().takeIf { it.isNotEmpty() }
        ?.let { "Tool preferences: $it" }.orEmpty(), userText).filter { it.isNotBlank() }.joinToString("\n\n")
    fun valid() = id.isNotBlank() && name.isNotBlank() && name.length <= 48 && owner.isNotBlank() &&
        instructions.length <= 12000 && tools.length <= 1000
}
