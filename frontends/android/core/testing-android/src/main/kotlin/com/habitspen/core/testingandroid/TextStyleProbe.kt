package com.habitspen.core.testingandroid

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.text.TextLayoutResult

/** The letter spacing a text was laid out with, in sp. */
public fun SemanticsNodeInteraction.letterSpacing(): Float {
    val found = mutableListOf<TextLayoutResult>()
    val read = fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)
    checkNotNull(read?.action) { "Not a text" }.invoke(found)
    return found.single().layoutInput.style.letterSpacing.value
}
