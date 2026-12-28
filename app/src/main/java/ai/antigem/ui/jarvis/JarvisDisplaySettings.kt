package ai.antigem.ui.jarvis

import ai.antigem.data.jarvis.JarvisController.Phase
import ai.antigem.data.jarvis.JarvisPreferences as P
import ai.antigem.i18n.L
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.LocalSettingsPresented
import ai.antigem.ui.settings.LocalSettingsReady
import ai.antigem.ui.settings.homeValue
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.search.SearchableSetting
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ai.antigem.data.jarvis.JarvisAvatar
import ai.antigem.ui.components.AppDropdownMenu
import ai.antigem.ui.components.rememberFilePickerLauncher
import ai.antigem.ui.settings.search.searchDependency
import ai.antigem.ui.settings.search.searchableSetting
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** A listening frame and, on the display pages, the separate resting orb. No real capture or actions. */
@Composable
internal fun ScreenPreview(sendHint: String? = null, pauseFraction: Float? = null) {
    val fullscreen = P.orbStyle.state.homeValue() == "fullscreen"
    val style = if (fullscreen) L.jarvis.settings.fullScreen else L.jarvis.settings.floatingCard
    val status = P.showActivity.state.homeValue()
    // FullScreenJarvis keeps the transcript visible in quiet mode even while listening.
    val transcript = P.showTranscript.state.homeValue() || (fullscreen && P.quietMode.state.homeValue())
    val size = if (sendHint == null) P.orbSize.state.homeValue() else null
    val idle = when (size) {
        null -> null
        "tiny" -> L.jarvis.settings.tiny
        "normal" -> L.jarvis.settings.normal
        "hidden" -> L.jarvis.settings.hidden
        else -> L.jarvis.settings.small
    }
    val description = listOfNotNull(
        if (status) L.jarvis.overlay.listening else null,
        if (transcript) L.settings.assistants.speech else null,
        sendHint, idle?.let { "${L.jarvis.settings.orbWhileIdle} · $it" }
    ).joinToString(" · ")
    SettingsPreview(description, label = "${L.settings.alpha.preview} · $style") {
        val phase = Phase.LISTENING
        val accent = accentOf(phase)
        val bounds = if (fullscreen) Modifier.clip(RoundedCornerShape(12.dp))
            else Modifier.widthIn(max = 340.dp)
        Column(bounds.align(Alignment.CenterHorizontally).fillMaxWidth()
            .jarvisConversationSurface(fullscreen, accent).padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = if (fullscreen) Alignment.CenterHorizontally else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            JarvisRibbons(phase, Modifier.fillMaxWidth().height(if (fullscreen) 64.dp else 44.dp),
                amplitude = { .62f }, position = { 1.3f })
            if (status) Row(verticalAlignment = Alignment.CenterVertically) {
                PulseDot(accent, working = false)
                Spacer(Modifier.width(9.dp))
                Text(L.jarvis.overlay.listening, color = Color.White, fontWeight = FontWeight.SemiBold,
                    fontSize = if (fullscreen) 17.sp else 14.sp)
            }
            if (transcript) Text(L.settings.assistants.speech,
                color = Color.White.copy(alpha = if (fullscreen) 1f else .85f),
                fontSize = if (fullscreen) 19.sp else 12.5.sp,
                fontStyle = if (fullscreen) FontStyle.Normal else FontStyle.Italic,
                textAlign = if (fullscreen) TextAlign.Center else TextAlign.Start)
            if (pauseFraction != null) JarvisSendTrack(pauseFraction)
            if (sendHint != null) Text(sendHint, color = Color.White.copy(alpha = .78f),
                style = MaterialTheme.typography.bodySmall)
        }
        if (size != null) Box(Modifier.fillMaxWidth().heightIn(min = 54.dp), contentAlignment = Alignment.CenterStart) {
            SettingsActions(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text(L.jarvis.settings.orbWhileIdle, Modifier.padding(end = 12.dp), style = MaterialTheme.typography.bodyMedium)
                Box(Modifier.widthIn(min = 54.dp), contentAlignment = Alignment.Center) {
                    if (size == "hidden") Text(L.jarvis.settings.hidden, style = MaterialTheme.typography.labelLarge)
                    else IdleOrb(idleOrbSize(size), 0, false)
                }
            }
        }
    }
}

