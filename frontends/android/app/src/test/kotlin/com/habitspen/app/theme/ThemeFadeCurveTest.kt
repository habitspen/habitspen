package com.habitspen.app.theme

import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.VectorConverter
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import org.junit.Assert.assertEquals
import org.junit.Test

/** SH-07: the old look leaves as in today's app, slowly at both ends (ease in and out). */
public class ThemeFadeCurveTest {

    @Test
    public fun aQuarterOfTheWayTheOldLookStillCoversTheNewOne() {
        assertEquals(COVER_AT_A_QUARTER, coverAfter(millis = FULL_MS / 4), CLOSE)
    }

    @Test
    public fun halfWayItCoversHalf() {
        assertEquals(HALF, coverAfter(millis = FULL_MS / 2), CLOSE)
    }

    private fun coverAfter(millis: Int): Float {
        val spec = themeFadeSpec(HpMotion(MotionLevel.FULL), FULL_MS).vectorize(Float.VectorConverter)
        return spec.getValueFromNanos(
            playTimeNanos = millis * NANOS_PER_MILLI,
            initialValue = AnimationVector1D(1f),
            targetValue = AnimationVector1D(0f),
            initialVelocity = AnimationVector1D(0f),
        ).value
    }

    private companion object {
        private const val FULL_MS = 360
        private const val NANOS_PER_MILLI = 1_000_000L

        // Flutter's Curves.easeInOutCubic a quarter of the way is about 0.07.
        private const val COVER_AT_A_QUARTER = 0.93f
        private const val HALF = 0.5f
        private const val CLOSE = 0.03f
    }
}
