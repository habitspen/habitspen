package com.habitspen.core.designsystem

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.habitspen.core.designsystem.theme.forName
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/** Names in joined scripts are written without extra room between the letters. */
class NameStyleTest {

    private val style = TextStyle(fontSize = 16.sp, letterSpacing = 0.25.sp)

    @Test
    fun `Arabic and Urdu lose the spacing, also beside Latin words`() {
        val names = listOf(
            "\u0642\u0631\u0627\u0621\u0629",
            "\u067E\u0691\u06BE\u0646\u0627",
            "Read \u0642\u0631\u0627\u0621\u0629",
        )
        for (name in names) {
            assertEquals(expected = TextUnit.Unspecified, actual = style.forName(name).letterSpacing)
        }
    }

    @Test
    fun `every other name keeps it`() {
        assertEquals(expected = 0.25.sp, actual = style.forName("Read 20 pages").letterSpacing)
        assertEquals(expected = style, actual = style.forName("\u8BFB\u4E66"))
    }
}
