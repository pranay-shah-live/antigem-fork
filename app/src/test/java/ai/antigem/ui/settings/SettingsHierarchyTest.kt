package ai.antigem.ui.settings

import androidx.compose.runtime.mutableStateOf
import ai.antigem.ui.settings.navigation.SettingsNavigation
import ai.antigem.ui.settings.navigation.SettingsRoute
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsHierarchyTest {
    @Test
    fun webSyncParentIsConnections() {
        assertEquals(SettingsSection.CONNECTIONS, SettingsSection.WEB_SYNC.parent)
        assertEquals(
            listOf(SettingsSection.CONNECTIONS, SettingsSection.WEB_SYNC),
            SettingsSection.WEB_SYNC.chain()
        )
    }

    @Test
    fun connectionsDirectoryChildrenHangUnderConnections() {
        listOf(
            SettingsSection.SERVERS,
            SettingsSection.CONNECT_PC,
            SettingsSection.GITHUB,
            SettingsSection.WEB_SYNC,
        ).forEach { section ->
            assertEquals(SettingsSection.CONNECTIONS, section.parent)
        }
    }

    @Test
    fun webSyncSearchPathIsConnectionsFirst() {
        assertEquals(
            listOf(SettingsSection.CONNECTIONS, SettingsSection.WEB_SYNC),
            SettingsSection.WEB_SYNC.chain(false)
        )
    }

    @Test
    fun unavailableWebSyncFallsBackToConnections() {
        val nav = SettingsNavigation(
            initial = SettingsRoute.of(SettingsSection.WEB_SYNC),
            searchVisible = mutableStateOf(false),
            allowed = { it != SettingsSection.WEB_SYNC },
            unavailable = {},
            dismiss = {},
        )
        nav.invalidate()
        assertEquals(SettingsRoute.of(SettingsSection.CONNECTIONS), nav.current)
    }

    @Test
    fun webSyncBecomingUnavailableFallsBackToConnections() {
        var webSyncAvailable = true
        val nav = SettingsNavigation(
            initial = SettingsRoute.of(SettingsSection.CONNECTIONS),
            searchVisible = mutableStateOf(false),
            allowed = { it == SettingsSection.CONNECTIONS || (it == SettingsSection.WEB_SYNC && webSyncAvailable) },
            unavailable = {},
            dismiss = {},
        )
        nav.open(SettingsSection.WEB_SYNC)
        assertEquals(SettingsRoute.of(SettingsSection.WEB_SYNC), nav.current)
        webSyncAvailable = false
        nav.invalidate()
        assertEquals(SettingsRoute.of(SettingsSection.CONNECTIONS), nav.current)
    }

    @Test
    fun backFromWebSyncPopsToConnections() {
        val nav = SettingsNavigation(
            initial = SettingsRoute.of(SettingsSection.CONNECTIONS),
            searchVisible = mutableStateOf(false),
            allowed = { it == SettingsSection.CONNECTIONS || it == SettingsSection.WEB_SYNC },
            unavailable = {},
            dismiss = {},
        )
        nav.open(SettingsSection.WEB_SYNC)
        assertEquals(SettingsRoute.of(SettingsSection.WEB_SYNC), nav.current)
        nav.back()
        assertEquals(SettingsRoute.of(SettingsSection.CONNECTIONS), nav.current)
    }
}