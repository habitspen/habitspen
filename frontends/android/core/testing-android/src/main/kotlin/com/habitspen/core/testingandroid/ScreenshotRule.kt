package com.habitspen.core.testingandroid

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.habitspen.core.designsystem.motion.HpHaptics
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpBackdrop
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.AccentId
import com.habitspen.core.model.ThemeId
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import org.robolectric.RuntimeEnvironment

/**
 * JUnit 4 rule wrapping Compose UI test (`v2.createComposeRule`) and Roborazzi screenshot
 * comparison at 360×640 dp with the 0.5% pixel difference ceiling (stage-b.md §8).
 */
public class ScreenshotRule(private val windowHeightDp: Int = DEFAULT_HEIGHT_DP) : TestRule {

    /** Underlying Compose test rule for interaction, semantics, and virtual clock control. */
    public val compose: ComposeContentTestRule = createComposeRule()

    override fun apply(base: Statement, description: Description): Statement {
        val inner = compose.apply(base, description)
        return object : Statement() {
            override fun evaluate() {
                RuntimeEnvironment.setQualifiers("w${DEFAULT_WIDTH_DP}dp-h${windowHeightDp}dp-xhdpi")
                inner.evaluate()
            }
        }
    }

    /**
     * Renders [content] inside [HpTheme] and [HpBackdrop] at [widthDp]×[heightDp] dp with
     * [fontScale] and records or compares `src/test/screenshots/[name].png`.
     */
    public fun capture(
        name: String,
        theme: ThemeId = ThemeId.LIGHT,
        accent: AccentId = AccentId.ORANGE,
        fontScale: Float = DEFAULT_FONT_SCALE,
        widthDp: Int = DEFAULT_WIDTH_DP,
        heightDp: Int = windowHeightDp,
        motionLevel: MotionLevel = MotionLevel.FULL,
        content: @Composable () -> Unit,
    ) {
        compose.setContent {
            val baseDensity = LocalDensity.current.density
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity, fontScale = fontScale),
            ) {
                HpTheme(
                    theme = theme,
                    accent = accent,
                    motion = HpMotion(motionLevel),
                    haptics = HpHaptics(enabled = false) {},
                ) {
                    HpBackdrop(modifier = Modifier.size(width = widthDp.dp, height = heightDp.dp)) {
                        Box(modifier = Modifier.size(width = widthDp.dp, height = heightDp.dp)) {
                            content()
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage(
            filePath = "src/test/screenshots/$name.png",
            roborazziOptions = defaultRoborazziOptions,
        )
    }

    /**
     * Captures the standard 5-shot matrix required by stage-b.md §8: Light, Dark, Black, and
     * Liquid Glass at 1× text plus Light at 2× text.
     */
    public fun captureMatrix(
        baseName: String,
        accent: AccentId = AccentId.ORANGE,
        widthDp: Int = DEFAULT_WIDTH_DP,
        heightDp: Int = windowHeightDp,
        content: @Composable () -> Unit,
    ) {
        var currentTheme by mutableStateOf(ThemeId.LIGHT)
        var currentFontScale by mutableStateOf(DEFAULT_FONT_SCALE)
        compose.setContent {
            val baseDensity = LocalDensity.current.density
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity, fontScale = currentFontScale),
            ) {
                HpTheme(
                    theme = currentTheme,
                    accent = accent,
                    motion = HpMotion(MotionLevel.NONE),
                    haptics = HpHaptics(enabled = false) {},
                ) {
                    HpBackdrop(modifier = Modifier.size(width = widthDp.dp, height = heightDp.dp)) {
                        Box(modifier = Modifier.size(width = widthDp.dp, height = heightDp.dp)) {
                            content()
                        }
                    }
                }
            }
        }
        for (theme in ThemeId.entries) {
            currentTheme = theme
            currentFontScale = DEFAULT_FONT_SCALE
            compose.waitForIdle()
            compose.onRoot().captureRoboImage(
                filePath = "src/test/screenshots/${baseName}_${theme.wire}.png",
                roborazziOptions = defaultRoborazziOptions,
            )
        }
        currentTheme = ThemeId.LIGHT
        currentFontScale = LARGE_FONT_SCALE
        compose.waitForIdle()
        compose.onRoot().captureRoboImage(
            filePath = "src/test/screenshots/${baseName}_light_2x.png",
            roborazziOptions = defaultRoborazziOptions,
        )
    }

    /** Standard Roborazzi comparison options and default viewport metrics. */
    public companion object {
        /** Standard portrait screenshot width in dp (A01 small-screen target). */
        public const val DEFAULT_WIDTH_DP: Int = 360

        /** Standard portrait screenshot height in dp. */
        public const val DEFAULT_HEIGHT_DP: Int = 640

        /** Default 1× text scale. */
        public const val DEFAULT_FONT_SCALE: Float = 1f

        /** Accessibility 2× text scale (stage-b.md §8). */
        public const val LARGE_FONT_SCALE: Float = 2f

        /** Default pixel-difference threshold (0.5%, stage-b.md §8). */
        public const val CHANGE_THRESHOLD: Float = 0.005f

        /** Shared Roborazzi comparison configuration. */
        public val defaultRoborazziOptions: RoborazziOptions = RoborazziOptions(
            compareOptions = RoborazziOptions.CompareOptions(
                changeThreshold = CHANGE_THRESHOLD,
            ),
        )
    }
}
