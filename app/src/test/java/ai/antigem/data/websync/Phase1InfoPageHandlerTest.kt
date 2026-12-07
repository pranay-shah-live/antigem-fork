package ai.antigem.data.websync

import android.app.Application
import ai.antigem.data.debug.Troubleshoot
import ai.antigem.data.remote.core.DiagnosticsSnapshot
import ai.antigem.data.updater.AppUpdateInfo
import ai.antigem.data.updater.BackgroundUpdateCheck
import ai.antigem.data.websync.sync.Phase1InfoPageHandler
import ai.antigem.data.websync.sync.WebSyncPageSchema
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class Phase1InfoPageHandlerTest {

    private class FakeAdapter : Phase1InfoPageHandler.Adapter {
        var buildInfo = Phase1InfoPageHandler.AppBuildInfo(
            versionName = "2.5.0",
            versionCode = 250,
            applicationId = "antigem.ai",
            buildType = "debug",
            targetAbi = "arm64",
            hasChroot = true,
            isBeta = false,
            supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
            manufacturer = "Google",
            model = "Pixel 9",
            androidRelease = "15"
        )
        var bridgeVer: String? = "2.5.0"
        var exportStatus = Phase1InfoPageHandler.BridgeExportStatus(
            exists = false,
            path = "/storage/emulated/0/Download/agy_ide_bridge"
        )
        var saveBridgeResult: String? = "/storage/emulated/0/Download/agy_ide_bridge"
        var changelog: List<Phase1InfoPageHandler.ChangelogVersionData> = emptyList()
        var betaEnabled = false
        var betaTurnedOffByStable = false
        var bgInterval = BackgroundUpdateCheck.Interval(
            enabled = true,
            every = 12,
            unit = BackgroundUpdateCheck.IntervalUnit.HOURS
        )
        var updateCheckResult: Result<AppUpdateInfo?> = Result.success(null)
        var forceCheckPassed: Boolean? = null

        // Adapter exposes Java-style setNetworkInspectorEnabled()/setFloatingNetworkInspectorEnabled(); the
        // backing properties keep their own JVM names so the two don't collide.
        @get:kotlin.jvm.JvmName("networkInspectorEnabledState")
        @set:kotlin.jvm.JvmName("setNetworkInspectorEnabledState")
        var networkInspectorEnabled = false
        @get:kotlin.jvm.JvmName("floatingNetworkInspectorEnabledState")
        @set:kotlin.jvm.JvmName("setFloatingNetworkInspectorEnabledState")
        var floatingNetworkInspectorEnabled = false
        @set:kotlin.jvm.JvmName("setFloatingDiagnosticsEnabledState")
        var floatingDiagnosticsEnabled = false
        var netStats = Phase1InfoPageHandler.NetworkInspectorStats(capturedCount = 4, activeStreamsCount = 1)
        var diagSnapshot = DiagnosticsSnapshot(
            activeJvmThreads = 24,
            threadGroupSummary = "OkHttp: 4 | Other: 20",
            agyRunning = 1,
            agyQueued = 0,
            agyConns = 3,
            agyIdleConns = 2,
            ideRunning = 0,
            ideQueued = 0,
            ideConns = 1,
            ideIdleConns = 1,
            ioLagMs = 4,
            isLagging = false
        )
        var startDiagCalls = 0
        var memStats = Phase1InfoPageHandler.MemoryStats(usedMb = 48, maxMb = 512)

        var troubleshootResult: Troubleshoot.Result = Troubleshoot.Result(
            startedMs = 1_700_000_000_000L,
            tookMs = 420L,
            findings = listOf(
                Troubleshoot.Finding(Troubleshoot.Level.OK, "No problems found", "Everything looks healthy")
            ),
            sections = emptyList(),
            logs = emptyList(),
            bridgeJson = null
        )
        var troubleshootException: Throwable? = null
        var cacheClearResult = Phase1InfoPageHandler.CacheClearResult(deletedFiles = 3, freedBytes = 2 * 1024L * 1024L)
        var restartServerCalls = 0
        var stoppedAgyPids: List<Int> = emptyList()
        val secretToMask = "SECRET_TOKEN_XYZ_987654"

        override fun appBuildInfo(): Phase1InfoPageHandler.AppBuildInfo = buildInfo
        override fun bridgeVersion(): String? = bridgeVer
        override fun compareBridgeToApp(bridgeVersion: String): Int =
            if (bridgeVersion == buildInfo.versionName) 0 else -1
        override fun bridgeExportStatus(): Phase1InfoPageHandler.BridgeExportStatus = exportStatus
        override suspend fun saveBridgeToDownloads(): String? = saveBridgeResult
        override fun changelogVersions(): List<Phase1InfoPageHandler.ChangelogVersionData> = changelog
        override fun isBetaUpdatesEnabled(): Boolean = betaEnabled
        override fun setBetaUpdatesEnabled(enabled: Boolean) {
            betaEnabled = enabled
        }
        override fun isBetaTurnedOffByStable(): Boolean = betaTurnedOffByStable
        override fun getBackgroundUpdateInterval(): BackgroundUpdateCheck.Interval = bgInterval
        override fun setBackgroundUpdateInterval(interval: BackgroundUpdateCheck.Interval) {
            bgInterval = interval
        }
        override suspend fun checkForUpdates(forceCheck: Boolean): Result<AppUpdateInfo?> {
            forceCheckPassed = forceCheck
            return updateCheckResult
        }
        override suspend fun isNetworkInspectorEnabled(): Boolean = networkInspectorEnabled
        override fun setNetworkInspectorEnabled(enabled: Boolean) {
            networkInspectorEnabled = enabled
        }
        override suspend fun isFloatingNetworkInspectorEnabled(): Boolean = floatingNetworkInspectorEnabled
        override fun setFloatingNetworkInspectorEnabled(enabled: Boolean) {
            floatingNetworkInspectorEnabled = enabled
        }
        override suspend fun isFloatingDiagnosticsEnabled(): Boolean = floatingDiagnosticsEnabled
        override suspend fun setFloatingDiagnosticsEnabled(enabled: Boolean) {
            floatingDiagnosticsEnabled = enabled
        }
        override fun networkInspectorStats(): Phase1InfoPageHandler.NetworkInspectorStats = netStats
        override fun liveDiagnosticsSnapshot(): DiagnosticsSnapshot = diagSnapshot
        override fun startLiveDiagnosticsIfNeeded() {
            startDiagCalls++
        }
        override fun memoryStats(): Phase1InfoPageHandler.MemoryStats = memStats
        override suspend fun runTroubleshoot(): Troubleshoot.Result {
            troubleshootException?.let { throw it }
            return troubleshootResult
        }
        override suspend fun clearSafeCache(): Phase1InfoPageHandler.CacheClearResult = cacheClearResult
        override fun mask(text: String): String = text.replace(secretToMask, "<token>")
        override fun reportMarkdown(result: Troubleshoot.Result): String =
            "# AntiGem troubleshoot report\nToken: $secretToMask\n"
        override fun restartServer() {
            restartServerCalls++
        }
        override suspend fun stopAgyProcessesAndRestart(pids: List<Int>): Int {
            stoppedAgyPids = pids
            return pids.size
        }
    }

    private fun createHandler(adapter: FakeAdapter = FakeAdapter()): Phase1InfoPageHandler =
        Phase1InfoPageHandler(
            application = object : Application() {},
            adapter = adapter
        )

    private fun allItems(page: JsonObject): List<JsonObject> =
        page["sections"]!!.jsonArray.flatMap { sec ->
            sec.jsonObject["items"]!!.jsonArray.map { it.jsonObject }
        }

    private fun findItem(page: JsonObject, id: String): JsonObject? =
        allItems(page).firstOrNull { it["id"]!!.jsonPrimitive.content == id }

    private fun assertValidSchema(page: JsonObject) {
        val sections = page["sections"]!!.jsonArray
        assertTrue("Expected at least one section", sections.isNotEmpty())
        allItems(page).forEach { item ->
            val kind = item["kind"]!!.jsonPrimitive.content
            assertNotEquals("Must never emit kind=action", "action", kind)
            assertTrue("Invalid item kind: $kind", kind in WebSyncPageSchema.VALID_SETTING_ITEM_KINDS)
        }
    }

    @Test
    fun supportedPagesIncludesAllSixPhase1PagesAndRejectsUnknown() = runTest {
        val handler = createHandler()
        val expected = setOf("ABOUT", "CHANGELOG", "UPDATES", "DIAGNOSTICS", "UTILITIES", "TROUBLESHOOT")
        assertEquals(expected, handler.supportedPages)
        expected.forEach { pageId ->
            assertTrue(handler.supports(pageId))
            val page = handler.buildPage(pageId)
            assertNotNull("Expected page for $pageId", page)
            assertEquals(pageId, page!!["id"]!!.jsonPrimitive.content)
            assertValidSchema(page)
        }
        assertNull(handler.buildPage("UNKNOWN_PAGE"))
    }

    @Test
    fun aboutPageShowsBuildBridgeExportAndHandlesActions() = runTest {
        val adapter = FakeAdapter().apply {
            bridgeVer = "2.4.9"
            exportStatus = Phase1InfoPageHandler.BridgeExportStatus(
                exists = true,
                path = "/storage/emulated/0/Download/agy_ide_bridge",
                sizeBytes = 4 * 1024 * 1024L
            )
            changelog = listOf(
                Phase1InfoPageHandler.ChangelogVersionData(
                    versionCode = 250,
                    versionName = "2.5.0",
                    dateLabel = "Dec 6, 2026",
                    relativeLabel = "Today",
                    isInstalled = true,
                    isLatest = true,
                    lines = listOf(Phase1InfoPageHandler.ChangelogLineData("New", "Added Web Sync")),
                    countsSummary = "1 New"
                )
            )
        }
        val handler = createHandler(adapter)

        val page = handler.buildPage("ABOUT")!!
        assertValidSchema(page)
        assertEquals("v2.5.0 (250)", findItem(page, "version")!!["value"]!!.jsonPrimitive.content)
        assertEquals("antigem.ai", findItem(page, "package_id")!!["value"]!!.jsonPrimitive.content)
        assertEquals("Chroot · arm64", findItem(page, "variant")!!["value"]!!.jsonPrimitive.content)
        assertEquals("warn", findItem(page, "bridge_version")!!["tone"]!!.jsonPrimitive.content)
        assertTrue(findItem(page, "bridge_export_status")!!["value"]!!.jsonPrimitive.content.contains("In Downloads"))
        assertEquals("1 release", findItem(page, "CHANGELOG")!!["badge"]!!.jsonPrimitive.content)
        assertNotNull(findItem(page, "UPDATES"))

        // check_updates when update found
        val update = AppUpdateInfo(
            versionCode = 251,
            versionName = "2.5.1",
            currentVersionCode = 250,
            currentVersionName = "2.5.0",
            downloadUrl = "https://github.com/pranay-shah-live/antigem-fork/releases/download/v2.5.1-debug/AntiGem-Fork-v2.5.1-debug.apk",
            changelog = listOf("Fix")
        )
        adapter.updateCheckResult = Result.success(update)
        val checkRes = handler.handleAction("ABOUT", "check_updates", null, null, null)
        assertTrue(checkRes.ok)
        assertEquals(true, adapter.forceCheckPassed)
        assertEquals(update.downloadUrl, checkRes.openUrl)

        // export_bridge
        val exportRes = handler.handleAction("ABOUT", "export_bridge", null, null, null)
        assertTrue(exportRes.ok)
        assertTrue(exportRes.message!!.contains("agy_ide_bridge"))

        // view_downloads androidOnly
        val downloadsRes = handler.handleAction("ABOUT", "view_downloads", null, null, null)
        assertFalse(downloadsRes.ok)
        assertTrue(downloadsRes.androidOnlyFallback)
        assertEquals("warning", downloadsRes.level)

        // open_github
        val githubRes = handler.handleAction("ABOUT", "open_github", null, null, null)
        assertTrue(githubRes.ok)
        assertEquals("https://github.com/pranay-shah-live/antigem-fork", githubRes.openUrl)
    }

    @Test
    fun changelogPageCapsAt25EntriesAndFormatsLines() = runTest {
        val adapter = FakeAdapter().apply {
            changelog = (30 downTo 1).map { i ->
                Phase1InfoPageHandler.ChangelogVersionData(
                    versionCode = i,
                    versionName = "2.0.$i",
                    dateLabel = "Dec $i, 2026",
                    relativeLabel = "${31 - i} days ago",
                    isInstalled = i == 29,
                    isLatest = i == 30,
                    lines = listOf(Phase1InfoPageHandler.ChangelogLineData("New", "Feature $i")),
                    countsSummary = "1 New"
                )
            }
        }
        val handler = createHandler(adapter)

        val page = handler.buildPage("CHANGELOG")!!
        assertValidSchema(page)
        assertEquals("30 releases · 30 changes", findItem(page, "total_releases")!!["value"]!!.jsonPrimitive.content)

        val versionsSec = page["sections"]!!.jsonArray[1].jsonObject
        val items = versionsSec["items"]!!.jsonArray
        assertEquals(25, items.size)

        val latestItem = items[0].jsonObject
        assertTrue(latestItem["label"]!!.jsonPrimitive.content.contains("Latest"))
        assertTrue(latestItem["value"]!!.jsonPrimitive.content.contains("• [New] Feature 30"))
        assertTrue(items[1].jsonObject["label"]!!.jsonPrimitive.content.contains("Installed"))
    }

    @Test
    fun updatesPageValidatesBetaLockBackgroundIntervalAndCheckNow() = runTest {
        val adapter = FakeAdapter()
        val handler = createHandler(adapter)

        // Beta lock when IS_BETA = true
        adapter.buildInfo = adapter.buildInfo.copy(isBeta = true)
        adapter.betaEnabled = true
        val betaLockedPage = handler.buildPage("UPDATES")!!
        assertValidSchema(betaLockedPage)
        assertTrue(findItem(betaLockedPage, "beta_enabled")!!["disabled"]!!.jsonPrimitive.boolean)

        val disableOnBetaRes = handler.handleChange("UPDATES", "beta_enabled", null, JsonPrimitive(false))
        assertFalse(disableOnBetaRes.ok)
        assertEquals("warning", disableOnBetaRes.level)

        // Normal stable build: beta toggle works
        adapter.buildInfo = adapter.buildInfo.copy(isBeta = false)
        adapter.betaEnabled = false
        val enableBetaRes = handler.handleChange("UPDATES", "beta_enabled", null, JsonPrimitive(true))
        assertTrue(enableBetaRes.ok)
        assertTrue(adapter.betaEnabled)

        // Background interval validation
        val invalidZero = handler.handleChange("UPDATES", "bg_every", null, JsonPrimitive("0"))
        assertFalse(invalidZero.ok)
        val invalidHuge = handler.handleChange("UPDATES", "bg_every", null, JsonPrimitive((BackgroundUpdateCheck.MAX_EVERY + 1).toString()))
        assertFalse(invalidHuge.ok)
        val invalidAlpha = handler.handleChange("UPDATES", "bg_every", null, JsonPrimitive("abc"))
        assertFalse(invalidAlpha.ok)

        val validEvery = handler.handleChange("UPDATES", "bg_every", null, JsonPrimitive("6"))
        assertTrue(validEvery.ok)
        assertEquals(6, adapter.bgInterval.every)

        val validUnit = handler.handleChange("UPDATES", "bg_unit", null, JsonPrimitive("DAYS"))
        assertTrue(validUnit.ok)
        assertEquals(BackgroundUpdateCheck.IntervalUnit.DAYS, adapter.bgInterval.unit)

        val invalidUnit = handler.handleChange("UPDATES", "bg_unit", null, JsonPrimitive("SECONDS"))
        assertFalse(invalidUnit.ok)

        val toggleBgOff = handler.handleChange("UPDATES", "bg_enabled", null, JsonPrimitive(false))
        assertTrue(toggleBgOff.ok)
        assertFalse(adapter.bgInterval.enabled)

        val pageBgOff = handler.buildPage("UPDATES")!!
        assertNull(findItem(pageBgOff, "bg_every"))
        assertNull(findItem(pageBgOff, "bg_unit"))

        // check_now when up to date
        adapter.updateCheckResult = Result.success(null)
        val checkNowRes = handler.handleAction("UPDATES", "check_now", null, null, null)
        assertTrue(checkNowRes.ok)
        assertTrue(checkNowRes.message!!.contains("up to date", ignoreCase = true))
        assertEquals(true, adapter.forceCheckPassed)
    }

    @Test
    fun diagnosticsPageTogglesTelemetryAndAndroidOnlyFallback() = runTest {
        val adapter = FakeAdapter().apply {
            diagSnapshot = diagSnapshot.copy(agyQueued = 2, ioLagMs = 180, isLagging = true)
        }
        val handler = createHandler(adapter)

        val initial = handler.buildPage("DIAGNOSTICS")!!
        assertValidSchema(initial)
        assertEquals(1, adapter.startDiagCalls)
        assertNull(findItem(initial, "floating_network_inspector_enabled"))
        assertEquals("warn", findItem(initial, "agy_rpcs")!!["tone"]!!.jsonPrimitive.content)
        assertEquals("48 MB / 512 MB", findItem(initial, "jvm_heap")!!["value"]!!.jsonPrimitive.content)

        // Enabling network inspector returns restart warning & shows bubble + open button
        val enableInspector = handler.handleChange("DIAGNOSTICS", "network_inspector_enabled", null, JsonPrimitive(true))
        assertTrue(enableInspector.ok)
        assertEquals("warning", enableInspector.level)
        assertTrue(enableInspector.message!!.contains("Restart"))
        assertTrue(adapter.networkInspectorEnabled)

        val afterInspector = handler.buildPage("DIAGNOSTICS")!!
        assertNotNull(findItem(afterInspector, "floating_network_inspector_enabled"))
        assertNotNull(findItem(afterInspector, "open_network_inspector"))

        val toggleBubble = handler.handleChange("DIAGNOSTICS", "floating_network_inspector_enabled", null, JsonPrimitive(true))
        assertTrue(toggleBubble.ok)
        assertTrue(adapter.floatingNetworkInspectorEnabled)

        val toggleHud = handler.handleChange("DIAGNOSTICS", "floating_diagnostics_enabled", null, JsonPrimitive(true))
        assertTrue(toggleHud.ok)
        assertTrue(adapter.floatingDiagnosticsEnabled)

        val openInspector = handler.handleAction("DIAGNOSTICS", "open_network_inspector", null, null, null)
        assertFalse(openInspector.ok)
        assertTrue(openInspector.androidOnlyFallback)
        assertEquals("warning", openInspector.level)

        val refreshRes = handler.handleAction("DIAGNOSTICS", "refresh_diag", null, null, null)
        assertTrue(refreshRes.ok)
        assertTrue(refreshRes.refreshPage)
        assertEquals(3, adapter.startDiagCalls)
    }

    @Test
    fun utilitiesPageEmitsInfoAndNavigationLinks() = runTest {
        val handler = createHandler()
        val page = handler.buildPage("UTILITIES")!!
        assertValidSchema(page)
        assertNotNull(findItem(page, "utilities_info"))
        assertNotNull(findItem(page, "TROUBLESHOOT"))
        assertNotNull(findItem(page, "DIAGNOSTICS"))
        assertNotNull(findItem(page, "ADB_CONNECT"))
        assertNotNull(findItem(page, "ANDROID_AUTOMATION"))
    }

    @Test
    fun troubleshootPageRunsDiagnosticsMasksSecretsCapsLogsAndExecutesActions() = runTest {
        val adapter = FakeAdapter()
        val longLines = (1..150).map { idx ->
            if (idx == 145) "line $idx token=${adapter.secretToMask}" else "line $idx ok"
        }
        adapter.troubleshootResult = Troubleshoot.Result(
            startedMs = 1_700_000_000_000L,
            tookMs = 315L,
            findings = listOf(
                Troubleshoot.Finding(
                    level = Troubleshoot.Level.BAD,
                    title = "Bridge offline ${adapter.secretToMask}",
                    detail = "Auth failed for ${adapter.secretToMask}",
                    fix = "Restart server",
                    action = Troubleshoot.Action.RESTART_SERVER
                ),
                Troubleshoot.Finding(
                    level = Troubleshoot.Level.WARN,
                    title = "Stray AGY hub",
                    detail = "Port busy",
                    fix = "Stop stray processes",
                    action = Troubleshoot.Action.STOP_AGY_PROCESSES,
                    pids = listOf(1234, 5678)
                ),
                Troubleshoot.Finding(
                    level = Troubleshoot.Level.INFO,
                    title = "Check AGY CLI",
                    action = Troubleshoot.Action.OPEN_AGY_CLI
                )
            ),
            sections = listOf(
                Troubleshoot.Section(
                    kind = Troubleshoot.Kind.BRIDGE,
                    title = "Bridge",
                    rows = listOf(
                        Troubleshoot.Row("Command", "bridge --token ${adapter.secretToMask}", Troubleshoot.Level.OK)
                    ),
                    lines = listOf(
                        Troubleshoot.Lines("Startup", listOf("header=${adapter.secretToMask}"))
                    )
                )
            ),
            logs = listOf(
                Troubleshoot.Log("bridge", "Bridge Log", longLines)
            ),
            bridgeJson = null
        )

        val handler = createHandler(adapter)

        // Before first run
        val initial = handler.buildPage("TROUBLESHOOT")!!
        assertValidSchema(initial)
        assertEquals("Not run yet", findItem(initial, "ts_status")!!["value"]!!.jsonPrimitive.content)

        // Run diagnostics
        val runRes = handler.handleAction("TROUBLESHOOT", "run_diagnostics", null, null, null)
        assertTrue(runRes.ok)

        val afterRun = handler.buildPage("TROUBLESHOOT")!!
        assertValidSchema(afterRun)
        assertFalse(
            "Raw secret must never appear in emitted TROUBLESHOOT page JSON",
            afterRun.toString().contains(adapter.secretToMask)
        )
        assertEquals("1 error(s), 1 warning(s)", findItem(afterRun, "ts_status")!!["value"]!!.jsonPrimitive.content)
        assertNotNull(findItem(afterRun, "ts_action_restart_server_0"))
        assertNotNull(findItem(afterRun, "ts_action_stop_agy_1"))
        assertNotNull(findItem(afterRun, "AGY_CLI"))

        val logItem = findItem(afterRun, "ts_log_bridge")!!
        val logLines = logItem["value"]!!.jsonPrimitive.content.lines()
        assertEquals(Phase1InfoPageHandler.MAX_LOG_LINES_PER_FILE, logLines.size)
        assertTrue(logLines.last().contains("line 150"))
        assertTrue(logLines.any { it.contains("<token>") })

        // Actions
        val restartRes = handler.handleAction("TROUBLESHOOT", "ts_action_restart_server_0", null, null, null)
        assertTrue(restartRes.ok)
        assertEquals(1, adapter.restartServerCalls)

        val stopRes = handler.handleAction("TROUBLESHOOT", "ts_action_stop_agy_1", null, null, null)
        assertTrue(stopRes.ok)
        assertEquals(listOf(1234, 5678), adapter.stoppedAgyPids)

        val shareRes = handler.handleAction("TROUBLESHOOT", "share_report", null, null, null)
        assertFalse(shareRes.ok)
        assertTrue(shareRes.androidOnlyFallback)
        assertEquals("warning", shareRes.level)

        val clearRes = handler.handleAction("TROUBLESHOOT", "clear_cache", null, null, null)
        assertTrue(clearRes.ok)
        assertTrue(clearRes.message!!.contains("2.00 MB"))
    }

    @Test
    fun clearDirectorySafelyPreservesApksAndLocksWhileRemovingTempFiles() {
        val tempRoot = Files.createTempDirectory("antigem_cache_test").toFile()
        try {
            val tempFile = File(tempRoot, "temp_image.png").apply { writeText("1234567890") }
            val subDir = File(tempRoot, "sub").apply { mkdirs() }
            val nestedTemp = File(subDir, "nested.tmp").apply { writeText("abcdef") }
            val updateApk = File(tempRoot, "antiGem_update_123.apk").apply { writeText("apk-data") }
            val lockFile = File(tempRoot, "datastore.lock").apply { writeText("locked") }
            val pidFile = File(tempRoot, "bridge.pid").apply { writeText("4242") }

            val res = Phase1InfoPageHandler.clearDirectorySafely(tempRoot)

            assertEquals(2, res.deletedFiles)
            assertEquals(16L, res.freedBytes)
            assertFalse(tempFile.exists())
            assertFalse(nestedTemp.exists())
            assertFalse(subDir.exists())
            assertTrue(updateApk.exists())
            assertTrue(lockFile.exists())
            assertTrue(pidFile.exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
