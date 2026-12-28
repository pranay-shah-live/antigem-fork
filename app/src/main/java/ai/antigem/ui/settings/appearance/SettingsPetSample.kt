package ai.antigem.ui.settings.appearance

import ai.antigem.i18n.L
import ai.antigem.ui.components.PetPreview
import ai.antigem.ui.components.PetPreviewController
import ai.antigem.ui.components.rememberPetPreviewController
import ai.antigem.ui.components.pet.PetKind
import ai.antigem.ui.components.pet.PetLook
import ai.antigem.ui.components.pet.PetSettings
import ai.antigem.ui.components.pet.pack.PackLook
import ai.antigem.ui.components.pet.pack.PetPacks
import ai.antigem.ui.settings.LocalSettingsReady
import ai.antigem.ui.settings.home.SettingsHomeIcons
import ai.antigem.ui.settings.homeValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Warm the existing pack cache off the UI thread. Never display a fallback pet as the selected pack. */
@Composable
internal fun SettingsPetSample(
    kind: PetKind, look: PetLook, modifier: Modifier = Modifier, zoom: Float,
    packId: String?, packLook: PackLook, workAnim: Int, live: Boolean,
    settings: PetSettings? = null,
    stageMaxZoom: Float? = null, stageMaxLook: Float = packLook.size,
    attempt: Any = Unit, onReady: (suspend (PetPreviewController) -> Unit)? = null
) {
    var placed by remember { mutableStateOf(false) }
    val active = placed && LocalSettingsReady.current
    Box(modifier.onGloballyPositioned { placed = !it.boundsInWindow().isEmpty }, contentAlignment = Alignment.Center) {
        if (kind == PetKind.PACK) {
            val version = PetPacks.version.homeValue()
            var loaded by remember(packId, version) { mutableStateOf<Boolean?>(null) }
            if (active && loaded == null) LaunchedEffect(packId, version) {
                loaded = withContext(Dispatchers.IO) { packId != null && PetPacks.load(packId) != null }
            }
            if (loaded != true) {
                // Reserve the real canvas, not the width of a translated loading message.
                val pack = if (loaded == false) PetPacks.packs.homeValue().firstOrNull { it.id == packId } else null
                if (loaded == false && pack == null && PetPacks.listed.homeValue()) {
                    Text(L.pets.packs.missing)
                } else Box(Modifier.size(72.dp * zoom, 96.dp * zoom), contentAlignment = Alignment.Center) {
                    if (pack != null) PackThumb(pack, Modifier.size(56.dp * zoom))
                    else Icon(SettingsHomeIcons.Paw, null, Modifier.size(24.dp))
                }
                return@Box
            }
        }
        key(attempt) {
            val controller = rememberPetPreviewController()
            PetPreview(kind, look, Modifier, zoom, controller, previewSettings = settings?.copy(haptics = false),
                localOnly = true, interactive = false, haptics = false, showBubble = onReady != null,
                stageMaxZoom = stageMaxZoom, stageMaxLook = stageMaxLook,
                packId = packId, packLook = packLook, workAnim = workAnim, live = live && active)
            // Returning to a paused trial must not toggle the same reaction a second time.
            var started by remember { mutableStateOf(false) }
            if (onReady != null && active && !started) LaunchedEffect(controller) {
                onReady(controller)
                started = true
            }
        }
    }
}
