package ai.antigem.data.folders

import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.ChatFolder
import ai.antigem.domain.model.ChatFolderIndex
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.net.Uri
import android.util.AtomicFile
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream

internal data class FolderOwners(val keys: Map<AgentKind, String>) {
    fun key(agent: AgentKind, id: String) = FolderChat(keys.getValue(agent), agent, ChatFolderIndex.stableId(agent, id))
}
internal data class FolderChat(val owner: String, val agent: AgentKind, val id: String)
internal class FolderUndo(val revision: Long, val undo: SQLiteDatabase.() -> Unit)

@Serializable
private data class Membership(val owner: String, val agent: String, val chat: String, val folder: String)

@Serializable
private data class FolderArchive(
    val format: String, val version: Int, val folders: List<ChatFolder>, val memberships: List<Membership>
) {
    fun validate() {
        require(format == "antigem-chat-folders" && version == 1)
        require(folders.size <= 1000 && memberships.size <= 100000)
        val ids = folders.map { it.id }.toSet()
        require(ids.size == folders.size && folders.all { it.valid() })
        require(folders.map { it.name.trim().lowercase() }.toSet().size == folders.size)
        val ownerPattern = Regex("[a-f0-9]{64}")
        val agents = AgentKind.entries.map { it.name }.toSet()
        require(memberships.all { it.folder in ids && it.agent in agents && it.owner.matches(ownerPattern) &&
            it.chat.isNotBlank() && it.chat.length <= 1024 })
    }
}

/** One writer across main and floating windows. Only opaque owner IDs and folder metadata go to disk. */
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
internal class FolderDatabase internal constructor(private val app: Context) {
    private val lock = Mutex()
    private val file = File(app.noBackupFilesDir, "chat-folders.db")
    private val recovery = AtomicFile(File(app.noBackupFilesDir, "chat-folders-recovery.json"))
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var backup: Job? = null
    private var handle: SQLiteDatabase? = null
    // Short-lived aliases cover a picker that was already open when an unfiled draft was adopted.
    // Never create a permanent database entry for an unfiled chat.
    private val recent = linkedMapOf<FolderChat, FolderChat>()

    internal suspend fun close() {
        background.cancel()
        lock.withLock { handle?.close(); handle = null }
    }
    val revision = MutableStateFlow(0L)

