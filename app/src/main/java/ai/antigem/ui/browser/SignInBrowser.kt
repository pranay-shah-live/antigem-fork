package ai.antigem.ui.browser

import ai.antigem.i18n.L
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/** Resolve ordinary web browsers before attaching the credential. Ignore handlers registered for local links. */
internal fun openSignInBrowser(context: Context, url: String): Boolean = runCatching {
    val pm = context.packageManager
    val web = Intent(Intent.ACTION_VIEW, Uri.parse("http://example.invalid/")).addCategory(Intent.CATEGORY_BROWSABLE)
    val browsers = pm.queryIntentActivities(web, PackageManager.MATCH_DEFAULT_ONLY or PackageManager.GET_RESOLVED_FILTER)
        .filter { it.filter?.countDataAuthorities() == 0 }
        .map { it.activityInfo.packageName }.distinct()
    val preferred = web.resolveActivity(pm)?.packageName?.takeIf { it in browsers }
    fun explicit(pkg: String) = Intent(web).setPackage(pkg).setData(Uri.parse(url))
    val intent = when {
        preferred != null -> explicit(preferred)
        browsers.size == 1 -> explicit(browsers.single())
        browsers.isEmpty() -> return@runCatching false
        else -> Intent.createChooser(explicit(browsers.first()), L.chat.agyBrowser.inYourBrowser)
            .putExtra(Intent.EXTRA_INITIAL_INTENTS, browsers.drop(1).map(::explicit).toTypedArray())
    }
    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
}.getOrDefault(false)
