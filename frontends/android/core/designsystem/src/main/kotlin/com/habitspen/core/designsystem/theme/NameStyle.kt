package com.habitspen.core.designsystem.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit

/**
 * This style for [text] that a person typed. Joined scripts such as Arabic and Urdu get no extra room
 * between their letters: it tears words apart, and Android then cuts the first letter off a line that
 * ends in "…".
 */
public fun TextStyle.forName(text: String): TextStyle =
    if (text.any(Char::isRightToLeft)) copy(letterSpacing = TextUnit.Unspecified) else this

private fun Char.isRightToLeft(): Boolean =
    directionality == CharDirectionality.RIGHT_TO_LEFT || directionality == CharDirectionality.RIGHT_TO_LEFT_ARABIC
