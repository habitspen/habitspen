package com.habitspen.core.ui

/**
 * A toast a screen asks the app to show, already put into words. The app owns the one place toasts
 * stand in, so a feature needs no list of them there.
 */
public data class ToastWords(
    /** The sentence. */
    val text: String,
    /** What **Undo** does; none when there is nothing to take back. */
    val undo: (() -> Unit)? = null,
    /** Whether it has more to read and stays longer. */
    val isLong: Boolean = false,
)
