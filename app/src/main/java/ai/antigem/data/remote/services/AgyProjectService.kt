package ai.antigem.data.remote.services

import android.util.Log
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.remote.AgyHubClient.GlobalPermissionGrants
import ai.antigem.data.remote.AgyHubClient.GlobalUserSettings
import ai.antigem.data.remote.AgyHubClient.ProjectItem
import ai.antigem.i18n.L
import exa.language_server_pb.AgentSettingPolicy
import exa.language_server_pb.ArtifactReviewMode
import exa.language_server_pb.CascadeCommandsAutoExecution
import exa.language_server_pb.DeleteMediaArtifactRequest
import exa.language_server_pb.GetAllSkillsRequest
import exa.language_server_pb.JetboxSubscribeToStateRequest
import exa.language_server_pb.JetboxWriteStateRequest
import exa.language_server_pb.JetboxState_UserSettings
import exa.language_server_pb.Media
import exa.language_server_pb.PermissionGrantsConfig
import exa.language_server_pb.Project
import exa.language_server_pb.ProjectSettings
import exa.language_server_pb.ProjectUpdatesStreamRequest
import exa.language_server_pb.ReadFileRequest
import exa.language_server_pb.ReadProjectsRequest
import exa.language_server_pb.Resource
import exa.language_server_pb.Resources
import exa.language_server_pb.SaveMediaAsArtifactRequest
import exa.language_server_pb.UpdateProjectRequest
import exa.language_server_pb.UserConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okio.ByteString
import okio.ByteString.Companion.decodeBase64

/**
 * Dedicated RPC service for workspace projects, global user settings, file reading, and media artifacts.
 * Uses typed Square Wire AgyLanguageService gRPC client.
 */
class AgyProjectService {
    data class SkillItem(
        val name: String,
        val description: String,
        val path: String = "",
        val pluginName: String? = null,
        val content: String = ""
    )

    companion object {
        private const val TAG = "AgyProjectService"
        val instance by lazy { AgyProjectService() }
    }

    /**
     * Fetches all registered skills directly from AGY Hub via GetAllSkills RPC.
     */
    suspend fun fetchAllSkills(hubUrl: String = AuthPreferences.currentHubUrl): Result<List<SkillItem>> =
        withContext(Dispatchers.IO) {
            val req = GetAllSkillsRequest()
            AgyLanguageService.GetAllSkills().executeSafely(req).map { res ->
                res.skills.mapNotNull { spec ->
                    if (spec.name.isNotBlank()) {
                        SkillItem(
                            name = spec.name,
                            description = spec.description,
                            path = spec.path,
                            pluginName = spec.plugin_name.takeIf { it.isNotBlank() },
                            content = spec.content
                        )
                    } else null
                }
            }
        }

    /**
     * Reads a file via LanguageServerService/ReadFile RPC.
     * Returns base64 encoded content string.
     */
    suspend fun readFileAsBase64(
        uri: String,
        hubUrl: String = AuthPreferences.currentHubUrl
    ): Result<String> = withContext(Dispatchers.IO) {
        val formattedUri = if (uri.startsWith("file://") || uri.startsWith("http://") || uri.startsWith("https://")) {
            uri
        } else {
            "file://$uri"
        }
        val req = ReadFileRequest(uri = formattedUri)
        AgyLanguageService.ReadFile().executeSafely(req).map { res ->
            res.content.base64()
        }
    }

    /**
     * Saves a media file onto the daemon host as an artifact and returns its persistent uri.
     */
    suspend fun saveMediaAsArtifact(
        mimeType: String,
        base64Data: String,
        description: String,
        thumbnailBase64: String = "",
        hubUrl: String = AuthPreferences.currentHubUrl
    ): Result<String> = withContext(Dispatchers.IO) {
        val rawBytes = base64Data.decodeBase64() ?: ByteString.EMPTY
        val thumbBytes =
            if (thumbnailBase64.isNotBlank()) thumbnailBase64.decodeBase64() ?: ByteString.EMPTY else ByteString.EMPTY
        val req = SaveMediaAsArtifactRequest(
            media = Media(
                mime_type = mimeType,
                inline_data = rawBytes,
                description = description,
                thumbnail = thumbBytes
            )
        )
        AgyLanguageService.SaveMediaAsArtifact().executeSafely(req).map { res ->
            res.uri
        }
    }

    /**
     * Copies a file that is on the daemon host ([path], absolute) into the daemon's temp media and returns its uri. The
     * daemon reads the file itself (a Media with a uri and no inline data), so its bytes never go through this app.
     * Files over 20 MiB are refused.
     */
    suspend fun saveFileAsArtifact(
        path: String,
        mimeType: String,
        description: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val req = SaveMediaAsArtifactRequest(
            media = Media(
                mime_type = mimeType,
                uri = path,
                description = description
            )
        )
        AgyLanguageService.SaveMediaAsArtifact().executeSafely(req).map { res ->
            res.uri
        }
    }

