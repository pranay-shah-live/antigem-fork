package ai.antigem.ui.settings

import ai.antigem.i18n.L
import ai.antigem.theme.AppTheme
import ai.antigem.theme.ChatWallpaper
import ai.antigem.theme.EtaSurface
import ai.antigem.theme.LocalChatScheme
import ai.antigem.theme.LocalUiSurfaceConfig
import ai.antigem.theme.chatWallpaper
import ai.antigem.theme.chatWallpaperMinimumFade
import ai.antigem.theme.themeCardWallpaper
import ai.antigem.ui.components.ComposerPreview
import ai.antigem.ui.components.LocalChatPage
import ai.antigem.ui.components.capturePage
import ai.antigem.ui.components.rememberFilePickerLauncher
import ai.antigem.ui.components.rememberPane
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.search.LocalSettingsSearchNav
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchableSetting
import ai.antigem.ui.settings.search.searchDependency
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
internal fun ChatWallpaperPage() {
    val context = LocalContext.current.applicationContext
    val pick = rememberFilePickerLauncher(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) ChatWallpaper.setPicture(uri) {
            Toast.makeText(context, L.settings.chatWallpaper.couldNotOpen, Toast.LENGTH_SHORT).show()
        }
    }
    val ready = LocalSettingsReady.current
    val dark = LocalChatScheme.current.theme.dark
    val state = rememberLazyListState()
    // Only the gallery needs the legacy palettes. Keep controls and the lazy list mounted
    // during the first background load, and show a warm catalog even during the slide.
    val catalog by produceState(ChatWallpaper.loadedScenes, ready) {
        if (ready && value == null) value = withContext(Dispatchers.Default) { ChatWallpaper.scenes }
    }
    val scenes = catalog.orEmpty()
    val selection = ChatWallpaper.selection
    val picture = selection == ChatWallpaper.PICTURE
    val saving = ChatWallpaper.saving
    val nav = LocalSettingsSearchNav.current
    val target = nav?.target
    searchDependency(!picture, "settings.chatWallpaper.choosePicture",
        L.settings.chatWallpaper.choosePicture) { it == "settings.chatWallpaper.soften" }
    searchDependency(!ChatWallpaper.hasPicture, "settings.chatWallpaper.choosePicture",
        L.settings.chatWallpaper.choosePicture) { it == "settings.chatWallpaper.picture" }

    val scale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = when {
            maxWidth < 320.dp || scale >= 1.6f -> 1
            maxWidth >= 600.dp && scale < 1.3f -> 3
            else -> 2
        }
        val rows = remember(scenes, dark, columns) { scenes.sortedBy { it.dark != dark }.chunked(columns) }
        if (ready && catalog != null && nav != null && target != null) LaunchedEffect(target, rows) {
            val index = when (target.row) {
                "settings.alpha.preview", "settings.chatWallpaper.fade", "settings.chatWallpaper.soften" -> 0
                else -> {
                    val row = rows.indexOfFirst { group -> group.any { target.matches(it.name, null) } }
                    if (row >= 0) row + 2 else 1
                }
            }
            state.scrollToItem(index)
        }
        SettingsList(Modifier.selectableGroup(), state) {
            item("preview") {
                WallpaperAdjustments(selection, dark, catalog != null)
                Spacer(Modifier.height(SettingsGap))
            }
            item("background") {
                SettingsCardRow(0, rows.size + 1) {
                    SearchableSetting(SettingsSection.CHAT_WALLPAPER, L.settings.chatWallpaper.background,
                        keywords = "wallpaper built-in scenes") {
                        SettingsGroupLabel(L.settings.chatWallpaper.background)
                    }
                    SearchableSetting(SettingsSection.CHAT_WALLPAPER, L.settings.chatWallpaper.none,
                        keywords = "remove wallpaper plain background") {
                        CheckedSetting(L.settings.chatWallpaper.none, selection == ChatWallpaper.NONE, enabled = !saving) {
                            ChatWallpaper.select(ChatWallpaper.NONE)
                        }
                    }
                    SettingsRule()
                    SearchableSetting(SettingsSection.CHAT_WALLPAPER, L.settings.chatWallpaper.automatic,
                        keywords = "wallpaper automatic") {
                        CheckedSetting(L.settings.chatWallpaper.automatic, selection == ChatWallpaper.AUTOMATIC,
                            enabled = !saving) { ChatWallpaper.select(ChatWallpaper.AUTOMATIC) }
                    }
                    if (ChatWallpaper.hasPicture) {
                        SettingsRule()
                        SearchableSetting(SettingsSection.CHAT_WALLPAPER, L.settings.chatWallpaper.picture,
                            keywords = "wallpaper saved photo") {
                            CheckedSetting(L.settings.chatWallpaper.picture, picture, enabled = !saving) {
                                ChatWallpaper.select(ChatWallpaper.PICTURE)
                            }
                        }
                    }
                    SettingsRule()
                    SearchableSetting(SettingsSection.CHAT_WALLPAPER, L.settings.chatWallpaper.choosePicture,
                        keywords = "wallpaper change image photo gallery") {
                        TextButton(
                            onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            enabled = !saving, modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (saving) L.common.loading else L.settings.chatWallpaper.choosePicture)
                        }
                    }
                }
            }
            itemsIndexed(rows, key = { _, row -> row.first().id }, contentType = { _, _ -> "scenes" }) { index, row ->
                SettingsCardRow(index + 1, rows.size + 1) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
                        row.forEach { scene ->
                            WallpaperChoice(scene, selection == scene.id, !saving, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WallpaperAdjustments(selection: String, dark: Boolean, hasCatalog: Boolean) {
    val picture = selection == ChatWallpaper.PICTURE
    val available = hasCatalog || picture || selection == ChatWallpaper.NONE
    val scene = if (available) ChatWallpaper.scene(dark) else null
    val name = when (selection) {
        ChatWallpaper.AUTOMATIC -> listOfNotNull(L.settings.chatWallpaper.automatic, scene?.name).joinToString(" · ")
        ChatWallpaper.PICTURE -> L.settings.chatWallpaper.picture
        ChatWallpaper.NONE -> L.settings.chatWallpaper.none
        else -> scene?.name ?: if (hasCatalog) L.settings.chatWallpaper.none else L.common.loading
    }
    val saved = if (picture) ChatWallpaper.fade else ChatWallpaper.artFade
    var fade by remember(selection, saved) { mutableFloatStateOf(saved) }
    val minimum = if (available) chatWallpaperMinimumFade() else 0f
    val effective = L.settings.chatWallpaper.fadeValue((maxOf(minimum, fade) * 100).roundToInt())
    val description = if (!available || selection == ChatWallpaper.NONE) name else "$name · $effective"
    SettingsCardRow {
        SearchableSetting(SettingsSection.CHAT_WALLPAPER, L.settings.alpha.preview, keywords = "wallpaper glass") {
            Column(Modifier.clearAndSetSemantics { contentDescription = "${L.settings.alpha.preview}. $description" }) {
                SettingsGroupLabel(L.settings.alpha.preview)
                WallpaperPreview(fade, available)
            }
        }
        SearchableSetting(SettingsSection.CHAT_WALLPAPER, L.settings.chatWallpaper.fade,
            keywords = "wallpaper dim opacity brightness contrast") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                SettingsSlider(L.settings.chatWallpaper.fade, fade, 0f..0.95f, 18,
                    { L.settings.shell.percent((it * 100).roundToInt()) }, { fade = it },
                    onFinished = { ChatWallpaper.changeFade(fade) }, adjustment = .05f, numericButtons = true)
                if (minimum > fade + .001f) Text(
                    L.settings.chatWallpaper.atLeastValueHere((minimum * 100).roundToInt()),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (picture) {
            SettingsRule()
            SearchableSetting(SettingsSection.CHAT_WALLPAPER, L.settings.chatWallpaper.soften,
                hint = L.settings.chatWallpaper.softenHint, keywords = "wallpaper photo blur") {
                SettingsSwitch(L.settings.chatWallpaper.soften, ChatWallpaper.soften,
                    ChatWallpaper::changeSoften, enabled = !ChatWallpaper.saving)
            }
        }
    }
}

@Composable
private fun WallpaperChoice(scene: AppTheme, selected: Boolean, enabled: Boolean, modifier: Modifier) {
    val shape = RoundedCornerShape(16.dp)
    val colors = MaterialTheme.colorScheme
    Column(modifier.wallpaperTarget(scene.id).clip(shape).settingsFocusRing()
        .selectable(selected, enabled = enabled, role = Role.RadioButton) { ChatWallpaper.select(scene.id) }
        .padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val outline = if (selected) Modifier.border(3.dp, colors.primary, shape) else Modifier
        Spacer(Modifier.fillMaxWidth().height(104.dp).then(outline).padding(4.dp)
            .clip(RoundedCornerShape(12.dp)).themeCardWallpaper(scene, LocalSettingsReady.current))
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            // Reserve the checkmark so selecting a scene never rewraps its label.
            Icon(Icons.Filled.Check, null, Modifier.size(18.dp), tint = colors.primary.copy(alpha = if (selected) 1f else 0f))
            Text(scene.name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge,
                color = if (selected) colors.primary else colors.onSurface)
        }
    }
}

@Composable
private fun Modifier.wallpaperTarget(id: String): Modifier = when (id) {
    "starry_night" -> searchableSetting(SettingsSection.CHAT_WALLPAPER, L.theme.appTheme.starryNight)
    "nebula" -> searchableSetting(SettingsSection.CHAT_WALLPAPER, L.theme.appTheme.nebula)
    "moonlit_lake" -> searchableSetting(SettingsSection.CHAT_WALLPAPER, L.theme.appTheme.moonlitLake)
    "ocean_dusk" -> searchableSetting(SettingsSection.CHAT_WALLPAPER, L.theme.appTheme.oceanDusk)
    "firefly_forest" -> searchableSetting(SettingsSection.CHAT_WALLPAPER, L.theme.appTheme.fireflyForest)
    "dune_night" -> searchableSetting(SettingsSection.CHAT_WALLPAPER, L.theme.appTheme.duneNight)
    "neon_skyline" -> searchableSetting(SettingsSection.CHAT_WALLPAPER, L.theme.appTheme.neonSkyline)
    "deep_sea" -> searchableSetting(SettingsSection.CHAT_WALLPAPER, L.theme.appTheme.deepSea)
    "ember_peaks" -> searchableSetting(SettingsSection.CHAT_WALLPAPER, L.theme.appTheme.emberPeaks)
    "winter_night" -> searchableSetting(SettingsSection.CHAT_WALLPAPER, L.theme.appTheme.winterNight)
    "twilight_peaks" -> searchableSetting(SettingsSection.CHAT_WALLPAPER, L.theme.appTheme.twilightPeaks)
    "mountain_mist" -> searchableSetting(SettingsSection.CHAT_WALLPAPER, L.theme.appTheme.mountainMist)
    "sunny_sky" -> searchableSetting(SettingsSection.CHAT_WALLPAPER, L.theme.appTheme.sunnySky)
    "green_meadow" -> searchableSetting(SettingsSection.CHAT_WALLPAPER, L.theme.appTheme.greenMeadow)
    "seaside" -> searchableSetting(SettingsSection.CHAT_WALLPAPER, L.theme.appTheme.seaside)
    "desert_dawn" -> searchableSetting(SettingsSection.CHAT_WALLPAPER, L.theme.appTheme.desertDawn)
    "lavender_fields" -> searchableSetting(SettingsSection.CHAT_WALLPAPER, L.theme.appTheme.lavenderFields)
    "autumn_leaves" -> searchableSetting(SettingsSection.CHAT_WALLPAPER, L.theme.appTheme.autumnLeaves)
    else -> this
}

/** Sample only this bounded wallpaper layer, never the real conversation or the Settings list. */
@Composable
private fun WallpaperPreview(fade: Float, available: Boolean) {
    val scheme = LocalChatScheme.current
    val colors = scheme.material
    val page = if (available && LocalSettingsReady.current && LocalUiSurfaceConfig.current.live)
        rememberPane(colors.surface) else null
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(12.dp))) {
        val backdrop = if (available) Modifier.chatWallpaper(previewFade = fade) else Modifier.background(colors.surface)
        Spacer(Modifier.matchParentSize().capturePage(page).then(backdrop))
        // Match the window's chat proportions. Allow the prompt and composer to grow together
        // at large font scales instead of pinning them to overlapping coordinates.
        val density = LocalDensity.current
        val width = LocalWindowInfo.current.containerSize.width.coerceAtLeast(1)
        val scale = (constraints.maxWidth.toFloat() / width).coerceIn(.72f, 1f)
        EtaSurface(scheme) {
            CompositionLocalProvider(
                LocalChatPage provides page,
                LocalDensity provides Density(density.density * scale, density.fontScale)
            ) {
                Column(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    Text(L.chat.screen.whatAreWeBuilding, Modifier.padding(horizontal = 24.dp),
                        fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-.55).sp,
                        fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, color = colors.onSurface)
                    ComposerPreview()
                }
            }
        }
    }
}
