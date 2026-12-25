package com.habitspen.core.model

import java.text.BreakIterator
import java.util.Locale
import kotlin.math.abs

private const val DIGIT_GROUP_SIZE = 3

/**
 * Counts Unicode code points (matching Dart `runes.length` and Python `len`) (ADR 0006, 03 §5).
 */
public fun String.codePointLength(): Int = codePointCount(beginIndex = 0, endIndex = length)

/**
 * Returns at most the first [maxCodePoints] Unicode code points without splitting a surrogate pair
 * (Flutter `_clampCodePoints`, ADR 0006).
 */
public fun String.takeCodePoints(maxCodePoints: Int): String {
    require(maxCodePoints >= 0) { "maxCodePoints must be non-negative, was $maxCodePoints" }
    if (maxCodePoints == 0 || isEmpty()) return ""
    var index = 0
    var count = 0
    while (index < length && count < maxCodePoints) {
        index += Character.charCount(codePointAt(index))
        count++
    }
    return if (index == length) this else substring(startIndex = 0, endIndex = index)
}

/**
 * Removes Dart 3 whitespace from both ends of this string (ADR 0006, 03 §5).
 *
 * Matches Dart's `String.trim()` exactly: U+0009–000D, 0020, 0085, 00A0, 1680, 2000–200A,
 * 2028, 2029, 202F, 205F, 3000, and FEFF (retaining U+001C–001F).
 */
public fun String.trimWhiteSpace(): String {
    var start = 0
    var end = length
    while (start < end && isDartWhiteSpace(this[start])) {
        start++
    }
    while (end > start && isDartWhiteSpace(this[end - 1])) {
        end--
    }
    return if (start == 0 && end == length) this else substring(startIndex = start, endIndex = end)
}

/** Removes Dart whitespace from the start only, as Dart's `trimLeft()` does (ADR 0006). */
public fun String.trimStartWhiteSpace(): String {
    var start = 0
    while (start < length && isDartWhiteSpace(this[start])) {
        start++
    }
    return if (start == 0) this else substring(startIndex = start)
}

/** Removes Dart whitespace from the end only, as Dart's `trimRight()` does (ADR 0006). */
public fun String.trimEndWhiteSpace(): String {
    var end = length
    while (end > 0 && isDartWhiteSpace(this[end - 1])) {
        end--
    }
    return if (end == length) this else substring(startIndex = 0, endIndex = end)
}

/**
 * Lowercases each Unicode code point via [Character.toLowerCase] to match Dart's `toLowerCase()`
 * (`İstanbul` → `istanbul`, `ΟΔΟΣ` → `οδοσ`) (ADR 0006, 03 §5).
 */
public fun String.foldCase(): String {
    if (isEmpty()) return this
    val out = StringBuilder(length)
    var index = 0
    while (index < length) {
        val codePoint = codePointAt(index)
        out.appendCodePoint(Character.toLowerCase(codePoint))
        index += Character.charCount(codePoint)
    }
    return out.toString()
}

/**
 * Whether [foldCase] of this text contains [folded], which is itself folded. It answers without
 * making the folded copy: a search goes through every entry of a journal.
 */
public fun String.containsFolded(folded: String): Boolean {
    if (folded.isEmpty()) return true
    // A pair of surrogates is one letter, and is folded as one.
    if (folded.any(Char::isSurrogate)) return folded in foldCase()
    val first = folded[0]
    for (start in 0..length - folded.length) {
        val letter = this[start]
        if ((letter == first || Character.toLowerCase(letter) == first) && continuesWith(folded, start)) return true
    }
    return false
}

private fun String.continuesWith(folded: String, start: Int): Boolean {
    for (place in 1 until folded.length) {
        val letter = this[start + place]
        if (letter != folded[place] && Character.toLowerCase(letter) != folded[place]) return false
    }
    return true
}

/**
 * Formats [value] with comma thousands separators and a leading `-` when negative, never using
 * locale formatting (`1024` → `"1,024"`, `-1234` → `"-1,234"`) (Flutter `groupDigits`, 03 §5).
 */
public fun groupDigits(value: Int): String = groupDigits(value.toLong())

/**
 * Formats [value] with comma thousands separators and a leading `-` when negative, never using
 * locale formatting (03 §5).
 */
public fun groupDigits(value: Long): String {
    val digits = if (value == Long.MIN_VALUE) {
        Long.MIN_VALUE.toString().substring(1)
    } else {
        abs(value).toString()
    }
    val out = StringBuilder(digits.length + digits.length / DIGIT_GROUP_SIZE + 1)
    if (value < 0L) out.append('-')
    for (i in digits.indices) {
        if (i > 0 && (digits.length - i) % DIGIT_GROUP_SIZE == 0) {
            out.append(',')
        }
        out.append(digits[i])
    }
    return out.toString()
}

/**
 * Compares [a] and [b] Unicode code point by code point, matching UTF-8 byte order (SQLite
 * `BINARY` collation) rather than UTF-16 code-unit order (ADR 0006, 03 §5).
 */
public fun compareCodePoints(a: String, b: String): Int {
    var indexA = 0
    var indexB = 0
    while (indexA < a.length && indexB < b.length) {
        val cpA = a.codePointAt(indexA)
        val cpB = b.codePointAt(indexB)
        if (cpA != cpB) return cpA.compareTo(cpB)
        indexA += Character.charCount(cpA)
        indexB += Character.charCount(cpB)
    }
    return when {
        indexA < a.length -> 1
        indexB < b.length -> -1
        else -> 0
    }
}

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

private fun isDartWhiteSpace(ch: Char): Boolean = when (ch.code) {
    in TAB_CODE..CR_CODE,
    SPACE_CODE,
    NEL_CODE,
    NBSP_CODE,
    OGHAM_SPACE_CODE,
    in EN_QUAD_CODE..HAIR_SPACE_CODE,
    LINE_SEP_CODE,
    PARAGRAPH_SEP_CODE,
    NARROW_NBSP_CODE,
    MEDIUM_MATH_SPACE_CODE,
    IDEOGRAPHIC_SPACE_CODE,
    BOM_CODE,
    -> true

    else -> false
}

private const val TAB_CODE = 0x0009
private const val CR_CODE = 0x000D
private const val SPACE_CODE = 0x0020
private const val NEL_CODE = 0x0085
private const val NBSP_CODE = 0x00A0
private const val OGHAM_SPACE_CODE = 0x1680
private const val EN_QUAD_CODE = 0x2000
private const val HAIR_SPACE_CODE = 0x200A
private const val LINE_SEP_CODE = 0x2028
private const val PARAGRAPH_SEP_CODE = 0x2029
private const val NARROW_NBSP_CODE = 0x202F
private const val MEDIUM_MATH_SPACE_CODE = 0x205F
private const val IDEOGRAPHIC_SPACE_CODE = 0x3000
private const val BOM_CODE = 0xFEFF
