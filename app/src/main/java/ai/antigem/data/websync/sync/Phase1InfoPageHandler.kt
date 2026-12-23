package ai.antigem.data.websync.sync

import android.app.Application
import android.os.Build
import android.os.Environment
import ai.antigem.BuildConfig
import ai.antigem.data.changelog.Changelog
import ai.antigem.data.debug.Troubleshoot
import ai.antigem.data.local.LocalServerManager
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.remote.BridgeInfo
import ai.antigem.data.remote.core.AntiGemLiveDiagnostics
import ai.antigem.data.remote.core.DiagnosticsSnapshot
import ai.antigem.data.remote.inspector.NetworkInspectorManager
import ai.antigem.data.updater.AppUpdateInfo
import ai.antigem.data.updater.AppUpdateManager
import ai.antigem.data.updater.BackgroundUpdateCheck
import ai.antigem.data.updater.BetaUpdates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.Locale

/**
 * Phase 1 Web Sync settings handler covering Info, Updates & Diagnostics pages:
 * `ABOUT`, `CHANGELOG`, `UPDATES`, `DIAGNOSTICS`, `UTILITIES`, `TROUBLESHOOT`.
 */
class Phase1InfoPageHandler(
    private val application: Application,
    private val adapter: Adapter = DefaultAdapter(application)
) : SettingsPageHandler {

    data class AppBuildInfo(
        val versionName: String,
        val versionCode: Int,
        val applicationId: String,
        val buildType: String,
        val targetAbi: String,
        val hasChroot: Boolean,
        val isBeta: Boolean,
        val supportedAbis: List<String>,
        val manufacturer: String,
        val model: String,
        val androidRelease: String
    )

    data class BridgeExportStatus(
        val exists: Boolean,
        val path: String,
        val sizeBytes: Long = 0L,
        val lastModifiedMs: Long = 0L
    )

    data class ChangelogLineData(
        val kindLabel: String,
        val text: String
    )

    data class ChangelogVersionData(
        val versionCode: Int,
        val versionName: String,
        val dateLabel: String?,
        val relativeLabel: String?,
        val isInstalled: Boolean,
        val isLatest: Boolean,
        val lines: List<ChangelogLineData>,
        val countsSummary: String
    )

    data class NetworkInspectorStats(
        val capturedCount: Int,
        val activeStreamsCount: Int
    )

    data class MemoryStats(
        val usedMb: Long,
        val maxMb: Long
    )

    data class CacheClearResult(
        val deletedFiles: Int,
        val freedBytes: Long
    )

    interface Adapter {
        fun appBuildInfo(): AppBuildInfo
        fun bridgeVersion(): String?
        fun compareBridgeToApp(bridgeVersion: String): Int
        fun bridgeExportStatus(): BridgeExportStatus
        suspend fun saveBridgeToDownloads(): String?
        fun changelogVersions(): List<ChangelogVersionData>
        fun isBetaUpdatesEnabled(): Boolean
        fun setBetaUpdatesEnabled(enabled: Boolean)
        fun isBetaTurnedOffByStable(): Boolean
        fun getBackgroundUpdateInterval(): BackgroundUpdateCheck.Interval
        fun setBackgroundUpdateInterval(interval: BackgroundUpdateCheck.Interval)
        suspend fun checkForUpdates(forceCheck: Boolean): Result<AppUpdateInfo?>
        suspend fun isNetworkInspectorEnabled(): Boolean
        fun setNetworkInspectorEnabled(enabled: Boolean)
        suspend fun isFloatingNetworkInspectorEnabled(): Boolean
        fun setFloatingNetworkInspectorEnabled(enabled: Boolean)
        suspend fun isFloatingDiagnosticsEnabled(): Boolean
        suspend fun setFloatingDiagnosticsEnabled(enabled: Boolean)
        fun networkInspectorStats(): NetworkInspectorStats
        fun liveDiagnosticsSnapshot(): DiagnosticsSnapshot
        fun startLiveDiagnosticsIfNeeded()
        fun memoryStats(): MemoryStats
        suspend fun runTroubleshoot(): Troubleshoot.Result
        suspend fun clearSafeCache(): CacheClearResult
        fun mask(text: String): String
        fun reportMarkdown(result: Troubleshoot.Result): String
        fun restartServer()
        suspend fun stopAgyProcessesAndRestart(pids: List<Int>): Int
    }

    class DefaultAdapter(private val application: Application) : Adapter {
        override fun appBuildInfo(): AppBuildInfo = AppBuildInfo(
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            applicationId = BuildConfig.APPLICATION_ID,
            buildType = BuildConfig.BUILD_TYPE,
            targetAbi = BuildConfig.TARGET_ABI,
            hasChroot = BuildConfig.HAS_CHROOT,
            isBeta = BuildConfig.IS_BETA,
            supportedAbis = runCatching { Build.SUPPORTED_ABIS?.toList().orEmpty() }.getOrDefault(emptyList()),
            manufacturer = runCatching { Build.MANUFACTURER.orEmpty() }.getOrDefault(""),
            model = runCatching { Build.MODEL.orEmpty() }.getOrDefault(""),
            androidRelease = runCatching { Build.VERSION.RELEASE.orEmpty() }.getOrDefault("")
        )

        override fun bridgeVersion(): String? {
            BridgeInfo.refreshVersionIfUnknown()
            return BridgeInfo.version.value
        }

        override fun compareBridgeToApp(bridgeVersion: String): Int =
            BridgeInfo.compareBridgeToApp(bridgeVersion)

        override fun bridgeExportStatus(): BridgeExportStatus {
            val downloadDir = runCatching {
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            }.getOrNull()
            val bridgeFile = downloadDir?.let { File(it, "agy_ide_bridge") }
            val exists = bridgeFile != null && bridgeFile.exists() && bridgeFile.length() > 0
            return BridgeExportStatus(
                exists = exists,
                path = bridgeFile?.absolutePath ?: "Downloads/agy_ide_bridge",
                sizeBytes = if (exists) bridgeFile!!.length() else 0L,
                lastModifiedMs = if (exists) bridgeFile!!.lastModified() else 0L
            )
        }

        override suspend fun saveBridgeToDownloads(): String? = withContext(Dispatchers.IO) {
            LocalServerManager.saveBridgeToDownloads(application)
                ?.takeIf { it.exists() }
                ?.absolutePath
        }

        override fun changelogVersions(): List<ChangelogVersionData> =
            Changelog.versions.map { v ->
                val countsSummary = v.counts.entries
                    .filter { it.value > 0 }
                    .joinToString(" · ") { "${it.value} ${it.key.label}" }
                ChangelogVersionData(
                    versionCode = v.versionCode,
                    versionName = v.versionName,
                    dateLabel = v.dateLabel,
                    relativeLabel = v.relativeLabel,
                    isInstalled = v.isInstalled,
                    isLatest = v.isLatest,
                    lines = v.lines.map { ChangelogLineData(it.kind.label, it.text) },
                    countsSummary = countsSummary
                )
            }

        override fun isBetaUpdatesEnabled(): Boolean = BetaUpdates.isEnabled(application)

        override fun setBetaUpdatesEnabled(enabled: Boolean) {
            BetaUpdates.setEnabled(application, enabled)
        }

        override fun isBetaTurnedOffByStable(): Boolean = BetaUpdates.turnedOffByStable(application)

        override fun getBackgroundUpdateInterval(): BackgroundUpdateCheck.Interval =
            BackgroundUpdateCheck.get(application)

        override fun setBackgroundUpdateInterval(interval: BackgroundUpdateCheck.Interval) {
            BackgroundUpdateCheck.set(application, interval)
        }

        override suspend fun checkForUpdates(forceCheck: Boolean): Result<AppUpdateInfo?> =
            AppUpdateManager(application).checkForUpdates(forceCheck = forceCheck)

        override suspend fun isNetworkInspectorEnabled(): Boolean =
            AuthPreferences(application).isNetworkInspectorEnabled.first()

        override fun setNetworkInspectorEnabled(enabled: Boolean) {
            AuthPreferences(application).saveNetworkInspectorEnabledSync(enabled)
        }

        override suspend fun isFloatingNetworkInspectorEnabled(): Boolean =
            AuthPreferences(application).isFloatingNetworkInspectorEnabled.first()

        override fun setFloatingNetworkInspectorEnabled(enabled: Boolean) {
            AuthPreferences(application).saveFloatingNetworkInspectorEnabledSync(enabled)
            NetworkInspectorManager.isFloatingBubbleEnabled = enabled
        }

        override suspend fun isFloatingDiagnosticsEnabled(): Boolean =
            AuthPreferences(application).isFloatingDiagnosticsEnabled.first()

        override suspend fun setFloatingDiagnosticsEnabled(enabled: Boolean) {
            AuthPreferences(application).saveFloatingDiagnosticsEnabled(enabled)
            if (enabled) AntiGemLiveDiagnostics.start() else AntiGemLiveDiagnostics.stop()
        }

        override fun networkInspectorStats(): NetworkInspectorStats = NetworkInspectorStats(
            capturedCount = NetworkInspectorManager.logs.value.size,
            activeStreamsCount = NetworkInspectorManager.activeStreamsCount.value
        )

        override fun liveDiagnosticsSnapshot(): DiagnosticsSnapshot =
            AntiGemLiveDiagnostics.snapshot.value

        override fun startLiveDiagnosticsIfNeeded() {
            AntiGemLiveDiagnostics.start()
        }

        override fun memoryStats(): MemoryStats {
            val rt = Runtime.getRuntime()
            val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
            val maxMb = rt.maxMemory() / (1024L * 1024L)
            return MemoryStats(usedMb = usedMb, maxMb = maxMb)
        }

        override suspend fun runTroubleshoot(): Troubleshoot.Result =
            Troubleshoot.run(application) { _ -> }

        override suspend fun clearSafeCache(): CacheClearResult = withContext(Dispatchers.IO) {
            clearDirectorySafely(application.cacheDir)
        }

        override fun mask(text: String): String = Troubleshoot.mask(text)

        override fun reportMarkdown(result: Troubleshoot.Result): String =
            Troubleshoot.reportMarkdown(application, result)

        override fun restartServer() {
            LocalServerManager.restartServer(application)
        }

        override suspend fun stopAgyProcessesAndRestart(pids: List<Int>): Int =
            Troubleshoot.stopAgyProcessesAndRestart(application, pids)
    }

    override val supportedPages: Set<String> = setOf(
        PAGE_ABOUT,
        PAGE_CHANGELOG,
        PAGE_UPDATES,
        PAGE_DIAGNOSTICS,
        PAGE_UTILITIES,
        PAGE_TROUBLESHOOT
    )

    private val troubleshootMutex = Mutex()

    @Volatile
    private var lastTroubleshootResult: Troubleshoot.Result? = null

    @Volatile
    private var lastTroubleshootError: String? = null

    override suspend fun buildPage(pageId: String): JsonObject? = when (pageId) {
        PAGE_ABOUT -> buildAboutPage()
        PAGE_CHANGELOG -> buildChangelogPage()
        PAGE_UPDATES -> buildUpdatesPage()
        PAGE_DIAGNOSTICS -> buildDiagnosticsPage()
        PAGE_UTILITIES -> buildUtilitiesPage()
        PAGE_TROUBLESHOOT -> buildTroubleshootPage()
        else -> null
    }

    override suspend fun handleAction(
        pageId: String,
        itemId: String,
        rowId: String?,
        actionId: String?,
        values: JsonObject?
    ): WebSyncActionResult = when (pageId) {
        PAGE_ABOUT -> handleAboutAction(itemId)
        PAGE_UPDATES -> handleUpdatesAction(itemId)
        PAGE_DIAGNOSTICS -> handleDiagnosticsAction(itemId)
        PAGE_TROUBLESHOOT -> handleTroubleshootAction(itemId)
        else -> WebSyncActionResult(
            ok = false,
            message = "Unsupported action '$itemId' on $pageId",
            level = "error",
            refreshPage = false
        )
    }

    override suspend fun handleChange(
        pageId: String,
        itemId: String,
        rowId: String?,
        value: JsonElement?
    ): WebSyncActionResult = when (pageId) {
        PAGE_UPDATES -> handleUpdatesChange(itemId, value)
        PAGE_DIAGNOSTICS -> handleDiagnosticsChange(itemId, value)
        else -> WebSyncActionResult(
            ok = false,
            message = "Setting '$itemId' on $pageId cannot be modified",
            level = "error",
            refreshPage = false
        )
    }

    // ---- ABOUT ----------------------------------------------------------------------------------------------------

    private fun buildAboutPage(): JsonObject {
        val info = adapter.appBuildInfo()
        val versions = adapter.changelogVersions()
        val bridgeVer = adapter.bridgeVersion()
        val bridgeMatches = bridgeVer != null && adapter.compareBridgeToApp(bridgeVer) == 0
        val bridgeTone = when {
            bridgeVer == null -> "muted"
            bridgeMatches -> "ok"
            else -> "warn"
        }
        val bridgeText = when {
            bridgeVer == null -> "Not connected"
            bridgeMatches -> "v$bridgeVer"
            else -> "v$bridgeVer (app is v${info.versionName})"
        }
        val variantText = when {
            info.targetAbi == "x86_64" -> "x86_64"
            info.hasChroot -> "Chroot · ${info.targetAbi}"
            else -> "Normal · ${info.targetAbi}"
        }
        val deviceText = buildString {
            append(listOf(info.manufacturer, info.model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Android Device" })
            if (info.androidRelease.isNotBlank()) append(" (Android ${info.androidRelease})")
        }
        val exportStatus = adapter.bridgeExportStatus()
        val exportTone = if (exportStatus.exists) "ok" else "muted"
        val exportValue = if (exportStatus.exists) {
            "In Downloads (${exportStatus.sizeBytes / 1024} KB)"
        } else {
            "Not exported"
        }

        return WebSyncPageSchema.page(
            id = PAGE_ABOUT,
            title = "About & Info",
            sections = listOf(
                WebSyncPageSchema.section(
                    id = "about_app",
                    title = "AntiGem",
                    items = listOf(
                        WebSyncPageSchema.infoItem(
                            id = "version",
                            label = "Version",
                            value = "v${info.versionName} (${info.versionCode})",
                            tone = "ok"
                        ),
                        WebSyncPageSchema.pageItem(
                            id = PAGE_CHANGELOG,
                            label = "What's New",
                            description = "Release timeline and changes",
                            icon = "new_releases",
                            badge = "${versions.size} ${if (versions.size == 1) "release" else "releases"}"
                        ),
                        WebSyncPageSchema.pageItem(
                            id = PAGE_UPDATES,
                            label = "Update Settings",
                            description = "Beta channel & background checks",
                            icon = "system_update"
                        )
                    )
                ),
                WebSyncPageSchema.section(
                    id = "about_build",
                    title = "Build & Package Information",
                    items = listOf(
                        WebSyncPageSchema.infoItem(
                            id = "bridge_version",
                            label = "IDE Bridge (Connected)",
                            value = bridgeText,
                            tone = bridgeTone
                        ),
                        WebSyncPageSchema.infoItem(
                            id = "package_id",
                            label = "Application ID",
                            value = info.applicationId
                        ),
                        WebSyncPageSchema.infoItem(
                            id = "build_type",
                            label = "Build Type",
                            value = info.buildType.uppercase(Locale.ROOT)
                        ),
                        WebSyncPageSchema.infoItem(
                            id = "variant",
                            label = "Variant",
                            value = variantText
                        ),
                        WebSyncPageSchema.infoItem(
                            id = "abi",
                            label = "Native Architecture",
                            value = info.supportedAbis.firstOrNull() ?: info.targetAbi
                        ),
                        WebSyncPageSchema.infoItem(
                            id = "device",
                            label = "Device",
                            value = deviceText
                        )
                    )
                ),
                WebSyncPageSchema.section(
                    id = "about_actions",
                    title = "Software Updates & Bridge Binary",
                    items = listOf(
                        WebSyncPageSchema.buttonItem(
                            id = "check_updates",
                            label = "Check for Updates",
                            description = "Checks GitHub releases for new versions",
                            style = "primary"
                        ),
                        WebSyncPageSchema.infoItem(
                            id = "bridge_export_status",
                            label = "AGY IDE Bridge Binary",
                            value = exportValue,
                            tone = exportTone,
                            description = "Path: ${exportStatus.path}"
                        ),
                        WebSyncPageSchema.buttonItem(
                            id = "export_bridge",
                            label = "Export Bridge to Downloads",
                            description = "Copies the compiled agy_ide_bridge binary to Downloads"
                        ),
                        WebSyncPageSchema.buttonItem(
                            id = "view_downloads",
                            label = "View Downloads",
                            description = "Open the Android Downloads folder"
                        ),
                        WebSyncPageSchema.buttonItem(
                            id = "open_github",
                            label = "GitHub Repository",
                            description = "github.com/pranay-shah-live/antigem-fork"
                        )
                    )
                )
            )
        )
    }

    private suspend fun handleAboutAction(itemId: String): WebSyncActionResult = when (itemId) {
        "check_updates" -> runUpdateCheck()
        "export_bridge" -> {
            val savedPath = adapter.saveBridgeToDownloads()
            if (savedPath != null) {
                WebSyncActionResult(
                    ok = true,
                    message = "Saved agy_ide_bridge to $savedPath",
                    level = "info"
                )
            } else {
                WebSyncActionResult(
                    ok = false,
                    message = "Failed to export agy_ide_bridge to Downloads",
                    level = "error"
                )
            }
        }
        "view_downloads" -> WebSyncPageSchema.androidOnly(
            "View Downloads",
            "Opening the Android Downloads file manager is only available on your phone."
        )
        "open_github" -> WebSyncActionResult(
            ok = true,
            message = "Opening GitHub repository",
            level = "info",
            openUrl = GITHUB_REPO_URL,
            refreshPage = false
        )
        else -> WebSyncActionResult(
            ok = false,
            message = "Unknown action '$itemId' on $PAGE_ABOUT",
            level = "error",
            refreshPage = false
        )
    }

    // ---- CHANGELOG ------------------------------------------------------------------------------------------------

    private fun buildChangelogPage(): JsonObject {
        val info = adapter.appBuildInfo()
        val allVersions = adapter.changelogVersions()
        val totalChanges = allVersions.sumOf { it.lines.size }
        val latestVersions = allVersions.take(MAX_CHANGELOG_VERSIONS)

        val versionItems = if (latestVersions.isEmpty()) {
            listOf(
                WebSyncPageSchema.infoItem(
                    id = "changelog_empty",
                    label = "Version History",
                    value = "No changelog entries available",
                    tone = "muted"
                )
            )
        } else {
            latestVersions.map { v ->
                val badges = buildList {
                    if (v.isLatest) add("Latest")
                    if (v.isInstalled) add("Installed")
                }
                val label = buildString {
                    append("v")
                    append(v.versionName)
                    if (badges.isNotEmpty()) {
                        append(" (")
                        append(badges.joinToString(" · "))
                        append(")")
                    }
                }
                val description = listOfNotNull(
                    v.dateLabel?.takeIf { it.isNotBlank() },
                    v.relativeLabel?.takeIf { it.isNotBlank() },
                    v.countsSummary.takeIf { it.isNotBlank() }
                ).joinToString(" · ").ifBlank { "Release notes" }

                val body = v.lines.joinToString("\n") { "• [${it.kindLabel}] ${it.text}" }
                    .ifBlank { "No change details recorded." }

                WebSyncPageSchema.textItem(
                    id = "changelog_v_${v.versionCode}",
                    label = label,
                    value = body,
                    description = description,
                    multiline = true,
                    rows = v.lines.size.coerceIn(2, 10),
                    disabled = true
                )
            }
        }

        return WebSyncPageSchema.page(
            id = PAGE_CHANGELOG,
            title = "What's New",
            sections = listOf(
                WebSyncPageSchema.section(
                    id = "changelog_summary",
                    title = "Release Summary",
                    items = listOf(
                        WebSyncPageSchema.infoItem(
                            id = "installed",
                            label = "Installed Version",
                            value = "v${info.versionName} (${info.versionCode})",
                            tone = "ok"
                        ),
                        WebSyncPageSchema.infoItem(
                            id = "total_releases",
                            label = "Total Releases",
                            value = "${allVersions.size} releases · $totalChanges changes"
                        )
                    )
                ),
                WebSyncPageSchema.section(
                    id = "changelog_versions",
                    title = "Version History",
                    description = if (allVersions.size > MAX_CHANGELOG_VERSIONS) {
                        "Showing latest $MAX_CHANGELOG_VERSIONS of ${allVersions.size} releases"
                    } else null,
                    items = versionItems
                )
            )
        )
    }

    // ---- UPDATES --------------------------------------------------------------------------------------------------

    private fun buildUpdatesPage(): JsonObject {
        val info = adapter.appBuildInfo()
        val betaEnabled = adapter.isBetaUpdatesEnabled()
        val turnedOffByStable = adapter.isBetaTurnedOffByStable()
        val interval = adapter.getBackgroundUpdateInterval()

        val (betaStatusText, betaStatusTone) = when {
            info.isBeta -> "Beta build (v${info.versionName}): stays on beta channel until next stable release." to "warn"
            betaEnabled -> "Beta updates enabled: you will receive beta releases until the next stable version." to "ok"
            turnedOffByStable -> "Beta updates turned off automatically when stable v${info.versionName} was installed." to "muted"
            else -> "Stable releases only." to "muted"
        }

        val bgItems = buildList {
            add(
                WebSyncPageSchema.toggleItem(
                    id = "bg_enabled",
                    label = "Check in the Background",
                    value = interval.enabled,
                    description = "Notifies you when a new version is published"
                )
            )
            if (interval.enabled) {
                add(
                    WebSyncPageSchema.textItem(
                        id = "bg_every",
                        label = "Check Every (1–${BackgroundUpdateCheck.MAX_EVERY})",
                        value = interval.every.toString(),
                        description = "How many units between background checks",
                        placeholder = "12"
                    )
                )
                add(
                    WebSyncPageSchema.selectItem(
                        id = "bg_unit",
                        label = "Interval Unit",
                        value = interval.unit.name,
                        options = listOf(
                            SettingOptionData(BackgroundUpdateCheck.IntervalUnit.HOURS.name, "Hours"),
                            SettingOptionData(BackgroundUpdateCheck.IntervalUnit.DAYS.name, "Days"),
                            SettingOptionData(BackgroundUpdateCheck.IntervalUnit.WEEKS.name, "Weeks")
                        )
                    )
                )
            }
            add(
                WebSyncPageSchema.infoItem(
                    id = "bg_summary",
                    label = "Schedule",
                    value = if (interval.enabled) {
                        "Checks ${describeInterval(interval.every, interval.unit)}"
                    } else {
                        "Background checks off"
                    },
                    tone = if (interval.enabled) "ok" else "muted"
                )
            )
        }

        return WebSyncPageSchema.page(
            id = PAGE_UPDATES,
            title = "Updates",
            sections = listOf(
                WebSyncPageSchema.section(
                    id = "updates_beta",
                    title = "Beta Updates",
                    items = listOf(
                        WebSyncPageSchema.toggleItem(
                            id = "beta_enabled",
                            label = "Get Beta Updates",
                            value = betaEnabled,
                            description = "Early preview builds before stable releases",
                            disabled = info.isBeta
                        ),
                        WebSyncPageSchema.infoItem(
                            id = "beta_status",
                            label = "Release Channel",
                            value = betaStatusText,
                            tone = betaStatusTone
                        )
                    )
                ),
                WebSyncPageSchema.section(
                    id = "updates_background",
                    title = "Background Checks",
                    items = bgItems
                ),
                WebSyncPageSchema.section(
                    id = "updates_manual",
                    title = "Check Now",
                    items = listOf(
                        WebSyncPageSchema.buttonItem(
                            id = "check_now",
                            label = "Check for Updates Now",
                            description = "Queries GitHub releases immediately (installed: v${info.versionName})",
                            style = "primary"
                        )
                    )
                )
            )
        )
    }

    private suspend fun handleUpdatesAction(itemId: String): WebSyncActionResult = when (itemId) {
        "check_now", "check_updates" -> runUpdateCheck()
        else -> WebSyncActionResult(
            ok = false,
            message = "Unknown action '$itemId' on $PAGE_UPDATES",
            level = "error",
            refreshPage = false
        )
    }

    private fun handleUpdatesChange(itemId: String, value: JsonElement?): WebSyncActionResult {
        val info = adapter.appBuildInfo()
        return when (itemId) {
            "beta_enabled" -> {
                val enabled = value?.asBooleanOrNull()
                    ?: return WebSyncActionResult(ok = false, message = "Expected boolean for beta_enabled", level = "error", refreshPage = false)
                if (info.isBeta && !enabled) {
                    return WebSyncActionResult(
                        ok = false,
                        message = "Beta builds stay on the beta channel until the next stable release",
                        level = "warning",
                        refreshPage = true
                    )
                }
                adapter.setBetaUpdatesEnabled(enabled)
                WebSyncActionResult(
                    ok = true,
                    message = if (enabled) "Beta updates enabled" else "Beta updates disabled",
                    level = "info"
                )
            }
            "bg_enabled" -> {
                val enabled = value?.asBooleanOrNull()
                    ?: return WebSyncActionResult(ok = false, message = "Expected boolean for bg_enabled", level = "error", refreshPage = false)
                val current = adapter.getBackgroundUpdateInterval()
                adapter.setBackgroundUpdateInterval(current.copy(enabled = enabled))
                WebSyncActionResult(
                    ok = true,
                    message = if (enabled) "Background update checks enabled" else "Background update checks disabled",
                    level = "info"
                )
            }
            "bg_every" -> {
                val raw = value?.asStringOrNull()?.trim().orEmpty()
                val parsed = raw.toIntOrNull()
                if (parsed == null || parsed !in 1..BackgroundUpdateCheck.MAX_EVERY) {
                    return WebSyncActionResult(
                        ok = false,
                        message = "Enter a number from 1 to ${BackgroundUpdateCheck.MAX_EVERY}",
                        level = "error",
                        refreshPage = true
                    )
                }
                val current = adapter.getBackgroundUpdateInterval()
                adapter.setBackgroundUpdateInterval(current.copy(every = parsed))
                WebSyncActionResult(
                    ok = true,
                    message = "Checks ${describeInterval(parsed, current.unit)}",
                    level = "info"
                )
            }
            "bg_unit" -> {
                val raw = value?.asStringOrNull()?.trim().orEmpty()
                val unit = BackgroundUpdateCheck.IntervalUnit.entries.firstOrNull {
                    it.name.equals(raw, ignoreCase = true)
                } ?: return WebSyncActionResult(
                    ok = false,
                    message = "Invalid interval unit: $raw",
                    level = "error",
                    refreshPage = true
                )
                val current = adapter.getBackgroundUpdateInterval()
                adapter.setBackgroundUpdateInterval(current.copy(unit = unit))
                WebSyncActionResult(
                    ok = true,
                    message = "Checks ${describeInterval(current.every, unit)}",
                    level = "info"
                )
            }
            else -> WebSyncActionResult(
                ok = false,
                message = "Unknown setting '$itemId' on $PAGE_UPDATES",
                level = "error",
                refreshPage = false
            )
        }
    }

    private suspend fun runUpdateCheck(): WebSyncActionResult {
        val info = adapter.appBuildInfo()
        val result = adapter.checkForUpdates(forceCheck = true)
        return result.fold(
            onSuccess = { update ->
                if (update != null) {
                    WebSyncActionResult(
                        ok = true,
                        message = "Update available: v${update.versionName} (${update.versionCode})",
                        level = "info",
                        openUrl = update.downloadUrl,
                        refreshPage = false
                    )
                } else {
                    WebSyncActionResult(
                        ok = true,
                        message = "AntiGem is up to date (v${info.versionName})",
                        level = "info",
                        refreshPage = false
                    )
                }
            },
            onFailure = { err ->
                WebSyncActionResult(
                    ok = false,
                    message = "Update check failed: ${err.message ?: "Unknown error"}",
                    level = "error",
                    refreshPage = false
                )
            }
        )
    }

    // ---- DIAGNOSTICS ----------------------------------------------------------------------------------------------

    private suspend fun buildDiagnosticsPage(): JsonObject {
        adapter.startLiveDiagnosticsIfNeeded()
        val inspectorEnabled = adapter.isNetworkInspectorEnabled()
        val floatingBubbleEnabled = adapter.isFloatingNetworkInspectorEnabled()
        val floatingDiagEnabled = adapter.isFloatingDiagnosticsEnabled()
        val netStats = adapter.networkInspectorStats()
        val snap = adapter.liveDiagnosticsSnapshot()
        val mem = adapter.memoryStats()

        val netcapItems = buildList {
            add(
                WebSyncPageSchema.toggleItem(
                    id = "network_inspector_enabled",
                    label = "Network Inspector (Live Logs)",
                    value = inspectorEnabled,
                    description = "Inspect IDE Bridge HTTP & AGY daemon calls. Zero overhead when disabled."
                )
            )
            if (inspectorEnabled) {
                add(
                    WebSyncPageSchema.toggleItem(
                        id = "floating_network_inspector_enabled",
                        label = "Floating Network Bubble",
                        value = floatingBubbleEnabled,
                        description = "Show on-screen draggable pill with live call count"
                    )
                )
            }
            add(
                WebSyncPageSchema.infoItem(
                    id = "network_inspector_logs",
                    label = "Captured Calls",
                    value = "${netStats.capturedCount} calls · ${netStats.activeStreamsCount} active streams",
                    tone = if (inspectorEnabled) "ok" else "muted"
                )
            )
            if (inspectorEnabled) {
                add(
                    WebSyncPageSchema.buttonItem(
                        id = "open_network_inspector",
                        label = "Open Network Inspector (${netStats.capturedCount} calls)",
                        description = "Open the interactive Network Inspector in the Android app"
                    )
                )
            }
        }

        return WebSyncPageSchema.page(
            id = PAGE_DIAGNOSTICS,
            title = "Diagnostics & Performance",
            sections = listOf(
                WebSyncPageSchema.section(
                    id = "diag_netcap",
                    title = "Network Inspector",
                    items = netcapItems
                ),
                WebSyncPageSchema.section(
                    id = "diag_hud",
                    title = "Floating Diagnostics HUD",
                    items = listOf(
                        WebSyncPageSchema.toggleItem(
                            id = "floating_diagnostics_enabled",
                            label = "Floating Diagnostics HUD",
                            value = floatingDiagEnabled,
                            description = "Displays a live thread, queue & connection overlay in the Android app"
                        )
                    )
                ),
                WebSyncPageSchema.section(
                    id = "diag_telemetry",
                    title = "Live Telemetry Snapshot",
                    items = listOf(
                        WebSyncPageSchema.infoItem(
                            id = "jvm_heap",
                            label = "JVM Heap",
                            value = "${mem.usedMb} MB / ${mem.maxMb} MB"
                        ),
                        WebSyncPageSchema.infoItem(
                            id = "jvm_threads",
                            label = "Active JVM Threads",
                            value = "${snap.activeJvmThreads} threads",
                            description = snap.threadGroupSummary.takeIf { it.isNotBlank() }
                        ),
                        WebSyncPageSchema.infoItem(
                            id = "agy_rpcs",
                            label = "AGY Hub Stream RPCs",
                            value = "Running: ${snap.agyRunning} · Queued: ${snap.agyQueued}",
                            tone = if (snap.agyQueued > 0) "warn" else null
                        ),
                        WebSyncPageSchema.infoItem(
                            id = "agy_pool",
                            label = "AGY Hub Connection Pool",
                            value = "${snap.agyConns} sockets · ${snap.agyIdleConns} idle"
                        ),
                        WebSyncPageSchema.infoItem(
                            id = "ide_pool",
                            label = "IDE Bridge Sockets",
                            value = "${snap.ideConns} sockets · ${snap.ideIdleConns} idle"
                        ),
                        WebSyncPageSchema.infoItem(
                            id = "io_latency",
                            label = "Event Loop / IO Latency",
                            value = if (snap.ioLagMs >= 0) "${snap.ioLagMs} ms" else "Err",
                            tone = if (snap.isLagging || snap.ioLagMs < 0) "warn" else "ok"
                        ),
                        WebSyncPageSchema.buttonItem(
                            id = "refresh_diag",
                            label = "Refresh Diagnostics",
                            description = "Re-sample memory, threads, and active connections"
                        )
                    )
                )
            )
        )
    }

    private suspend fun handleDiagnosticsChange(itemId: String, value: JsonElement?): WebSyncActionResult {
        val enabled = value?.asBooleanOrNull()
            ?: return WebSyncActionResult(
                ok = false,
                message = "Expected boolean value for '$itemId'",
                level = "error",
                refreshPage = false
            )
        return when (itemId) {
            "network_inspector_enabled" -> {
                adapter.setNetworkInspectorEnabled(enabled)
                WebSyncActionResult(
                    ok = true,
                    message = "Saved. Restart the AntiGem Android app for Network Inspector hooks to take effect.",
                    level = "warning"
                )
            }
            "floating_network_inspector_enabled" -> {
                adapter.setFloatingNetworkInspectorEnabled(enabled)
                WebSyncActionResult(
                    ok = true,
                    message = if (enabled) "Floating Network Bubble enabled" else "Floating Network Bubble disabled",
                    level = "info"
                )
            }
            "floating_diagnostics_enabled" -> {
                adapter.setFloatingDiagnosticsEnabled(enabled)
                WebSyncActionResult(
                    ok = true,
                    message = if (enabled) "Floating Diagnostics HUD enabled" else "Floating Diagnostics HUD disabled",
                    level = "info"
                )
            }
            else -> WebSyncActionResult(
                ok = false,
                message = "Unknown setting '$itemId' on $PAGE_DIAGNOSTICS",
                level = "error",
                refreshPage = false
            )
        }
    }

    private fun handleDiagnosticsAction(itemId: String): WebSyncActionResult = when (itemId) {
        "open_network_inspector" -> WebSyncPageSchema.androidOnly(
            "Network Inspector",
            "Open Settings → Diagnostics & Performance → Open Network Inspector in the AntiGem Android app to browse captured requests."
        )
        "refresh_diag" -> {
            adapter.startLiveDiagnosticsIfNeeded()
            WebSyncActionResult(
                ok = true,
                message = "Diagnostics telemetry refreshed",
                level = "info",
                refreshPage = true
            )
        }
        else -> WebSyncActionResult(
            ok = false,
            message = "Unknown action '$itemId' on $PAGE_DIAGNOSTICS",
            level = "error",
            refreshPage = false
        )
    }

    // ---- UTILITIES ------------------------------------------------------------------------------------------------

    private fun buildUtilitiesPage(): JsonObject = WebSyncPageSchema.page(
        id = PAGE_UTILITIES,
        title = "Utilities",
        sections = listOf(
            WebSyncPageSchema.section(
                id = "utilities_overview",
                title = "Device Utilities",
                items = listOf(
                    WebSyncPageSchema.infoItem(
                        id = "utilities_info",
                        label = "Device Utilities",
                        value = "No extra device utilities are configured in this build",
                        tone = "muted",
                        description = "Use the diagnostic and device tools below."
                    )
                )
            ),
            WebSyncPageSchema.section(
                id = "utilities_links",
                title = "Diagnostic & Device Tools",
                items = listOf(
                    WebSyncPageSchema.pageItem(
                        id = PAGE_TROUBLESHOOT,
                        label = "Troubleshoot",
                        description = "Probe bridge, AGY hub, agents, network, and logs",
                        icon = "build"
                    ),
                    WebSyncPageSchema.pageItem(
                        id = PAGE_DIAGNOSTICS,
                        label = "Diagnostics & Performance",
                        description = "Live network connections, active streams, and JVM telemetry",
                        icon = "speed"
                    ),
                    WebSyncPageSchema.pageItem(
                        id = "ADB_CONNECT",
                        label = "ADB Connect",
                        description = "Shell access to this phone through ADB or Shizuku",
                        icon = "terminal"
                    ),
                    WebSyncPageSchema.pageItem(
                        id = "ANDROID_AUTOMATION",
                        label = "Android Automation",
                        description = "Let AI agents inspect and control device UI",
                        icon = "phone_android"
                    )
                )
            )
        )
    )

    // ---- TROUBLESHOOT ---------------------------------------------------------------------------------------------

    private fun buildTroubleshootPage(): JsonObject {
        val result = lastTroubleshootResult
        if (result == null) {
            return WebSyncPageSchema.page(
                id = PAGE_TROUBLESHOOT,
                title = "Troubleshoot",
                sections = listOf(
                    WebSyncPageSchema.section(
                        id = "ts_summary",
                        title = "Diagnostics",
                        items = listOf(
                            WebSyncPageSchema.infoItem(
                                id = "ts_status",
                                label = "Status",
                                value = lastTroubleshootError ?: "Not run yet",
                                tone = if (lastTroubleshootError != null) "error" else "muted",
                                description = "Tap 'Run Diagnostics' to probe the bridge, AGY hub, agents, network, and logs."
                            ),
                            WebSyncPageSchema.buttonItem(
                                id = "run_diagnostics",
                                label = "Run Diagnostics",
                                description = "Probes bridge, AGY hub, agents, network, and logs",
                                style = "primary"
                            ),
                            WebSyncPageSchema.buttonItem(
                                id = "clear_cache",
                                label = "Clear App Cache",
                                description = "Safely deletes temporary cache files while preserving update APKs and locks",
                                confirm = "Clear temporary cache files?"
                            )
                        )
                    )
                )
            )
        }

        val bad = result.findings.count { it.level == Troubleshoot.Level.BAD }
        val warn = result.findings.count { it.level == Troubleshoot.Level.WARN }
        val (statusText, statusTone) = when {
            bad == 0 && warn == 0 -> "No problems found" to "ok"
            bad > 0 -> "$bad error(s), $warn warning(s)" to "error"
            else -> "$warn warning(s)" to "warn"
        }

        val maskedReportPreview = adapter.mask(adapter.reportMarkdown(result))
            .lineSequence()
            .take(MAX_REPORT_PREVIEW_LINES)
            .joinToString("\n")

        val sections = mutableListOf<JsonObject>()

        sections += WebSyncPageSchema.section(
            id = "ts_summary",
            title = "Summary",
            items = listOf(
                WebSyncPageSchema.infoItem(
                    id = "ts_status",
                    label = "Status",
                    value = statusText,
                    tone = statusTone,
                    description = "Completed in ${result.tookMs} ms"
                ),
                WebSyncPageSchema.buttonItem(
                    id = "run_diagnostics",
                    label = "Run Again",
                    description = "Re-run troubleshoot checks",
                    style = "primary"
                ),
                WebSyncPageSchema.buttonItem(
                    id = "clear_cache",
                    label = "Clear App Cache",
                    description = "Safely deletes temporary cache files while preserving update APKs and locks",
                    confirm = "Clear temporary cache files?"
                ),
                WebSyncPageSchema.buttonItem(
                    id = "share_report",
                    label = "Share Report",
                    description = "Share scrubbed Markdown report from the AntiGem Android app"
                ),
                WebSyncPageSchema.textItem(
                    id = "ts_report_preview",
                    label = "Masked Report Preview",
                    value = maskedReportPreview,
                    description = "Secrets, tokens, emails, and public IPs are scrubbed",
                    multiline = true,
                    rows = 8,
                    code = true,
                    disabled = true
                )
            )
        )

        val findingItems = buildList {
            result.findings.forEachIndexed { idx, f ->
                val detail = listOfNotNull(
                    f.detail.takeIf { it.isNotBlank() }?.let { adapter.mask(it) },
                    f.fix.takeIf { it.isNotBlank() }?.let { "What to do: ${adapter.mask(it)}" }
                ).joinToString("\n").takeIf { it.isNotBlank() }

                add(
                    WebSyncPageSchema.infoItem(
                        id = "ts_finding_$idx",
                        label = adapter.mask(f.title),
                        value = levelLabel(f.level),
                        tone = levelTone(f.level) ?: "muted",
                        description = detail
                    )
                )

                when (f.action) {
                    Troubleshoot.Action.RESTART_SERVER -> add(
                        WebSyncPageSchema.buttonItem(
                            id = "${ACTION_RESTART_PREFIX}$idx",
                            label = "Restart Server",
                            description = "Restart the local IDE bridge server",
                            style = "primary",
                            confirm = "Restart the local server? Active replies may pause briefly."
                        )
                    )
                    Troubleshoot.Action.STOP_AGY_PROCESSES -> add(
                        WebSyncPageSchema.buttonItem(
                            id = "${ACTION_STOP_AGY_PREFIX}$idx",
                            label = "Stop Stray AGY Processes & Restart",
                            description = "PIDs: ${f.pids.joinToString()}",
                            style = "danger",
                            confirm = "Stop stray AGY processes (${f.pids.joinToString()}) and restart the server?"
                        )
                    )
                    Troubleshoot.Action.OPEN_SERVERS -> add(
                        WebSyncPageSchema.pageItem(
                            id = "SERVERS",
                            label = "Open Where Agents Run",
                            description = "Configure local, chroot, or remote server settings"
                        )
                    )
                    Troubleshoot.Action.OPEN_AGY_CLI -> add(
                        WebSyncPageSchema.pageItem(
                            id = "AGY_CLI",
                            label = "Open Antigravity Account & CLI",
                            description = "Inspect or reinstall the agy CLI"
                        )
                    )
                    Troubleshoot.Action.OPEN_AGENTS -> add(
                        WebSyncPageSchema.pageItem(
                            id = "AGENTS",
                            label = "Open Agents Settings",
                            description = "Configure enabled AI agents"
                        )
                    )
                    // Web Sync has no Battery page; the finding's text already says what to do on the phone.
                    Troubleshoot.Action.OPEN_BATTERY, null -> Unit
                }
            }
        }
        if (findingItems.isNotEmpty()) {
            sections += WebSyncPageSchema.section(
                id = "ts_findings",
                title = "Findings",
                items = findingItems
            )
        }

        result.sections.forEachIndexed { sIdx, sec ->
            val areaItems = buildList {
                sec.rows.forEachIndexed { rIdx, row ->
                    add(
                        WebSyncPageSchema.infoItem(
                            id = "ts_area_${sIdx}_row_$rIdx",
                            label = adapter.mask(row.label),
                            value = adapter.mask(row.value),
                            tone = levelTone(row.level)
                        )
                    )
                }
                sec.lines.forEachIndexed { lIdx, block ->
                    val body = block.lines.joinToString("\n") { adapter.mask(it) }.ifBlank { "(empty)" }
                    add(
                        WebSyncPageSchema.textItem(
                            id = "ts_area_${sIdx}_lines_$lIdx",
                            label = adapter.mask(block.title),
                            value = body,
                            multiline = true,
                            rows = block.lines.size.coerceIn(2, 8),
                            code = true,
                            disabled = true
                        )
                    )
                }
            }
            if (areaItems.isNotEmpty()) {
                sections += WebSyncPageSchema.section(
                    id = "ts_area_${sIdx}_${sec.kind.name.lowercase(Locale.ROOT)}",
                    title = "Checks: ${sec.title}",
                    items = areaItems
                )
            }
        }

        if (result.logs.isNotEmpty()) {
            val logItems = result.logs.map { log ->
                val tail = log.lines.takeLast(MAX_LOG_LINES_PER_FILE).map { adapter.mask(it) }
                WebSyncPageSchema.textItem(
                    id = "ts_log_${log.id}",
                    label = log.title,
                    value = tail.joinToString("\n").ifBlank { "(empty)" },
                    description = "Showing last ${tail.size} of ${log.lines.size} lines (secrets masked)",
                    multiline = true,
                    rows = tail.size.coerceIn(3, 12),
                    code = true,
                    disabled = true
                )
            }
            sections += WebSyncPageSchema.section(
                id = "ts_logs",
                title = "Logs",
                items = logItems
            )
        }

        return WebSyncPageSchema.page(
            id = PAGE_TROUBLESHOOT,
            title = "Troubleshoot",
            sections = sections
        )
    }

    private suspend fun handleTroubleshootAction(itemId: String): WebSyncActionResult = when {
        itemId == "run_diagnostics" -> troubleshootMutex.withLock {
            val runRes = runCatching {
                withTimeoutOrNull(TROUBLESHOOT_TIMEOUT_MS) {
                    adapter.runTroubleshoot()
                }
            }
            val result = runRes.getOrNull()
            when {
                runRes.isFailure -> {
                    val errMsg = runRes.exceptionOrNull()?.message ?: "Diagnostics failed"
                    lastTroubleshootError = errMsg
                    WebSyncActionResult(
                        ok = false,
                        message = "Diagnostics failed: $errMsg",
                        level = "error"
                    )
                }
                result == null -> {
                    lastTroubleshootError = "Diagnostics timed out after ${TROUBLESHOOT_TIMEOUT_MS / 1000}s"
                    WebSyncActionResult(
                        ok = false,
                        message = lastTroubleshootError,
                        level = "error"
                    )
                }
                else -> {
                    lastTroubleshootResult = result
                    lastTroubleshootError = null
                    val bad = result.findings.count { it.level == Troubleshoot.Level.BAD }
                    val warn = result.findings.count { it.level == Troubleshoot.Level.WARN }
                    val summary = if (bad == 0 && warn == 0) {
                        "Diagnostics complete: no problems found"
                    } else {
                        "Diagnostics complete: $bad error(s), $warn warning(s)"
                    }
                    WebSyncActionResult(
                        ok = true,
                        message = summary,
                        level = if (bad > 0 || warn > 0) "warning" else "info"
                    )
                }
            }
        }
        itemId == "clear_cache" -> {
            val res = adapter.clearSafeCache()
            val mb = String.format(Locale.US, "%.2f", res.freedBytes / (1024.0 * 1024.0))
            WebSyncActionResult(
                ok = true,
                message = "Cleared ${res.deletedFiles} temporary file(s) ($mb MB freed)",
                level = "info"
            )
        }
        itemId == "share_report" -> WebSyncPageSchema.androidOnly(
            "Share Troubleshoot Report",
            "The Android share sheet is only available on your phone. Use the Masked Report Preview section to copy the scrubbed report."
        )
        itemId == "restart_server" || itemId.startsWith(ACTION_RESTART_PREFIX) -> {
            adapter.restartServer()
            WebSyncActionResult(
                ok = true,
                message = "Server restart initiated",
                level = "info"
            )
        }
        itemId == "stop_agy_processes" || itemId.startsWith(ACTION_STOP_AGY_PREFIX) -> {
            val idx = itemId.removePrefix(ACTION_STOP_AGY_PREFIX).toIntOrNull()
            val findings = lastTroubleshootResult?.findings.orEmpty()
            val targetFinding = idx?.let { findings.getOrNull(it) }
                ?: findings.firstOrNull { it.action == Troubleshoot.Action.STOP_AGY_PROCESSES }
            val pids = targetFinding?.pids.orEmpty()
            if (pids.isEmpty()) {
                WebSyncActionResult(
                    ok = false,
                    message = "No stray AGY processes to stop",
                    level = "warning",
                    refreshPage = false
                )
            } else {
                val stopped = adapter.stopAgyProcessesAndRestart(pids)
                WebSyncActionResult(
                    ok = true,
                    message = "Stopped $stopped stray AGY process(es) and restarted server",
                    level = "info"
                )
            }
        }
        else -> WebSyncActionResult(
            ok = false,
            message = "Unknown action '$itemId' on $PAGE_TROUBLESHOOT",
            level = "error",
            refreshPage = false
        )
    }

    // ---- Helpers --------------------------------------------------------------------------------------------------

    private fun describeInterval(every: Int, unit: BackgroundUpdateCheck.IntervalUnit): String {
        val unitWord = when (unit) {
            BackgroundUpdateCheck.IntervalUnit.HOURS -> if (every == 1) "hour" else "hours"
            BackgroundUpdateCheck.IntervalUnit.DAYS -> if (every == 1) "day" else "days"
            BackgroundUpdateCheck.IntervalUnit.WEEKS -> if (every == 1) "week" else "weeks"
        }
        return if (every == 1) "every $unitWord" else "every $every $unitWord"
    }

    private fun levelTone(level: Troubleshoot.Level?): String? = when (level) {
        Troubleshoot.Level.OK -> "ok"
        Troubleshoot.Level.INFO -> null
        Troubleshoot.Level.WARN -> "warn"
        Troubleshoot.Level.BAD -> "error"
        null -> null
    }

    private fun levelLabel(level: Troubleshoot.Level): String = when (level) {
        Troubleshoot.Level.OK -> "OK"
        Troubleshoot.Level.INFO -> "Info"
        Troubleshoot.Level.WARN -> "Warning"
        Troubleshoot.Level.BAD -> "Error"
    }

    private fun JsonElement.asBooleanOrNull(): Boolean? =
        (this as? JsonPrimitive)?.booleanOrNull
            ?: (this as? JsonPrimitive)?.contentOrNull?.lowercase(Locale.ROOT)?.let {
                when (it) {
                    "true" -> true
                    "false" -> false
                    else -> null
                }
            }

    private fun JsonElement.asStringOrNull(): String? =
        (this as? JsonPrimitive)?.contentOrNull

    companion object {
        const val PAGE_ABOUT = "ABOUT"
        const val PAGE_CHANGELOG = "CHANGELOG"
        const val PAGE_UPDATES = "UPDATES"
        const val PAGE_DIAGNOSTICS = "DIAGNOSTICS"
        const val PAGE_UTILITIES = "UTILITIES"
        const val PAGE_TROUBLESHOOT = "TROUBLESHOOT"

        const val GITHUB_REPO_URL = "https://github.com/pranay-shah-live/antigem-fork"
        const val MAX_CHANGELOG_VERSIONS = 25
        const val MAX_LOG_LINES_PER_FILE = 120
        const val MAX_REPORT_PREVIEW_LINES = 80
        const val TROUBLESHOOT_TIMEOUT_MS = 45_000L

        private const val ACTION_RESTART_PREFIX = "ts_action_restart_server_"
        private const val ACTION_STOP_AGY_PREFIX = "ts_action_stop_agy_"

        /**
         * Safely removes temporary files inside [cacheDir] while preserving active update APKs and lock files.
         * Internal for pure-JVM unit testing.
         */
        internal fun clearDirectorySafely(cacheDir: File?): CacheClearResult {
            if (cacheDir == null || !cacheDir.exists() || !cacheDir.isDirectory) {
                return CacheClearResult(deletedFiles = 0, freedBytes = 0L)
            }
            var deletedCount = 0
            var freedBytes = 0L

            fun isProtected(file: File): Boolean {
                val name = file.name.lowercase(Locale.ROOT)
                if (name.endsWith(".apk") || name.endsWith(".apk.tmp")) return true
                if (name.startsWith("antigem_update_")) return true
                if (name.endsWith(".lock") || name.endsWith(".lck") || name.endsWith(".pid") || name == "lock") return true
                return false
            }

            fun sweep(dir: File) {
                val children = dir.listFiles() ?: return
                for (child in children) {
                    if (isProtected(child)) continue
                    if (child.isDirectory) {
                        sweep(child)
                        if (child.listFiles()?.isEmpty() == true) {
                            child.delete()
                        }
                    } else if (child.isFile) {
                        val size = child.length()
                        if (child.delete()) {
                            deletedCount++
                            freedBytes += size
                        }
                    }
                }
            }

            sweep(cacheDir)
            return CacheClearResult(deletedFiles = deletedCount, freedBytes = freedBytes)
        }
    }
}
