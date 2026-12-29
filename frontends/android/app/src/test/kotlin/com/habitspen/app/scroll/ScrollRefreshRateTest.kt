package com.habitspen.app.scroll

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val DAY = 20_815L
private const val MS = 1_000_000L

/** Full speed while a page scrolls, 60 Hz otherwise, slower on a phone that can't keep up (SH-14, K26). */
public class ScrollRefreshRateTest {

    private fun mode(id: Int, hz: Float, width: Int = 1080, height: Int = 2400) = ScreenMode(id, width, height, hz)

    // -- Which speeds a screen has

    @Test
    public fun `a 60 Hz phone scrolls at 60`() {
        val speeds = speedsOf(mode(1, 60.000004f), listOf(mode(1, 60.000004f)))
        assertEquals(listOf(Speed(1, 60.000004f)), speeds)
        assertEquals(1, speeds.fastestWithin(null).modeId)
    }

    @Test
    public fun `a 90 Hz phone rests at 60 and scrolls at 90`() {
        val speeds = speedsOf(mode(2, 90f), listOf(mode(1, 60f), mode(2, 90f)))
        assertEquals(Speed(1, 60f), speeds.first())
        assertEquals(Speed(2, 90f), speeds.fastestWithin(null))
    }

    @Test
    public fun `a screen that hides its 60 Hz mode is asked for the rate alone`() {
        val speeds = speedsOf(mode(2, 120f), listOf(mode(2, 120f)))
        assertEquals(listOf(Speed(0, 60f), Speed(2, 120f)), speeds)
    }

    @Test
    public fun `modes of another size and beyond 120 Hz are left alone`() {
        val modes = listOf(mode(1, 60f), mode(2, 120f, width = 1440, height = 3200), mode(3, 144f), mode(4, 90f))
        assertEquals(Speed(4, 90f), speedsOf(mode(1, 60f), modes).fastestWithin(null))
    }

    @Test
    public fun `a slow phone goes from 120 to 90 to 60 and stays there`() {
        val speeds = speedsOf(mode(3, 120f), listOf(mode(1, 60f), mode(2, 90f), mode(3, 120f)))
        assertEquals(90f, speeds.below(120f)?.hz)
        assertEquals(Speed(2, 90f), speeds.fastestWithin(90))
        assertEquals(60f, speeds.below(90f)?.hz)
        assertEquals(Speed(1, 60f), speeds.fastestWithin(60))
        assertNull(speeds.below(60f))
    }

    // -- When it is scrolling

    @Test
    public fun `a tap and a swipe to the side are no scroll`() {
        val watch = ScrollWatch(touchSlop = 16f)
        watch.onDown(x = 500f, y = 1000f)
        watch.onMove(x = 503f, y = 1005f)
        assertFalse(watch.isScrolling(0))
        watch.onMove(x = 300f, y = 1020f)
        assertFalse(watch.isScrolling(0))
        watch.onUp(0)
        assertFalse(watch.isScrolling(0))
    }

    @Test
    public fun `a finger moving up counts before the page moves, and for a second after it is lifted`() {
        val watch = ScrollWatch(touchSlop = 16f)
        watch.onDown(x = 500f, y = 1000f)
        watch.onMove(x = 502f, y = 991f)
        assertTrue(watch.isScrolling(0))
        watch.onUp(5_000)
        assertTrue(watch.isScrolling(5_999))
        assertFalse(watch.isScrolling(6_000))
    }

    @Test
    public fun `a page that glides on counts until a second after it stands still`() {
        val watch = ScrollWatch(touchSlop = 16f)
        watch.onScrolled(5_000)
        assertTrue(watch.isScrolling(5_999))
        assertFalse(watch.isScrolling(6_000))
    }

    // -- When it steps down

    private fun ScrollJudge.scroll(late: Int, of: Int = 100): Boolean {
        repeat(of) { number ->
            val longest = if (number < late) 12 * MS else 7 * MS
            onPicture(PictureTimes(app = longest, renderer = 3 * MS, graphics = 2 * MS), hz = 90f)
        }
        return onScrollEnd()
    }

    private fun warmJudge() = ScrollJudge().apply { repeat(5) { assertFalse(scroll(late = 100)) } }

    @Test
    public fun `three poor scrolls in a row step down, and the next step takes three more`() {
        val judge = warmJudge()
        assertEquals(listOf(false, false, true), List(3) { judge.scroll(late = 30) })
        assertEquals(listOf(false, false, true), List(3) { judge.scroll(late = 30) })
    }

    @Test
    public fun `an even scroll in between, a few late pictures and short scrolls change nothing`() {
        val judge = warmJudge()
        assertFalse(judge.scroll(late = 30))
        assertFalse(judge.scroll(late = 30))
        assertFalse(judge.scroll(late = 0))
        assertFalse(judge.scroll(late = 30))
        assertFalse(judge.scroll(late = 30))
        repeat(20) { assertFalse(judge.scroll(late = 15)) }
        repeat(20) { assertFalse(judge.scroll(late = 20, of = 20)) }
    }

    @Test
    public fun `the parts of a picture are worked on side by side, so only the longest counts`() {
        val judge = warmJudge()
        repeat(10) {
            repeat(100) { judge.onPicture(PictureTimes(app = 9 * MS, renderer = 9 * MS, graphics = 9 * MS), hz = 90f) }
            assertFalse(judge.onScrollEnd())
        }
    }

    // -- What is kept

    @Test
    public fun `a kept speed counts for its version and for two weeks`() {
        val kept = ScrollLimit(hz = 90, version = "5.0.1", epochDay = DAY).toText()
        assertEquals(90, ScrollLimit.hzOf(text = kept, version = "5.0.1", today = DAY + 13))
        assertNull(ScrollLimit.hzOf(text = kept, version = "5.0.1", today = DAY + 14))
        assertNull(ScrollLimit.hzOf(text = kept, version = "5.0.1", today = DAY - 1))
        assertNull(ScrollLimit.hzOf(text = kept, version = "5.0.2", today = DAY))
        for (broken in listOf(null, "", "90", "x|1|5.0.1", "90|x|5.0.1")) {
            assertNull(ScrollLimit.hzOf(text = broken, version = "5.0.1", today = DAY))
        }
    }
}
