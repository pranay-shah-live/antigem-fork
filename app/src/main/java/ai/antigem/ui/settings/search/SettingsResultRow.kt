package ai.antigem.ui.settings.search

import ai.antigem.data.jarvis.JarvisMcp
import ai.antigem.i18n.L
import ai.antigem.ui.components.talkBackFocusMark
import ai.antigem.ui.settings.components.settingsFocusRing
import ai.antigem.ui.settings.home.homeSummary
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun highlighted(text: String, ranges: List<IntRange>, color: Color): AnnotatedString = buildAnnotatedString {
    append(text)
    for (r in ranges) {
        if (r.first < 0 || r.last >= text.length) continue
        addStyle(SpanStyle(color = color, fontWeight = FontWeight.Bold), r.first, r.last + 1)
    }
}

/** A Jarvis setting's value for the result's right side: "On", "Dark", "1.2". */
private fun shownValue(v: Any?): String? = when (v) {
    null -> null
    is Boolean -> if (v) L.common.on else L.common.off
    is Float, is Double -> (v as Number).toDouble().let { d -> if (d == Math.floor(d)) d.toLong().toString() else "%.2f".format(d).trimEnd('0') }
    "SYSTEM" -> L.settings.dialog.autoSystem
    "LIGHT" -> L.settings.dialog.light
    "DARK" -> L.settings.dialog.dark
    else -> v.toString().takeIf(String::isNotBlank)
}

@Composable
internal fun ResultRow(hit: SettingsHit, modifier: Modifier, onOpen: (SettingsIndexEntry) -> Unit, enabled: Boolean = true) {
    val e = hit.entry
    val onSurface = MaterialTheme.colorScheme.onSurface
    val scope = rememberCoroutineScope()
    val place = e.path
    val jarvis = e.jarvis
    val context = androidx.compose.ui.platform.LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    var saving by remember(jarvis) { mutableStateOf(false) }
    val value = if (jarvis == null) null else produceState<Any?>(null, jarvis, refresh) {
        value = withContext(Dispatchers.IO) { JarvisMcp.searchValue(jarvis) }
    }.value
    val isSwitch = e.quickSwitch
    BoxWithConstraints(
        // TalkBack: "double tap to open"; named so Back from its page can put TalkBack on it again
        modifier.fillMaxWidth().settingsFocusRing().clickable(enabled = enabled, role = Role.Button, onClickLabel = L.common.open) { onOpen(e) }
            .talkBackFocusMark(resultMark(e.id))
            .heightIn(min = 56.dp).padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 10.dp)
    ) {
        val inlineValue = maxWidth >= 296.dp && androidx.compose.ui.platform.LocalDensity.current.fontScale <= 1.15f
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(highlighted(e.title, hit.ranges, MaterialTheme.colorScheme.primary),
                    fontSize = 16.sp, lineHeight = 21.sp, letterSpacing = 0.sp,
                    fontWeight = FontWeight.Medium, color = onSurface)
                if (place.isNotBlank()) Text(place, fontSize = 13.sp, lineHeight = 18.sp,
                    letterSpacing = 0.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else {
                    Text(e.section.homeSummary, fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (!inlineValue && !isSwitch) shownValue(value)?.let {
                    Text(it, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                }
            }
            Spacer(Modifier.width(8.dp))
            val v = value
            when {
                // Reserve the same spot while the persisted Boolean is in flight.
                isSwitch && v !is Boolean -> Box(Modifier.size(52.dp, 48.dp), contentAlignment = Alignment.CenterEnd) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = onSurface.copy(alpha = .35f),
                        modifier = Modifier.size(20.dp))
                }
                isSwitch && v is Boolean && jarvis != null -> Switch(
                    checked = v,
                    enabled = enabled && !saving,
                    onCheckedChange = { on ->
                        if (!saving) {
                            saving = true
                            scope.launch {
                                try {
                                    val failure = JarvisMcp.searchSet(jarvis, on.toString())
                                    if (failure != null) android.widget.Toast.makeText(context,
                                        L.common.failed, android.widget.Toast.LENGTH_SHORT).show()
                                    refresh++
                                } finally {
                                    saving = false
                                }
                            }
                        }
                    },
                    // TalkBack: "Vibrate when a chat finishes, Switch, On" instead of a bare "Switch"
                    modifier = Modifier.semantics { contentDescription = e.title }
                )
                else -> {
                    if (inlineValue) shownValue(v)?.let {
                        Text(it, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.widthIn(max = 100.dp))
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = onSurface.copy(alpha = 0.35f), modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}
