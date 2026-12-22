package com.habitspen.tooling.lintrules

import com.android.tools.lint.checks.infrastructure.LintDetectorTest.kotlin
import com.android.tools.lint.checks.infrastructure.TestLintTask.lint
import com.android.tools.lint.checks.infrastructure.TestMode
import org.junit.Test

public class InterfaceAllowlistDetectorTest {

    @Test
    public fun `flags non-sealed non-fun interface outside allowlist`() {
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(
                kotlin(
                    "src/main/kotlin/com/habitspen/sample/HabitRepository.kt",
                    """
                    package com.habitspen.sample

                    interface HabitRepository {
                        fun load(): Int
                    }
                    """,
                ).indented(),
            )
            .issues(InterfaceAllowlistDetector.ISSUE)
            .run()
            .expectErrorCount(1)
    }

    @Test
    public fun `allows allowlisted seams, sealed interfaces, fun interfaces, and test interfaces`() {
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(
                kotlin(
                    "src/main/kotlin/com/habitspen/sample/Allowed.kt",
                    """
                    package com.habitspen.sample

                    interface SessionStore
                    sealed interface JournalLink
                    fun interface DayFilter {
                        fun matches(day: Int): Boolean
                    }
                    annotation class CustomMarker
                    """,
                ).indented(),
                kotlin(
                    "src/test/kotlin/com/habitspen/sample/TestFixture.kt",
                    """
                    package com.habitspen.sample

                    interface TestFixture
                    """,
                ).indented(),
            )
            .issues(InterfaceAllowlistDetector.ISSUE)
            .run()
            .expectClean()
    }
}
