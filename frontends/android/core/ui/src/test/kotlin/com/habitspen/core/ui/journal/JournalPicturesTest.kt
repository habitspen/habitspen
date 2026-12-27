package com.habitspen.core.ui.journal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.model.Mood
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.core.ui.page.BackPill
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val ENTRY = """
    Ran **farther** than *last week*, and __slept__ well. #running

    - legs felt **heavy** at first
    - a second line that is long enough to wrap onto another line

    Tomorrow: *rest*. #rest
""".trimIndent()

/** The drawings the Journal, the Habit page and Stats share. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class JournalPicturesTest {

    @get:Rule
    public val screenshotRule: ScreenshotRule = ScreenshotRule()

    @Test
    public fun entryTextMoodsAndBackPillAcrossThemesAndLargeText() {
        screenshotRule.captureMatrix(baseName = "c1_journal_drawings") {
            Drawings()
        }
    }
}

@Composable
@ReadOnlyComposable
private fun body(): TextStyle = HpType.body(sizeSp = 15f, lineHeightMultiple = 1.5f)

@Composable
private fun Drawings() {
    val style = body().copy(color = HpTheme.colors.ink)
    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BackPill(label = "Stats", spoken = "Back to stats", onClick = {})
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Mood.entries.forEach { MoodChip(it) }
        }
        JournalBodyText(markdown = ENTRY, style = style, onTag = {})
        BasicText(text = "—", style = style)
        JournalPreviewText(markdown = ENTRY, style = style, maxLines = 3)
    }
}
