package ai.antigem.ui.attention

import ai.antigem.R
import ai.antigem.data.attention.AgentNotifier
import ai.antigem.data.attention.BannerChime
import ai.antigem.data.attention.chatAlertDelivery
import ai.antigem.data.attention.ChatAlertChannel
import ai.antigem.i18n.L
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchableSetting
import android.app.NotificationManager
import android.content.Intent
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.SettingsRowGroup
import ai.antigem.ui.settings.SettingsRowItem
import ai.antigem.ui.settings.home.SettingsHomeIcons
import androidx.compose.foundation.layout.height
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat

/** Settings → Notifications: notifications and the in-app banner when a chat needs you or finishes ([AgentNotifier]). */
@Composable
fun ChatAlertsSettings() {
    val context = LocalContext.current
    val on by AgentNotifier.notificationsOn.collectAsState()
    val needsYou by AgentNotifier.notifyNeedsYou.collectAsState()
    val finished by AgentNotifier.notifyFinished.collectAsState()
    val banner by AgentNotifier.inAppBanner.collectAsState()
    val sound by AgentNotifier.notificationSound.collectAsState()
    ai.antigem.ui.settings.search.searchDependency(!on, "attention.settings.chatNotifications",
        L.attention.settings.chatNotifications) { it.startsWith("attention.settings.") }
    val ready = ai.antigem.ui.settings.setupForeground()
    val system by androidx.compose.runtime.produceState<AlertStatus?>(null, ready, on) {
        if (ready && on) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val sys = context.getSystemService(NotificationManager::class.java)
            fun channel(type: ChatAlertChannel): ChannelStatus? {
                if (Build.VERSION.SDK_INT < 26 || sys == null) return null
                val c = type.existing(sys) ?: return null
                return ChannelStatus(c.importance, c.sound != null)
            }
            runCatching {
                AlertStatus(NotificationManagerCompat.from(context).areNotificationsEnabled(),
                    sys != null && BannerChime.deviceAllowsSound(context, sys),
                    channel(ChatAlertChannel.NEEDS), channel(ChatAlertChannel.FINISHED))
            }.getOrElse { AlertStatus(null, false, null, null) }
        }
    }
    val allowed = system?.allowed
    ai.antigem.ui.settings.search.missingSearchItem(on && allowed == true &&
        ai.antigem.ui.settings.search.LocalSettingsSearchNav.current?.target?.row == "attention.settings.notificationsOff")
    val openSystem = {
        val intent = if (Build.VERSION.SDK_INT >= 26) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(android.net.Uri.parse("package:" + context.packageName))
        }
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { android.widget.Toast.makeText(context, L.common.failed, android.widget.Toast.LENGTH_SHORT).show() }
        Unit
    }
    SettingsGroupLabel(L.settings.personal.events)
    SettingsCardRow {
        SearchableSetting(SettingsSection.NOTIFICATIONS, L.attention.settings.chatNotifications,
            hint = L.attention.settings.chatNotificationsInfo, keywords = "alerts push notify") {
            SettingsSwitch(L.attention.settings.chatNotifications, on, AgentNotifier::setNotificationsOn)
        }
        if (on) {
            SettingsRule()
            SearchableSetting(SettingsSection.NOTIFICATIONS, L.attention.settings.needsYou,
                hint = L.attention.settings.needsYouInfo, keywords = "approval question alert") {
                SettingsSwitch(L.attention.settings.needsYou, needsYou, AgentNotifier::setNotifyNeedsYou,
                    hint = L.attention.settings.needsYouInfo)
            }
            SettingsRule()
            SearchableSetting(SettingsSection.NOTIFICATIONS, L.attention.settings.finished,
                hint = L.attention.settings.finishedInfo, keywords = "done complete alert reply") {
                SettingsSwitch(L.attention.settings.finished, finished, AgentNotifier::setNotifyFinished)
            }
        }
    }
    if (on) {
        Spacer(Modifier.height(SettingsGap))
        AlertSample(needsYou, finished, banner, sound, system)
        Spacer(Modifier.height(SettingsGap))
        SettingsGroupLabel(L.settings.personal.presentation)
        SettingsCardRow {
            SearchableSetting(SettingsSection.NOTIFICATIONS, L.attention.settings.banner,
                hint = L.attention.settings.bannerInfo, keywords = "in-app popup top notification") {
                SettingsSwitch(L.attention.settings.banner, banner, AgentNotifier::setInAppBanner)
            }
            SettingsRule()
            SearchableSetting(SettingsSection.NOTIFICATIONS, L.attention.settings.notificationSound,
                hint = L.attention.settings.notificationSoundInfo,
                keywords = "chime tone ping audio mute silent completion question permission approval") {
                SettingsSwitch(L.attention.settings.notificationSound, sound, AgentNotifier::setNotificationSound,
                    hint = L.attention.settings.notificationSoundInfo)
            }
            SettingsRule()
            Column(Modifier.searchableSetting(SettingsSection.NOTIFICATIONS, L.attention.settings.soundAndPopUp,
                hint = L.attention.settings.soundAndPopUpInfo, keywords = "ringtone notification channel android")
                .fillMaxWidth().padding(16.dp)) {
                Text(L.attention.settings.soundAndPopUp, style = MaterialTheme.typography.titleMedium)
                when (allowed) {
                    null -> if (system != null) Text(L.settings.shell.unavailable)
                    false -> SearchableSetting(SettingsSection.NOTIFICATIONS, L.attention.settings.notificationsOff) {
                        Text(L.attention.settings.notificationsOff, color = MaterialTheme.colorScheme.error)
                    }
                    true -> if (Build.VERSION.SDK_INT >= 26) {
                        ChannelSummary(L.attention.settings.needsYou, system?.needs)
                        ChannelSummary(L.attention.settings.finished, system?.done)
                    } else Text(L.common.on)
                }
            }
        }
        Spacer(Modifier.height(SettingsGap))
        SettingsRowGroup(listOf(SettingsRowItem(SettingsHomeIcons.Alerts, ai.antigem.ui.settings.home.homeAccents()[2],
            L.settings.alpha.channel, onClick = openSystem)))
    }
}

