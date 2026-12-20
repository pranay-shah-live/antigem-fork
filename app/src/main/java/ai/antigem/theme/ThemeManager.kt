package ai.antigem.theme

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** App-wide compatibility reads for widgets, terminal, mini apps and AppColors. */
object ThemeManager {
    private var prefs: SharedPreferences? = null
    private var appContext: Context? = null
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    internal var appearance by mutableStateOf(EtaAppearance())
        private set
    var isDark by mutableStateOf(false)
        private set
    private var light by mutableStateOf(top.yukonga.miuix.kmp.theme.lightColorScheme().asAppTheme(false, "Eta Light"))
    private var dark by mutableStateOf(top.yukonga.miuix.kmp.theme.darkColorScheme().asAppTheme(true, "Eta Dark"))
    val lightId get() = light.id
    val darkId get() = dark.id

    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        appContext = context.applicationContext
        val p = context.applicationContext.getSharedPreferences("app_themes", Context.MODE_PRIVATE)
        prefs = p
        // Leave legacy IDs, presets and files dormant, including on repeated restores.
        appearance = EtaAppearance.restore(p.all) { it.save(p) }
        isDark = when (mode()) {
            "LIGHT" -> false
            "DARK" -> true
            else -> (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }
    }

    internal fun update(value: EtaAppearance) {
        prefs?.let { value.save(it) }
        appearance = value
    }

    internal fun publish(day: AppTheme, night: AppTheme, useDark: Boolean) {
        light = day
        dark = night
        isDark = useDark
    }

    fun all() = listOf(light, dark)
    fun themeFor(dark: Boolean) = if (dark) this.dark else light
    val current get() = themeFor(isDark)

    fun find(idOrName: String?): AppTheme? {
        val id = idOrName?.trim()?.lowercase() ?: return null
        return when (id) {
            "light", "eta_light", "eta light", BuiltInThemes.LIGHT_DEFAULT -> light
            "dark", "eta_dark", "eta dark", BuiltInThemes.DARK_DEFAULT -> dark
            else -> all().firstOrNull { it.name.equals(id, ignoreCase = true) }
        }
    }

    private class Resolved(val map: Map<String, Long>, val scheme: ColorScheme, val colors: ThemeColors)
    private val cache = java.util.IdentityHashMap<AppTheme, Resolved>()
    val colors: ThemeColors by androidx.compose.runtime.derivedStateOf { resolve(current).colors }

    fun schemeOf(theme: AppTheme): ColorScheme = resolve(theme).scheme

    /** Every token of [theme] as ARGB (Material slots it leaves to Material's defaults included). */
    fun resolvedColors(theme: AppTheme): Map<String, Long> {
        val r = resolve(theme)
        val out = LinkedHashMap<String, Long>()
        val s = r.scheme
        fun put(k: String, c: Color) { out[k] = argb(c) }
        put("primary", s.primary); put("on_primary", s.onPrimary); put("primary_container", s.primaryContainer); put("on_primary_container", s.onPrimaryContainer)
        put("secondary", s.secondary); put("on_secondary", s.onSecondary); put("secondary_container", s.secondaryContainer); put("on_secondary_container", s.onSecondaryContainer)
        put("tertiary", s.tertiary); put("on_tertiary", s.onTertiary); put("tertiary_container", s.tertiaryContainer); put("on_tertiary_container", s.onTertiaryContainer)
        put("background", s.background); put("on_background", s.onBackground); put("surface", s.surface); put("on_surface", s.onSurface)
        put("surface_variant", s.surfaceVariant); put("on_surface_variant", s.onSurfaceVariant)
        put("surface_container_lowest", s.surfaceContainerLowest); put("surface_container_low", s.surfaceContainerLow); put("surface_container", s.surfaceContainer)
        put("surface_container_high", s.surfaceContainerHigh); put("surface_container_highest", s.surfaceContainerHighest)
        put("outline", s.outline); put("outline_variant", s.outlineVariant)
        put("error", s.error); put("on_error", s.onError); put("error_container", s.errorContainer); put("on_error_container", s.onErrorContainer)
        put("inverse_surface", s.inverseSurface); put("inverse_on_surface", s.inverseOnSurface); put("inverse_primary", s.inversePrimary)
        ThemeTokens.app.forEach { t -> r.map[t.key]?.let { out[t.key] = it } }
        return out
    }

