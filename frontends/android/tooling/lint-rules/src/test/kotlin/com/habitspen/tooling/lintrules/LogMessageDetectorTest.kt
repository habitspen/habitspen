package com.habitspen.tooling.lintrules

import com.android.tools.lint.checks.infrastructure.LintDetectorTest.kotlin
import com.android.tools.lint.checks.infrastructure.TestLintTask.lint
import com.android.tools.lint.checks.infrastructure.TestMode
import org.junit.Test

public class LogMessageDetectorTest {

    private val log = kotlin(
        "src/main/kotlin/android/util/Log.kt",
        """
        package android.util

        object Log {
            @JvmStatic fun w(tag: String, message: String): Int = 0
            @JvmStatic fun w(tag: String, error: Throwable): Int = 0
        }
        """,
    ).indented()

    @Test
    public fun `flags a message built from data and one that is an error`() {
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(
                log,
                kotlin(
                    """
                    package com.habitspen.sample

                    import android.util.Log

                    fun sample(name: String, error: Exception) {
                        Log.w("HabitsPen", "Could not save ${'$'}name")
                        Log.w("HabitsPen", name)
                        Log.w("HabitsPen", error)
                    }
                    """,
                ).indented(),
            )
            .issues(LogMessageDetector.ISSUE)
            .run()
            .expectErrorCount(3)
    }

    @Test
    public fun `allows constant messages`() {
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(
                log,
                kotlin(
                    """
                    package com.habitspen.sample

                    import android.util.Log

                    private const val TAG = "HabitsPen"

                    fun sample() {
                        Log.w(TAG, "Android refused to set a reminder")
                    }
                    """,
                ).indented(),
            )
            .issues(LogMessageDetector.ISSUE)
            .run()
            .expectClean()
    }
}
