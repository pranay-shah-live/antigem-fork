package ai.antigem.data.remote

import android.content.Context
import android.os.Environment
import android.util.Log
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object RemoteLogger {
    private const val TAG = "RemoteLogger"
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
    private const val MAX_LOG_SIZE = 5 * 1024 * 1024L // 5MB

    private var logFile: File? = null

    fun init(context: Context) {
        try {
            // First try ~/.antigem/logs/remote on internal files dir or external storage
            val baseDir = File(context.filesDir, ".antigem/logs/remote")
            if (!baseDir.exists()) {
                baseDir.mkdirs()
            }
            logFile = File(baseDir, "remote_connect.log")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize RemoteLogger dir", e)
        }
    }

    // defense-in-depth: never emit secrets even if a caller accidentally passes one
    private val secretPatterns = listOf(
        Regex("(?i)\\b(token|x-device-id|authorization|secret|password|confirm|box)\\b\\s*[=:]\\s*\\S+"),
        Regex("(?i)\\bBearer\\s+\\S+"),
    )

    /** Redacts `key=value`/`key: value` for sensitive keys and `Bearer <x>`. `hasToken=` is not a secret and is kept. */
    fun scrub(text: String): String {
        // Bearer first so `Authorization: Bearer <x>` can't leak <x>
        var out = secretPatterns[1].replace(text, "Bearer ***")
        out = secretPatterns[0].replace(out, "$1=***")
        return out
    }

    @Synchronized
    fun log(level: String, tag: String, message: String, meta: String? = null) {
        val now = dateFormat.format(Date())
        val safeMessage = scrub(message)
        val metaStr = if (!meta.isNullOrBlank()) " | ${scrub(meta)}" else ""
        val line = "[$now] [$level] [$tag] $safeMessage$metaStr\n"

        when (level) {
            "ERROR" -> Log.e("AntiGemRemote", "[$tag] $safeMessage$metaStr")
            "WARN" -> Log.w("AntiGemRemote", "[$tag] $safeMessage$metaStr")
            else -> Log.i("AntiGemRemote", "[$tag] $safeMessage$metaStr")
        }

        val file = logFile ?: return
        try {
            if (file.exists() && file.length() > MAX_LOG_SIZE) {
                val rotated = File(file.parentFile, "remote_connect.1.log")
                if (rotated.exists()) rotated.delete()
                file.renameTo(rotated)
            }
            FileWriter(file, true).use { writer ->
                writer.write(line)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not write to remote_connect.log: ${e.message}")
        }
    }

    fun info(tag: String, message: String, meta: String? = null) = log("INFO", tag, message, meta)
    fun warn(tag: String, message: String, meta: String? = null) = log("WARN", tag, message, meta)
    fun error(tag: String, message: String, meta: String? = null) = log("ERROR", tag, message, meta)
    fun debug(tag: String, message: String, meta: String? = null) = log("DEBUG", tag, message, meta)

    fun getLogFilePath(): String = logFile?.absolutePath ?: ""

    fun readRecentLines(maxLines: Int = 100): List<String> {
        val file = logFile ?: return emptyList()
        return try {
            if (!file.exists()) emptyList()
            else file.readLines().takeLast(maxLines)
        } catch (e: Exception) {
            emptyList()
        }
    }
}
