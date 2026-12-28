package ai.antigem.ui.agents

import ai.antigem.data.agent.agy.AgyWebAccess
import ai.antigem.i18n.L
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.search.searchableSetting
import ai.antigem.ui.settings.components.settingsToggle
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * Settings → Antigravity → Account & CLI: browser access to agy's own web page (off by default), through the bridge's
 * proxy. Applies at once (no restart); off signs every browser out.
 */
@Composable
fun AgyBrowserAccessCard(modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val enabled by AgyWebAccess.enabled.collectAsState()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { AgyWebAccess.refresh().onFailure { error = it.message } }
    val on = enabled == true
    val canChange = !busy && enabled != null
    fun set(target: Boolean) {
        if (busy || enabled == null) return
        busy = true
        error = null
        scope.launch {
            AgyWebAccess.setEnabled(target).onFailure { error = it.message }
            busy = false
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ai.antigem.ui.settings.components.settingsCardColor(),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.searchableSetting(
                    SettingsSection.AGY_PRIVACY, L.agents.agyBrowserAccessCard.browserAccess, hint = L.agents.agyBrowserAccessCard.opensAntigravitysOwnWebPageWith,
                    keywords = "web page chip proxy"
                ).fillMaxWidth().settingsToggle(on, ::set, enabled = canChange)
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                else Icon(Icons.Outlined.Language, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
                Text(L.agents.agyBrowserAccessCard.browserAccess, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Switch(checked = on, onCheckedChange = null, enabled = canChange)
            }
            Spacer(Modifier.height(6.dp))
            Text(L.agents.agyBrowserAccessCard.opensAntigravitysOwnWebPageWith, fontSize = 12.5.sp, color = subtle())
            Spacer(Modifier.height(6.dp))
            Text(L.agents.agyBrowserAccessCard.onlyABrowserThatOpenedThe, fontSize = 12.5.sp, color = subtle())
            error?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun subtle() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
