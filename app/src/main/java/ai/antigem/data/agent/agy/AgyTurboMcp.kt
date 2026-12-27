package ai.antigem.data.agent.agy

import ai.antigem.data.remote.AgyHubClient.GlobalPermissionGrants
import ai.antigem.data.remote.AgyHubClient.GlobalUserSettings
import okio.ByteString.Companion.encodeUtf8

/** One explicit choice for global Turbo. The command preference alone is never evidence of consent. */
internal object AgyTurboMcp {
    const val EAGER = "CASCADE_COMMANDS_AUTO_EXECUTION_EAGER"
    const val ALLOW_FILES = "AGENT_SETTING_POLICY_ALLOW"
    const val RULE = "mcp(*)"
    const val DECLINED = "declined"
    const val DISMISSED = "dismissed"
    const val USER_OWNED = "user"
    const val REVOKED = "revoked"

    private val wildcard = Regex("""(?i)mcp\s*\(\s*\*\s*\)""")
    private val mcpRule = Regex("""(?i)^mcp\s*\(""")

    fun turbo(settings: GlobalUserSettings) =
        settings.autoExecutionPolicy == EAGER && settings.nonWorkspaceFileAccessPolicy == ALLOW_FILES

    fun offerOnUpgrade(settings: GlobalUserSettings, previous: String?) =
        previous == null && turbo(settings) && !hasGrant(settings) &&
            settings.nativePermissionPreset in setOf("AGENT_PERMISSION_PRESET_UNSPECIFIED", "AGENT_PERMISSION_PRESET_TURBO")

    fun hasGrant(settings: GlobalUserSettings) =
        settings.globalPermissionGrants.allow.any { wildcard.matches(it.trim()) }

    fun restricted(settings: GlobalUserSettings): Boolean {
        val grants = settings.globalPermissionGrants
        return settings.secureMode ||
            settings.nativePermissionPreset !in setOf(
                "AGENT_PERMISSION_PRESET_UNSPECIFIED", "AGENT_PERMISSION_PRESET_DEFAULT", "AGENT_PERMISSION_PRESET_TURBO"
            ) ||
            (grants.ask + grants.deny).any { it.trim() == "*" || mcpRule.containsMatchIn(it.trim()) }
    }

    // Without a hub rule ID, a changed list makes ownership ambiguous. Never remove the user's own grant.
    fun receipt(grants: GlobalPermissionGrants): String {
        val data = listOf(grants.allow, grants.ask, grants.deny).joinToString("|") { rules ->
            rules.joinToString("") { "${it.length}:$it" }
        }
        return "added/${data.encodeUtf8().sha256().hex()}"
    }

    fun observed(settings: GlobalUserSettings, previous: String?): String? = when {
        hasGrant(settings) -> if (turbo(settings) && previous == receipt(settings.globalPermissionGrants)) previous else USER_OWNED
        previous == USER_OWNED || previous?.startsWith("added/") == true -> REVOKED
        else -> previous
    }

    fun add(settings: GlobalUserSettings): GlobalUserSettings {
        require(turbo(settings) && !restricted(settings) && !hasGrant(settings))
        val grants = settings.globalPermissionGrants
        return settings.copy(globalPermissionGrants = grants.copy(allow = grants.allow + RULE))
    }

    fun leaving(old: GlobalUserSettings, next: GlobalUserSettings, previous: String?): GlobalUserSettings {
        val grants = old.globalPermissionGrants
        if (!turbo(old) || turbo(next) || previous != receipt(grants) || grants != next.globalPermissionGrants ||
            grants.allow.lastOrNull() != RULE || grants.allow.count { wildcard.matches(it.trim()) } != 1) return next
        return next.copy(globalPermissionGrants = grants.copy(allow = grants.allow.dropLast(1)))
    }
}

internal data class AgyTurboOffer(
    val target: AgyAccessTarget,
    val settings: GlobalUserSettings,
    val automatic: Boolean
) {
    val owner = target.ownerKey(settings.activeProfile)
    val restricted = AgyTurboMcp.restricted(settings)
    val host = listOf(target.label, settings.activeProfile).filter { it.isNotBlank() }.joinToString(" · ")
}
