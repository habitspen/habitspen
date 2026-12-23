package com.habitspen.app.cannotopen

import com.habitspen.app.R
import com.habitspen.app.TRIM_LEVEL_RUNNING_CRITICAL
import com.habitspen.app.TRIM_LEVEL_RUNNING_LOW
import com.habitspen.app.shouldTrimMemory
import com.habitspen.core.database.OpenProblem
import org.junit.jupiter.api.Assertions.assertEquals
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Verifies every [OpenProblem] maps to its exact text resource and diagnostic code from 04 §5.3,
 * and verifies [shouldTrimMemory] thresholds from 04 §9 (stage-a.md §3 A7). Parity: SH-16.
 */
class OpenProblemTextTest {

    @Test
    fun `every OpenProblem maps to its exact string resource and problem code`() {
        val full = openProblemText(OpenProblem.StorageFull)
        assertEquals(R.string.app_cannot_open_title, full.titleResId)
        assertEquals(R.string.app_cannot_open_body_full, full.bodyResId)
        assertEquals(R.string.app_cannot_open_try_again, full.tryAgainResId)
        assertEquals("DB-FULL", full.code)

        val newer = openProblemText(OpenProblem.NewerVersion(found = 4))
        assertEquals(R.string.app_cannot_open_title, newer.titleResId)
        assertEquals(R.string.app_cannot_open_body_newer, newer.bodyResId)
        assertEquals(R.string.app_cannot_open_try_again, newer.tryAgainResId)
        assertEquals("DB-NEWER-4", newer.code)

        val corrupt = openProblemText(OpenProblem.Corrupt)
        assertEquals(R.string.app_cannot_open_title, corrupt.titleResId)
        assertEquals(R.string.app_cannot_open_body_corrupt_or_io, corrupt.bodyResId)
        assertEquals(R.string.app_cannot_open_try_again, corrupt.tryAgainResId)
        assertEquals("DB-CORRUPT", corrupt.code)

        val io = openProblemText(OpenProblem.Io)
        assertEquals(R.string.app_cannot_open_title, io.titleResId)
        assertEquals(R.string.app_cannot_open_body_corrupt_or_io, io.bodyResId)
        assertEquals(R.string.app_cannot_open_try_again, io.tryAgainResId)
        assertEquals("DB-IO", io.code)
    }

    @Test
    fun `strings xml holds the exact cannot-open texts from 04 section 5_3`() {
        val strings = parseStringsXml(File("src/main/res/values/strings.xml"))
        assertEquals("Habits Pen can't open your data", strings["app_cannot_open_title"])
        assertEquals(
            "Your phone is out of space. Free up some space, then tap Try again. Nothing has been deleted.",
            strings["app_cannot_open_body_full"],
        )
        assertEquals(
            "Your data was saved by a newer version of Habits Pen. Update the app from Google Play. " +
                "Nothing has been deleted.",
            strings["app_cannot_open_body_newer"],
        )
        assertEquals(
            "Something in the saved data can't be read. Nothing has been deleted. Tap Try again.",
            strings["app_cannot_open_body_corrupt_or_io"],
        )
        assertEquals("Problem code: %1\$s", strings["app_cannot_open_code_format"])
        assertEquals("Try again", strings["app_cannot_open_try_again"])
    }

    @Test
    fun `shouldTrimMemory ignores moderate and ui-hidden and trims low, critical, and background`() {
        assertFalse(shouldTrimMemory(5))
        assertTrue(shouldTrimMemory(TRIM_LEVEL_RUNNING_LOW))
        assertTrue(shouldTrimMemory(TRIM_LEVEL_RUNNING_CRITICAL))
        assertFalse(shouldTrimMemory(20))
        assertTrue(shouldTrimMemory(40))
        assertTrue(shouldTrimMemory(60))
        assertTrue(shouldTrimMemory(80))
    }

    private fun parseStringsXml(file: File): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        val out = LinkedHashMap<String, String>()
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            val name = node.attributes.getNamedItem("name").nodeValue
            val unescaped = node.textContent.replace(oldValue = "\\'", newValue = "'")
            out[name] = unescaped
        }
        return out.toMap()
    }
}
