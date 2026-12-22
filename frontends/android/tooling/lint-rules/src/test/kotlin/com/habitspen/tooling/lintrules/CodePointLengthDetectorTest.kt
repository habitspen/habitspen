package com.habitspen.tooling.lintrules

import com.android.tools.lint.checks.infrastructure.LintDetectorTest.kotlin
import com.android.tools.lint.checks.infrastructure.TestLintTask.lint
import com.android.tools.lint.checks.infrastructure.TestMode
import org.junit.Test

public class CodePointLengthDetectorTest {

    @Test
    public fun `flags String length compared with or passed alongside MAX_ constant`() {
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(
                kotlin(
                    "src/main/kotlin/com/habitspen/sample/BadLimits.kt",
                    """
                    package com.habitspen.sample

                    const val MAX_NAME = 100

                    fun tooLong(name: String): Boolean = name.length > MAX_NAME

                    fun clamped(name: String): Int = minOf(name.length, MAX_NAME)
                    """,
                ).indented(),
            )
            .issues(CodePointLengthDetector.ISSUE)
            .run()
            .expectErrorCount(2)
    }

    @Test
    public fun `allows codePointLength and non-limit index loops`() {
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(
                kotlin(
                    "src/main/kotlin/com/habitspen/sample/GoodLimits.kt",
                    """
                    package com.habitspen.sample

                    const val MAX_NAME = 100

                    fun String.codePointLength(): Int = codePointCount(0, length)

                    fun tooLong(name: String): Boolean = name.codePointLength() > MAX_NAME

                    fun scanChars(text: String): Int {
                        var count = 0
                        for (i in 0 until text.length) {
                            if (text[i] == 'a') count++
                        }
                        return count
                    }
                    """,
                ).indented(),
            )
            .issues(CodePointLengthDetector.ISSUE)
            .run()
            .expectClean()
    }
}
