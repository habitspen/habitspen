package com.habitspen.feature.settings.account

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.habitspen.core.data.GuestChoice
import com.habitspen.core.data.LogInResult
import com.habitspen.core.data.Mode
import com.habitspen.core.data.NewHabit
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testing.Fate
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.settings.AccountPhone
import com.habitspen.feature.settings.EMAIL
import com.habitspen.feature.settings.PASSWORD
import com.habitspen.feature.settings.onAccountPhone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.time.LocalDate

/** **Sign out of this phone?** says what would be lost, and takes the account's data with it (ST-02). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class SignOutCardTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val events = mutableListOf<AccountEvent>()

    private fun show(question: SignOutQuestion) {
        rule.compose.setContent { HpTheme { SignOutCard(question = question, onEvent = { events += it }) } }
    }

    private fun shows(words: String) {
        rule.compose.onNodeWithText(words).assertExists()
    }

    @Test
    public fun `with nothing waiting the data stays on the server`() {
        show(SignOutQuestion(waiting = 0))

        shows("Sign out of this phone?")
        shows("Your data is removed from this phone. It stays on the server and comes back when you log in again.")
        rule.compose.onNodeWithText("Sign out").performClick()
        rule.compose.onNodeWithText("Stay signed in").performClick()
        assertEquals(listOf(AccountEvent.SignOut, AccountEvent.StaySignedIn), events)
    }

    /** Android's own shade is far lighter than the theme's, which today's app uses. */
    @Test
    public fun `the page behind the card is shaded as deep as in today's app`() {
        show(SignOutQuestion(waiting = 0))
        rule.compose.waitForIdle()

        val window = checkNotNull(ShadowDialog.getLatestDialog().window)

        assertEquals(0x6B / 255f, window.attributes.dimAmount, 0.005f)
    }

    @Test
    public fun `changes that haven't synced are counted`() {
        show(SignOutQuestion(waiting = 3))

        shows("Habits Pen’s data is removed from this phone. 3 changes haven’t synced yet and would be lost.")
    }

    @Test
    public fun `one change is one`() {
        show(SignOutQuestion(waiting = 1))

        shows("Habits Pen’s data is removed from this phone. 1 change hasn’t synced yet and would be lost.")
    }

    @Test
    public fun `while it signs out neither answer takes a tap`() {
        show(SignOutQuestion(waiting = 0, isSigningOut = true))

        rule.compose.onNodeWithText("Signing out…").assertIsNotEnabled()
        rule.compose.onNodeWithText("Stay signed in").performClick()
        assertEquals(emptyList<AccountEvent>(), events)
    }

    @Test
    public fun `during a guest's move it asks once more`() {
        show(SignOutQuestion(waiting = 2, unfinishedFor = "sam@example.com"))

        shows(
            "This phone still holds habits that haven’t reached sam@example.com. " +
                "Log in to sam@example.com to keep them, or delete them from this phone.",
        )
        shows("Log out anyway")
    }

    @Test
    public fun `signing out empties the phone`() {
        onAccountPhone {
            val model = AccountViewModel(store)
            val state = watch(model.state)
            server.online = false
            addHabit("Walk")

            model.onEvent(AccountEvent.AskSignOut)
            settle()
            assertEquals(1, state.value.signOut?.waiting)
            model.onEvent(AccountEvent.SignOut)
            settle()

            assertEquals(Mode.SIGNED_OUT, snapshot.meta.mode)
            assertEquals(emptyList<String>(), snapshot.habits.map { it.name })
        }
    }

    @Test
    public fun `Stay signed in changes nothing`() {
        onAccountPhone {
            val model = AccountViewModel(store)
            val state = watch(model.state)
            model.onEvent(AccountEvent.AskSignOut)
            settle()
            assertNotNull(state.value.signOut)

            model.onEvent(AccountEvent.StaySignedIn)
            settle()

            assertNull(state.value.signOut)
            assertEquals(Mode.SIGNED_IN, snapshot.meta.mode)
        }
    }

    @Test
    public fun `an unfinished move takes a second yes`() {
        onAccountPhone(signIn = { moveGuestWithoutUpload() }) {
            val model = AccountViewModel(store)
            val state = watch(model.state)
            model.onEvent(AccountEvent.AskSignOut)
            settle()

            model.onEvent(AccountEvent.SignOut)
            settle()

            assertEquals(EMAIL, state.value.signOut?.unfinishedFor)
            assertEquals(Mode.SIGNED_IN, snapshot.meta.mode)
            model.onEvent(AccountEvent.SignOut)
            settle()
            assertEquals(Mode.SIGNED_OUT, snapshot.meta.mode)
        }
    }

    private suspend fun AccountPhone.addHabit(name: String) {
        store.habits.add(
            NewHabit(
                name = name,
                kind = HabitKind.CHECK,
                weekdays = WeekdayMask.EVERY_DAY,
                startDate = LocalDate.of(2026, 12, 25),
            ),
        )
        settle()
    }

    /** A guest logs in and adds the phone's data, but nothing gets up to the server. */
    private suspend fun AccountPhone.moveGuestWithoutUpload() {
        store.startGuest()
        addHabit("Walk")
        server.fate = { if (it.asked == "POST /sync") Fate.LOST_ON_THE_WAY else Fate.ANSWERED }
        val asked = store.account.logIn(server = server.address, email = EMAIL, password = PASSWORD)
        val choice: GuestChoice = (asked as LogInResult.Choose).choice
        assertEquals(LogInResult.Moving, store.account.finishGuestLogIn(choice, addPhoneData = true))
        settle()
    }
}
