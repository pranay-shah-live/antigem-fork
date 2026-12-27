package ai.antigem.data.attention

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.net.Uri
import android.provider.Settings
import androidx.test.filters.SdkSuppress
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** These channels are never registered or posted. */
@SdkSuppress(minSdkVersion = 26)
class ChatAlertChannelTest {
    private fun channel() = NotificationChannel("test", "Test", NotificationManager.IMPORTANCE_DEFAULT).apply {
        setSound(Settings.System.DEFAULT_NOTIFICATION_URI, null)
        setShowBadge(true)
    }

    @Test fun useChimeOnlyForAnUntouchedDefault() {
        val done = ChatAlertChannel.FINISHED
        assertTrue(done.canUseChime(channel()))
        assertFalse(done.canUseChime(channel().apply { setSound(null, null) }))
        assertFalse(done.canUseChime(channel().apply { setSound(Uri.parse("content://test/chosen"), null) }))
        assertFalse(done.canUseChime(channel().apply { importance = NotificationManager.IMPORTANCE_NONE }))
        assertFalse(done.canUseChime(channel().apply { enableVibration(true) }))
        assertFalse(done.canUseChime(channel().apply { lockscreenVisibility = Notification.VISIBILITY_SECRET }))
        assertFalse(ChatAlertChannel.NEEDS.canUseChime(channel()))
    }
}