    /**
     * Deletes a media artifact file on the host.
     */
    suspend fun deleteMediaArtifact(
        uri: String,
        hubUrl: String = AuthPreferences.currentHubUrl
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val req = DeleteMediaArtifactRequest(uri = uri)
        AgyLanguageService.DeleteMediaArtifact().executeSafely(req).map { }
    }

    private suspend fun readConfig(hubUrl: String): UserConfig {
        // A state-only UI update can precede the authoritative user_config. Do not invent a blank
        // configuration or copy a partial state over a user's permission rules and plugins.
        return withTimeoutOrNull(5000L) {
            settingsClient(hubUrl).JetboxSubscribeToState()
                .asFlowSafely(JetboxSubscribeToStateRequest())
                .firstOrNull { it.user_config?.user_settings != null }?.user_config
        } ?: error(L.agyAccess.readFailed)
    }

    internal fun securitySettings(settings: JetboxState_UserSettings): GlobalUserSettings {
        val grants = settings.global_permission_grants
        val files = settings.non_workspace_file_access_policy
            .takeUnless { it == AgentSettingPolicy.AGENT_SETTING_POLICY_UNSPECIFIED }?.name
            ?: if (settings.allow_agent_access_non_workspace_files) "AGENT_SETTING_POLICY_ALLOW" else "AGENT_SETTING_POLICY_ASK"
        return GlobalUserSettings(
            autoExecutionPolicy = settings.auto_execution_policy.name,
            nonWorkspaceFileAccessPolicy = files,
            artifactReviewMode = settings.artifact_review_mode.name,
            enableTerminalSandbox = settings.enable_terminal_sandbox,
            globalPermissionGrants = GlobalPermissionGrants(grants?.allow.orEmpty(), grants?.deny.orEmpty(), grants?.ask.orEmpty()),
            activeProfile = settings.active_profile,
            secureMode = settings.secure_mode_enabled,
            nativePermissionPreset = settings.permission_preset.name
        )
    }

