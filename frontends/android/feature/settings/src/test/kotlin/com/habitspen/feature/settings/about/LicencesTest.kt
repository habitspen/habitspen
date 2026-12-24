package com.habitspen.feature.settings.about

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Everything that goes into the app is named on the licences page, with its licence (C31). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
public class LicencesTest {

    private val inTheApp: List<String> = File(checkNotNull(System.getProperty("habitspen.appLock")))
        .readLines()
        .filter { "releaseRuntimeClasspath" in it.substringAfter('=', missingDelimiterValue = "") }
        .map { it.substringBeforeLast(':') }

    @Test
    public fun `every library of the release build is in a row`() {
        assertTrue("The lock file named no library", inTheApp.size > 20)
        val missing = inTheApp.filter { library -> licenceRows.none { row -> row.covers.any(library::startsWith) } }

        assertEquals(emptyList<String>(), missing)
    }

    @Test
    public fun `every licence has its words`() {
        val resources = ApplicationProvider.getApplicationContext<Application>().resources
        for (licence in LicenceText.entries) {
            val words = resources.openRawResource(licence.words).bufferedReader().use { it.readText() }
            assertTrue(licence.name, words.length > 200)
        }
    }
}
