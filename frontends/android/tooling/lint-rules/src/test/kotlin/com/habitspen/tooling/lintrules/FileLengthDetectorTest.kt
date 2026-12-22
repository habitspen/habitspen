package com.habitspen.tooling.lintrules

import com.android.tools.lint.checks.infrastructure.LintDetectorTest.kotlin
import com.android.tools.lint.checks.infrastructure.TestLintTask.lint
import com.android.tools.lint.checks.infrastructure.TestMode
import org.junit.Test

public class FileLengthDetectorTest {

    @Test
    public fun `flags main Kotlin file over 400 lines`() {
        val body = buildString {
            appendLine("package com.habitspen.sample")
            appendLine("class TooLong {")
            repeat(399) { appendLine("    // line $it") }
            appendLine("}")
        }
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(kotlin("src/main/kotlin/com/habitspen/sample/TooLong.kt", body))
            .issues(FileLengthDetector.ISSUE)
            .run()
            .expectErrorCount(1)
    }

    @Test
    public fun `flags test Kotlin file over 600 lines`() {
        val body = buildString {
            appendLine("package com.habitspen.sample")
            appendLine("class TooLongTest {")
            repeat(599) { appendLine("    // line $it") }
            appendLine("}")
        }
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(kotlin("src/test/kotlin/com/habitspen/sample/TooLongTest.kt", body))
            .issues(FileLengthDetector.ISSUE)
            .run()
            .expectErrorCount(1)
    }

    @Test
    public fun `allows main file at 400 lines and test file at 500 lines`() {
        val mainBody = buildString {
            appendLine("package com.habitspen.sample")
            appendLine("class ExactLimit {")
            repeat(397) { appendLine("    // line $it") }
            appendLine("}")
        }
        val testBody = buildString {
            appendLine("package com.habitspen.sample")
            appendLine("class LargeTest {")
            repeat(497) { appendLine("    // line $it") }
            appendLine("}")
        }
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(
                kotlin("src/main/kotlin/com/habitspen/sample/ExactLimit.kt", mainBody),
                kotlin("src/test/kotlin/com/habitspen/sample/LargeTest.kt", testBody),
            )
            .issues(FileLengthDetector.ISSUE)
            .run()
            .expectClean()
    }
}
