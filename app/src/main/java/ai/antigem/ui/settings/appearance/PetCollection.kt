package ai.antigem.ui.settings.appearance

import ai.antigem.i18n.L
import ai.antigem.ui.components.pet.PetKind
import ai.antigem.ui.components.pet.PetSettings
import ai.antigem.ui.components.pet.pack.PackInfo
import ai.antigem.ui.components.pet.pack.PetPacks
import ai.antigem.ui.settings.*
import ai.antigem.ui.settings.components.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

@Composable
internal fun PetCollection(s: PetSettings, update: PetUpdate, edit: (String) -> Unit, open: (SettingsSection) -> Unit) {
    val packs = PetPacks.packs.homeValue()
    val builtIn = PetKind.drawn
    val listed = PetPacks.listed.homeValue()
    SettingsList {
        item("links") {
            ai.antigem.ui.settings.home.DirectoryLinks(SettingsSection.PET_ADD to ai.antigem.ui.settings.home.SettingsHomeIcons.Add,
                SettingsSection.PET_STORE to ai.antigem.ui.settings.home.SettingsHomeIcons.Store, open = open)
            Spacer(Modifier.height(SettingsGap))
        }
        itemsIndexed(builtIn, key = { _, kind -> kind.id }) { index, kind ->
            SettingsCardRow(index, builtIn.size) {
                PetRecord(s.look(kind).name(kind), s.kind == kind, { edit(kind.id) }, { update { it.copy(kind = kind) } }) {
                    SettingsPetSample(kind, s.look(kind), zoom = .68f,
                        packId = null, packLook = s.packLook(), workAnim = s.workAnim, live = false)
                }
            }
        }
        item("pictures") {
            Spacer(Modifier.height(SettingsGap))
            SettingsGroupLabel(L.pets.packs.title)
            if (packs.isEmpty()) SettingsCardRow { Text(if (listed) L.pets.settings.noPacks else L.common.loading, Modifier.padding(16.dp)) }
        }
        itemsIndexed(packs, key = { _, pack -> "pack:" + pack.id }) { index, info ->
            SettingsCardRow(index, packs.size) {
                PetRecord(s.packLook(info.id).nickname.trim().ifEmpty { info.name }, s.usesPack && s.packId == info.id,
                    { edit("pack:" + info.id) }, { update { it.withPack(info.id) } }) {
                    PackThumb(info, Modifier.size(56.dp))
                }
            }
        }
    }
}

@Composable
private fun PetRecord(name: String, selected: Boolean, edit: () -> Unit, use: () -> Unit, art: @Composable () -> Unit) {
    SettingsActions(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.SpaceBetween) {
        Row(Modifier.settingsFocusRing().semantics { if (selected) stateDescription = L.pets.settings.inUse }
            .clickable(role = Role.Button, onClickLabel = L.pets.settings.customize, onClick = edit)
            .heightIn(min = 76.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) { art() }
            Text(name, Modifier.padding(end = 8.dp), style = MaterialTheme.typography.titleMedium)
        }
        if (selected) Box(Modifier.widthIn(min = 64.dp).heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
        } else TextButton(use, Modifier.semantics { contentDescription = L.pets.settings.useName(name) }) {
            Text(L.pets.settings.use, Modifier.clearAndSetSemantics {})
        }
    }
}

/** A pack's thumbnail (its first idle picture), decoded off the main thread. */
@Composable
internal fun PackThumb(info: PackInfo, modifier: Modifier) {
    var visible by remember(info.id) { mutableStateOf(false) }
    val file = info.thumb
    var image by remember(file, info.importedAt) { mutableStateOf<ImageBitmap?>(null) }
    Box(modifier.onGloballyPositioned { visible = !it.boundsInWindow().isEmpty }, contentAlignment = Alignment.Center) {
        if (visible && LocalSettingsReady.current && image == null && file != null) {
            LaunchedEffect(file, info.importedAt) {
                image = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { android.graphics.BitmapFactory.decodeFile(file.path)?.asImageBitmap() }.getOrNull()
                }
            }
        }
        val bmp = image
        if (bmp != null) androidx.compose.foundation.Image(bmp, null, Modifier.fillMaxSize(),
            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
            filterQuality = if (info.pixelArt) androidx.compose.ui.graphics.FilterQuality.None else androidx.compose.ui.graphics.FilterQuality.Low)
        else Icon(ai.antigem.ui.settings.home.SettingsHomeIcons.Paw, null)
    }
}