@Composable
internal fun ConversationDisplay() {
    ScreenPreview()
    SettingsCardRow {
        SearchableSetting(SettingsSection.JARVIS_CONVERSATION, L.jarvis.settings.keepTheScreenOn, hint = L.jarvis.settings.whileItsActiveWhileJarvisListens, keywords = "awake display wake lock", jarvis = "jarvis_keep_screen_on") {
            SettingsChoice(L.jarvis.settings.keepTheScreenOn, P.keepScreenOn.state.collectAsState().value,
                listOf("always" to L.jarvis.settings.whileJarvisIsOn, "active" to L.jarvis.settings.whileItsActive, "off" to L.common.never), P.keepScreenOn::set)
        }
        JarvisHint(L.jarvis.settings.whileItsActiveWhileJarvisListens)
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_CONVERSATION, L.settings.assistants.display, jarvis = "jarvis_orb_style") {
            SettingsChoice(L.settings.assistants.display, P.orbStyle.state.collectAsState().value,
                listOf("floating" to L.jarvis.settings.floatingCard, "fullscreen" to L.jarvis.settings.fullScreen), P.orbStyle::set)
        }
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_CONVERSATION, L.jarvis.settings.allowAgentWhenLocked, hint = L.jarvis.settings.agentsKeepWorkingWhenScreenLockedHint, keywords = "screen locked background") {
            SettingsSwitch(L.jarvis.settings.allowAgentWhenLocked, P.allowAgentWhenLocked.state.collectAsState().value, P.allowAgentWhenLocked::set, hint = L.jarvis.settings.agentsKeepWorkingWhenScreenLockedHint)
        }
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_CONVERSATION, L.jarvis.settings.orbWhileIdle, hint = L.jarvis.settings.dragTheOrbAnywhereItRests, keywords = "size bubble hide tiny", jarvis = "jarvis_idle_orb") {
            SettingsChoice(L.jarvis.settings.orbWhileIdle, P.orbSize.state.collectAsState().value,
                listOf("tiny" to L.jarvis.settings.tiny, "small" to L.jarvis.settings.small, "normal" to L.jarvis.settings.normal, "hidden" to L.jarvis.settings.hidden), P.orbSize::set)
        }
        JarvisHint(L.jarvis.settings.dragTheOrbAnywhereItRests)
    }
    SettingsCardRow {
        SearchableSetting(SettingsSection.JARVIS_CONVERSATION, L.jarvis.settings.vibrateWhenListeningStarts, keywords = "haptic buzz", jarvis = "jarvis_haptics") {
            SettingsSwitch(L.jarvis.settings.vibrateWhenListeningStarts, P.haptics.state.collectAsState().value, P.haptics::set)
        }
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_CONVERSATION, L.jarvis.settings.showWhatJarvisIsDoing, hint = L.jarvis.settings.aSlimStatusLineCheckingThe, keywords = "activity status line", jarvis = "jarvis_show_activity") {
            SettingsSwitch(L.jarvis.settings.showWhatJarvisIsDoing, P.showActivity.state.collectAsState().value, P.showActivity::set, hint = L.jarvis.settings.aSlimStatusLineCheckingThe)
        }
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_CONVERSATION, L.jarvis.settings.showWhatJarvisHeardAndSaid, keywords = "transcript captions subtitles", jarvis = "jarvis_show_transcript") {
            SettingsSwitch(L.jarvis.settings.showWhatJarvisHeardAndSaid, P.showTranscript.state.collectAsState().value, P.showTranscript::set)
        }
    }
}

