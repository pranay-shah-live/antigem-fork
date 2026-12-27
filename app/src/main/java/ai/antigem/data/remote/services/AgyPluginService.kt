package ai.antigem.data.remote.services

import android.content.Context
import android.util.Log
import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.remote.dto.*
import exa.language_server_pb.DeletePluginRequest
import exa.language_server_pb.DownloadBuildWithGooglePluginRequest
import exa.language_server_pb.GetAllPluginsRequest
import exa.language_server_pb.GetAllSkillsRequest
import exa.language_server_pb.GetAvailableCascadePluginsRequest
import exa.language_server_pb.GetBuildWithGooglePluginsRequest
import exa.language_server_pb.Metadata
import exa.language_server_pb.WriteFileRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.ByteString
import okio.ByteString.Companion.decodeBase64
import org.json.JSONArray
import org.json.JSONObject
import ai.antigem.i18n.L

/**
 * Service for Google Plugins, Cascade Marketplace, Skills, and MCP auto-configuration.
 * Uses typed Square Wire AgyLanguageService gRPC client.
 */
class AgyPluginService(
    private val mcpService: AgyMcpService = AgyMcpService.instance
) {
    companion object {
        private const val TAG = "AgyPluginService"
        val instance by lazy { AgyPluginService() }
    }

    /**
     * Queries available Cascade plugins & MCP packages.
     */
    suspend fun getAvailableCascadePlugins(
        os: String = "linux",
        searchQuery: String = "",
        hubUrl: String = AuthPreferences.currentHubUrl
    ): Result<List<AvailableCascadePluginDto>> = withContext(Dispatchers.IO) {
        val req = GetAvailableCascadePluginsRequest(
            os = os,
            search_query = searchQuery,
            metadata = Metadata()
        )
        AgyLanguageService.GetAvailableCascadePlugins().executeSafely(req).map { res ->
            res.plugins.map { p ->
                val localDto = p.local?.let { loc ->
                    CascadePluginLocalDto(
                        commands = loc.commands.mapValues { (_, cmdVal) ->
                            CascadePluginCommandWrapperDto(
                                template = cmdVal.template?.let { t ->
                                    CascadePluginCommandTemplateDto(
                                        command = t.command,
                                        args = t.args,
                                        env = t.env
                                    )
                                }
                            )
                        }
                    )
                }

                val remoteDto = p.remote?.let { rem ->
                    CascadePluginRemoteDto(
                        template = rem.template?.let { t ->
                            CascadePluginRemoteTemplateDto(
                                serverUrl = t.server_url,
                                authProviderType = t.auth_provider_type
                            )
                        }
                    )
                }

                AvailableCascadePluginDto(
                    id = p.id,
                    title = p.title,
                    description = p.description,
                    link = p.link,
                    readme = p.readme,
                    trustLevel = p.trust_level,
                    local = localDto,
                    remote = remoteDto
                )
            }
        }
    }

    /** Use the same host and merged MCP document as the server editor. */
    suspend fun installCascadePlugin(
        plugin: AvailableCascadePluginDto,
        context: Context,
        hubUrl: String = AuthPreferences.currentHubUrl
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val prefs = AuthPreferences(context)
            val target = ai.antigem.data.agent.agy.AgyAccessTarget.capture(prefs)
            check(target.hub == hubUrl.trimEnd('/')) { L.agyAccess.targetChanged }
            val current = checkNotNull(ai.antigem.data.daemon.IdeApiClient.getMcpConfig(target.bridge)) {
                L.agent.agyMcpManager.readFailed
            }
            val rootObj = JSONObject(current)
            val mcpServersObj = rootObj.optJSONObject("mcpServers") ?: JSONObject().also { rootObj.put("mcpServers", it) }

            val serverKey = plugin.id.ifBlank { plugin.title.lowercase().replace("\\s+".toRegex(), "-") }

            // Build the server config object
            val serverSpecObj = JSONObject()
            val commands = plugin.local?.commands.orEmpty()
            val remoteTemplate = plugin.remote?.template
            if (commands.isNotEmpty()) {
                val cmdEntry = commands.values.firstOrNull()?.template
                if (cmdEntry != null) {
                    serverSpecObj.put("command", cmdEntry.command)
                    val argsArr = JSONArray()
                    cmdEntry.args.forEach { argsArr.put(it) }
                    serverSpecObj.put("args", argsArr)

                    val envMap = cmdEntry.env.toMutableMap()
                    // Android / Termux environment loader injection
                    val files = LocalEnvironmentManager.termuxFilesDir(context).path
                    val preload = java.io.File(files, "usr/lib/libtermux-exec.so")
                    val isAndroidTermux = preload.exists() ||
                                          System.getenv("PREFIX") != null ||
                                          (System.getProperty("java.vendor")?.contains("Android", ignoreCase = true) == true)
                    if (isAndroidTermux && !AuthPreferences.currentRemoteMode && !ai.antigem.data.local.chroot.ChrootManager.isActiveNow()) {
                        if (preload.exists()) envMap.putIfAbsent("LD_PRELOAD", preload.path)
                        envMap.putIfAbsent("PATH", "$files/home/.local/bin:$files/usr/bin:/system/bin")
                    }

                    if (envMap.isNotEmpty()) {
                        val envObj = JSONObject()
                        envMap.forEach { (k, v) -> envObj.put(k, v) }
                        serverSpecObj.put("env", envObj)
                    }
                }
            } else if (remoteTemplate != null) {
                serverSpecObj.put("serverUrl", remoteTemplate.serverUrl)
                if (remoteTemplate.authProviderType.isNotBlank()) {
                    serverSpecObj.put("authProviderType", remoteTemplate.authProviderType)
                }
            }

            if (mcpServersObj.optJSONObject(serverKey)?.optBoolean("disabled") == true) {
                serverSpecObj.put("disabled", true)
            }
            mcpServersObj.put(serverKey, serverSpecObj)
            target.requireCurrent(prefs)
            check(ai.antigem.data.daemon.IdeApiClient.saveMcpConfig(rootObj.toString(2), target.bridge)) {
                L.agent.agyMcpManager.failedToSaveConfigurationToMcp
            }
            target.requireCurrent(prefs)
            mcpService.refreshMcpServers(hubUrl).getOrThrow()
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "installCascadePlugin failed: ${e.message}", e)
            Result.failure(e)
        }
    }

    /**
     * Discovers official Google Plugins catalog.
     */
    suspend fun getBuildWithGooglePlugins(
        hubUrl: String = AuthPreferences.currentHubUrl
    ): Result<List<BuildWithGooglePluginItemDto>> = withContext(Dispatchers.IO) {
        val req = GetBuildWithGooglePluginsRequest()
        AgyLanguageService.GetBuildWithGooglePlugins().executeSafely(req).map { res ->
            res.plugins.map { item ->
                val pluginDto = item.plugin?.let { p ->
                    val localDto = p.local?.let { loc ->
                        PluginLocalConfigDto(
                            commands = loc.commands.mapValues { (_, cmdVal) ->
                                PluginCommandSpecDto(
                                    commandTemplate = cmdVal.command_template?.let { t ->
                                        PluginCommandTemplateDto(
                                            command = t.command,
                                            args = t.args,
                                            env = t.env
                                        )
                                    },
                                    variables = cmdVal.variables.map { v ->
                                        PluginConfigVariableDto(
                                            name = v.name,
                                            title = v.title,
                                            description = v.description
                                        )
                                    }
                                )
                            }
                        )
                    }

                    val remoteDto = p.remote?.let { rem ->
                        PluginRemoteConfigDto(
                            remoteTemplate = rem.remote_template?.let { t ->
                                PluginRemoteTemplateDto(serverUrl = t.server_url)
                            }
                        )
                    }

                    BuildWithGooglePluginDto(
                        name = p.name,
                        uid = p.uid,
                        description = p.description,
                        trustLevel = p.trust_level,
                        local = localDto,
                        remote = remoteDto
                    )
                }

                BuildWithGooglePluginItemDto(
                    plugin = pluginDto,
                    gstatic = item.gstatic?.let { GstaticLinkDto(link = it.link) },
                    versionShas = item.version_shas,
                    visibility = item.visibility.name
                )
            }
        }
    }

    /**
     * Downloads and installs an official Google Plugin bundle.
     */
    suspend fun downloadBuildWithGooglePlugin(
        pluginId: String,
        hubUrl: String = AuthPreferences.currentHubUrl
    ): Result<String> = withContext(Dispatchers.IO) {
        val req = DownloadBuildWithGooglePluginRequest(plugin_id = pluginId)
        AgyLanguageService.DownloadBuildWithGooglePlugin().executeSafely(req).map { res ->
            if (res.success) {
                mcpService.refreshMcpServers(hubUrl)
                res.message.ifBlank { L.remote.agyPluginService.pluginInstalledSuccessfully }
            } else {
                throw Exception(res.message.ifBlank { L.remote.agyPluginService.downloadFailed })
            }
        }
    }

    /**
     * Deletes / uninstalls a plugin bundle by its pluginId.
     */
    suspend fun deletePlugin(
        pluginId: String,
        hubUrl: String = AuthPreferences.currentHubUrl
    ): Result<String> = withContext(Dispatchers.IO) {
        val req = DeletePluginRequest(plugin_id = pluginId)
        AgyLanguageService.DeletePlugin().executeSafely(req).map { res ->
            if (res.success) {
                mcpService.refreshMcpServers(hubUrl)
                res.message.ifBlank { L.remote.agyPluginService.pluginDeletedSuccessfully }
            } else {
                throw Exception(res.message.ifBlank { L.remote.agyPluginService.deleteFailed })
            }
        }
    }

    /**
     * Lists all locally installed plugins.
     */
    suspend fun getAllPlugins(
        hubUrl: String = AuthPreferences.currentHubUrl
    ): Result<List<InstalledPluginDto>> = withContext(Dispatchers.IO) {
        val req = GetAllPluginsRequest()
        AgyLanguageService.GetAllPlugins().executeSafely(req).map { res ->
            val list = res.plugins.map { p ->
                val skillsList = p.skills.map { s ->
                    InstalledSkillDto(
                        name = s.name,
                        description = s.description,
                        path = s.path,
                        content = s.content,
                        baseDir = s.base_dir
                    )
                }

                InstalledPluginDto(
                    name = p.name,
                    displayName = p.name,
                    description = p.description,
                    path = p.path,
                    isGlobal = p.is_global,
                    skills = skillsList
                )
            }

            list
        }
    }

    /**
     * Lists all skills (global or workspace-scoped).
     */
    suspend fun getAllSkills(
        workspaceUris: List<String> = emptyList(),
        hubUrl: String = AuthPreferences.currentHubUrl
    ): Result<List<SkillDefinitionDto>> = withContext(Dispatchers.IO) {
        val req = GetAllSkillsRequest(workspace_uris = workspaceUris)
        AgyLanguageService.GetAllSkills().executeSafely(req).map { res ->
            val list = res.skills.map { s ->
                SkillDefinitionDto(
                    path = s.path,
                    name = s.name,
                    displayName = s.display_name.ifBlank { s.name },
                    description = s.description,
                    content = s.content,
                    isBuiltin = s.is_builtin,
                    pluginName = s.plugin_name.takeIf { it.isNotBlank() },
                    logo = s.logo.takeIf { it.isNotBlank() },
                    baseDir = s.base_dir,
                    discoveredIn = s.discovered_in,
                    discoveryCategory = s.discovery_category.name
                )
            }

            list
        }
    }

    /**
     * Writes Base64 encoded content to file via WriteFile RPC.
     */
    suspend fun writeFile(
        uri: String,
        base64Content: String,
        overwrite: Boolean = true,
        hubUrl: String = AuthPreferences.currentHubUrl
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val formattedUri = if (uri.startsWith("file://") || uri.startsWith("http://") || uri.startsWith("https://")) {
            uri
        } else {
            "file://$uri"
        }
        val bytes = base64Content.decodeBase64() ?: ByteString.EMPTY
        val req = WriteFileRequest(
            uri = formattedUri,
            content = bytes,
            overwrite = overwrite
        )
        AgyLanguageService.WriteFile().executeSafely(req).map { }
    }
}
