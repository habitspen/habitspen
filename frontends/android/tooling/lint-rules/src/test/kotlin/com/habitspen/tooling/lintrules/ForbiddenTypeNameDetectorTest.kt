package com.habitspen.tooling.lintrules

import com.android.tools.lint.checks.infrastructure.LintDetectorTest.kotlin
import com.android.tools.lint.checks.infrastructure.TestLintTask.lint
import org.junit.Test

public class ForbiddenTypeNameDetectorTest {

    @Test
    public fun `flags forbidden suffixes and open Base class`() {
        lint()
            .allowMissingSdk()
            .files(
                kotlin(
                    """
                    package com.habitspen.sample

                    class DayHelper
                    class ScoreManager
                    class HabitUseCase
                    abstract class BaseViewModel
                    """,
                ).indented(),
            )
            .issues(ForbiddenTypeNameDetector.ISSUE)
            .run()
            .expectErrorCount(4)
    }

    @Test
    public fun `allows concrete domain names and non-open Base prefix`() {
        lint()
            .allowMissingSdk()
            .files(
                kotlin(
                    """
                    package com.habitspen.sample

                    class HabitStore
                    class DayScore
                    class BaselineProfile
                    """,
                ).indented(),
            )
            .issues(ForbiddenTypeNameDetector.ISSUE)
            .run()
            .expectClean()
    }
}
