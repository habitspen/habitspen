package com.habitspen.feature.settings.about

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The three pages of the web app that About opens (ST-08), as `links_test.dart`. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
public class LinksTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    @Test
    public fun `the pages are those of the web app`() {
        assertEquals("https://web.habitspen.com/privacy", AboutLink.PRIVACY.address)
        assertEquals("https://web.habitspen.com/terms", AboutLink.TERMS.address)
        assertEquals("https://web.habitspen.com/help", AboutLink.HELP.address)
    }

    @Test
    public fun `a link is handed to the browser`() {
        // An activity starts from here only with a new action, as from a screen.
        val screen = object : android.content.ContextWrapper(app) {
            override fun startActivity(intent: Intent) {
                super.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }

        assertTrue(openLink(screen, AboutLink.TERMS))

        val asked = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, asked.action)
        assertEquals(AboutLink.TERMS.address, asked.dataString)
    }

    @Test
    public fun `a phone without a browser is told apart`() {
        shadowOf(app).checkActivities(true)
        val screen = object : android.content.ContextWrapper(app) {
            override fun startActivity(intent: Intent) {
                super.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }

        assertFalse(openLink(screen, AboutLink.HELP))
    }
}
