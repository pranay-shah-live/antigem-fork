package ai.antigem.data.local

import org.junit.Assert.*
import org.junit.Test

class TermuxMirrorsTest {
    private val first = TermuxMirror("asia/example.org", "example.org", "asia", "https://example.org/main")
    private val second = first.copy(id = "europe/example.org", region = "europe")
    private val fallback = TermuxMirror("default", "default.org", "", "https://default.org/main")
    private val catalog = MirrorCatalog("all", first.host, listOf(first, second, fallback))

    @Test fun duplicateUrlsKeepTheChosenFileAndStayAvailableInBothRegions() {
        assertEquals(listOf(second, fallback), catalog.filtered("all", "", second.id))
        assertEquals(listOf(first), catalog.filtered("asia", "EXAMPLE", second.id))
        assertEquals(listOf(second), catalog.filtered("europe", "", first.id))
        assertTrue(catalog.contains("all"))
        assertFalse(catalog.contains(""))
        assertFalse(catalog.contains("../default"))
    }

    @Test fun toolChangesAndRetryRetainTheMirrorChoice() {
        val plan = LocalInstallerState.Packages("bootstrap")
        assertNull(plan.mirror)
        val updated = plan.copy(mirror = second.id).copy(selected = TermuxTool.required, retry = true)
        assertEquals(second.id, updated.mirror)
    }
}