    private fun argb(c: Color): Long = c.toArgb().toLong() and 0xFFFFFFFFL

    @Synchronized
    private fun resolve(theme: AppTheme): Resolved {
        cache[theme]?.let { return it }
        // Only unmapped roles (terminal, editor, semantic status colors) come from the defaults.
        val map = BuiltInThemes.default(theme.dark).colors + theme.colors
        val scheme = ThemeTokens.scheme(theme.colors, theme.dark)
        val r = Resolved(map, scheme, ThemeColors(scheme, map))
        if (cache.size >= 8) cache.clear()
        cache[theme] = r
        return r
    }

    fun select(theme: AppTheme): String {
        val mode = if (theme.dark) "DARK" else "LIGHT"
        setMode(mode)
        return mode
    }

    /** The app's theme mode: "SYSTEM", "LIGHT" or "DARK" (the same setting as Settings → Themes). */
    fun setMode(mode: String) {
        val ctx = appContext ?: return
        io.launch { runCatching { ai.antigem.data.preferences.AuthPreferences(ctx).saveThemeMode(mode) } }
    }

    /**
     * Tells Android the app's own light / dark mode (Android 12+), so the startup splash and system dialogs match it
     * even when it differs from the phone's setting. Only calls the system when the mode really changed.
     */
    fun syncSystemNightMode(mode: String) {
        val ctx = appContext ?: return
        if (android.os.Build.VERSION.SDK_INT < 31) return
        val want = when (mode) {
            "DARK" -> android.app.UiModeManager.MODE_NIGHT_YES
            "LIGHT" -> android.app.UiModeManager.MODE_NIGHT_NO
            else -> android.app.UiModeManager.MODE_NIGHT_AUTO
        }
        if (prefs?.getInt("app_night_mode", -1) == want) return
        runCatching {
            ctx.getSystemService(android.app.UiModeManager::class.java)?.setApplicationNightMode(want)
            prefs?.edit()?.putInt("app_night_mode", want)?.apply()
        }
    }

    fun mode(): String = appContext?.let { ai.antigem.data.preferences.readThemeModeSync(it) } ?: "SYSTEM"
}

/** The resolved colors of one theme, ready to use. */
class ThemeColors(scheme: ColorScheme, map: Map<String, Long>) {
    private fun c(map: Map<String, Long>, k: String, d: Color) = map[k]?.let { Color(it.toInt()) } ?: d

