package com.habitspen.tooling.lintrules

import com.android.tools.lint.checks.infrastructure.LintDetectorTest.kotlin
import com.android.tools.lint.checks.infrastructure.TestLintTask.lint
import org.junit.Test

public class SuppressReasonDetectorTest {

    @Test
    public fun `flags Suppress and OptIn without reason comment`() {
        lint()
            .allowMissingSdk()
            .files(
                kotlin(
                    """
                    package com.habitspen.sample

                    @Suppress("MagicNumber")
                    val count = 42

                    @OptIn(ExperimentalStdlibApi::class)
                    fun sample() = Unit
                    """,
                ).indented(),
            )
            .issues(SuppressReasonDetector.ISSUE)
            .run()
            .expectErrorCount(2)
    }

    @Test
    public fun `flags suppressing a gate rule even with a reason`() {
        lint()
            .allowMissingSdk()
            .files(
                kotlin(
                    """
                    package com.habitspen.sample

                    // Reason: trying to bypass a gate rule
                    @Suppress("HpForbiddenTypeName")
                    class DayHelper
                    """,
                ).indented(),
            )
            .issues(SuppressReasonDetector.ISSUE)
            .run()
            .expectErrorCount(1)
    }

    @Test
    public fun `allows Suppress and OptIn with reason comment for non-gate rule`() {
        lint()
            .allowMissingSdk()
            .files(
                kotlin(
                    """
                    package com.habitspen.sample

                    // Reason: mirrors fixed wire format constant
                    @Suppress("MagicNumber")
                    val count = 42

                    // Reason: standard library hex API needed for hash formatting
                    @OptIn(ExperimentalStdlibApi::class)
                    fun sample() = Unit
                    """,
                ).indented(),
            )
            .issues(SuppressReasonDetector.ISSUE)
            .run()
            .expectClean()
    }
}
