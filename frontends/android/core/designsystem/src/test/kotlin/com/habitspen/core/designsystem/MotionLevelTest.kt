package com.habitspen.core.designsystem

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.motion.resolveMotionLevel
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import kotlin.test.Test
import kotlin.test.assertIs

/**
 * SH-10. Verifies the three motion levels (`FULL`, `FADES`, `NONE`) and every spec/duration
 * answered by [HpMotion] (stage-b.md §6.1).
 */
public class MotionLevelTest {

    @Test
    public fun `resolveMotionLevel prioritizes Android Remove animations over in-app Reduce motion`() {
        assertEquals(MotionLevel.FULL, resolveMotionLevel(reduceMotion = false, transitionScale = 1f))
        assertEquals(MotionLevel.FADES, resolveMotionLevel(reduceMotion = true, transitionScale = 1f))
        assertEquals(MotionLevel.NONE, resolveMotionLevel(reduceMotion = false, transitionScale = 0f))
        assertEquals(MotionLevel.NONE, resolveMotionLevel(reduceMotion = true, transitionScale = 0f))
    }

    @Test
    public fun `FULL motion keeps normal durations and animated specs`() {
        val motion = HpMotion(MotionLevel.FULL)
        assertTrue(motion.isFull)
        assertFalse(motion.disableMotion)
        assertEquals(240, motion.durationMillis(240))
        assertEquals(360, motion.fadeMillis(360))
        assertEquals(360, motion.themeFadeMillis())
        assertEquals(780, motion.launchSettleMillis())

        val slideSpec = assertIs<TweenSpec<Float>>(motion.slide<Float>(240))
        assertEquals(240, slideSpec.durationMillis)
        val fadeSpec = assertIs<TweenSpec<Float>>(motion.fade<Float>(220))
        assertEquals(220, fadeSpec.durationMillis)
        assertIs<TweenSpec<Float>>(motion.spring<Float>(340))
        assertIs<SpringSpec<Float>>(motion.physicsSpring<Float>())
    }

    @Test
    public fun `FADES motion snaps movement and uses 120ms fades`() {
        val motion = HpMotion(MotionLevel.FADES)
        assertTrue(motion.isFadesOnly)
        assertTrue(motion.disableMotion)
        assertEquals(0, motion.durationMillis(240))
        assertEquals(120, motion.fadeMillis(360))
        assertEquals(120, motion.themeFadeMillis())
        assertEquals(200, motion.launchSettleMillis())

        assertIs<SnapSpec<Float>>(motion.slide<Float>(240))
        assertIs<SnapSpec<Float>>(motion.spring<Float>(340))
        assertIs<SnapSpec<Float>>(motion.physicsSpring<Float>())
        val fadeSpec = assertIs<TweenSpec<Float>>(motion.fade<Float>(360))
        assertEquals(120, fadeSpec.durationMillis)
    }

    @Test
    public fun `NONE motion snaps every movement and fade to zero`() {
        val motion = HpMotion(MotionLevel.NONE)
        assertTrue(motion.isNone)
        assertTrue(motion.disableMotion)
        assertEquals(0, motion.durationMillis(240))
        assertEquals(0, motion.fadeMillis(360))
        assertEquals(0, motion.themeFadeMillis())
        assertEquals(0, motion.launchSettleMillis())

        assertIs<SnapSpec<Float>>(motion.slide<Float>(240))
        assertIs<SnapSpec<Float>>(motion.fade<Float>(220))
        assertIs<SnapSpec<Float>>(motion.spring<Float>(340))
        assertIs<SnapSpec<Float>>(motion.physicsSpring<Float>())
    }
}
