package com.habitspen.feature.today.routines

import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.RoutineId
import com.habitspen.feature.today.DAY
import com.habitspen.feature.today.RoutineCard
import com.habitspen.feature.today.RoutineStatus
import com.habitspen.feature.today.TodayRoutines
import com.habitspen.feature.today.routineRow
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.TestScope
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val FLING = 300f

/** T-05: which Routine card is in the middle, and how the cards get there. */
class CarouselTest {

    private val motion = HpMotion(MotionLevel.FULL)

    private fun cards(count: Int, current: Int? = null, featured: Int? = null, due: Boolean = true) = TodayRoutines(
        cards = List(count) { index ->
            RoutineCard(
                id = RoutineId("r$index"),
                name = "Routine $index",
                icon = IconKey("sun"),
                color = ColorKey.ORANGE,
                time = null,
                status = RoutineStatus.Left(1),
                featured = index == featured,
                finished = 0,
                rows = if (due) listOf(routineRow("Run")) else emptyList(),
            )
        },
        current = current,
    )

    private fun carousel(routines: TodayRoutines) =
        CarouselState(routines = routines, day = DAY, scope = TestScope(Job().apply { cancel() }))

    @Test
    fun `far cards take longer, within 380 to 650 ms`() {
        assertEquals(expected = 380, actual = cardSlideMs(0.4f))
        assertEquals(expected = 380, actual = cardSlideMs(1f))
        assertEquals(expected = 470, actual = cardSlideMs(2f))
        assertEquals(expected = 650, actual = cardSlideMs(4f))
        assertEquals(expected = 650, actual = cardSlideMs(30f))
    }

    @Test
    fun `a released drag settles on the nearest card, a flick on the next`() {
        assertEquals(expected = 1, actual = cardAfterDrag(position = 1.4f, velocityPx = 0f, flingPx = FLING, last = 3))
        assertEquals(expected = 2, actual = cardAfterDrag(position = 1.6f, velocityPx = 0f, flingPx = FLING, last = 3))
        assertEquals(
            expected = 2,
            actual = cardAfterDrag(position = 1.2f, velocityPx = -900f, flingPx = FLING, last = 3),
        )
        assertEquals(
            expected = 1,
            actual = cardAfterDrag(position = 1.8f, velocityPx = 900f, flingPx = FLING, last = 3),
        )
        assertEquals(expected = 3, actual = cardAfterDrag(position = 3f, velocityPx = -900f, flingPx = FLING, last = 3))
        assertEquals(expected = 0, actual = cardAfterDrag(position = 0f, velocityPx = 900f, flingPx = FLING, last = 3))
    }

    @Test
    fun `it opens on the current Routine, else on the next one, else on the first`() {
        assertEquals(expected = 2, actual = carousel(cards(count = 4, current = 2, featured = 1)).active)
        assertEquals(expected = 1, actual = carousel(cards(count = 4, featured = 1)).active)
        assertEquals(expected = 0, actual = carousel(cards(count = 4)).active)
    }

    @Test
    fun `ticks and minutes leave the cards where they are`() {
        val state = carousel(cards(count = 4, current = 1))

        state.follow(cards(count = 4, current = 2), DAY)

        assertEquals(expected = 1, actual = state.active)
    }

    @Test
    fun `another day centres its own Routine and closes the cards`() {
        val state = carousel(cards(count = 4, current = 1))
        state.toggle(RoutineId("r1"))

        state.follow(cards(count = 4, featured = 3), DAY.plusDays(1))

        assertEquals(expected = 3, actual = state.active)
        assertEquals(expected = 3f, actual = state.position)
        assertEquals(expected = emptySet(), actual = state.openIds)
    }

    @Test
    fun `the first habits of the day centre its Routine, until a card was picked`() {
        val waiting = carousel(cards(count = 4, due = false))
        waiting.follow(cards(count = 4, current = 2), DAY)
        assertEquals(expected = 2, actual = waiting.active)

        val picked = carousel(cards(count = 4, due = false))
        picked.dragBy(cards = 1f, motion = motion)
        picked.follow(cards(count = 4, current = 2), DAY)
        assertEquals(expected = 1, actual = picked.active)
    }

    @Test
    fun `a deleted last Routine leaves the one before it in the middle`() {
        val state = carousel(cards(count = 4, current = 3))

        state.follow(cards(count = 3), DAY)

        assertEquals(expected = 2, actual = state.active)
    }

    @Test
    fun `at both ends a swipe belongs to the tabs`() {
        val state = carousel(cards(count = 2))
        assertFalse(state.mayDrag(goingNext = false))
        assertTrue(state.mayDrag(goingNext = true))

        state.dragBy(cards = 5f, motion = motion)

        assertEquals(expected = 1f, actual = state.position)
        assertFalse(state.mayDrag(goingNext = true))
        assertTrue(state.mayDrag(goingNext = false))
    }

    @Test
    fun `sliding to the card in the middle does nothing`() {
        val state = carousel(cards(count = 3, current = 1))

        assertFalse(state.goTo(card = 1, motion = motion))
        assertTrue(state.goTo(card = 2, motion = motion))
    }
}
