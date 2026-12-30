package ai.antigem.ui.drawer

import ai.antigem.data.folders.*
import ai.antigem.domain.model.*
import ai.antigem.i18n.L
import ai.antigem.ui.chat.ChatViewModel
import ai.antigem.ui.components.AppToastHelper
import ai.antigem.ui.components.ChatToastType
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.layout.LayoutCoordinates
import kotlinx.coroutines.flow.first
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.runtime.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal val LocalFolderActions = staticCompositionLocalOf<FolderActions?> { null }

internal class FolderNotice(override val message: String) : SnackbarVisuals {
    override val actionLabel = L.common.undo
    override val withDismissAction = true
    override val duration = SnackbarDuration.Short
}

internal data class FolderRequest(
    val owners: FolderOwners,
    val chats: Set<FolderChat> = emptySet(),
    val edit: ChatFolder? = null,
    val deleting: ChatFolder? = null
)

/** Dialog and multi-select state belong to this window. The database is shared by the installation. */
@Stable
internal class FolderActions(
    private val vm: ChatViewModel,
    private val ui: CoroutineScope,
    private val snackbar: SnackbarHostState,
    private val createChat: () -> Unit
) {
    val controller = vm.chatFolders
    private val db get() = controller.db
    val selected = mutableStateMapOf<FolderChat, Boolean>()
    var request by mutableStateOf<FolderRequest?>(null)
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
    // Only headings in this drawer can accept a drag. Bounds are read at the pointer event.
    val headings = mutableMapOf<String, LayoutCoordinates>()
    var drop by mutableStateOf<String?>(null)

    private fun unavailable() {
        controller.retry()
        AppToastHelper.showToast(L.folders.failed, ChatToastType.ERROR)
    }

    fun manage(edit: ChatFolder? = null, deleting: ChatFolder? = null) {
        val owners = controller.book.value.owners ?: return unavailable()
        error = null
        request = FolderRequest(owners, edit = edit, deleting = deleting)
    }

    fun pick(chat: Conversation) {
        val owners = controller.book.value.owners ?: return unavailable()
        error = null
        request = FolderRequest(owners, setOf(owners.key(chat.agent, chat.id)))
    }

    fun toggle(chat: Conversation) {
        val owners = controller.book.value.owners ?: return unavailable()
        val key = owners.key(chat.agent, chat.id)
        if (selected.remove(key) == null) selected[key] = true
    }

    fun moveSelection() {
        val owners = controller.book.value.owners ?: return unavailable()
        if (selected.isEmpty() || selected.keys.any { it.owner != owners.keys[it.agent] }) return
        error = null
        request = FolderRequest(owners, selected.keys.toSet())
    }

    fun dismiss() {
        if (!busy) { request = null; error = null }
    }

    private fun report(message: String, token: FolderUndo) {
        ui.launch {
            snackbar.currentSnackbarData?.dismiss()
            val notice = FolderNotice(message)
            // Only dismiss our own notice when an edit in either window invalidates it.
            val expiry = launch {
                db.revision.first { it != token.revision }
                snackbar.currentSnackbarData?.takeIf { it.visuals === notice }?.dismiss()
            }
            val result = try { snackbar.showSnackbar(notice) } finally { expiry.cancel() }
            if (result == SnackbarResult.ActionPerformed) {
                try { db.undo(token) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { AppToastHelper.showToast(L.folders.undoFailed, ChatToastType.ERROR) }
            }
        }
    }

    private fun write(owner: FolderOwners, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        ui.launch {
            try {
                controller.requireCurrent(owner)
                block()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                if (request != null) error = L.folders.failed else unavailable()
            } finally { busy = false }
        }
    }

    fun move(req: FolderRequest, folder: String?, create: ChatFolder? = null) = write(req.owners) {
        val token = db.move(req.chats, folder, create)
        selected.clear()
        request = null
        report(L.folders.moved(req.chats.size), token)
    }

    fun save(req: FolderRequest, folder: ChatFolder, original: ChatFolder?) {
        if (req.chats.isNotEmpty()) return move(req, folder.id, folder)
        write(req.owners) {
            db.save(folder, original)
            request = null
            if (original == null) controller.group(ChatGrouping.FOLDER)
        }
    }

    fun reorder(req: FolderRequest, ids: List<String>) = write(req.owners) { db.order(ids) }

    fun delete(req: FolderRequest, folder: ChatFolder) = write(req.owners) {
        val token = db.delete(folder)
        request = null
        report(L.folders.removed(folder.name), token)
    }

    fun newIn(id: String?) {
        if (id == null || id == NO_FOLDER) { createChat(); return }
        val snapshot = controller.book.value
        val owner = snapshot.owners ?: return unavailable()
        if (id !in snapshot.index.byId) return unavailable()
        write(owner) {
            val before = vm.currentConversation.value
            createChat()
            val draft = checkNotNull(vm.currentConversation.value)
            check(draft.id != before?.id || draft.agent != before.agent)
            db.move(setOf(owner.key(draft.agent, draft.id)), id)
        }
    }
}

@Composable
internal fun rememberFolderActions(vm: ChatViewModel, snackbar: SnackbarHostState, newChat: () -> Unit): FolderActions {
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(newChat)
    return remember(vm, scope, snackbar) { FolderActions(vm, scope, snackbar) { latest() } }
}
