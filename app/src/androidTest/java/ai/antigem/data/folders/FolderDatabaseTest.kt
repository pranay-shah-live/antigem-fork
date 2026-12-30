package ai.antigem.data.folders

import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.ChatFolder
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Use a disposable database and backup file, never the user's organization data. */
class FolderDatabaseTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val first = ChatFolder(UUID.randomUUID().toString(), "Research", "book", 3)
    private val second = ChatFolder(UUID.randomUUID().toString(), "Mobile", "code", 4)
    private val agent = AgentKind.CODEX
    private val host = FolderOwners(AgentKind.entries.associateWith { "a".repeat(64) })
    private val other = FolderOwners(AgentKind.entries.associateWith { "b".repeat(64) })

    private fun isolated(block: suspend (FolderDatabase, Context) -> Unit) = runBlocking {
        val directory = File(app.cacheDir, "folders-test-" + UUID.randomUUID()).apply { mkdirs() }
        val context = object : ContextWrapper(app) { override fun getNoBackupFilesDir(): File = directory }
        val db = FolderDatabase(context)
        try { block(db, context) } finally { db.close(); directory.deleteRecursively() }
    }

    @Test fun assignmentIsScopedAndSurvivesAdoptionAndReopen() = isolated { db, context ->
        val draft = host.key(agent, "codex-new-one")
        val permanent = host.key(agent, "saved")
        db.move(setOf(draft), first.id, first)
        db.adopt(draft, permanent)
        db.close()
        val reopened = FolderDatabase(context)
        try {
            assertNull(reopened.read(other).folder(agent, "saved"))
            assertNull(reopened.read(host).folder(AgentKind.CLAUDE, "saved"))
            assertEquals(first.id, reopened.read(host).folder(agent, "saved"))
            reopened.move(setOf(draft), second.id, second)
            assertEquals(second.id, reopened.read(host).folder(agent, "saved"))
            assertNull(reopened.read(host).folder(agent, draft.id))
        } finally { reopened.close() }
    }

    @Test fun bulkMoveRollbackDeleteAndUndoKeepAssignments() = isolated { db, _ ->
        val keys = setOf(host.key(agent, "one"), host.key(AgentKind.LOCAL, "local-new-two"))
        db.move(keys, first.id, first)
        assertTrue(runCatching { db.move(keys, "missing") }.isFailure)
        assertEquals(first.id, db.read(host).folder(AgentKind.LOCAL, "local-two"))
        val token = db.move(keys, second.id, second)
        assertEquals(second.id, db.read(host).folder(agent, "one"))
        db.undo(token)
        assertEquals(first.id, db.read(host).folder(agent, "one"))
        val deletion = db.delete(first)
        assertTrue(db.read(host).folders.isEmpty())
        db.undo(deletion)
        assertEquals(first.id, db.read(host).folder(agent, "one"))
        assertEquals(first.id, db.read(host).folder(AgentKind.LOCAL, "local-two"))
        assertTrue(runCatching { db.undo(deletion) }.isFailure)
    }

    @Test fun stalePickerCannotRecreateDeletedFolderOrOverwriteAnEdit() = isolated { db, _ ->
        db.save(first)
        val renamed = first.copy(name = "Renamed")
        db.save(renamed, first)
        assertTrue(runCatching { db.save(first.copy(color = 5), first) }.isFailure)
        db.delete(renamed)
        assertTrue(runCatching { db.save(renamed, renamed) }.isFailure)
        assertTrue(db.read(host).folders.isEmpty())
    }

    @Test fun malformedImportDoesNotReplaceCurrentData() = isolated { db, context ->
        val backup = File(context.noBackupFilesDir, "backup.json")
        val uri = Uri.fromFile(backup)
        db.move(setOf(host.key(agent, "one")), first.id, first)
        db.save(second)
        db.order(listOf(second.id, first.id))
        db.export(uri)
        db.delete(first)
        db.importBackup(uri)
        assertEquals(listOf(second, first), db.read(host).folders)
        backup.writeText("{broken")
        assertTrue(runCatching { db.importBackup(uri) }.isFailure)
        assertEquals(first.id, db.read(host).folder(agent, "one"))
    }
}
