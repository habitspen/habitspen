package com.habitspen.feature.auth.login

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.ThemeId
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.core.testingandroid.hasGlassTopLine
import com.habitspen.feature.auth.parts.AuthMainButton
import com.habitspen.feature.auth.welcomeback.WelcomeBackScreen
import com.habitspen.feature.auth.welcomeback.WelcomeBackUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val EMAIL = "someone@example.com"

/** The account pages as they look and what they offer (stage-e-screens.md §3, §4). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class AccountPagesTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val sent = mutableListOf<LogInEvent>()
    private val links = LogInLinks(onBack = {}, onForgotPassword = {}, onTerms = {}, onPrivacy = {})

    private fun show(state: LogInUiState, first: Boolean = false) {
        val shown = if (first) LogInLinks(null, {}, {}, {}) else links
        rule.compose.setContent {
            HpTheme { LogInScreen(state = state, onEvent = { sent += it }, links = shown) }
        }
    }

    @Test
    public fun `the first page offers to start without an account`() {
        show(LogInUiState(hasNoData = true), first = true)

        rule.compose.onNodeWithText("Welcome back.").assertExists()
        rule.compose.onNodeWithText("Start without an account").performScrollTo().performClick()

        assertEquals(listOf<LogInEvent>(LogInEvent.StartWithoutAccount), sent)
    }

    @Test
    public fun `on Liquid Glass the server button has the light line along its top`() {
        rule.compose.setContent {
            HpTheme(theme = ThemeId.GLASS) { LogInScreen(state = LogInUiState(), onEvent = {}, links = links) }
        }

        val button = rule.compose.onNodeWithContentDescription("Self-hosted server").performScrollTo()

        assertTrue(button.hasGlassTopLine())
    }

    @Test
    public fun `a guest waiting for its address reads what to do`() {
        show(LogInUiState(isGuest = true, waitingEmail = EMAIL, email = EMAIL))

        rule.compose.onNodeWithText("Log in to finish.").assertExists()
        rule.compose.onNodeWithText("Waiting for you to confirm $EMAIL. Open the emailed link, then log in.")
            .assertExists()
        rule.compose.onNodeWithText("Start without an account").assertDoesNotExist()
    }

    @Test
    public fun `a taken address offers logging in and a new password`() {
        val mistake = Mistake(Words.Said("An account with this email already exists."), Blame.EMAIL)

        show(LogInUiState(signUp = true, email = EMAIL, mistake = mistake))

        rule.compose.onNodeWithText("Forgot password?").performScrollTo().assertIsDisplayed()
        rule.compose.onNodeWithText("At least 8 characters").assertExists()
    }

    @Test
    public fun `the server button says what it does`() {
        show(LogInUiState())

        rule.compose.onNodeWithContentDescription("Self-hosted server").performScrollTo().performClick()

        assertEquals(listOf<LogInEvent>(LogInEvent.ToggleServer), sent)
    }

    @Test
    public fun `logging in in every theme and in large text`() {
        rule.captureMatrix(baseName = "e4_log_in") {
            LogInScreen(state = LogInUiState(hasNoData = true), onEvent = {}, links = LogInLinks(null, {}, {}, {}))
        }
    }

    @Test
    public fun `signing up with a mistake`() {
        val state = LogInUiState(
            signUp = true,
            name = "Sam",
            email = EMAIL,
            password = "short",
            mistake = Mistake(Words.ShortPassword, Blame.PASSWORD),
        )

        rule.capture("e4_sign_up_mistake", heightDp = 800) {
            LogInScreen(state = state, onEvent = {}, links = links)
        }
    }

    @Test
    public fun `checking the email`() {
        rule.captureMatrix(baseName = "e4_check_email") {
            CheckEmailPage(state = LogInUiState(resendWait = 45), address = EMAIL, onEvent = {})
        }
    }

    @Test
    public fun `the card for a guest's data`() {
        val question = Question.Bring(
            summary = "12 habits and 40 journal entries",
            email = EMAIL,
            fileName = "habits-pen-backup-2026-12-25.json",
        )

        rule.capture("e5_guest_card") {
            QuestionWords(question, onEvent = {}, onSaveBackup = {}) { CardSurface(it) }
        }
    }

    @Test
    public fun `the big buttons are as tall as today's app has them`() {
        val question = Question.Bring(summary = "12 habits", email = EMAIL, fileName = "a.json")

        rule.compose.setContent {
            HpTheme {
                Column {
                    AuthMainButton(spoken = "Go", onClick = {})
                    QuestionWords(question, onEvent = {}, onSaveBackup = {}) { CardSurface(it) }
                }
            }
        }

        rule.compose.onNodeWithContentDescription("Go").assertHeightIsAtLeast(60.dp)
        rule.compose.onNodeWithText("Add them to my account").assertHeightIsAtLeast(56.dp)
    }

    @Test
    public fun `the card says that the backup file was saved`() {
        val question = Question.Bring(summary = "12 habits", email = EMAIL, fileName = "a.json", isRemoving = true)
        val state = LogInUiState(question = question, backup = BackupNews(number = 1, isSaved = true))

        rule.compose.setContent {
            HpTheme {
                LogInPage(state = state, onEvent = {}, onBack = null, onForgotPassword = {}, web = WebPages({}, {}))
            }
        }

        rule.compose.onNodeWithText("Backup file saved.").assertIsDisplayed()
    }

    @Test
    public fun `a hidden password is handed to accessibility as dots`() {
        rule.compose.setContent {
            HpTheme { LogInScreen(state = LogInUiState(password = "open sesame"), onEvent = {}, links = links) }
        }
        val field = rule.compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))

        field.assert(hands(SemanticsProperties.EditableText, "\u2022".repeat(11)))
        // Autofill reads this one, so a password manager still gets the password itself.
        field.assert(hands(SemanticsProperties.InputText, "open sesame"))

        rule.compose.onNodeWithContentDescription("Show password").performScrollTo().performClick()
        field.assert(hands(SemanticsProperties.EditableText, "open sesame"))
    }

    private fun hands(key: SemanticsPropertyKey<AnnotatedString>, text: String) =
        SemanticsMatcher.expectValue(key, AnnotatedString(text))

    @Test
    public fun `the greeting while the account arrives`() {
        val state = WelcomeBackUiState(firstName = "Sam", hasNoHabits = false, isSyncing = true, downloadedRows = 1234)

        rule.captureMatrix(baseName = "e4_welcome_back") {
            WelcomeBackScreen(state = state, isMoving = false, onDone = {})
        }
    }

    /** Today's app gives its text fields its toolkit's wider spacing, 0.5 where a style names none. */
    @Test
    public fun `the fields have the spacing of today's fields`() {
        show(LogInUiState(email = EMAIL))

        assertEquals(0.5f, rule.compose.onAllNodes(hasSetTextAction())[0].spacing())
    }

    private fun SemanticsNodeInteraction.spacing(): Float {
        val found = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(found)
        return found.single().layoutInput.style.letterSpacing.value
    }
}