/** Use the delivery rules for a fresh event in another chat. Never create a channel or play a sound. */
@Composable
private fun AlertSample(needs: Boolean, done: Boolean, banner: Boolean, sound: Boolean, system: AlertStatus?) {
    val type = if (banner) L.settings.alpha.banner else L.settings.alpha.notification
    val label = L.settings.alpha.preview + " · " + type
    if (!banner && (!needs && !done || system?.allowed == false)) {
        SettingsPreview(label = label) {
            Text(if (!needs && !done) L.settings.alpha.none else L.attention.settings.notificationsOff)
        }
        return
    }
    SettingsPreview(label = label) {
        @Composable fun event(needsAction: Boolean, enabled: Boolean, channel: ChannelStatus?) {
            val delivery = chatAlertDelivery(visible = banner, sameChat = false, banners = banner,
                eventEnabled = enabled, fresh = true, sound = sound) ?: return
            val title = if (needsAction) L.settings.personal.sampleTitle else L.settings.personal.sampleOther
            val text = if (needsAction) L.attention.notifier.planReady else L.settings.alpha.completed
            val blocked = channel?.importance == NotificationManager.IMPORTANCE_NONE
            val permitted = if (banner) system?.bannerAudio == true else system?.allowed == true
            val audible = delivery.audible && permitted &&
                (channel == null || channel.sound && channel.importance >= NotificationManager.IMPORTANCE_DEFAULT)
            val knownSound = !delivery.audible || system?.allowed != null
            val soundLabel = if (knownSound) L.attention.settings.notificationSound + " · " +
                (if (audible) L.common.on else L.common.off) else null
            val kind = if (needsAction) AgentNotifier.BannerKind.NEEDS else AgentNotifier.BannerKind.DONE
            val colors = MaterialTheme.colorScheme
            val summary = if (!banner && blocked) L.settings.personal.blocked else text
            Surface(Modifier.fillMaxWidth().clearAndSetSemantics {
                contentDescription = listOfNotNull(title, summary, soundLabel).joinToString(". ")
            }, shape = RoundedCornerShape(if (banner) 20.dp else 14.dp),
                color = if (banner) colors.surfaceContainerHigh else colors.surface) {
                val volume: @Composable () -> Unit = {
                    val slot = Modifier.padding(start = 6.dp).size(16.dp)
                    if (knownSound) Icon(if (audible) Icons.Outlined.VolumeUp else Icons.Outlined.VolumeOff,
                        null, slot, tint = colors.onSurfaceVariant)
                    else Spacer(slot)
                }
                Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    if (banner) BannerSummary(kind, title, text, volume)
                    else Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(if (needsAction) R.drawable.ic_notif_attention else R.drawable.ic_notif_check),
                            null, Modifier.size(20.dp), tint = colors.primary)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(title, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
                            Text(summary, fontSize = 13.sp, lineHeight = 17.sp, color = colors.onSurfaceVariant)
                        }
                        volume()
                    }
                }
            }
        }
        event(true, needs, system?.needs)
        event(false, done, system?.done)
    }
}

private data class ChannelStatus(val importance: Int, val sound: Boolean)
private data class AlertStatus(
    val allowed: Boolean?, val bannerAudio: Boolean, val needs: ChannelStatus?, val done: ChannelStatus?
)

@Composable
private fun ChannelSummary(title: String, channel: ChannelStatus?) {
    val status = when {
        channel == null -> L.settings.personal.unknown
        channel.importance == NotificationManager.IMPORTANCE_NONE -> L.settings.personal.blocked
        !channel.sound || channel.importance < NotificationManager.IMPORTANCE_DEFAULT -> L.settings.personal.quiet
        else -> L.settings.personal.sound
    }
    val popup = if (channel != null && channel.importance >= NotificationManager.IMPORTANCE_HIGH)
        " · " + L.settings.personal.popup else ""
    Text("$title · $status$popup", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall)
}
