package com.habitspen.core.domain.limits

import com.habitspen.core.model.codePointLength
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.assertThrows
import kotlin.test.Test

/**
 * Verifies `clampTypedText` against Flutter's `hp_screens_test.dart` and `repository_test.dart`
 * cases plus ZWJ family, flag, and skin-tone emoji at the cap (SH-20, 03 §7.4, §8).
 */
public class ClampTypedTextTest {

    @Test
    public fun `preserves surrogate pairs and counts Unicode code points as Flutter does`() {
        // 59 ASCII + 1 supplementary-plane emoji = 60 code points (61 UTF-16 units).
        val exact60 = "${"a".repeat(59)}🏃"
        val clampedExact = clampTypedText(next = exact60, previous = "", softMax = 60, hardMax = 100)
        assertEquals(exact60, clampedExact)
        assertFalse(hasUnpairedSurrogate(clampedExact))

        // Typing into 59 ASCII -> 60 code points passes; adding another emoji at 60 is refused.
        assertEquals(exact60, clampTypedText(next = exact60, previous = "a".repeat(59), softMax = 60, hardMax = 100))
        val over = clampTypedText(next = "$exact60🏃", previous = exact60, softMax = 60, hardMax = 100)
        assertEquals(exact60, over)
        assertFalse(hasUnpairedSurrogate(over))

        // 61 code points pasted from empty: truncates to 60 keeping the emoji whole.
        val over60 = "${"a".repeat(59)}🏃b"
        val clampedOver = clampTypedText(next = over60, previous = "", softMax = 60, hardMax = 100)
        assertEquals(exact60, clampedOver)
        assertFalse(hasUnpairedSurrogate(clampedOver))

        // Emoji straddling softMax boundary (index 59 -> 60): drops emoji cleanly without lone surrogate.
        val clamped59 = clampTypedText(next = exact60, previous = "", softMax = 59, hardMax = 100)
        assertEquals("a".repeat(59), clamped59)
        assertFalse(hasUnpairedSurrogate(clamped59))
    }

    @Test
    public fun `typing into the middle at softMax is refused and longer saved names can shorten only`() {
        val full = "b".repeat(60)
        val typedMiddle = "${"b".repeat(10)}X${"b".repeat(50)}"
        assertEquals(full, clampTypedText(next = typedMiddle, previous = full, softMax = 60, hardMax = 100))

        // Existing saved value over softMax (70) can stay or shorten, never grow.
        val saved70 = "s".repeat(70)
        assertEquals(saved70, clampTypedText(next = saved70, previous = saved70, softMax = 60, hardMax = 100))
        assertEquals(
            "s".repeat(69),
            clampTypedText(next = "s".repeat(69), previous = saved70, softMax = 60, hardMax = 100),
        )
        assertEquals(
            saved70,
            clampTypedText(next = "s".repeat(71), previous = saved70, softMax = 60, hardMax = 100),
        )

        // Existing value above hardMax is clamped to hardMax when touched.
        val saved110 = "x".repeat(110)
        assertEquals(
            "x".repeat(100),
            clampTypedText(next = "x".repeat(105), previous = saved110, softMax = 60, hardMax = 100),
        )
        assertEquals(
            "x".repeat(100),
            clampTypedText(next = "x".repeat(111), previous = saved110, softMax = 60, hardMax = 100),
        )

        // Equal softMax and hardMax (journal entry title: 120 / 120).
        val title120 = "j".repeat(120)
        assertEquals(title120, clampTypedText(next = "${title120}Z", previous = title120, softMax = 120, hardMax = 120))
    }

    @Test
    public fun `never splits ZWJ family, flag, or skin-tone emoji at the cap`() {
        // ZWJ family emoji = 7 code points.
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66"
        assertEquals(7, family.codePointLength())
        val familyFits = "a".repeat(53) + family
        assertEquals(familyFits, clampTypedText(next = familyFits, previous = "", softMax = 60, hardMax = 100))
        val familyStraddles = "a".repeat(55) + family
        val familyClamped = clampTypedText(next = familyStraddles, previous = "", softMax = 60, hardMax = 100)
        assertEquals("a".repeat(55), familyClamped)
        assertFalse(hasUnpairedSurrogate(familyClamped))

        // Regional-indicator flag emoji = 2 code points.
        val flag = "\uD83C\uDDFA\uD83C\uDDF8"
        assertEquals(2, flag.codePointLength())
        val flagFits = "a".repeat(58) + flag
        assertEquals(flagFits, clampTypedText(next = flagFits, previous = "", softMax = 60, hardMax = 100))
        val flagStraddles = "a".repeat(59) + flag
        val flagClamped = clampTypedText(next = flagStraddles, previous = "", softMax = 60, hardMax = 100)
        assertEquals("a".repeat(59), flagClamped)
        assertFalse(hasUnpairedSurrogate(flagClamped))

        // Skin-tone modifier emoji = 2 code points.
        val thumbsUp = "\uD83D\uDC4D\uD83C\uDFFD"
        assertEquals(2, thumbsUp.codePointLength())
        val skinFits = "a".repeat(58) + thumbsUp
        assertEquals(skinFits, clampTypedText(next = skinFits, previous = "", softMax = 60, hardMax = 100))
        val skinStraddles = "a".repeat(59) + thumbsUp
        val skinClamped = clampTypedText(next = skinStraddles, previous = "", softMax = 60, hardMax = 100)
        assertEquals("a".repeat(59), skinClamped)
        assertFalse(hasUnpairedSurrogate(skinClamped))
    }

    @Test
    public fun `handles zero cap and rejects invalid cap arguments`() {
        assertEquals("", clampTypedText(next = "abc", previous = "", softMax = 0, hardMax = 0))
        assertThrows<IllegalArgumentException> {
            clampTypedText(next = "a", previous = "", softMax = -1, hardMax = 10)
        }
        assertThrows<IllegalArgumentException> {
            clampTypedText(next = "a", previous = "", softMax = 20, hardMax = 10)
        }
    }

    private fun hasUnpairedSurrogate(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (Character.isHighSurrogate(ch)) {
                if (i + 1 >= text.length || !Character.isLowSurrogate(text[i + 1])) return true
                i += 2
            } else if (Character.isLowSurrogate(ch)) {
                return true
            } else {
                i++
            }
        }
        return false
    }
}
