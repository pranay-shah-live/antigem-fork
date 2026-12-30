package ai.antigem.data.folders

import ai.antigem.data.agent.agy.AgyAccessTarget
import ai.antigem.data.agent.agy.AgyProvider
import ai.antigem.data.remote.AgyAccounts
import ai.antigem.domain.model.*
import ai.antigem.i18n.L
import ai.antigem.ui.chat.ChatViewModel
import ai.antigem.ui.components.AppToastHelper
import ai.antigem.ui.components.ChatToastType
import android.app.Application
import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import okio.ByteString.Companion.encodeUtf8

internal data class FolderBook(
    val owners: FolderOwners? = null,
    val index: ChatFolderIndex = ChatFolderIndex.Empty,
    val failed: Boolean = false
)

/** All windows observe the same SQLite revisions. Only identity changes and edits reload the index. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class FolderController(private val vm: ChatViewModel, private val scope: CoroutineScope) {
    val db = FolderDatabase.get(vm.getApplication<Application>())
    private val auth = vm.authPreferences
    val grouping = auth.chatGrouping.stateIn(scope, SharingStarted.WhileSubscribed(5000), ChatGrouping.DATE)
    private val retry = MutableStateFlow(0)
    fun retry() { retry.value++ }

    private suspend fun capture(): FolderOwners {
        val target = AgyAccessTarget.capture(auth)
        val keys = AgentKind.entries.associateWith { agent ->
            val account = when (agent) {
                AgentKind.AGY -> vm.agyAuthInfo.value.email.ifBlank { AgyAccounts.state.value?.current?.email.orEmpty() }
                AgentKind.CLAUDE -> vm.claudeAccount.status.value?.auth?.email.orEmpty()
                AgentKind.CODEX -> vm.codexBackend.account.value?.email.orEmpty()
                else -> ""
            }
            if (agent == AgentKind.LOCAL) "local-device".encodeUtf8().sha256().hex()
            else target.ownerKey(account.trim().lowercase())
        }
        return FolderOwners(keys)
    }

    private val owners = merge(
        vm.systemConnectionState, vm.agyAuthInfo.map { it.email }.distinctUntilChanged(),
        AgyAccounts.state, AgyAccounts.busy, AgyProvider.state, retry,
        vm.claudeAccount.status.map { it?.auth?.email }.distinctUntilChanged(),
        vm.codexBackend.account.map { it?.email }.distinctUntilChanged(),
        auth.termuxSshHost.distinctUntilChanged(), auth.termuxSshUser.distinctUntilChanged(),
        auth.termuxSshPort.distinctUntilChanged()
    ).conflate().mapLatest {
        try { capture() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    }.distinctUntilChanged()

    val book = combine(owners, db.revision, retry) { owner, _, _ -> owner }
        .mapLatest { owner ->
            if (owner == null) FolderBook(failed = true)
            else try { FolderBook(owner, db.read(owner)) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { FolderBook(failed = true) }
        }.flowOn(Dispatchers.IO).stateIn(scope, SharingStarted.Eagerly, FolderBook())

    suspend fun requireCurrent(expected: FolderOwners) {
        check(expected == book.value.owners && expected == withContext(Dispatchers.IO) { capture() }) { L.folders.changed }
    }

    fun group(mode: ChatGrouping) = scope.launch {
        try { auth.saveChatGrouping(mode) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { AppToastHelper.showToast(L.folders.failed, ChatToastType.ERROR) }
    }

    fun adopted(agent: AgentKind, old: String, new: String, nextAgent: AgentKind) {
        scope.launch { beforePublish(agent, old, new, nextAgent) }
    }

    suspend fun beforePublish(agent: AgentKind, old: String, new: String, nextAgent: AgentKind = agent) {
        if (old == new && agent == nextAgent) return
        val current = book.value
        val origin = current.owners ?: return
        if (current.index.folders.isEmpty()) return
        // Do not let a folder issue cancel a successful agent operation. The connection owns the thread.
        try {
            withContext(NonCancellable) { db.adopt(origin.key(agent, old), origin.key(nextAgent, new)) }
        } catch (_: Exception) { AppToastHelper.showToast(L.folders.failed, ChatToastType.ERROR) }
    }
}

internal data class FolderStyle(
    val filter: Boolean = true,
    val icons: Boolean = true,
    val colors: Boolean = true,
    val counts: Boolean = true,
    val running: Boolean = true,
    val labels: Boolean = false,
    val drag: Boolean = true,
    val collapsed: Set<String> = emptySet()
)

internal class FolderPreferences private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("chat-folder-style", Context.MODE_PRIVATE)
    val style = MutableStateFlow(FolderStyle(
        prefs.getBoolean("filter", true), prefs.getBoolean("icons", true), prefs.getBoolean("colors", true),
        prefs.getBoolean("counts", true), prefs.getBoolean("running", true), prefs.getBoolean("labels", false),
        prefs.getBoolean("drag", true), prefs.getStringSet("collapsed", emptySet()).orEmpty().mapTo(mutableSetOf()) { if (it == "general") "\u0000general" else it }
    ))
    fun change(update: (FolderStyle) -> FolderStyle) {
        val s = update(style.value)
        prefs.edit().putBoolean("filter", s.filter).putBoolean("icons", s.icons)
            .putBoolean("colors", s.colors).putBoolean("counts", s.counts)
            .putBoolean("running", s.running).putBoolean("labels", s.labels)
            .putBoolean("drag", s.drag).putStringSet("collapsed", s.collapsed.mapTo(mutableSetOf()) { if (it == "\u0000general") "general" else it }).apply()
        style.value = s
    }

    companion object {
        @Volatile private var instance: FolderPreferences? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: FolderPreferences(context.applicationContext).also { instance = it }
        }
    }
}
