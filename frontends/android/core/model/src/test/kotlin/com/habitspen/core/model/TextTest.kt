package com.habitspen.core.model

import org.junit.jupiter.api.Assertions.assertEquals
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Verifies Dart-compatible text rules (ADR 0006, 03 §5, §8).
 */
public class TextTest {

    @Test
    public fun `trimWhiteSpace matches Dart 3 whitespace set and keeps U+001C through U+001F`() {
        val dartSpaces = listOf(
            '\u0009',
            '\u000A',
            '\u000B',
            '\u000C',
            '\u000D',
            '\u0020',
            '\u0085',
            '\u00A0',
            '\u1680',
            '\u2000',
            '\u2001',
            '\u2002',
            '\u2003',
            '\u2004',
            '\u2005',
            '\u2006',
            '\u2007',
            '\u2008',
            '\u2009',
            '\u200A',
            '\u2028',
            '\u2029',
            '\u202F',
            '\u205F',
            '\u3000',
            '\uFEFF',
        )
        for (space in dartSpaces) {
            assertEquals("ok", "${space}ok$space".trimWhiteSpace(), "Failed for U+${space.code.toString(16)}")
        }

        val keptControls = listOf('\u001C', '\u001D', '\u001E', '\u001F')
        for (ctrl in keptControls) {
            val sample = "${ctrl}ok$ctrl"
            assertEquals(sample, sample.trimWhiteSpace(), "Should keep U+${ctrl.code.toString(16)}")
        }

        assertEquals("plain", "plain".trimWhiteSpace())
        assertEquals("", " \t\u0085\uFEFF ".trimWhiteSpace())
    }

    @Test
    public fun `foldCase matches Dart toLowerCase for Turkish I and Greek final sigma`() {
        assertEquals("istanbul", "İstanbul".foldCase())
        assertEquals(8, "İstanbul".foldCase().codePointLength())
        assertEquals("οδοσ", "ΟΔΟΣ".foldCase())
        assertEquals("", "".foldCase())
        assertEquals("hello 👍🏽", "HELLO 👍🏽".foldCase())
    }

    @Test
    public fun `containsFolded finds what a folded copy would contain`() {
        val texts = listOf("", "a", "Ate ÄPFEL today", "İstanbul", "ΟΔΟΣ", "aab", "\uD801\uDC00x", "صبح کی سیر")
        val wanted = listOf("", "a", "äpfel", "i", "istanbul", "οδοσ", "ab", "\uD801\uDC28", "کی", "today ", "zz")

        for (text in texts) {
            for (words in wanted) {
                assertEquals(words in text.foldCase(), text.containsFolded(words), "<$words> in <$text>")
            }
        }
    }

    @Test
    public fun `codePointLength and takeCodePoints count runes and never split surrogate pairs`() {
        val thumbsUp = "👍🏽"
        assertEquals(4, thumbsUp.length)
        assertEquals(2, thumbsUp.codePointLength())
        assertEquals("", thumbsUp.takeCodePoints(0))
        assertEquals("👍", thumbsUp.takeCodePoints(1))
        assertEquals("👍🏽", thumbsUp.takeCodePoints(2))
        assertEquals("👍🏽", thumbsUp.takeCodePoints(10))
        assertEquals("", "".takeCodePoints(5))
        assertFailsWith<IllegalArgumentException> { "abc".takeCodePoints(-1) }
    }

    @Test
    public fun `groupDigits formats positive and negative numbers with comma groups`() {
        assertEquals("0", groupDigits(0))
        assertEquals("999", groupDigits(999))
        assertEquals("1,000", groupDigits(1_000))
        assertEquals("1,024", groupDigits(1_024))
        assertEquals("50,000", groupDigits(50_000))
        assertEquals("365,000", groupDigits(365_000))
        assertEquals("-1,234", groupDigits(-1_234))
        assertEquals("-2,147,483,648", groupDigits(Int.MIN_VALUE))
        assertEquals("-9,223,372,036,854,775,808", groupDigits(Long.MIN_VALUE))
    }

    @Test
    public fun `compareCodePoints sorts emoji after U+E000 like SQLite BINARY`() {
        val emoji = "\uD83D\uDE00"
        val privateUse = "\uE000"
        assertTrue(emoji.compareTo(privateUse) < 0)
        assertTrue(compareCodePoints(a = emoji, b = privateUse) > 0)
        assertTrue(compareCodePoints(a = privateUse, b = emoji) < 0)
        assertEquals(0, compareCodePoints(a = "alpha", b = "alpha"))
        assertTrue(compareCodePoints(a = "a", b = "ab") < 0)
        assertTrue(compareCodePoints(a = "ab", b = "a") > 0)
    }
}
