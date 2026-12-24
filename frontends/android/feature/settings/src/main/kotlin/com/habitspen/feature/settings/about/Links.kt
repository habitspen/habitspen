package com.habitspen.feature.settings.about

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri

private const val SITE = "https://web.habitspen.com"

/** A page of the web app; [label] begins the sentence said when no browser can open it. */
internal enum class AboutLink(val address: String) {
    PRIVACY("$SITE/privacy"),
    TERMS("$SITE/terms"),
    HELP("$SITE/help"),
}

/** False when the phone has no app that opens a web page. */
internal fun openLink(context: Context, link: AboutLink): Boolean = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, link.address.toUri()))
    true
} catch (_: ActivityNotFoundException) {
    false
}
