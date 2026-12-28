package ai.antigem.data.jarvis

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import ai.antigem.MainActivity
import ai.antigem.R
import ai.antigem.data.voice.AgyVoiceCall
import ai.antigem.data.voice.VoiceCallLauncher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import ai.antigem.i18n.L

internal enum class JarvisTalkRoute { CALL_ACTIVE, OPEN_APP, SETTINGS, LISTEN_IN_APP, TALK_OUTSIDE }

/** A restored pet can be running before MainActivity has loaded the Jarvis preferences. */
internal fun jarvisTalkRoute(
    callActive: Boolean, attached: Boolean, voiceEnabled: Boolean, hasMic: Boolean, inApp: Boolean
): JarvisTalkRoute = when {
    callActive -> JarvisTalkRoute.CALL_ACTIVE
    !attached -> JarvisTalkRoute.OPEN_APP
    !voiceEnabled -> JarvisTalkRoute.SETTINGS
    // In the app, startListening supplies the actionable microphone permission notice.
    inApp -> JarvisTalkRoute.LISTEN_IN_APP
    !hasMic -> JarvisTalkRoute.OPEN_APP
    else -> JarvisTalkRoute.TALK_OUTSIDE
}

/**
 * Talking to Jarvis from the Quick Settings tile, app shortcut, floating orb or pet. [talkOutside] starts
 * the microphone service while [JarvisTalkActivity] or an overlay is visible. The service stops again
 * once Jarvis has been idle a while, unless hands-free is on. When Jarvis then wants
 * to show something in the app (a chat, the IDE, settings), AntiGem comes to the front.
 */
object JarvisLauncher {
    private const val TAG = "JarvisLauncher"
    /** The tile's and the shortcut's intent action for [JarvisTalkActivity]. */
    const val ACTION_TALK = "ai.antigem.jarvis.LAUNCH_TALK"
    private const val SHORTCUT_ID = "jarvis_talk"
    /** Idle this long after a talk from outside, the microphone service stops again (hands-free off). */
    private const val SERVICE_IDLE_MS = 10_000L
    /** How long after Jarvis was used from outside a request to show something in the app still brings it forward. */
    private const val RECENT_USE_MS = 120_000L
    /** While Jarvis is still busy with something asked from outside, this long. */
    private const val BUSY_USE_MS = 15 * 60_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var observing = false
    /** A talk from outside started the microphone service (hands-free was off): it stops it again when Jarvis is idle. */
    private var startedService = false
    @Volatile private var lastUse = 0L

    /** Jarvis was used from outside the app just now (a tap, a long-press, a notice). */
    fun noteUse() {
        lastUse = SystemClock.elapsedRealtime()
    }

    /** Starts following Jarvis (once; after [JarvisController.attach]). Main thread. */
    fun attach(context: Context) {
        if (observing || !JarvisController.isAttached) return
        val a = context.applicationContext
        observing = true

        // the microphone service a talk from outside started stops again once Jarvis has been idle a while
        scope.launch {
            JarvisController.phase.collectLatest { p ->
                if (p != JarvisController.Phase.IDLE && p != JarvisController.Phase.OFF) return@collectLatest
                delay(SERVICE_IDLE_MS)
                if (startedService && !JarvisPreferences.handsFree.value && !JarvisController.panelOpen.value) {
                    startedService = false
                    JarvisService.stop()
                }
            }
        }

        // Jarvis wants to show something in the app (a chat, the IDE, settings): bring AntiGem to the front
        scope.launch {
            combine(JarvisController.settingsRequest, JarvisController.vm.requestedViewMode) { s, m -> s != null || m != null }
                .collect { wanted -> if (wanted && usedFromOutside()) openApp(a) }
        }

        // "Jarvis" in the long-press menu of the app icon while Jarvis (with its voice) is on
        scope.launch {
            combine(JarvisPreferences.enabled.state, JarvisPreferences.voiceAssistant.state) { e, v -> e && v }
                .distinctUntilChanged()
                .collect { on ->
                    runCatching {
                        if (on) ShortcutManagerCompat.pushDynamicShortcut(a, shortcut(a))
                        else ShortcutManagerCompat.removeDynamicShortcuts(a, listOf(SHORTCUT_ID))
                    }.onFailure { Log.w(TAG, "shortcut: ${it.message}") }
                }
        }
    }

    private fun usedFromOutside(): Boolean {
        if (VoiceCallLauncher.appVisible.value || lastUse == 0L) return false
        val since = SystemClock.elapsedRealtime() - lastUse
        val p = JarvisController.phase.value
        val busy = p == JarvisController.Phase.LISTENING || p == JarvisController.Phase.THINKING || p == JarvisController.Phase.SPEAKING
        return since < RECENT_USE_MS || (busy && since < BUSY_USE_MS) ||
            JarvisController.panelOpen.value || JarvisController.quickSettingsOpen.value
    }

    /** [inApp] resumes a signed talk request once MainActivity is in front. Recheck after that handoff. */
    fun launch(context: Context, inApp: Boolean = false) {
        if (!readyForService(context, inApp)) return
        attach(context)
        talkOutside(context.applicationContext)
    }

    /** A call can start while Android is bringing up the one-shot microphone service. */
    internal fun acceptServiceTalk(context: Context): Boolean {
        if (readyForService(context, inApp = false)) return true
        startedService = false
        return false
    }

