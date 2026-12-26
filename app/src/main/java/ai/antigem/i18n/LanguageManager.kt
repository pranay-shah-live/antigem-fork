package ai.antigem.i18n

import android.content.Context
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

/**
 * Antigem Lite is English-only: all non-English language packs, downloads, update checks,
 * pseudo-language, and language_mcp tools are stripped. This object keeps the minimal
 * English-only surface expected by callers.
 */
object LanguageManager {
    const val ENGLISH = "en"
    const val REPO_PREFIX = "repo."

    data class Info(
        val id: String = ENGLISH,
        val name: String = "English",
        val nativeName: String = "English",
        val code: String = ENGLISH,
        val rtl: Boolean = false
    )

    private val ENGLISH_INFO = Info()

    val currentId: String = ENGLISH
    val version: Int = 0
    val isRtl: Boolean = false
    val pseudo: Boolean = false
    val languages: List<Info> = listOf(ENGLISH_INFO)

    fun init(@Suppress("UNUSED_PARAMETER") context: Context) {}
    fun refreshList(): List<Info> = languages
    fun load(id: String): Info? = if (id == ENGLISH) ENGLISH_INFO else null
    fun find(query: String): Info? =
        if (query.equals(ENGLISH, true) || query.equals("english", true)) ENGLISH_INFO else null
    fun apply(id: String): Boolean = id == ENGLISH
    fun aiReplyContext(): String? = null
    fun source(): Map<String, String> = emptyMap()
    fun showPseudo(@Suppress("UNUSED_PARAMETER") on: Boolean) {}
}

val LocalLanguageVersion = staticCompositionLocalOf { 0 }

fun appLayoutDirection(rtl: Boolean = false): LayoutDirection =
    if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr

fun syncViewLayoutDirection(view: View?, rtl: Boolean = false) {
    view?.layoutDirection = if (rtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
}

@Composable
fun ProvideAppLanguageDirection(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)
}
