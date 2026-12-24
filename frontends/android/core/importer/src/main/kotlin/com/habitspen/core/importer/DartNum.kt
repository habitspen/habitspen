package com.habitspen.core.importer

import com.habitspen.core.model.trimWhiteSpace
import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.truncate

private const val HEX_RADIX = 16
private const val HEX_DIGITS_MAX = 16
private const val HALF = 0.5

private val DECIMAL_WHOLE = Regex("""[+-]?[0-9]+""")
private val HEX_WHOLE = Regex("""([+-]?)0[xX]([0-9a-fA-F]+)""")
private val DECIMAL = Regex("""[+-]?(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)(?:[eE][+-]?[0-9]+)?""")
private val NOT_A_NUMBER = Regex("""[+-]?NaN""")
private val INFINITE = Regex("""([+-]?)Infinity""")

/**
 * Numbers as Dart's `num.tryParse` reads them (04b §5.4), checked against Dart itself in
 * `DartNumTest`.
 */
public object DartNum {
    /** The number [text] holds, or null when Dart wouldn't read one. */
    public fun tryParse(text: String): Double? {
        val source = text.trimWhiteSpace()
        return whole(source) ?: hex(source) ?: decimal(source)
    }

    /** Rounds half away from zero, as Dart's `round()`: the value decides, not the written digits. */
    public fun round(value: Double): Double {
        val whole = truncate(value)
        return if (abs(value - whole) >= HALF) whole + sign(value) else whole
    }

    private fun whole(source: String): Double? {
        if (!DECIMAL_WHOLE.matches(source)) return null
        return source.toLongOrNull()?.toDouble()
    }

    // Dart takes up to 64 bits of hex digits and lets the top one be the sign.
    private fun hex(source: String): Double? {
        val match = HEX_WHOLE.matchEntire(source) ?: return null
        val (mark, digits) = match.destructured
        val significant = digits.dropWhile { it == '0' }
        if (significant.length > HEX_DIGITS_MAX) return null
        val bits = java.lang.Long.parseUnsignedLong(significant.ifEmpty { "0" }, HEX_RADIX)
        return (if (mark == "-") -bits else bits).toDouble()
    }

    private fun decimal(source: String): Double? {
        val infinite = INFINITE.matchEntire(source)
        return when {
            infinite != null ->
                if (infinite.groupValues[1] == "-") Double.NEGATIVE_INFINITY else Double.POSITIVE_INFINITY

            NOT_A_NUMBER.matches(source) -> Double.NaN

            DECIMAL.matches(source) -> source.toDouble()

            else -> null
        }
    }
}