    suspend fun fetchGlobalUserSettings(hubUrl: String = AuthPreferences.currentHubUrl): Result<GlobalUserSettings> =
        withContext(Dispatchers.IO) {
            try {
                Result.success(securitySettings(requireNotNull(readConfig(hubUrl).user_settings)))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    // Patch the live Wire objects, retaining sidecars, unrelated fields and unknown fields from newer hubs.
    internal fun patchConfig(
        config: UserConfig,
        autoExecutionPolicy: String? = null,
        nonWorkspaceFileAccessPolicy: String? = null,
        artifactReviewMode: String? = null,
        enableTerminalSandbox: Boolean? = null,
        globalPermissionGrants: GlobalPermissionGrants? = null
    ): UserConfig {
        val old = requireNotNull(config.user_settings)
        val files = nonWorkspaceFileAccessPolicy?.let { AgentSettingPolicy.valueOf(it) }
        val grants = globalPermissionGrants?.let {
            (old.global_permission_grants ?: PermissionGrantsConfig()).copy(allow = it.allow, deny = it.deny, ask = it.ask)
        }
        return config.copy(user_settings = old.copy(
            auto_execution_policy = autoExecutionPolicy?.let { CascadeCommandsAutoExecution.valueOf(it) } ?: old.auto_execution_policy,
            artifact_review_mode = artifactReviewMode?.let { ArtifactReviewMode.valueOf(it) } ?: old.artifact_review_mode,
            allow_agent_access_non_workspace_files = files?.let { it == AgentSettingPolicy.AGENT_SETTING_POLICY_ALLOW }
                ?: old.allow_agent_access_non_workspace_files,
            non_workspace_file_access_policy = files ?: old.non_workspace_file_access_policy,
            enable_terminal_sandbox = enableTerminalSandbox ?: old.enable_terminal_sandbox,
            global_permission_grants = grants ?: old.global_permission_grants
        ))
    }

    suspend fun writeGlobalUserSettings(
        autoExecutionPolicy: String? = null,
        nonWorkspaceFileAccessPolicy: String? = null,
        artifactReviewMode: String? = null,
        enableTerminalSandbox: Boolean? = null,
        globalPermissionGrants: GlobalPermissionGrants? = null,
        hubUrl: String = AuthPreferences.currentHubUrl,
        expected: GlobalUserSettings? = null,
        beforeWrite: suspend () -> Unit = {}
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val config = readConfig(hubUrl)
            check(expected == null || securitySettings(requireNotNull(config.user_settings)) == expected) {
                L.agyAccess.settingsChanged
            }
            val patched = patchConfig(config, autoExecutionPolicy, nonWorkspaceFileAccessPolicy, artifactReviewMode,
                enableTerminalSandbox, globalPermissionGrants)
            beforeWrite()
            settingsClient(hubUrl).JetboxWriteState().executeSafely(JetboxWriteStateRequest(user_config = patched)).map { }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Discovers all projects registered in the daemon via ProjectUpdatesStream and ReadProjects.
     */
    suspend fun fetchAllProjects(hubUrl: String = AuthPreferences.currentHubUrl): Result<List<ProjectItem>> =
        withContext(Dispatchers.IO) {
            try {
                val update = withTimeoutOrNull(5000L) {
                    settingsClient(hubUrl).ProjectUpdatesStream()
                        .asFlowSafely(ProjectUpdatesStreamRequest())
                        .firstOrNull()
                }

                val projectIds = update?.project_list?.project_ids?.ifEmpty {
                    listOf("default-cli-project", "outside-of-project")
                } ?: listOf("default-cli-project", "outside-of-project")

                val req = ReadProjectsRequest(ids = projectIds)
                val readRes = settingsClient(hubUrl).ReadProjects().executeSafely(req)
                if (readRes.isFailure) {
                    return@withContext Result.failure(readRes.exceptionOrNull() ?: Exception("ReadProjects failed"))
                }

                val projects = readRes.getOrThrow().projects
                val items = projects.map { p ->
                    val pid = p.id
                    val name = p.name.ifBlank { pid }
                    val settings = p.settings
                    val autoExec = settings?.auto_execution_policy?.name?.takeIf {
                        it.isNotBlank() && it != "CASCADE_COMMANDS_AUTO_EXECUTION_UNSPECIFIED"
                    }
                    val fileAccess = settings?.file_access_policy?.name?.takeIf {
                        it.isNotBlank() && it != "AGENT_SETTING_POLICY_UNSPECIFIED"
                    }
                    val artifactReview = settings?.artifact_review_mode?.name?.takeIf {
                        it.isNotBlank() && it != "ARTIFACT_REVIEW_MODE_UNSPECIFIED"
                    }
                    val sandbox = settings?.sandbox_mode

                    val isInheriting = settings == null || (
                            autoExec == null && fileAccess == null && artifactReview == null && sandbox == null
                            )

                    ProjectItem(
                        id = pid,
                        name = name,
                        autoExecutionPolicy = autoExec,
                        fileAccessPolicy = fileAccess,
                        artifactReviewMode = artifactReview,
                        sandboxMode = sandbox,
                        isInheritingGlobal = isInheriting
                    )
                }

                Result.success(items)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "fetchAllProjects error: ${e.message}")
                Result.failure(e)
            }
        }

    /**
     * Updates a specific project's settings via UpdateProject RPC.
     */
    suspend fun updateProjectSettings(
        projectId: String,
        projectName: String = "",
        folderUris: List<String> = emptyList(),
        autoExecutionPolicy: String? = null,
        fileAccessPolicy: String? = null,
        artifactReviewMode: String? = null,
        sandboxMode: Boolean? = null,
        inheritGlobal: Boolean = false,
        hubUrl: String = AuthPreferences.currentHubUrl,
        beforeWrite: suspend () -> Unit = {}
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val autoExecEnum = autoExecutionPolicy?.let { safeValueOf<CascadeCommandsAutoExecution>(it) }
            val fileAccessEnum = fileAccessPolicy?.let { safeValueOf<AgentSettingPolicy>(it) }
            val artifactReviewEnum = artifactReviewMode?.let { safeValueOf<ArtifactReviewMode>(it) }

            val resList = folderUris.map { f ->
                val norm = ai.antigem.data.remote.HostFileUri.of(f)
                Resource(folder_uri = norm)
            }

            // A preset edit must preserve the actual project, including its independent permission rules.
            val editingPolicy = inheritGlobal || autoExecutionPolicy != null || fileAccessPolicy != null ||
                artifactReviewMode != null || sandboxMode != null
            val project = if (editingPolicy) {
                val read = settingsClient(hubUrl).ReadProjects().executeSafely(ReadProjectsRequest(ids = listOf(projectId)))
                read.getOrNull()?.projects?.firstOrNull { it.id == projectId }
                    ?: return@withContext Result.failure(read.exceptionOrNull() ?: IllegalStateException(L.agyAccess.readFailed))
            } else Project(id = projectId, name = projectName)
            val current = project.settings ?: ProjectSettings()
            val settings = when {
                !editingPolicy -> project.settings
                inheritGlobal -> null
                else -> current.copy(
                    auto_execution_policy = autoExecEnum ?: current.auto_execution_policy,
                    file_access_policy = fileAccessEnum ?: current.file_access_policy,
                    artifact_review_mode = artifactReviewEnum ?: current.artifact_review_mode,
                    sandbox_mode = sandboxMode ?: current.sandbox_mode
                )
            }
            val updated = project.copy(
                project_resources = if (resList.isNotEmpty()) Resources(resources = resList) else project.project_resources,
                settings = settings
            )
            beforeWrite()
            settingsClient(hubUrl).UpdateProject().executeSafely(UpdateProjectRequest(project = updated)).map { }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private inline fun <reified T : Enum<T>> safeValueOf(name: String): T? =
        try {
            enumValueOf<T>(name)
        } catch (_: Exception) {
            null
        }
}