    companion object {
        @Volatile private var instance: FolderDatabase? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: FolderDatabase(context.applicationContext).also { instance = it }
        }
    }

    private inline fun <T> SQLiteDatabase.write(block: SQLiteDatabase.() -> T): T {
        beginTransaction()
        try {
            val outcome = block()
            setTransactionSuccessful()
            return outcome
        } finally { endTransaction() }
    }

    private fun open(source: File = file): SQLiteDatabase {
        val db = SQLiteDatabase.openDatabase(source.path, null, SQLiteDatabase.CREATE_IF_NECESSARY) {
            // Quarantine explicitly below. Never let the default handler erase this file.
            runCatching { it.close() }
        }
        try {
            db.setForeignKeyConstraintsEnabled(true)
            if (db.version == 0) db.write {
                execSQL("CREATE TABLE folders(id TEXT PRIMARY KEY, name TEXT NOT NULL COLLATE NOCASE UNIQUE, icon TEXT NOT NULL, color INTEGER NOT NULL, position INTEGER NOT NULL)")
                execSQL("CREATE TABLE members(owner TEXT, agent TEXT, chat TEXT, folder TEXT NOT NULL REFERENCES folders(id) ON DELETE CASCADE, PRIMARY KEY(owner,agent,chat))")
                execSQL("CREATE INDEX by_folder ON members(folder)")
                execSQL("CREATE TABLE adopted(owner TEXT, agent TEXT, old TEXT, replacement TEXT, PRIMARY KEY(owner,agent,old))")
                version = 1
            }
            check(db.version == 1)
            return db
        } catch (e: Exception) { db.close(); throw e }
    }

    private suspend fun <T> access(replacement: FolderArchive? = null, block: SQLiteDatabase.() -> T): T = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                (handle ?: open().also { handle = it }).block()
            } catch (e: SQLiteDatabaseCorruptException) {
                runCatching { handle?.close() }
                handle = null
                val saved = replacement ?: recovery.openRead().use { Json.decodeFromStream<FolderArchive>(it) }
                saved.validate()
                // Construct the replacement before moving the damaged original. Invalid imports, storage
                // exhaustion or a failed rebuild leave the original files available for recovery.
                val temporary = File.createTempFile("folder-rebuild-", ".db", file.parentFile)
                try {
                    open(temporary).use { db -> db.write { restore(saved) } }
                    val suffix = ".damaged-${System.currentTimeMillis()}"
                    val moved = mutableListOf<Pair<File, File>>()
                    try {
                        for (ext in listOf("-journal", "-shm", "-wal", "")) {
                            val from = File(file.path + ext)
                            if (from.exists()) {
                                val preserved = File(from.path + suffix)
                                check(from.renameTo(preserved))
                                moved.add(from to preserved)
                            }
                        }
                        check(temporary.renameTo(file))
                    } catch (failure: Exception) {
                        for ((from, preserved) in moved.asReversed()) preserved.renameTo(from)
                        throw failure
                    }
                } finally { temporary.delete() }
                val fresh = open()
                handle = fresh
                revision.value++
                // Never replay the interrupted user action. Explicit restore is idempotent.
                if (replacement == null) throw e
                fresh.block()
            }
        }
    }

    private fun SQLiteDatabase.folders() = rawQuery("SELECT id,name,icon,color FROM folders ORDER BY position,rowid", null).use { c ->
        buildList { while (c.moveToNext()) add(ChatFolder(c.getString(0), c.getString(1), c.getString(2), c.getInt(3))) }
    }

    suspend fun read(owners: FolderOwners): ChatFolderIndex = access {
        val list = folders()
        if (list.isEmpty()) return@access ChatFolderIndex.Empty
        val assignments = owners.keys.mapValues { (agent, owner) ->
            rawQuery("SELECT chat,folder FROM members WHERE owner=? AND agent=?", arrayOf(owner, agent.name)).use { c ->
                buildMap { while (c.moveToNext()) put(c.getString(0), c.getString(1)) }
            }
        }
        ChatFolderIndex(list, assignments)
    }

    private fun SQLiteDatabase.archive() = FolderArchive("antigem-chat-folders", 1, folders(),
        rawQuery("SELECT owner,agent,chat,folder FROM members", null).use { c ->
            buildList { while (c.moveToNext()) add(Membership(c.getString(0), c.getString(1), c.getString(2), c.getString(3))) }
        })

    private fun changed() {
        revision.value++
        backup?.cancel()
        backup = background.launch {
            delay(800)
            try {
                access {
                    val data = archive()
                    val out = recovery.startWrite()
                    try { Json.encodeToStream(data, out); recovery.finishWrite(out) }
                    catch (e: Exception) { recovery.failWrite(out); throw e }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { android.util.Log.w("ChatFolders", "Recovery snapshot unavailable", e) }
        }
    }

    private fun SQLiteDatabase.insert(folder: ChatFolder, position: Int) {
        require(folder.valid())
        execSQL("INSERT INTO folders VALUES(?,?,?,?,?)", arrayOf<Any>(folder.id, folder.name, folder.icon, folder.color, position))
    }

    private fun SQLiteDatabase.restore(data: FolderArchive) {
        execSQL("DELETE FROM members")
        execSQL("DELETE FROM folders")
        data.folders.forEachIndexed { index, f -> insert(f, index) }
        data.memberships.forEach { m ->
            val key = resolve(FolderChat(m.owner, AgentKind.valueOf(m.agent), m.chat))
            execSQL("INSERT INTO members VALUES(?,?,?,?)", arrayOf(key.owner, key.agent.name, key.id, m.folder))
        }
    }

    suspend fun export(uri: Uri) = withContext(Dispatchers.IO) {
        val data = access { archive() }
        checkNotNull(app.contentResolver.openOutputStream(uri, "wt")).use { Json.encodeToStream(data, it) }
    }

    suspend fun importBackup(uri: Uri) {
        val archive = withContext(Dispatchers.IO) {
            checkNotNull(app.contentResolver.openInputStream(uri)).use { input ->
                Json.decodeFromStream<FolderArchive>(object : java.io.FilterInputStream(input) {
                    var remaining = 16 * 1024 * 1024
                    override fun read(): Int {
                        require(remaining-- > 0)
                        return super.read()
                    }
                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        require(remaining > 0)
                        return super.read(b, off, minOf(len, remaining)).also { if (it > 0) remaining -= it }
                    }
                })
            }.also { it.validate() }
        }
        access(replacement = archive) {
            write { restore(archive) }
            changed()
        }
    }

    private fun SQLiteDatabase.resolve(chat: FolderChat): FolderChat {
        var current = chat
        repeat(32) {
            val newer = recent[current]
            if (newer != null) {
                current = newer
                return@repeat
            }
            val id = rawQuery("SELECT replacement FROM adopted WHERE owner=? AND agent=? AND old=?",
                arrayOf(current.owner, current.agent.name, current.id)).use { if (it.moveToFirst()) it.getString(0) else null }
                ?: return current
            current = current.copy(id = id)
        }
        error("Invalid chat alias")
    }

    private fun SQLiteDatabase.membership(chat: FolderChat) = rawQuery(
        "SELECT folder FROM members WHERE owner=? AND agent=? AND chat=?",
        arrayOf(chat.owner, chat.agent.name, chat.id)
    ).use { if (it.moveToFirst()) it.getString(0) else null }

    private fun SQLiteDatabase.assign(chat: FolderChat, folder: String?) {
        require(chat.id.isNotBlank())
        if (folder == null) execSQL("DELETE FROM members WHERE owner=? AND agent=? AND chat=?",
            arrayOf(chat.owner, chat.agent.name, chat.id))
        else execSQL("INSERT OR REPLACE INTO members VALUES(?,?,?,?)",
            arrayOf(chat.owner, chat.agent.name, chat.id, folder))
    }

    suspend fun move(chats: Set<FolderChat>, destination: String?, create: ChatFolder? = null): FolderUndo = access {
        val before = write {
            if (create != null) {
                val all = folders()
                require(all.size < 1000 && all.none { it.name.equals(create.name, true) })
                require(create.id == destination)
                insert(create, folders().size)
            }
            val old = chats.map { resolve(it) }.associateWith { membership(it) }
            old.keys.forEach { assign(it, destination) }
            old
        }
        changed()
        FolderUndo(revision.value) {
            before.forEach { (key, old) -> assign(resolve(key), old) }
            if (create != null) execSQL("DELETE FROM folders WHERE id=?", arrayOf(create.id))
        }
    }

    suspend fun save(folder: ChatFolder, original: ChatFolder? = null) = access {
        require(folder.valid())
        write {
            val all = folders()
            // A second window must not recreate a deleted folder or overwrite a more recent edit.
            require(original == all.firstOrNull { it.id == folder.id })
            require(all.none { it.id != folder.id && it.name.equals(folder.name, true) })
            if (original == null) { require(all.size < 1000); insert(folder, all.size) }
            else execSQL("UPDATE folders SET name=?,icon=?,color=? WHERE id=?",
                arrayOf<Any>(folder.name, folder.icon, folder.color, folder.id))
        }
        changed()
    }

    suspend fun order(ids: List<String>) = access {
        write {
            require(ids.size == ids.distinct().size && ids.toSet() == folders().map { it.id }.toSet())
            ids.forEachIndexed { n, id -> execSQL("UPDATE folders SET position=? WHERE id=?", arrayOf<Any>(n, id)) }
        }
        changed()
    }

    suspend fun delete(folder: ChatFolder): FolderUndo = access {
        val (index, rows) = write {
            val index = folders().indexOf(folder)
            check(index >= 0)
            val members = rawQuery("SELECT owner,agent,chat FROM members WHERE folder=?", arrayOf(folder.id)).use { c ->
                buildList { while (c.moveToNext()) add(FolderChat(c.getString(0), AgentKind.valueOf(c.getString(1)), c.getString(2))) }
            }
            execSQL("DELETE FROM folders WHERE id=?", arrayOf(folder.id))
            folders().forEachIndexed { n, f -> execSQL("UPDATE folders SET position=? WHERE id=?", arrayOf<Any>(n, f.id)) }
            index to members
        }
        changed()
        FolderUndo(revision.value) {
            execSQL("UPDATE folders SET position=position+1 WHERE position>=?", arrayOf(index))
            insert(folder, index)
            rows.forEach { assign(resolve(it), folder.id) }
        }
    }

    suspend fun undo(token: FolderUndo) = access {
        check(revision.value == token.revision)
        write { token.undo(this) }
        changed()
    }

    /** Serialize adoption with late picker results. Never infer an identity from a title or project name. */
    suspend fun adopt(from: FolderChat, to: FolderChat) = access {
        if (from == to) return@access
        val key = resolve(from)
        val next = resolve(to)
        if (key == next) return@access
        val folder = membership(key)
        if (folder != null) {
            write {
                if (key.agent == next.agent && key.owner == next.owner) {
                    execSQL("INSERT OR REPLACE INTO adopted VALUES(?,?,?,?)", arrayOf(key.owner, key.agent.name, key.id, next.id))
                }
                if (membership(next) == null) assign(next, folder)
                assign(key, null)
            }
            changed()
        }
        recent[key] = next
        if (recent.size > 256) recent.remove(recent.keys.first())
    }
}