    val primary = scheme.primary
    val secondary = scheme.secondary
    val tertiary = scheme.tertiary
    val background = scheme.background
    val surface = scheme.surface
    val onBackground = scheme.onBackground
    val card = c(map, "card", scheme.surfaceContainer)
    val textSecondary = c(map, "text_secondary", scheme.onSurfaceVariant)
    val userBubble = c(map, "user_bubble", scheme.surfaceVariant)
    val thinkingBg = c(map, "thinking_bg", scheme.surfaceVariant)
    val codeBg = c(map, "code_bg", Color(0xFF1E1E1C))
    val codeText = c(map, "code_text", Color(0xFFF5F5F4))
    val success = c(map, "success", Color(0xFF16A34A))
    val warning = c(map, "warning", Color(0xFFD97706))
    val danger = c(map, "danger", Color(0xFFDC2626))
    val info = c(map, "info", Color(0xFF3B82F6))
    val accentAlt = c(map, "accent_alt", Color(0xFF8B5CF6))
    val syntaxKeyword = c(map, "syntax_keyword", Color(0xFFC678DD))
    val syntaxType = c(map, "syntax_type", Color(0xFFE5C07B))
    val syntaxString = c(map, "syntax_string", Color(0xFF98C379))
    val syntaxNumber = c(map, "syntax_number", Color(0xFFD19A66))
    val syntaxComment = c(map, "syntax_comment", Color(0xFF7F848E))
    val syntaxFunction = c(map, "syntax_function", Color(0xFF61AFEF))
    val syntaxAnnotation = c(map, "syntax_annotation", Color(0xFFE5C07B))
    val syntaxPunctuation = c(map, "syntax_punctuation", Color(0xFFABB2BF))
    val syntaxControl = c(map, "syntax_control", Color(0xFFC678DD))
    val syntaxTag = c(map, "syntax_tag", Color(0xFFE06C75))
    val syntaxAttribute = c(map, "syntax_attribute", Color(0xFFD19A66))
    val border = c(map, "border", Color(0xFFE5E7EB))
    val fill = c(map, "fill", Color(0xFFF3F4F6))
    val successContainer = c(map, "success_container", Color(0xFFE8F5E9))
    val warningContainer = c(map, "warning_container", Color(0xFFFFF3E0))
    val dangerContainer = c(map, "danger_container", Color(0xFFFEF2F2))
    val infoContainer = c(map, "info_container", Color(0xFFE3F2FD))
    val accentIndigo = c(map, "accent_indigo", Color(0xFF6366F1))
    val accentTeal = c(map, "accent_teal", Color(0xFF00ACC1))
    val accentPink = c(map, "accent_pink", Color(0xFFEC4899))
    val editorBg = c(map, "editor_bg", Color(0xFF1E1E1E))
    val editorPanel = c(map, "editor_panel", Color(0xFF252526))
    val editorText = c(map, "editor_text", Color(0xFFD4D4D4))
    val editorMuted = c(map, "editor_muted", Color(0xFF888888))
    val editorBorder = c(map, "editor_border", Color(0xFF3C3C3C))
    val editorSelection = c(map, "editor_selection", Color(0xFF264F78))
    val editorLine = c(map, "editor_line", Color(0xFF2D2D2D))
    val editorAddedBg = c(map, "editor_added_bg", Color(0xFF1B4728))
    val editorAddedText = c(map, "editor_added_text", Color(0xFFB9F6CA))
    val editorRemovedBg = c(map, "editor_removed_bg", Color(0xFF4B1E1E))
    val editorRemovedText = c(map, "editor_removed_text", Color(0xFFFFCDD2))
    val editorInfoBg = c(map, "editor_info_bg", Color(0xFF1E293B))
    val editorInfoText = c(map, "editor_info_text", Color(0xFF90CAF9))
    val terminalBg = c(map, "terminal_bg", Color(0xFF000000))
    val terminalFg = c(map, "terminal_fg", Color(0xFFFFFFFF))
    val terminalCursor = c(map, "terminal_cursor", Color(0xFFFFFFFF))
    val inverseSurface = scheme.inverseSurface
    val inverseOnSurface = scheme.inverseOnSurface
    /** Terminal ANSI palette 0-15 (ARGB). */
    val ansi: IntArray = IntArray(16) { i -> (map["ansi_$i"] ?: 0xFF808080L).toInt() }
}

/**
 * The colors of the theme on screen, by role. Use these instead of fixed colors: they follow every theme change.
 * (Reading them during composition or drawing subscribes to changes, like any Compose state.)
 */