@Composable
internal fun OutsideApp() {
    val context = LocalContext.current
    val floating by P.floating.state.collectAsState()
    var canDraw by remember { mutableStateOf(android.provider.Settings.canDrawOverlays(context)) }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    if (LocalSettingsReady.current) DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) canDraw = android.provider.Settings.canDrawOverlays(context)
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    searchDependency(canDraw, "jarvis.settings.floatOverOtherApps", L.jarvis.settings.floatOverOtherApps) {
        it == "common.allow"
    }
    val openOverlaySettings = {
        runCatching {
            context.startActivity(
                android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:${context.packageName}"))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        Unit
    }
    SettingsCardRow {
        SearchableSetting(
            SettingsSection.JARVIS_OUTSIDE, L.jarvis.settings.floatOverOtherApps, hint = L.jarvis.settings.outsideAntigemTheOrbFloatsOver,
            keywords = "overlay draw orb bubble"
        ) {
            SettingsSwitch(
                L.jarvis.settings.floatOverOtherApps,
                floating, onChange = { on ->
                    P.floating.set(on)
                    if (on) P.floatingHidden.set(false)
                    if (on && !canDraw) openOverlaySettings()
                }, hint = L.jarvis.settings.outsideAntigemTheOrbFloatsOver
            )
        }
        JarvisHint(if (canDraw) L.common.allowed else L.jarvis.settings.needsDisplayOverOtherAppsFor)
        if (!canDraw) JarvisInset {
            TextButton(onClick = openOverlaySettings, modifier = Modifier.searchableSetting(
                SettingsSection.JARVIS_OUTSIDE, L.common.allow, keywords = "overlay permission")) { Text(L.common.allow) }
        }
    }
}

@Composable
internal fun JarvisAvatarSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val on = P.avatarEnabled.state.homeValue()
    val fill = P.avatarScale.state.homeValue().coerceIn(.6f, 1f)
    val version = JarvisAvatar.version.homeValue()
    val presented = LocalSettingsPresented.current
    val ready = LocalSettingsReady.current
    // survives the activity being recreated while the system picker is open
    var pickFor by rememberSaveable { mutableStateOf<JarvisAvatar.Slot?>(null) }
    var crop by remember { mutableStateOf<Pair<JarvisAvatar.Slot, android.graphics.Bitmap>?>(null) }
    var removing by remember { mutableStateOf<JarvisAvatar.Slot?>(null) }
    var menuFor by remember { mutableStateOf<JarvisAvatar.Slot?>(null) }
    var busy by remember { mutableStateOf(false) }
    // Enabled avatars are already decoded by the shared owner. Only the disabled
    // gallery needs its own snapshot, and import can replace several files in a row.
    var saved by remember(version) { mutableStateOf<JarvisAvatar.Images?>(null) }
    val previews = if (on) JarvisAvatar.shown.homeValue() ?: saved else saved
    if (!on && ready && !busy && saved == null) LaunchedEffect(version) {
        if (!P.avatarEnabled.value) saved = JarvisAvatar.Images(JarvisAvatar.loadAll())
    }
    val loaded = ready && (on || previews != null)
    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    val picker = rememberFilePickerLauncher(ActivityResultContracts.GetContent()) { uri ->
        val slot = pickFor
        pickFor = null
        if (uri == null || slot == null) return@rememberFilePickerLauncher
        busy = true
        scope.launch {
            val bmp = JarvisAvatar.decodeSource(context, uri)
            busy = false
            if (bmp == null) toast(L.jarvis.settings.avatarCouldNotRead) else crop = slot to bmp
        }
    }
    val folderPicker = rememberFilePickerLauncher(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberFilePickerLauncher
        busy = true
        scope.launch {
            val n = JarvisAvatar.importFolder(context, uri)
            busy = false
            if (n > 0) {
                if (!P.avatarEnabled.value) P.avatarEnabled.set(true)
                toast(L.jarvis.settings.avatarImported(n))
            } else {
                toast(L.jarvis.settings.avatarNoneFound)
            }
        }
    }
    fun pick(slot: JarvisAvatar.Slot) {
        pickFor = slot
        try { picker.launch("image/*") } catch (_: Throwable) { pickFor = null; toast(L.jarvis.settings.avatarNoPicker) }
    }
    fun label(slot: JarvisAvatar.Slot) = when (slot) {
        JarvisAvatar.Slot.IDLE -> L.jarvis.settings.avatarIdle
        JarvisAvatar.Slot.LISTENING -> L.jarvis.settings.avatarListening
        JarvisAvatar.Slot.THINKING -> L.jarvis.settings.avatarThinking
        JarvisAvatar.Slot.SPEAKING -> L.jarvis.settings.avatarSpeaking
        JarvisAvatar.Slot.ATTENTION -> L.jarvis.settings.avatarAttention
        JarvisAvatar.Slot.BANNER -> L.jarvis.settings.avatarBanner
    }

    SettingsCardRow {
        SearchableSetting(
            SettingsSection.JARVIS_AVATAR, L.jarvis.settings.customAvatar, hint = L.jarvis.settings.customAvatarHint,
            keywords = "picture image photo face orb"
        ) {
            SettingsSwitch(L.jarvis.settings.customAvatar, on, { enabled ->
                if (!enabled) saved = previews
                P.avatarEnabled.set(enabled)
            }, hint = L.jarvis.settings.customAvatarHint, enabled = !busy)
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            val width = maxOf(80.dp, 72.dp * LocalDensity.current.fontScale)
            val columns = when {
                maxWidth >= width * 6 -> 6
                maxWidth >= width * 3 -> 3
                maxWidth >= width * 2 -> 2
                else -> 1
            }
            Column {
                JarvisAvatar.Slot.entries.chunked(columns).forEach { slots ->
                    Row(Modifier.fillMaxWidth()) {
                        slots.forEach { slot ->
                            val assigned = previews?.has(slot) == true
                            Box(Modifier.weight(1f).then(avatarTarget(slot))) {
                                AvatarChoice(slot, label(slot), previews?.get(slot), assigned, on, fill,
                                    enabled = loaded && !busy, horizontal = columns == 1) {
                                    if (assigned) menuFor = slot else pick(slot)
                                }
                                AppDropdownMenu(expanded = presented && assigned && menuFor == slot, onDismissRequest = { menuFor = null }) {
                                    DropdownMenuItem(text = { Text(L.common.change) }, onClick = { menuFor = null; pick(slot) })
                                    DropdownMenuItem(text = { Text(L.jarvis.settings.avatarAdjust) }, onClick = {
                                        menuFor = null
                                        busy = true
                                        scope.launch {
                                            val src = JarvisAvatar.loadSource(slot)
                                            busy = false
                                            if (src == null) toast(L.jarvis.settings.avatarCouldNotRead) else crop = slot to src
                                        }
                                    })
                                    DropdownMenuItem(text = { Text(L.common.remove) }, onClick = {
                                        menuFor = null
                                        removing = slot
                                    })
                                }
                            }
                        }
                    }
                }
            }
        }
        JarvisHint(L.jarvis.settings.avatarSlotsHint)
        if (on && loaded && previews?.has(JarvisAvatar.Slot.IDLE) != true) JarvisHint(L.jarvis.settings.avatarNoIdleHint)
        searchDependency(!on || (loaded && previews?.isEmpty != false), "jarvis.settings.customAvatar", L.jarvis.settings.customAvatar) {
            it == "jarvis.settings.avatarSize"
        }
        if (on && previews?.isEmpty == false) JarvisInset {
            SearchableSetting(SettingsSection.JARVIS_AVATAR, L.jarvis.settings.avatarSize, keywords = "avatar scale") {
                SettingsSlider(L.jarvis.settings.avatarSize, fill, 0.6f..1f, 0,
                    format = { L.settings.shell.percent((it * 100).roundToInt()) },
                    adjustment = .01f, onChange = P.avatarScale::set)
            }
        }
        TextButton(modifier = Modifier.padding(horizontal = 8.dp).searchableSetting(
            SettingsSection.JARVIS_AVATAR, L.jarvis.settings.avatarImportFolder, hint = L.jarvis.settings.avatarImportFolderHint,
            keywords = "avatar pictures images"
        ), enabled = !busy, onClick = {
            try { folderPicker.launch(null) } catch (_: Throwable) { toast(L.jarvis.settings.avatarNoPicker) }
        }) { Text(L.jarvis.settings.avatarImportFolder) }
        JarvisHint(L.jarvis.settings.avatarImportFolderHint)
    }

    if (!presented) return
    removing?.let { slot ->
        AlertDialog(onDismissRequest = { removing = null }, title = { Text(label(slot)) },
            text = { Text(L.settings.assistants.removePicture, Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = {
                removing = null
                busy = true
                scope.launch { try { JarvisAvatar.remove(slot) } finally { busy = false } }
            }) { Text(L.common.remove) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(L.common.cancel) } })
    }
    crop?.let { (slot, bmp) ->
        AvatarCropDialog(bmp, onDismiss = { crop = null }) { source, round ->
            crop = null
            busy = true
            scope.launch {
                try {
                    if (JarvisAvatar.save(slot, source, round)) {
                        if (!P.avatarEnabled.value) P.avatarEnabled.set(true)
                    } else toast(L.jarvis.settings.avatarCouldNotSave)
                } finally {
                    busy = false
                }
            }
        }
    }
}

