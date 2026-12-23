package com.habitspen.core.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.assertThrows
import kotlin.test.Test

/**
 * Direct `:core:model` coverage for [clampTypedText] (03 §7.4).
 */
public class ClampTypedTextModelTest {

    @Test
    public fun `clamps typing at soft cap, keeps longer saved values, and preserves grapheme clusters`() {
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66"
        assertEquals("abc", clampTypedText(next = "abc", previous = "", softMax = 5, hardMax = 10))
        assertEquals("ab", clampTypedText(next = "ab$family", previous = "", softMax = 5, hardMax = 10))
        assertEquals("123456", clampTypedText(next = "123456", previous = "1234567", softMax = 5, hardMax = 10))
        assertEquals("1234567", clampTypedText(next = "12345678", previous = "1234567", softMax = 5, hardMax = 10))
        assertEquals("12345", clampTypedText(next = "123456", previous = "12345", softMax = 5, hardMax = 10))
        assertEquals("", clampTypedText(next = "abc", previous = "", softMax = 0, hardMax = 0))
        assertEquals("", clampTypedText(next = "", previous = "", softMax = 0, hardMax = 5))
        assertThrows<IllegalArgumentException> {
            clampTypedText(next = "a", previous = "", softMax = -1, hardMax = 5)
        }
        assertThrows<IllegalArgumentException> {
            clampTypedText(next = "a", previous = "", softMax = 10, hardMax = 5)
        }
    }
}
