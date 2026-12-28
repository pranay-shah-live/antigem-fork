package ai.antigem.data.attention

import ai.antigem.R
import ai.antigem.i18n.L
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentResolver
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

internal data class ChatAlertDelivery(val banner: Boolean, val audible: Boolean)

/** The visible banner has its own switch. A disabled event never makes a sound.
 * Background updates still refresh the pending actions, even when they're old. */
internal fun chatAlertDelivery(
    visible: Boolean, sameChat: Boolean, banners: Boolean,
    eventEnabled: Boolean, fresh: Boolean, sound: Boolean
): ChatAlertDelivery? {
    if (visible && (sameChat || !banners || !fresh)) return null
    if (!visible && !eventEnabled) return null
    return ChatAlertDelivery(banner = visible, audible = fresh && eventEnabled && sound)
}

/** Keep the channel URI stable across APK updates, including debug and release package IDs. */
private fun chimeUri(context: Context): Uri =
    Uri.parse("${ContentResolver.SCHEME_ANDROID_RESOURCE}://${context.packageName}/raw/antigem_chat_chime")

private val notificationAudio by lazy {
    AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
}

/** Android fixes a channel's sound when it is created. Use the chime channel for new
 * installations and untouched defaults only. Keep existing overrides, including silence. */
internal enum class ChatAlertChannel(private val original: String, private val importance: Int) {
    NEEDS("agent_needs_you", NotificationManager.IMPORTANCE_HIGH),
    FINISHED("agent_finished", NotificationManager.IMPORTANCE_DEFAULT);

    private val chimeId = "${original}_chime"

    @RequiresApi(26)
    fun existing(manager: NotificationManager): NotificationChannel? {
        manager.getNotificationChannel(chimeId)?.let { return it }
        val old = manager.getNotificationChannel(original) ?: return null
        return old.takeUnless { canUseChime(it) }
    }

    @RequiresApi(26)
    internal fun canUseChime(old: NotificationChannel) =
        old.importance == importance && old.sound == Settings.System.DEFAULT_NOTIFICATION_URI &&
            old.group == null && old.lockscreenVisibility != Notification.VISIBILITY_SECRET &&
            !old.shouldVibrate() && !old.shouldShowLights() && old.canShowBadge() && !old.canBypassDnd() &&
            (Build.VERSION.SDK_INT < 29 || !old.hasUserSetImportance()) &&
            (Build.VERSION.SDK_INT < 30 || !old.hasUserSetSound())

    fun ensure(context: Context): String {
        if (Build.VERSION.SDK_INT < 26) return original
        val manager = context.getSystemService(NotificationManager::class.java) ?: return original
        existing(manager)?.let { return it.id }
        val labels = L.attention.notifier
        val title = if (this == NEEDS) labels.needsYouChannel else labels.finishedChannel
        val name = if (manager.getNotificationChannel(original) == null) title
            else L.attention.settings.chimeChannel(title)
        val info = if (this == NEEDS) labels.needsYouChannelInfo else labels.finishedChannelInfo
        return runCatching {
            manager.createNotificationChannel(NotificationChannel(chimeId, name, importance).apply {
                description = info
                setSound(chimeUri(context), notificationAudio)
            })
            chimeId
        }.getOrElse {
            // An OEM that rejects the resource URI should still deliver the chat alert.
            if (manager.getNotificationChannel(original) == null) {
                manager.createNotificationChannel(NotificationChannel(original, title, importance).apply { description = info })
            }
            original
        }
    }
}

/** Only Android plays a notification in the shade. Never also start the banner player. */
internal fun NotificationCompat.Builder.chatSound(context: Context, audible: Boolean): NotificationCompat.Builder {
    if (!audible) return setSilent(true)
    if (Build.VERSION.SDK_INT < 26) setSound(chimeUri(context), AudioManager.STREAM_NOTIFICATION)
    return this
}

/** Single short sample for the whole app. Lazily load it on the first audible banner.
 * A more recent banner replaces a pending cue while the audio service loads the sample. */
internal object BannerChime {
    private var pool: SoundPool? = null
    private var sample = 0
    private var pending: (() -> Boolean)? = null

    fun play(context: Context, channel: ChatAlertChannel, current: () -> Boolean) {
        AttentionHub.scope.launch(Dispatchers.Main.immediate) {
            if (!current()) return@launch
            pending = { current() && allowed(context, channel) }
            if (sample != 0) {
                playPending()
            } else if (pool == null) {
                runCatching {
                    val player = SoundPool.Builder().setMaxStreams(1).setAudioAttributes(notificationAudio).build()
                    pool = player
                    player.setOnLoadCompleteListener { source, id, status ->
                        if (source !== pool) return@setOnLoadCompleteListener
                        if (status != 0) release() else {
                            sample = id
                            playPending()
                        }
                    }
                    if (player.load(context, R.raw.antigem_chat_chime, 1) == 0) release()
                }.onFailure { release() }
            }
        }
    }

    private fun playPending() {
        val eligible = pending ?: return
        pending = null
        runCatching { if (eligible()) pool?.play(sample, 1f, 1f, 1, 0, 1f) }
    }

    /** Foreground sound is independent of the Android permission to post in the notification shade. */
    internal fun deviceAllowsSound(context: Context, manager: NotificationManager): Boolean {
        val audio = context.getSystemService(AudioManager::class.java) ?: return false
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL ||
            audio.getStreamVolume(AudioManager.STREAM_NOTIFICATION) == 0) return false
        return manager.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
    }

    private fun allowed(context: Context, channel: ChatAlertChannel): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        if (!deviceAllowsSound(context, manager)) return false
        if (Build.VERSION.SDK_INT >= 26) channel.existing(manager)?.let {
            if (it.importance < NotificationManager.IMPORTANCE_DEFAULT || it.sound == null) return false
        }
        return true
    }

    fun stop() {
        AttentionHub.scope.launch(Dispatchers.Main.immediate) { release() }
    }

    private fun release() {
        pending = null
        sample = 0
        pool?.release()
        pool = null
    }
}