private fun avatarTarget(slot: JarvisAvatar.Slot): Modifier = when (slot) {
    JarvisAvatar.Slot.IDLE -> Modifier.searchableSetting(SettingsSection.JARVIS_AVATAR, L.jarvis.settings.avatarIdle)
    JarvisAvatar.Slot.LISTENING -> Modifier.searchableSetting(SettingsSection.JARVIS_AVATAR, L.jarvis.settings.avatarListening)
    JarvisAvatar.Slot.THINKING -> Modifier.searchableSetting(SettingsSection.JARVIS_AVATAR, L.jarvis.settings.avatarThinking)
    JarvisAvatar.Slot.SPEAKING -> Modifier.searchableSetting(SettingsSection.JARVIS_AVATAR, L.jarvis.settings.avatarSpeaking)
    JarvisAvatar.Slot.ATTENTION -> Modifier.searchableSetting(SettingsSection.JARVIS_AVATAR, L.jarvis.settings.avatarAttention)
    JarvisAvatar.Slot.BANNER -> Modifier.searchableSetting(SettingsSection.JARVIS_AVATAR, L.jarvis.settings.avatarBanner)
}

@Composable
private fun AvatarChoice(
    slot: JarvisAvatar.Slot, label: String, image: ImageBitmap?, assigned: Boolean, on: Boolean,
    fill: Float, enabled: Boolean, horizontal: Boolean, click: () -> Unit
) {
    val size = 52.dp
    val choice = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).settingsFocusRing()
        .clickable(enabled, role = Role.Button, onClickLabel = if (assigned) L.common.edit else L.common.add, onClick = click)
        .padding(4.dp)
    val artwork: @Composable () -> Unit = {
        if (!on) {
            Box(Modifier.size(size).clip(CircleShape).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                contentAlignment = Alignment.Center) {
                if (image != null && assigned) androidx.compose.foundation.Image(image, null, Modifier.fillMaxSize())
                else Icon(Icons.Outlined.Add, null)
            }
        } else Box(Modifier.size(size)) {
            // The enabled grid doubles as the size preview. Empty slots show their actual fallback.
            Box(Modifier.fillMaxSize().alpha(if (assigned) 1f else .65f)) {
                when (slot) {
                    JarvisAvatar.Slot.IDLE -> IdleOrb(size, 0, false)
                    JarvisAvatar.Slot.ATTENTION -> IdleOrb(size, 0, true)
                    JarvisAvatar.Slot.BANNER -> JarvisBotBadge(size)
                    else -> {
                        val phase = when (slot) {
                            JarvisAvatar.Slot.SPEAKING -> Phase.SPEAKING
                            JarvisAvatar.Slot.LISTENING -> Phase.LISTENING
                            else -> Phase.THINKING
                        }
                        Canvas(Modifier.fillMaxSize()) { drawActiveOrb(phase, image, fill, smooth = .35f) }
                    }
                }
            }
            if (!assigned) Icon(Icons.Outlined.Add, null, Modifier.align(Alignment.BottomEnd)
                .size(18.dp).background(settingsCardColor(), CircleShape))
        }
    }
    if (horizontal) Row(choice, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        artwork()
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    } else Column(choice, horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        artwork()
        Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