object AppColors {
    val primary: Color get() = ThemeManager.colors.primary
    val secondary: Color get() = ThemeManager.colors.secondary
    val tertiary: Color get() = ThemeManager.colors.tertiary
    val background: Color get() = ThemeManager.colors.background
    val surface: Color get() = ThemeManager.colors.surface
    val onBackground: Color get() = ThemeManager.colors.onBackground
    val card: Color get() = ThemeManager.colors.card
    val textSecondary: Color get() = ThemeManager.colors.textSecondary
    val userBubble: Color get() = ThemeManager.colors.userBubble
    val thinkingBg: Color get() = ThemeManager.colors.thinkingBg
    val codeBg: Color get() = ThemeManager.colors.codeBg
    val codeText: Color get() = ThemeManager.colors.codeText
    val success: Color get() = ThemeManager.colors.success
    val warning: Color get() = ThemeManager.colors.warning
    val danger: Color get() = ThemeManager.colors.danger
    val info: Color get() = ThemeManager.colors.info
    val accentAlt: Color get() = ThemeManager.colors.accentAlt
    val syntaxKeyword: Color get() = ThemeManager.colors.syntaxKeyword
    val syntaxType: Color get() = ThemeManager.colors.syntaxType
    val syntaxString: Color get() = ThemeManager.colors.syntaxString
    val syntaxNumber: Color get() = ThemeManager.colors.syntaxNumber
    val syntaxComment: Color get() = ThemeManager.colors.syntaxComment
    val syntaxFunction: Color get() = ThemeManager.colors.syntaxFunction
    val syntaxAnnotation: Color get() = ThemeManager.colors.syntaxAnnotation
    val syntaxPunctuation: Color get() = ThemeManager.colors.syntaxPunctuation
    val syntaxControl: Color get() = ThemeManager.colors.syntaxControl
    val syntaxTag: Color get() = ThemeManager.colors.syntaxTag
    val syntaxAttribute: Color get() = ThemeManager.colors.syntaxAttribute
    val border: Color get() = ThemeManager.colors.border
    val fill: Color get() = ThemeManager.colors.fill
    val successContainer: Color get() = ThemeManager.colors.successContainer
    val warningContainer: Color get() = ThemeManager.colors.warningContainer
    val dangerContainer: Color get() = ThemeManager.colors.dangerContainer
    val infoContainer: Color get() = ThemeManager.colors.infoContainer
    val accentIndigo: Color get() = ThemeManager.colors.accentIndigo
    val accentTeal: Color get() = ThemeManager.colors.accentTeal
    val accentPink: Color get() = ThemeManager.colors.accentPink
    val editorBg: Color get() = ThemeManager.colors.editorBg
    val editorPanel: Color get() = ThemeManager.colors.editorPanel
    val editorText: Color get() = ThemeManager.colors.editorText
    val editorMuted: Color get() = ThemeManager.colors.editorMuted
    val editorBorder: Color get() = ThemeManager.colors.editorBorder
    val editorSelection: Color get() = ThemeManager.colors.editorSelection
    val editorLine: Color get() = ThemeManager.colors.editorLine
    val editorAddedBg: Color get() = ThemeManager.colors.editorAddedBg
    val editorAddedText: Color get() = ThemeManager.colors.editorAddedText
    val editorRemovedBg: Color get() = ThemeManager.colors.editorRemovedBg
    val editorRemovedText: Color get() = ThemeManager.colors.editorRemovedText
    val editorInfoBg: Color get() = ThemeManager.colors.editorInfoBg
    val editorInfoText: Color get() = ThemeManager.colors.editorInfoText
    val terminalBg: Color get() = ThemeManager.colors.terminalBg
    val terminalFg: Color get() = ThemeManager.colors.terminalFg
    val terminalCursor: Color get() = ThemeManager.colors.terminalCursor

    /** Whether the terminal is light (the light themes with a wallpaper have one): what is drawn on [terminalBg] must be dark. */
    val terminalIsLight: Boolean get() = terminalBg.luminance() > 0.5f

    /**
     * Text or an icon drawn on [terminalBg]: [onDark] (what it always was) on a dark terminal; on a light terminal the
     * terminal's own text color instead, [lightAlpha] strong for quieter text (keeping [onDark]'s own alpha).
     */
    fun onTerminal(onDark: Color, lightAlpha: Float = 1f): Color =
        if (terminalIsLight) terminalFg.copy(alpha = onDark.alpha * lightAlpha) else onDark

    val inverseSurface: Color get() = ThemeManager.colors.inverseSurface
    val inverseOnSurface: Color get() = ThemeManager.colors.inverseOnSurface
}
