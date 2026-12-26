package ai.antigem.data.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/** A process kill can look the same to Android whether it ran out of memory or the user chose Exit. */
internal object BackgroundRecovery {
    private const val TAG = "BackgroundRecovery"
    private const val EXITED = "user_exited"
    private const val SERVICE_STARTED = "foreground_service_started"

    private fun prefs(context: Context) = context.getSharedPreferences("background_recovery", Context.MODE_PRIVATE)

    fun hasExited(context: Context): Boolean = prefs(context).getBoolean(EXITED, false)

    fun onUserOpened(context: Context) {
        if (hasExited(context)) prefs(context).edit().remove(EXITED).apply()
    }

    fun onUserExit(context: Context) {
        if (hasExited(context)) return
        // The process is about to be killed. Finish writing before an accessibility rebind can read this.
        if (!prefs(context).edit().putBoolean(EXITED, true).remove(SERVICE_STARTED).commit()) {
            Log.w(TAG, "Could not save app exit")
        }
    }

    fun rememberServiceStarted(context: Context) {
        val prefs = prefs(context)
        if (!prefs.getBoolean(SERVICE_STARTED, false)) {
            prefs.edit().putBoolean(SERVICE_STARTED, true).apply()
        }
    }

    fun wasServiceStarted(context: Context): Boolean = prefs(context).getBoolean(SERVICE_STARTED, false)
}

/** Pets are removed in Antigem Lite; boot receiver is a no-op. */
class BackgroundRecoveryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Unit
}
