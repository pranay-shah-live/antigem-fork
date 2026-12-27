package ai.antigem.data.agent.agy

import ai.antigem.data.agent.ChatSessionStore
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.remote.AgyHubClient
import ai.antigem.data.remote.AgyHubClient.GlobalPermissionGrants
import ai.antigem.data.remote.AgyHubClient.GlobalUserSettings
import ai.antigem.data.remote.AgyHubClient.ProjectItem
import ai.antigem.i18n.L
import ai.antigem.ui.components.AppToastHelper
import ai.antigem.ui.components.ChatToastType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Jetbox settings shared by the AGY chat controls and Settings. Only confirmed hub state is displayed. */
class AgySecuritySettingsManager(
    private val backendScope: CoroutineScope,
    private val agyHubClient: AgyHubClient,
    private val authPrefs: AuthPreferences,
    private val store: ChatSessionStore
) {
    private companion object {
        // Multiple chat windows can be looking at the same hub configuration.
        val settingsLock = Mutex()
    }

    private val _globalSecuritySettings = MutableStateFlow<GlobalUserSettings?>(null)
    val globalSecuritySettings = _globalSecuritySettings.asStateFlow()
    private val _globalSettingsError = MutableStateFlow<String?>(null)
    val globalSettingsError = _globalSettingsError.asStateFlow()
    private val _isGlobalSettingsLoading = MutableStateFlow(false)
    val isGlobalSettingsLoading = _isGlobalSettingsLoading.asStateFlow()
    private val _projectsList = MutableStateFlow<List<ProjectItem>>(emptyList())
    val projectsList = _projectsList.asStateFlow()
    private val _isProjectsLoading = MutableStateFlow(false)
    val isProjectsLoading = _isProjectsLoading.asStateFlow()
    private val _turboOffer = MutableStateFlow<AgyTurboOffer?>(null)
    internal val turboOffer = _turboOffer.asStateFlow()

    private var loadedTarget: AgyAccessTarget? = null

    private fun publish(target: AgyAccessTarget, settings: GlobalUserSettings, offerOnUpgrade: Boolean = false) {
        val key = target.ownerKey(settings.activeProfile)
        val previous = authPrefs.turboMcpDecision(key)
        val decision = AgyTurboMcp.observed(settings, previous)
        if (decision != null && decision != previous) authPrefs.rememberTurboMcpDecision(key, decision)
        loadedTarget = target
        _globalSecuritySettings.value = settings
        _globalSettingsError.value = null
        _turboOffer.value = if (offerOnUpgrade && AgyTurboMcp.offerOnUpgrade(settings, decision)) {
            AgyTurboOffer(target, settings, automatic = true)
        } else null
    }

    private fun failed(e: Exception, writing: Boolean) {
        val message = when (e.message) {
            L.agyAccess.targetChanged -> L.agyAccess.targetChanged
            L.agyAccess.settingsChanged -> L.agyAccess.settingsChanged
            else -> if (writing) L.agyAccess.writeFailed else L.agyAccess.readFailed
        }
        _turboOffer.value = null
        _globalSettingsError.value = message
        _globalSecuritySettings.value = null
        loadedTarget = null
        if (writing) AppToastHelper.showToast(message, ChatToastType.ERROR)
    }

    fun loadSecurityAndProjectSettings() {
        if (_isGlobalSettingsLoading.value) return
        _isGlobalSettingsLoading.value = true
        backendScope.launch {
            val host = try {
                settingsLock.withLock {
                    val target = AgyAccessTarget.capture(authPrefs)
                    val current = agyHubClient.fetchGlobalUserSettings(target.hub).getOrThrow()
                    target.requireCurrent(authPrefs)
                    if (target != loadedTarget) _projectsList.value = emptyList()
                    publish(target, current, offerOnUpgrade = true)
                    target
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed(e, writing = false)
                return@launch
            } finally {
                _isGlobalSettingsLoading.value = false
            }
            refreshProjects(host)
        }
    }

    fun updateGlobalSecurityPreset(autoExec: String, fileAccess: String) {
        val settings = _globalSecuritySettings.value ?: return
        val host = loadedTarget ?: return
        if (_isGlobalSettingsLoading.value) return
        if (autoExec == AgyTurboMcp.EAGER && fileAccess == AgyTurboMcp.ALLOW_FILES && !AgyTurboMcp.hasGrant(settings)) {
            _turboOffer.value = AgyTurboOffer(host, settings, automatic = false)
            return
        }
        edit { it.copy(autoExecutionPolicy = autoExec, nonWorkspaceFileAccessPolicy = fileAccess) }
    }

    internal fun dismissOffer(offer: AgyTurboOffer) {
        if (_turboOffer.compareAndSet(offer, null) && offer.automatic && authPrefs.turboMcpDecision(offer.owner) == null) {
            authPrefs.rememberTurboMcpDecision(offer.owner, AgyTurboMcp.DISMISSED)
        }
    }

    internal fun decideTurbo(offer: AgyTurboOffer, allow: Boolean) {
        if (!_turboOffer.compareAndSet(offer, null) || loadedTarget != offer.target ||
            _globalSecuritySettings.value != offer.settings || _isGlobalSettingsLoading.value) return
        if (allow && offer.restricted) return
        if (offer.automatic && authPrefs.turboMcpDecision(offer.owner) != null) return
        if (!allow) {
            authPrefs.rememberTurboMcpDecision(offer.owner, AgyTurboMcp.DECLINED)
            if (offer.automatic) return
        }
        edit(addingMcp = allow) {
            val turbo = it.copy(autoExecutionPolicy = AgyTurboMcp.EAGER, nonWorkspaceFileAccessPolicy = AgyTurboMcp.ALLOW_FILES)
            if (allow) AgyTurboMcp.add(turbo) else turbo
        }
    }

    /** Compare against what the user saw, patch a fresh snapshot once, and read back before recording ownership. */
    private fun edit(addingMcp: Boolean = false, change: (GlobalUserSettings) -> GlobalUserSettings) {
        val expected = _globalSecuritySettings.value ?: return
        val host = loadedTarget ?: return
        if (_isGlobalSettingsLoading.value) return
        _isGlobalSettingsLoading.value = true
        _turboOffer.value = null
        backendScope.launch {
            try {
                settingsLock.withLock {
                    host.requireCurrent(authPrefs)
                    val owner = host.ownerKey(expected.activeProfile)
                    val desired = AgyTurboMcp.leaving(expected, change(expected), authPrefs.turboMcpDecision(owner))
                    if (desired == expected) return@withLock
                    val commands = desired.autoExecutionPolicy.takeIf { it != expected.autoExecutionPolicy }
                    val sandbox = desired.enableTerminalSandbox.takeIf { it != expected.enableTerminalSandbox }
                    agyHubClient.writeGlobalUserSettings(
                        autoExecutionPolicy = commands,
                        nonWorkspaceFileAccessPolicy = desired.nonWorkspaceFileAccessPolicy.takeIf { it != expected.nonWorkspaceFileAccessPolicy },
                        artifactReviewMode = desired.artifactReviewMode.takeIf { it != expected.artifactReviewMode },
                        enableTerminalSandbox = sandbox,
                        globalPermissionGrants = desired.globalPermissionGrants.takeIf { it != expected.globalPermissionGrants },
                        hubUrl = host.hub,
                        expected = expected,
                        beforeWrite = { host.requireCurrent(authPrefs) }
                    ).getOrThrow()
                    host.requireCurrent(authPrefs)
                    val confirmed = agyHubClient.fetchGlobalUserSettings(host.hub).getOrThrow()
                    host.requireCurrent(authPrefs)
                    check(confirmed == desired) { L.agyAccess.writeFailed }
                    if (addingMcp) {
                        authPrefs.rememberTurboMcpDecision(owner, AgyTurboMcp.receipt(confirmed.globalPermissionGrants))
                        AppToastHelper.showToast(L.agyAccess.grantSaved, ChatToastType.INFO)
                    } else if (AgyTurboMcp.turbo(expected) && !AgyTurboMcp.turbo(confirmed) && AgyTurboMcp.hasGrant(confirmed)) {
                        AppToastHelper.showToast(L.agyAccess.retained, ChatToastType.INFO)
                    }
                    commands?.let { authPrefs.setCommandAutoExecutionPolicy(it) }
                    sandbox?.let { authPrefs.setCommandSandboxEnabled(it) }
                    publish(host, confirmed)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed(e, writing = true)
            } finally {
                _isGlobalSettingsLoading.value = false
            }
        }
    }

    // Manual edits can explicitly move a rule. The Turbo offer never uses this path.
    private fun editRule(rule: String, decision: String?) {
        if (decision != null && decision !in listOf("ALLOW", "ASK", "DENY")) return
        edit { current ->
            val grants = current.globalPermissionGrants
            fun update(rules: List<String>, bucket: String) =
                rules.filterNot { it.equals(rule, ignoreCase = true) } + if (decision == bucket) listOf(rule) else emptyList()
            current.copy(globalPermissionGrants = GlobalPermissionGrants(
                allow = update(grants.allow, "ALLOW"),
                deny = update(grants.deny, "DENY"),
                ask = update(grants.ask, "ASK")
            ))
        }
    }

    fun addGlobalPermissionGrant(action: String, pattern: String, decision: String) {
        if (pattern.isNotBlank()) editRule("${action.trim().lowercase()}(${pattern.trim()})", decision.uppercase())
    }

    fun removeGlobalPermissionGrant(rawRule: String) = editRule(rawRule, null)
    fun changeGlobalPermissionGrantDecision(rawRule: String, newDecision: String) = editRule(rawRule, newDecision.uppercase())
    fun updateGlobalArtifactReviewMode(mode: String) = edit { it.copy(artifactReviewMode = mode) }
    fun updateGlobalCustomTerminalPolicy(policy: String) = edit { it.copy(autoExecutionPolicy = policy) }
    fun updateGlobalCustomFileAccessPolicy(policy: String) = edit { it.copy(nonWorkspaceFileAccessPolicy = policy) }
    fun updateGlobalTerminalSandbox(enabled: Boolean) = edit { it.copy(enableTerminalSandbox = enabled) }
    fun setCommandAutoExecutionPolicy(policy: String) = updateGlobalCustomTerminalPolicy(policy)
    fun setCommandSandboxEnabled(enabled: Boolean) = updateGlobalTerminalSandbox(enabled)

    private suspend fun refreshProjects(host: AgyAccessTarget) {
        _isProjectsLoading.value = true
        try {
            val result = agyHubClient.fetchAllProjects(host.hub)
            if (loadedTarget == host && result.isSuccess && AgyAccessTarget.capture(authPrefs) == host) {
                _projectsList.value = result.getOrThrow()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (loadedTarget == host) _projectsList.value = emptyList()
        } finally {
            _isProjectsLoading.value = false
        }
    }

    fun setProjectInheritGlobal(project: ProjectItem) = saveProject(project, inherit = true)

    fun updateProjectPreset(project: ProjectItem, autoExec: String, fileAccess: String, artifactReview: String? = null) =
        saveProject(project, false, autoExec, fileAccess, artifactReview)

    private fun saveProject(
        project: ProjectItem,
        inherit: Boolean,
        autoExec: String? = null,
        fileAccess: String? = null,
        artifactReview: String? = null
    ) {
        val host = loadedTarget ?: return
        if (_isProjectsLoading.value || project !in _projectsList.value) return
        _isProjectsLoading.value = true
        backendScope.launch {
            try {
                host.requireCurrent(authPrefs)
                agyHubClient.updateProjectSettings(
                    projectId = project.id, projectName = project.name, inheritGlobal = inherit,
                    autoExecutionPolicy = autoExec, fileAccessPolicy = fileAccess,
                    artifactReviewMode = artifactReview, hubUrl = host.hub,
                    beforeWrite = { host.requireCurrent(authPrefs) }
                ).getOrThrow()
                host.requireCurrent(authPrefs)
                refreshProjects(host)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _globalSettingsError.value = L.agyAccess.writeFailed
                store.conversationError.value = L.agyAccess.writeFailed
            } finally {
                _isProjectsLoading.value = false
            }
        }
    }
}
