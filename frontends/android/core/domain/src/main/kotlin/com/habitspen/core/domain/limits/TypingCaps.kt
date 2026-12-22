package com.habitspen.core.domain.limits

import com.habitspen.core.model.codePointLength
import java.text.BreakIterator
import java.util.Locale

/** Soft typing cap for habit names in the editor (`hardMax` = [MAX_HABIT_NAME], 03 §7.4). */
public const val SOFT_MAX_HABIT_NAME: Int = 60

/** Soft typing cap for routine names in the editor (`hardMax` = [MAX_ROUTINE_NAME], 03 §7.4). */
public const val SOFT_MAX_ROUTINE_NAME: Int = 40

/** Soft typing cap for habit descriptions in the editor (`hardMax` = [MAX_DESCRIPTION], 03 §7.4). */
public const val SOFT_MAX_DESCRIPTION: Int = 100

/**
 * Soft-caps new typing at [softMax] Unicode code points while allowing an already-longer saved
 * value (up to [hardMax]) to stay or be shortened without growing (Flutter `hpClampEditorName`,
 * 03 §7.4).
 *
 * Truncation never cuts inside a grapheme cluster (ZWJ emoji, flags, skin-tone modifiers, or
 * surrogate pairs) as identified by [BreakIterator.getCharacterInstance].
 */
public fun clampTypedText(next: String, previous: String, softMax: Int, hardMax: Int): String {
    require(softMax >= 0) { "softMax must be non-negative, was $softMax" }
    require(hardMax >= softMax) { "hardMax ($hardMax) must be at least softMax ($softMax)" }

    val nextLen = next.codePointLength()
    if (nextLen <= softMax) return next
    val prevLen = previous.codePointLength()
    return when {
        prevLen > softMax && nextLen <= prevLen -> takeWholeCharacters(next, hardMax)
        prevLen >= softMax -> takeWholeCharacters(previous, hardMax)
        else -> takeWholeCharacters(next, softMax)
    }
}

private fun takeWholeCharacters(text: String, maxCodePoints: Int): String {
    if (maxCodePoints <= 0 || text.isEmpty()) return ""
    if (text.codePointLength() <= maxCodePoints) return text

    val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
    iterator.setText(text)
    var start = iterator.first()
    var end = iterator.next()
    var codePoints = 0
    var lastFitEnd = 0
    while (end != BreakIterator.DONE) {
        val clusterPoints = text.codePointCount(beginIndex = start, endIndex = end)
        if (codePoints + clusterPoints > maxCodePoints) break
        codePoints += clusterPoints
        lastFitEnd = end
        start = end
        end = iterator.next()
    }
    return text.substring(startIndex = 0, endIndex = lastFitEnd)
}
