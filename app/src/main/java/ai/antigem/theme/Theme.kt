package ai.antigem.theme

import android.app.Activity
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import android.app.UiModeManager
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

val LocalIsDarkTheme = staticCompositionLocalOf { false }

@Composable
fun isAppInDarkTheme(): Boolean = LocalIsDarkTheme.current

@Composable
fun isSystemInDarkThemeRobust(): Boolean {
    val context = LocalContext.current
    val composeIsDark = isSystemInDarkTheme()

    var secureNightMode by remember {
        mutableIntStateOf(
            try {
                Settings.Secure.getInt(context.contentResolver, "ui_night_mode", -1)
            } catch (e: Exception) {
                -1
            }
        )
    }

    DisposableEffect(context) {
        val uri = Settings.Secure.getUriFor("ui_night_mode")
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                try {
                    secureNightMode = Settings.Secure.getInt(context.contentResolver, "ui_night_mode", -1)
                } catch (e: Exception) {
                    // Ignore
                }
            }
        }
        try {
            context.contentResolver.registerContentObserver(uri, false, observer)
        } catch (e: Exception) {
            // Ignore
        }
        onDispose {
            try {
                context.contentResolver.unregisterContentObserver(observer)
            } catch (e: Exception) {
                // Ignore
            }
        }
    }

    val uiModeManager = remember(context) {
        context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    }
    val isMgrDark = uiModeManager?.nightMode == UiModeManager.MODE_NIGHT_YES

    return when {
        secureNightMode == 2 -> true
        secureNightMode == 1 -> false
        isMgrDark -> true
        else -> composeIsDark
    }
}

@Composable
internal fun baseScheme(appearance: EtaAppearance, dark: Boolean, system: Boolean): EtaScheme {
    val raw = appearance.controller(dark, system).currentColors()
    val language = ai.antigem.i18n.LanguageManager.version
    val name = remember(language, appearance, dark) { appearance.summary(dark) }
    // Controller results precede the mutable copy held by MiuixTheme.
    return remember(raw, dark, appearance, name) {
        val colors = if (dark && appearance.monet && appearance.pureBlack) {
            raw.copy(background = Color.Black, surface = Color.Black)
        } else raw
        EtaScheme(colors, dark, name)
    }
}

/** For secondary windows without a chat view model. */
@Composable
internal fun savedDarkMode(): Boolean {
    val context = LocalContext.current.applicationContext
    val prefs = remember(context) { ai.antigem.data.preferences.AuthPreferences(context) }
    val mode by prefs.themeMode.collectAsState(initial = remember(prefs) { prefs.getThemeModeSync() })
    val system = isSystemInDarkThemeRobust()
    return when (mode) {
        "DARK" -> true
        "LIGHT" -> false
        else -> system
    }
}

@Composable
fun GeminiTheme(
    darkTheme: Boolean = savedDarkMode(),
    content: @Composable () -> Unit
) {
    val appearance = ThemeManager.appearance
    val system = ThemeManager.mode() == "SYSTEM"
    val day = baseScheme(appearance, false, system)
    val night = baseScheme(appearance, true, system)
    val base = if (darkTheme) night else day
    val chat = remember(base, appearance) {
        EtaScheme(base.colors.homeChat(appearance, darkTheme), darkTheme, base.theme.name)
    }
    ThemeManager.publish(day.theme, night.theme, darkTheme)
    val themeColors = ThemeManager.colors
    SideEffect { ThemeTerminal.apply(themeColors) }

    val view = LocalView.current
    if (!view.isInEditMode) {
        val activity = view.context as? Activity
        if (activity != null && activity !is ai.antigem.ui.bubble.FloatingChatActivity) {
            SideEffect {
                val window = activity.window
                val colorScheme = if (activity is ai.antigem.MainActivity) chat.material else base.material
                // Transparent, not the theme colour: the app paints its own background behind the status bar
                // (edge-to-edge), so the drawer and its scrim can extend over it. On targetSdk 28 an opaque colour
                // is drawn on top of the app and hid the top of the drawer.
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                window.navigationBarColor = colorScheme.surface.toArgb()
                // what shows behind the app during transitions: the theme, not the white splash layer
                window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(colorScheme.surface.toArgb()))
                val insetsController = WindowCompat.getInsetsController(window, view)
                insetsController.isAppearanceLightStatusBars = !darkTheme
                insetsController.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    // the app language (Settings → Language, or language_mcp): a new value redraws every screen once in the new
    // language, keeping its state; the layout direction always follows the app language (never the phone's system RTL)
    val languageVersion = ai.antigem.i18n.LanguageManager.version
    val rtl = ai.antigem.i18n.LanguageManager.isRtl
    if (!view.isInEditMode) {
        SideEffect { ai.antigem.i18n.syncViewLayoutDirection(view, rtl) }
    }
    // Compose's own copies (selected text, text fields) skip text too big for the clipboard instead of crashing
    val context = androidx.compose.ui.platform.LocalContext.current
    val platformClipboard = androidx.compose.ui.platform.LocalClipboard.current
    val safeClipboard = androidx.compose.runtime.remember(context, platformClipboard) {
        if (platformClipboard is ai.antigem.data.clipboard.SafeComposeClipboard) platformClipboard
        else ai.antigem.data.clipboard.SafeComposeClipboard(context, platformClipboard)
    }
    val layoutDirection = ai.antigem.i18n.appLayoutDirection(rtl)
    CompositionLocalProvider(
        // AntiGem owns the window insets listeners, including IME animation callbacks.
        top.yukonga.miuix.kmp.theme.LocalDisplayCutoutFixEnabled provides false,
        LocalBaseScheme provides base,
        LocalChatScheme provides chat,
        LocalIsDarkTheme provides darkTheme,
        ai.antigem.i18n.LocalLanguageVersion provides languageVersion,
        androidx.compose.ui.platform.LocalClipboard provides safeClipboard,
        androidx.compose.ui.platform.LocalLayoutDirection provides layoutDirection
    ) {
        EtaSurface(base, content)
    }
}
