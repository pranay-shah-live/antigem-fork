package ai.antigem.ui.homescreen

import ai.antigem.i18n.L
import ai.antigem.MainActivity
import ai.antigem.SafeComponentActivity
import ai.antigem.data.audio.VoiceNotes
import ai.antigem.data.automation.AutomationAccessibilityService
import ai.antigem.data.files.IncomingItem
import ai.antigem.data.files.IncomingShare
import ai.antigem.data.homescreen.HomeLinks
import ai.antigem.redirectToAlphaPreview
import ai.antigem.theme.GeminiTheme
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

private const val PREFS = "quick-capture"
private val actions get() = linkedMapOf("menu" to L.capture.quickActions, "screen" to L.capture.screenAsk,
    "presets" to L.capture.presetList, "voice" to L.capture.voiceNotes, "new" to L.capture.newChat, "apps" to L.capture.miniApps)
private fun defaultAction(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    .getString("tile", "menu")?.takeIf { it in actions } ?: "menu"

class CaptureTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            label = actions[defaultAction(this@CaptureTile)]
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }
    @Suppress("DEPRECATION")
    override fun onClick() {
        super.onClick()
        val launch = {
            val i = QuickCapture.intent(this, defaultAction(this))
            if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 4930, i,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            else startActivityAndCollapse(i)
        }
        if (isLocked) unlockAndRun { launch() } else launch()
    }
}

/** Explicit internal activity only. Never accept capture instructions from external deep links. */
class QuickCapture : SafeComponentActivity() {
    companion object {
        val hidingOverlay = MutableStateFlow(false)
        fun intent(context: Context, action: String = "menu") =
            Intent(context, QuickCapture::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    private var capturing by mutableStateOf(false)
    private var started = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (redirectToAlphaPreview()) return
        if (savedInstanceState != null && intent.action == "screen") { finish(); return }
        setContent {
            if (intent.action == "menu" && !capturing) GeminiTheme {
                var selected by remember { mutableStateOf(defaultAction(this)) }
                AlertDialog(onDismissRequest = { finish() }, title = { Text(L.capture.quickActions) },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            actions.filterKeys { it != "menu" }.forEach { (id, label) ->
                                FilledTonalButton({ runAction(id) }, Modifier.fillMaxWidth()) { Text(label) }
                            }
                            HorizontalDivider(Modifier.padding(vertical = 8.dp))
                            Text(L.capture.tileOpens)
                            actions.forEach { (id, label) ->
                                FilterChip(selected == id, {
                                    selected = id
                                    getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("tile", id).apply()
                                }, { Text(label) })
                            }
                        }
                    }, confirmButton = { TextButton({ finish() }) { Text(L.common.done) } })
            }
        }
    }
    override fun onPostResume() {
        super.onPostResume()
        if (started) return
        started = true
        intent.action?.takeIf { it != "menu" }?.let(::runAction)
    }

    private fun runAction(action: String) {
        if (capturing || (getSystemService(KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked) return finish()
        when (action) {
            "voice" -> { VoiceNotes.library.value = true; startActivity(Intent(this, MainActivity::class.java)) }
            "presets" -> {
                ai.antigem.ui.chat.ChatPresets.request.value = ai.antigem.ui.chat.PresetRequest()
                startActivity(Intent(this, MainActivity::class.java))
            }
            "new" -> startActivity(HomeLinks.intent(this, HomeLinks.Target.NewChat(null)))
            "apps" -> startActivity(HomeLinks.intent(this, HomeLinks.Target.MiniApps))
            "screen" -> { capture(); return }
        }
        finish()
    }

    private fun capture() {
        val svc = AutomationAccessibilityService.instance
        if (Build.VERSION.SDK_INT < 30 || svc == null) {
            Toast.makeText(this, L.capture.screenFallback, Toast.LENGTH_LONG).show()
            finish()
            return
        }
        if (!hidingOverlay.compareAndSet(false, true)) return finish()
        capturing = true
        lifecycleScope.launch {
            try {
                delay(500)
                if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
                    (getSystemService(KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked) return@launch
                val image = withTimeout(3500) { svc.screenshot(maxPixels = 9_000_000L).getOrThrow() }
                val item = try {
                    withContext(Dispatchers.IO) {
                        val dir = File(cacheDir, "screen-shares").apply { mkdirs() }
                        ai.antigem.data.files.CacheJanitor.trim(dir, 32L * 1024 * 1024)
                        dir.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 3600000 }?.forEach { it.delete() }
                        val f = File.createTempFile("Screenshot-", ".png", dir)
                        f.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                        IncomingItem(FileProvider.getUriForFile(this@QuickCapture, "$packageName.fileprovider", f), f.name, "image/png", f.length())
                    }
                } finally { image.recycle() }
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    check(IncomingShare.offerIfFree(listOf(item)))
                    startActivity(Intent(this@QuickCapture, MainActivity::class.java))
                }
            } catch (_: Exception) {
                Toast.makeText(this@QuickCapture, L.capture.screenUnavailable, Toast.LENGTH_LONG).show()
            } finally {
                hidingOverlay.value = false
                finish()
            }
        }
    }
}
