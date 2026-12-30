package ai.antigem.ui.reader

import ai.antigem.i18n.L
import ai.antigem.MainActivity
import ai.antigem.SafeComponentActivity
import ai.antigem.data.files.*
import ai.antigem.redirectToAlphaPreview
import ai.antigem.theme.GeminiTheme
import android.content.*
import android.net.Uri
import android.os.*
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.automirrored.outlined.Launch
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.*

class PdfActivity : SafeComponentActivity() {
    companion object {
        fun open(context: Context, uri: Uri, name: String) {
            context.startActivity(Intent(context, PdfActivity::class.java).setData(uri)
                .putExtra("name", name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private var worker by mutableStateOf<IBinder?>(null)
    private var failed by mutableStateOf(false)
    private var bound = false
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) { worker = service }
        override fun onServiceDisconnected(name: ComponentName) { failed = true; worker = null }
        override fun onNullBinding(name: ComponentName) { failed = true }
        override fun onBindingDied(name: ComponentName) { failed = true }
    }

    override fun onDestroy() {
        if (bound) unbindService(connection)
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (redirectToAlphaPreview()) return
        val uri = intent.data ?: return finish()
        val name = intent.getStringExtra("name") ?: "Document.pdf"
        bound = runCatching { bindService(Intent(this, PdfWorker::class.java), connection, Context.BIND_AUTO_CREATE) }.getOrDefault(false)
        failed = !bound
        setContent { GeminiTheme { Reader(uri, name) } }
    }

    @Composable
    private fun Reader(uri: Uri, name: String) {
        val prefs = remember { getSharedPreferences("reader_pages", MODE_PRIVATE) }
        val key = remember(uri) { java.util.UUID.nameUUIDFromBytes(uri.toString().toByteArray()).toString() }
        var file by remember { mutableStateOf<File?>(null) }
        var page by rememberSaveable { mutableIntStateOf(prefs.getInt(key, 0)) }
        var document by remember { mutableStateOf<ReaderDocument?>(null) }
        var saving by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val service = worker
        val source = file
        LaunchedEffect(uri) {
            val temp = File(cacheDir, "reader/${java.util.UUID.randomUUID()}/source.pdf")
            try {
                withContext(Dispatchers.IO) {
                    temp.parentFile!!.mkdirs()
                    checkNotNull(contentResolver.openInputStream(uri)).use { input ->
                        temp.outputStream().use { out ->
                            val buffer = ByteArray(65536)
                            var total = 0L
                            while (true) {
                                ensureActive()
                                val n = input.read(buffer)
                                if (n < 0) break
                                total += n
                                require(total <= 256L * 1024 * 1024)
                                out.write(buffer, 0, n)
                            }
                        }
                    }
                }
                file = temp
                awaitCancellation()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
            finally { withContext(NonCancellable + Dispatchers.IO) { temp.parentFile?.deleteRecursively() } }
        }
        LaunchedEffect(source, service) {
            if (source == null || service == null || failed) return@LaunchedEffect
            try {
                val first = service.page(source, page)
                page = first.index
                document = ReaderDocument(service, source, first)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
        }
        LaunchedEffect(document) {
            if (document == null) return@LaunchedEffect
            if (!prefs.contains(key) && prefs.all.size >= 100) {
                prefs.all.keys.firstOrNull()?.let { prefs.edit().remove(it).apply() }
            }
            snapshotFlow { page }.collect { prefs.edit().putInt(key, it).apply() }
        }
        fun external() {
            FileOpener.view(this, uri, name, true)?.let { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
        }
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding()) {
                val doc = document
                if (doc == null || failed) {
                    ReaderHeader(name, { finish() }, ::external)
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        if (failed) Text(L.capture.pdfFailed, Modifier.padding(24.dp))
                        else CircularProgressIndicator()
                    }
                } else {
                    PdfReader(doc, name, page, { page = it }, { finish() }, ::external, saving) { index, area ->
                        if (!saving) scope.launch {
                            saving = true
                            try {
                                val item = withContext(Dispatchers.IO) { export(doc.service, doc.source, area, index + 1) }
                                if (!IncomingShare.offerIfFree(listOf(item))) {
                                    Toast.makeText(this@PdfActivity, L.capture.pendingShare, Toast.LENGTH_LONG).show()
                                    return@launch
                                }
                                startActivity(Intent(this@PdfActivity, MainActivity::class.java))
                                finish()
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { Toast.makeText(this@PdfActivity, L.capture.savePageFailed, Toast.LENGTH_LONG).show() }
                            finally { saving = false }
                        }
                    }
                }
            }
        }
    }

    private suspend fun export(renderer: IBinder, source: File, crop: Rect, number: Int): IncomingItem {
        val dir = File(cacheDir, "page-shares").apply { mkdirs() }
        CacheJanitor.trim(dir, 32L * 1024 * 1024)
        val f = File.createTempFile("page-$number-", ".png", dir)
        // Re-render the selected PDF region at the page pixel budget, without upscaling the preview.
        try { renderer.page(source, number - 1, crop = crop, export = f) }
        catch (e: Exception) { f.delete(); throw e }
        return IncomingItem(FileProvider.getUriForFile(this, "$packageName.fileprovider", f), f.name, "image/png", f.length())
    }
}

@Composable
internal fun ReaderHeader(name: String, close: () -> Unit, external: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = close) { Icon(Icons.Outlined.Close, L.capture.closePdf) }
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
        IconButton(onClick = external) { Icon(Icons.AutoMirrored.Outlined.Launch, L.capture.openExternal) }
    }
}
