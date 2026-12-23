package com.habitspen.tooling.lintrules

import com.android.tools.lint.checks.infrastructure.LintDetectorTest.kotlin
import com.android.tools.lint.checks.infrastructure.TestFile
import com.android.tools.lint.checks.infrastructure.TestLintTask.lint
import com.android.tools.lint.checks.infrastructure.TestMode
import org.junit.Test

public class ColorLiteralDetectorTest {

    private val stubs: Array<TestFile> = arrayOf(
        kotlin(
            "src/test/kotlin/androidx/compose/ui/graphics/Color.kt",
            """
            package androidx.compose.ui.graphics

            class Color(val value: Long) {
                companion object {
                    val White: Color get() = error("stub")
                    val Red: Color get() = error("stub")
                    val Transparent: Color get() = error("stub")
                    val Unspecified: Color get() = error("stub")
                }
            }
            """,
        ).indented(),
        kotlin(
            "src/test/kotlin/android/graphics/Color.kt",
            """
            package android.graphics

            object Color {
                fun parseColor(s: String): Int = 0
            }
            """,
        ).indented(),
    )

    @Test
    public fun `flags compose and platform colour literals outside designsystem`() {
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(
                *stubs,
                kotlin(
                    "src/main/kotlin/com/habitspen/app/BadColors.kt",
                    """
                    package com.habitspen.app

                    import android.graphics.Color as PlatformColor
                    import androidx.compose.ui.graphics.Color

                    fun bad() {
                        val a = Color(0xFFEA580C)
                        val b = Color.Red
                        val c = PlatformColor.parseColor("#FFFFFF")
                    }
                    """,
                ).indented(),
            )
            .issues(ColorLiteralDetector.ISSUE)
            .run()
            .expectErrorCount(4)
    }

    @Test
    public fun `allows colour literals inside designsystem and Transparent sentinel anywhere`() {
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(
                *stubs,
                kotlin(
                    "src/main/kotlin/com/habitspen/core/designsystem/Tokens.kt",
                    """
                    package com.habitspen.core.designsystem

                    import androidx.compose.ui.graphics.Color

                    val Orange = Color(0xFFEA580C)
                    val PureWhite = Color.White
                    """,
                ).indented(),
                kotlin(
                    "src/main/kotlin/com/habitspen/app/GoodColors.kt",
                    """
                    package com.habitspen.app

                    import androidx.compose.ui.graphics.Color

                    val clear = Color.Transparent
                    val none = Color.Unspecified
                    """,
                ).indented(),
            )
            .issues(ColorLiteralDetector.ISSUE)
            .run()
            .expectClean()
    }
}
