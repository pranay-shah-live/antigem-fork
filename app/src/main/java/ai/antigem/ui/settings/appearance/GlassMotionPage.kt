package ai.antigem.ui.settings.appearance

import ai.antigem.i18n.L
import ai.antigem.theme.ModernUi
import ai.antigem.ui.settings.*
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.search.SearchableSetting
import androidx.compose.ui.platform.LocalView

import ai.antigem.ui.components.*
import ai.antigem.ui.settings.search.searchDependency
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
internal fun GlassMotionPage() {
    val available = ModernUi.effectsAvailable(LocalView.current)
    val enabled = available && ModernUi.effects
    val motion = ModernUi.motionSupported
    var draft by remember(enabled, ModernUi.strength) { mutableStateOf(ModernUi.strength) }
    val levels = listOf(L.settings.themeQuick.light, L.settings.alpha.standard, L.settings.alpha.strong)
    searchDependency(!enabled, "settings.eta.effects", L.settings.eta.effects) { it == "settings.alpha.strength" }
    SettingsForm {
        part("preview", "sample", "settings.alpha.tryMenu") {
            SettingsCardRow {
                SettingsGroupLabel(L.settings.alpha.preview)
                val c = MaterialTheme.colorScheme
                var visible by remember { mutableStateOf(false) }
                val page = if (enabled && visible && LocalSettingsReady.current) rememberPane(c.surface) else null
                val shape = RoundedCornerShape(16.dp)
                Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().heightIn(min = 128.dp)
                    .clip(shape).onGloballyPositioned { visible = !it.boundsInWindow().isEmpty },
                    contentAlignment = Alignment.CenterEnd) {
                    Canvas(Modifier.matchParentSize().capturePage(page)) {
                        drawRect(c.primaryContainer)
                        drawLine(c.primary, Offset(0f,size.height), Offset(size.width,0f), size.height * .52f)
                        drawLine(c.tertiaryContainer, Offset(0f,size.height * .5f), Offset(size.width,size.height), size.height * .33f)
                    }
                    val panel = if (page != null) Modifier.livePanel(page, shape, strength = draft)
                        else Modifier.background(c.surfaceContainerHigh, shape)
                    Column(Modifier.padding(16.dp).fillMaxWidth(.68f).then(panel).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(L.settings.eta.effects, style = MaterialTheme.typography.titleMedium)
                        Text(if (enabled) levels[draft.ordinal] else L.settings.alpha.solid)
                    }
                }
                var trial by remember { mutableStateOf("SYSTEM") }
                SearchableSetting(SettingsSection.GLASS_MOTION, L.settings.alpha.tryMenu) {
                    SettingsChoice(L.settings.alpha.tryMenu, trial, listOf("SYSTEM" to L.settings.eta.system,
                        "LIGHT" to L.settings.themeQuick.light, "DARK" to L.settings.themeQuick.dark)) { trial = it }
                }
            }
        }
        part("material", "switch", "settings.eta.effects", "settings.alpha.strength") {
            SettingsCardRow {
                SearchableSetting(SettingsSection.GLASS_MOTION, L.settings.eta.effects, hint = L.settings.eta.effectsHint,
                    keywords = "glass blur liquid frosted solid") {
                    SettingsSwitch(L.settings.eta.effects, enabled, ModernUi::useEffects,
                        enabled = available, hint = if (available) null else L.settings.eta.unavailable)
                }
                if (enabled) {
                    SettingsRule()
                    SearchableSetting(SettingsSection.GLASS_MOTION, L.settings.alpha.strength, keywords = "glass blur radius") {
                        Box(Modifier.padding(16.dp)) {
                            SettingsSlider(L.settings.alpha.strength, draft.ordinal.toFloat(), 0f..2f, 1,
                                { levels[it.roundToInt()] }, { draft = ModernUi.Strength.entries[it.roundToInt()] },
                                onFinished = { ModernUi.useStrength(draft) })
                        }
                    }
                }
            }
        }
        part("motion", "switch", "settings.alpha.motion") {
            SettingsCardRow {
                SearchableSetting(SettingsSection.GLASS_MOTION, L.settings.alpha.motion, keywords = "dropdown popup transitions") {
                    SettingsSwitch(L.settings.alpha.motion, motion && ModernUi.menuMotion, ModernUi::animateMenus,
                        enabled = motion, hint = if (motion) null else L.settings.alpha.motionUnavailable)
                }
            }
        }
    }
}
