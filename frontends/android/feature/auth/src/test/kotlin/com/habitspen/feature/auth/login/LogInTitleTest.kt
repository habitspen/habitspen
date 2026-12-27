package com.habitspen.feature.auth.login

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** At the A15's size, where the longest title only just has room, as it does in today's app. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w384dp-h832dp-450dpi")
public class LogInTitleTest {

    @get:Rule
    public val compose = createComposeRule()

    private fun showSignUp() {
        compose.setContent {
            HpTheme {
                LogInScreen(
                    state = LogInUiState(signUp = true, isGuest = true),
                    onEvent = {},
                    links = LogInLinks(onBack = {}, onForgotPassword = {}, onTerms = {}, onPrivacy = {}),
                )
            }
        }
    }

    @Test
    public fun `a guest's sign-up title stands on one line`() {
        showSignUp()

        val title = compose.onNodeWithText("Create an account.").getUnclippedBoundsInRoot()

        // One line of 42 at 1.04, not two.
        assertTrue("${title.bottom - title.top}", title.bottom - title.top < 60.dp)
    }

    @Test
    public fun `the privacy link is never broken over two lines`() {
        showSignUp()
        val layouts = mutableListOf<TextLayoutResult>()

        compose.onNodeWithText("By signing up", substring = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }

        val line = layouts.single()
        val text = line.layoutInput.text.text
        assertEquals(line.getLineForOffset(text.indexOf("Privacy")), line.getLineForOffset(text.indexOf("Policy")))
    }
}
