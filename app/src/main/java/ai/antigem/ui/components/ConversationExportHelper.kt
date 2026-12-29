package ai.antigem.ui.components

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.core.content.FileProvider
import ai.antigem.data.files.storage.StorageEndpoint
import ai.antigem.data.memory.MemoryPageTooLarge
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.remote.AgyHubClient
import ai.antigem.domain.chat.TrajectoryEngine
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.Conversation
import ai.antigem.i18n.L
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream

object ConversationExportHelper {
    private const val TAG = "ConversationExport"

    private val exportLock = Mutex()

    enum class ExportFormat(val extension: String, val mimeType: String) {
        MARKDOWN("md", "text/markdown"),
        HTML("html", "text/html")
    }

    /** [loadPages] emits full results in newest-page-first order. An AGY-only caller can omit the agent reader. */
    suspend fun exportConversation(
        context: Context,
        conversation: Conversation,
        format: ExportFormat,
        loadPages: (suspend (Conversation, (List<ChatMessage>) -> Unit) -> Unit)?,
        snackbarHostState: SnackbarHostState? = null
    ) = withContext(Dispatchers.IO) {
        try {
            val title = conversation.title
            val conversationId = conversation.id
            val bridge = StorageEndpoint(context)
            val hub = AuthPreferences.currentHubUrl
            fun checkConnection() {
                check(bridge.current() && hub == AuthPreferences.currentHubUrl) {
                    L.settings.targets.hostChanged
                }
            }
            val mimeType = format.mimeType
            val savedFileName = ConversationExportCore.sanitizeExportFileName(title, format.extension)
            // Multiple taps must not load multiple histories at the same time. Release the
            // lock before waiting for the snackbar, which can outlive the menu.
            val savedUri = exportLock.withLock {
                writeConversationExport(
                    context.cacheDir, title, conversationId, html = format == ExportFormat.HTML,
                    loadPages = { emit ->
                        checkConnection()
                        if (loadPages != null) {
                            loadPages(conversation) { messages ->
                                checkConnection()
                                emit(messages)
                            }
                        } else {
                            check(conversation.agent == AgentKind.AGY)
                            val steps = AgyHubClient().getCascadeTrajectorySteps(conversationId).getOrThrow()
                            emit(TrajectoryEngine().ingestStepsDirect(steps, conversationId))
                        }
                        checkConnection()
                    }
                ) { write -> saveToAntiGemExports(context, savedFileName, mimeType, write) }
            }

            withContext(Dispatchers.Main) {
                if (savedUri != null) {
                    if (snackbarHostState != null) {
                        val result = snackbarHostState.showSnackbar(
                            message = L.components.conversationExportHelper.savedfilenameSavedToDownloadsAntigem(savedFileName),
                            actionLabel = L.common.open,
                            duration = SnackbarDuration.Short
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            openFile(context, savedUri, mimeType)
                        }
                    } else {
                        AppToastHelper.showToast(L.components.conversationExportHelper.savedfilenameSavedToDownloadsAntigem(savedFileName), ChatToastType.SUCCESS)
                        openFile(context, savedUri, mimeType)
                    }
                } else {
                    AppToastHelper.showToast(L.components.conversationExportHelper.noMessagesToExport, ChatToastType.INFO)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: MemoryPageTooLarge) {
            withContext(Dispatchers.Main) {
                AppToastHelper.showToast(L.components.conversationExportHelper.historyTooLarge, ChatToastType.ERROR)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Export failed: ${e.message}", e)
            withContext(Dispatchers.Main) {
                AppToastHelper.showToast(L.components.conversationExportHelper.exportErrorMessage(e.message), ChatToastType.ERROR)
            }
        }
    }

    private fun openFile(context: Context, uri: Uri, mimeType: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType.ifBlank { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(intent, L.components.conversationExportHelper.openExportedConversation).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (e: Exception) {
            Log.w(TAG, "No default app to open file: ${e.message}")
            try {
                Toast.makeText(context, L.components.conversationExportHelper.noAppFoundToOpenFile, Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {}
        }
    }

    private fun saveToAntiGemExports(
        context: Context,
        fileName: String,
        mimeType: String,
        write: (OutputStream) -> Unit
    ): Uri {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/AntiGem/Exports")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values)
                ?: error(L.components.conversationExportHelper.failedToSaveExportToDownloads)
            var published = false
            try {
                val stream = resolver.openOutputStream(uri)
                    ?: error(L.components.conversationExportHelper.failedToSaveExportToDownloads)
                stream.use(write)
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                check(resolver.update(uri, values, null, null) > 0) {
                    L.components.conversationExportHelper.failedToSaveExportToDownloads
                }
                published = true
                return uri
            } finally {
                if (!published) {
                    try {
                        resolver.delete(uri, null, null)
                    } catch (cleanup: Exception) {
                        Log.w(TAG, "Could not remove pending export", cleanup)
                    }
                }
            }
        }

        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "AntiGem/Exports")
        dir.mkdirs()
        val target = File(dir, fileName)
        val temp = File.createTempFile(".export-", ".tmp", dir)
        try {
            temp.outputStream().use(write)
            check(temp.renameTo(target)) { L.components.conversationExportHelper.failedToSaveExportToDownloads }
        } finally {
            temp.delete()
        }
        return try {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
        } catch (_: Exception) {
            Uri.fromFile(target)
        }
    }
}
