package ai.antigem.ui.settings

import ai.antigem.ui.components.AgentLogo
import ai.antigem.domain.model.AgentKind
import ai.antigem.ui.settings.SettingsSection.*
import ai.antigem.ui.settings.navigation.SettingsAvailability
import ai.antigem.ui.settings.navigation.SettingsRoute
import androidx.compose.runtime.Composable

@Composable
internal fun SetupAgents(access: SettingsAvailability, open: (SettingsRoute) -> Unit) {
    val rows = listOf(
        Triple(ANTIGRAVITY, AgentKind.AGY, MCP),
        Triple(CLAUDE, AgentKind.CLAUDE, CLAUDE_PAGE),
        Triple(OPENCODE, AgentKind.OPENCODE, OPENCODE_PAGE),
        Triple(CODEX, AgentKind.CODEX, CODEX_PAGE),
        Triple(DSH, AgentKind.DSH, DSH_PAGE)
    ).mapNotNull { (section, agent, target) ->
        if (!access.allows(target)) return@mapNotNull null
        val route = SettingsRoute.fromSearch(target, "MCP") ?: return@mapNotNull null
        SettingsRowItem({ AgentLogo(agent, it) }, section.title, id = section.name) { open(route) }
    }
    if (rows.isNotEmpty()) SettingsRowGroup(rows)
    else ai.antigem.ui.settings.components.SettingsCardRow {
        ai.antigem.ui.settings.components.SettingsGroupLabel(ai.antigem.i18n.L.settings.setup.noAgents)
    }
}
