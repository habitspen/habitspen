package com.habitspen.app

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val OLD = "files/habits.db"
private const val OWN = "databases/habits.db"
private const val STORE_REACHED = "the store's turn"

/** Installed over the Flutter app, this one starts with a clean phone, once (stage-f-release.md §5, ADR 0014). */
@RunWith(RobolectricTestRunner::class)
public class OldAppCleanupTest {

    @get:Rule
    public val phone: TemporaryFolder = TemporaryFolder()

    /** What was asked of Android, in order. */
    private val asked = mutableListOf<String>()

    private fun put(path: String) {
        val file = File(phone.root, path)
        file.parentFile?.mkdirs()
        file.writeText("habits")
    }

    private fun start(answer: () -> Boolean = { true }) {
        OldAppCleanup(
            dataDir = phone.root,
            clearUserData = {
                asked += "clear"
                answer()
            },
            waitForTheEnd = { asked += "wait" },
        ).run()
    }

    @Test
    public fun anEmptyPhoneIsLeftAlone() {
        start()

        assertEquals(expected = emptyList(), actual = asked)
    }

    @Test
    public fun anOrdinaryStartIsLeftAlone() {
        put(OWN)

        start()

        assertEquals(expected = emptyList(), actual = asked)
    }

    @Test
    public fun whatTheOldAppLeftIsClearedAndNothingRunsMeanwhile() {
        put(OLD)

        start()

        assertEquals(expected = listOf("clear", "wait"), actual = asked)
        assertTrue(File(phone.root, OLD).exists(), "Only Android deletes the old file")
    }

    @Test
    public fun habitsOfThisAppAreNeverCleared() {
        put(OLD)
        put(OWN)

        start()

        assertEquals(expected = emptyList(), actual = asked)
    }

    @Test
    public fun afterARefusalTheAppStartsAndTheNextStartDoesNotAskAgain() {
        put(OLD)

        start { false }
        assertEquals(expected = listOf("clear"), actual = asked)

        // The start goes on, and the store makes its own database.
        put(OWN)
        start()
        assertEquals(expected = listOf("clear"), actual = asked)
    }

    @Test
    public fun anExceptionIsARefusal() {
        put(OLD)

        start { throw SecurityException("not allowed") }

        assertEquals(expected = listOf("clear"), actual = asked)
    }

    /**
     * The real app: the first thing its start does is ask, and the store comes after the answer. The
     * start ends there, so that no store stays open behind the next test.
     */
    @Test
    public fun theStoreIsNotOpenedBeforeAndroidAnswered() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val data = File(context.applicationInfo.dataDir)
        File(data, OLD).apply { parentFile?.mkdirs() }.writeText("habits")
        val manager = shadowOf(context.getSystemService(ActivityManager::class.java))
        val clearedWhenAsked = mutableListOf<Boolean>()
        val watched = object : ContextWrapper(context.baseContext) {
            // As people get it: a debuggable app sets StrictMode for this whole process.
            override fun getApplicationInfo(): ApplicationInfo = ApplicationInfo(super.getApplicationInfo()).apply {
                flags = flags and ApplicationInfo.FLAG_DEBUGGABLE.inv()
            }

            // Two parts of the start ask for this service: the clean start, then the store.
            override fun getSystemService(name: String): Any? {
                if (name == Context.ACTIVITY_SERVICE) {
                    clearedWhenAsked += manager.isApplicationUserDataCleared
                    if (clearedWhenAsked.size == 2) error(STORE_REACHED)
                }
                return super.getSystemService(name)
            }
        }
        val app = HabitsApplication()
        ReflectionHelpers.callInstanceMethod<Unit>(app, "attach", ClassParameter.from(Context::class.java, watched))

        val end = assertFailsWith<IllegalStateException> { app.onCreate() }

        assertEquals(expected = STORE_REACHED, actual = end.message)
        assertEquals(expected = listOf(false, true), actual = clearedWhenAsked)
        assertFalse(File(data, OWN).exists())
    }
}
