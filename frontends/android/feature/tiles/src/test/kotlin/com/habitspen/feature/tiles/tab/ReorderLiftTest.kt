package com.habitspen.feature.tiles.tab

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.IconKey
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val PULL = 60f

/** Six dp at the two pixels a dp of this screen: inside the gap under a row, where today's app is dark. */
private const val UNDER = 12

/** G23. A row in the hand casts today's app's shadow: a `Material` raised by 6 around the row and its gap. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class ReorderLiftTest {

    @get:Rule
    public val compose = createComposeRule()

    private val names = listOf("Read", "Water", "Run")

    private val rows = names.mapIndexed { at, name ->
        ReorderRow.Item(
            look = HabitLook(
                id = HabitId(name),
                name = name,
                kind = HabitKind.CHECK,
                color = ColorKey.BLUE,
                icon = IconKey(""),
            ),
            groupId = null,
            canUp = at > 0,
            canDown = at < names.lastIndex,
        )
    }

    @Test
    fun `the gap under a lifted row is dark`() {
        compose.setContent {
            HpTheme {
                Box(Modifier.fillMaxSize().background(HpTheme.colors.background)) {
                    ReorderList(state = TilesUiState(ready = true, reorder = rows), onEvent = {})
                }
            }
        }
        val before = compose.onRoot().captureToImage().toPixelMap()
        val foot = lastPainted(before)

        val handle = hasContentDescription("Run", substring = true) and
            hasContentDescription("Drag", substring = true)
        compose.onNode(handle)
            .performTouchInput {
                down(center)
                moveBy(Offset(x = 0f, y = viewConfiguration.touchSlop + PULL))
            }
        compose.waitForIdle()

        val after = compose.onRoot().captureToImage().toPixelMap()
        val under = after[after.width / 2, foot + PULL.toInt() + UNDER]
        assertTrue("under the lifted row the page is $under", under.red < SHADED)
    }

    /** The lowest line of pixels that isn't the bare page, down the middle of it. */
    private fun lastPainted(picture: PixelMap): Int =
        (0 until picture.height).last { y -> picture[picture.width / 2, y].red < 0.99f }
}

private const val SHADED = 0.86f
