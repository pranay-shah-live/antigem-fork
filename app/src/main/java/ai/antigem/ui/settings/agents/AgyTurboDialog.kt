package ai.antigem.ui.settings.agents

import ai.antigem.data.agent.agy.AgySecuritySettingsManager
import ai.antigem.i18n.L
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The same explicit choice from the chat preset and Settings. Dismissal never approves a grant. */
@Composable
internal fun AgyTurboDialog(manager: AgySecuritySettingsManager, reviewRules: () -> Unit) {
    val pending by manager.turboOffer.collectAsState()
    val offer = pending ?: return
    AlertDialog(
        onDismissRequest = { manager.dismissOffer(offer) },
        title = { Text(L.agyAccess.turboTitle) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(L.agyAccess.turboTarget(offer.host), style = MaterialTheme.typography.titleSmall)
                Text(L.agyAccess.turboNotice)
                if (offer.restricted) Text(L.agyAccess.turboConflict, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            if (offer.restricted) {
                TextButton(onClick = {
                    manager.dismissOffer(offer)
                    reviewRules()
                }) { Text(L.agyAccess.reviewRules) }
            } else {
                TextButton(onClick = { manager.decideTurbo(offer, allow = true) }) { Text(L.agyAccess.allowMcp) }
            }
        },
        dismissButton = {
            TextButton(onClick = { manager.decideTurbo(offer, allow = false) }) {
                Text(if (offer.automatic) L.agyAccess.keepRules else L.agyAccess.turboOnly)
            }
        }
    )
}