    /** Handle setup and foreground requests here. Only a ready background talk needs the service. */
    private fun readyForService(context: Context, inApp: Boolean): Boolean {
        val attached = JarvisController.isAttached
        if (inApp && !attached) return false
        if (attached && !JarvisController.userPresent()) {
            Toast.makeText(context, L.homescreen.scriptControls.unlockThePhoneFirst, Toast.LENGTH_LONG).show()
            return false
        }
        val route = jarvisTalkRoute(
            callActive = AgyVoiceCall.state.value.active,
            attached = attached,
            voiceEnabled = JarvisPreferences.enabled.value && JarvisPreferences.voiceAssistant.value,
            hasMic = attached && JarvisController.hasMic(),
            inApp = inApp
        )
        when (route) {
            JarvisTalkRoute.CALL_ACTIVE ->
                Toast.makeText(context, L.jarvis.launcher.callActive, Toast.LENGTH_LONG).show()
            JarvisTalkRoute.OPEN_APP ->
                openApp(context, Intent().putExtra(JarvisTileService.EXTRA_TALK, true))
            JarvisTalkRoute.SETTINGS -> {
                JarvisController.vm.requestSettingsSection("JARVIS")
                if (!inApp) openApp(context)
            }
            JarvisTalkRoute.LISTEN_IN_APP -> JarvisController.startListening()
            JarvisTalkRoute.TALK_OUTSIDE -> return true
        }
        return false
    }

    private fun talkOutside(a: Context) {
        noteUse()
        if (JarvisService.isRunning) {
            JarvisController.onMicPressed()
            return
        }
        val started = runCatching { JarvisService.talk(a) }
        if (started.isFailure) {
            Log.w(TAG, "talk: ${started.exceptionOrNull()?.message}")
            reportTalkFailure(L.jarvis.launcher.microphoneRefused)
            return
        }
        startedService = true
        // the service says nothing when Android refuses it: check that it came up
        scope.launch {
            delay(2500)
            if (startedService && !JarvisService.isRunning) {
                startedService = false
                reportTalkFailure(L.jarvis.launcher.microphoneRefused)
            }
        }
    }

    /** A pet or shortcut works even when the user has turned off the floating Jarvis notices. */
    internal fun reportTalkFailure(message: String) {
        JarvisController.showProblem(message)
        scope.launch {
            if (VoiceCallLauncher.appVisible.value) return@launch
            val context = JarvisController.app
            val floating = JarvisPreferences.floating.value && !JarvisPreferences.floatingHidden.value &&
                !AgyVoiceCall.state.value.active && runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)
            if (!floating) Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    fun openApp(context: Context, extras: Intent? = null) {
        JarvisController.panelOpen.value = false
        JarvisController.quickSettingsOpen.value = false
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        extras?.extras?.let { intent.putExtras(it) }
        runCatching {
            if (intent.getBooleanExtra(JarvisTileService.EXTRA_TALK, false)) {
                ai.antigem.data.security.AppIntentKey.sign(context, intent, ai.antigem.data.security.AppIntentKey.JARVIS_TALK)
            }
            context.startActivity(intent)
        }.onFailure {
            Log.w(TAG, "open app: ${it.message}")
            Toast.makeText(context, L.jarvis.launcher.openFailed, Toast.LENGTH_LONG).show()
        }
    }

    private fun shortcut(context: Context): ShortcutInfoCompat =
        ShortcutInfoCompat.Builder(context, SHORTCUT_ID)
            .setShortLabel("Jarvis")
            .setLongLabel(L.jarvis.launcher.talkToJarvis)
            .setIcon(ai.antigem.data.homescreen.ShortcutIcons.icon(context, SHORTCUT_ID) ?: IconCompat.createWithResource(context, R.drawable.ic_shortcut_jarvis))
            .setIntent(Intent(context, JarvisTalkActivity::class.java).setAction(ACTION_TALK))
            .build()

    /** Asks the launcher to put the Jarvis shortcut on the home screen. False when it can't. */
    fun pinShortcut(context: Context): Boolean = runCatching {
        val info = shortcut(context)
        // already there (added again with another icon): launchers often ignore a second request, so update it too
        if (ShortcutManagerCompat.getShortcuts(context, ShortcutManagerCompat.FLAG_MATCH_PINNED).any { it.id == SHORTCUT_ID }) {
            ShortcutManagerCompat.updateShortcuts(context, listOf(info))
        }
        ShortcutManagerCompat.isRequestPinShortcutSupported(context) &&
            ShortcutManagerCompat.requestPinShortcut(context, info, null)
    }.getOrDefault(false)

    /** "Add to home screen": the icon dialog first, then [pinShortcut]; [onFail] when the launcher can't add it. */
    fun askPin(context: Context, onFail: (Context) -> Unit) {
        ai.antigem.data.homescreen.ShortcutIconPicker.ask(
            context,
            ai.antigem.data.homescreen.ShortcutIconPicker.Request(
                SHORTCUT_ID, "Jarvis", { IconCompat.createWithResource(it, R.drawable.ic_shortcut_jarvis) }
            ) { c -> if (!pinShortcut(c)) onFail(c) }
        )
    }
}
