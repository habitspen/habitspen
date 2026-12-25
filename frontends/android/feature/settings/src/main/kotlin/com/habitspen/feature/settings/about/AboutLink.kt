package com.habitspen.feature.settings.about

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import com.habitspen.core.model.DEFAULT_SERVER

/** A page of the web app of the server the phone uses, which is the usual one unless another was typed. */
internal enum class AboutLink(private val path: String) {
    PRIVACY("privacy"),
    TERMS("terms"),
    HELP("help"),
    ;

    /** Where the page is on [server]; null means the usual server. */
    fun addressOn(server: String?): String = "${server ?: DEFAULT_SERVER}/$path"

    val address: String
        get() = addressOn(null)
}

/** False when the phone has no app that opens a web page. */
internal fun openLink(context: Context, link: AboutLink, server: String? = null): Boolean = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, link.addressOn(server).toUri()))
    true
} catch (_: ActivityNotFoundException) {
    false
}
