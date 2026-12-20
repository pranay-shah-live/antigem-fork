package ai.antigem.theme

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

/** Shared by the Termux file and private appearance fonts. Call on Dispatchers.IO. */
internal object FontFiles {
    private const val MAX_FONT_BYTES = 50L * 1024 * 1024

    fun load(file: File): Typeface? =
        if (file.length() in 12L..MAX_FONT_BYTES && hasValidFontHeader(file)) decodeTypeface(file) else null

    fun replace(context: Context, uri: Uri, target: File): Pair<Typeface, String?>? {
        val parent = target.parentFile ?: return null
        return runCatching {
            parent.mkdirs()
            val tmp = File.createTempFile("font-", ".tmp", parent)
            try {
                val input = context.contentResolver.openInputStream(uri) ?: return null
                input.use { source ->
                    tmp.outputStream().use { out ->
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val count = source.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > MAX_FONT_BYTES) return null
                            out.write(buffer, 0, count)
                        }
                    }
                }
                val face = load(tmp) ?: return null
                val name = queryDisplayName(context, uri)?.takeIf { it.isNotBlank() }
                // Same directory, so a failed rename leaves any previous working font in place.
                if (!tmp.renameTo(target)) return null
                face to name
            } finally {
                tmp.delete()
            }
        }.getOrNull()
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    /** Checks standard TrueType / OpenType / TTC SFNT magic headers before invoking FreeType. */
    private fun hasValidFontHeader(file: File): Boolean {
        val head = ByteArray(4)
        val n = runCatching { file.inputStream().use { it.read(head) } }.getOrDefault(0)
        if (n < 4) return false
        val b0 = head[0].toInt() and 0xFF
        val b1 = head[1].toInt() and 0xFF
        val b2 = head[2].toInt() and 0xFF
        val b3 = head[3].toInt() and 0xFF
        return (b0 == 0x00 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00) || // TrueType
            (b0 == 'O'.code && b1 == 'T'.code && b2 == 'T'.code && b3 == 'O'.code) || // OpenType CFF
            (b0 == 't'.code && b1 == 'r'.code && b2 == 'u'.code && b3 == 'e'.code) || // Apple TrueType
            (b0 == 't'.code && b1 == 't'.code && b2 == 'c'.code && b3 == 'f'.code) || // TrueType Collection
            (b0 == 't'.code && b1 == 'y'.code && b2 == 'p'.code && b3 == '1'.code)    // SFNT Type1
    }

    private fun decodeTypeface(file: File): Typeface? = try {
        val tf = Typeface.createFromFile(file)
        if (tf != null && tf !== Typeface.DEFAULT) tf else null
    } catch (_: Throwable) {
        null
    }
}
