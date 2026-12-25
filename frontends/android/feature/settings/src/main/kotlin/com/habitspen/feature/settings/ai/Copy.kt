package com.habitspen.feature.settings.ai

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle

/**
 * `ClipDescription.EXTRA_IS_SENSITIVE`, written out: Android 13 reads it and older ones pass it by.
 */
private const val IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"

/**
 * Puts [text] on the clipboard. A secret is marked, so that Android doesn't show it in the little
 * preview it draws of what was copied.
 */
internal fun Context.copy(text: String, isSecret: Boolean = false) {
    val clip = ClipData.newPlainText("", text)
    if (isSecret) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean(IS_SENSITIVE, true)
        }
    }
    getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
}
