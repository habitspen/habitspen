package com.habitspen.tooling.lintrules

import com.android.tools.lint.checks.infrastructure.LintDetectorTest.kotlin
import com.android.tools.lint.checks.infrastructure.TestLintTask.lint
import com.android.tools.lint.checks.infrastructure.TestMode
import org.junit.Test

public class LockOwnerTest {

    @Test
    public fun `the fingerprint window belongs to the security module`() {
        val window = kotlin(
            "src/main/kotlin/androidx/biometric/BiometricPrompt.kt",
            """
            package androidx.biometric

            class BiometricPrompt
            """,
        ).indented()
        val asking = { path: String, pkg: String ->
            kotlin(
                path,
                """
                package $pkg

                import androidx.biometric.BiometricPrompt

                class Asks {
                    val prompt: BiometricPrompt? = null
                }
                """,
            ).indented()
        }
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(window, asking("src/main/kotlin/com/habitspen/app/Asks.kt", "com.habitspen.app"))
            .issues(ApiOwnerDetector.ISSUE)
            .run()
            .expectErrorCount(1)
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(window, asking("src/main/kotlin/com/habitspen/core/security/Asks.kt", "com.habitspen.core.security"))
            .issues(ApiOwnerDetector.ISSUE)
            .run()
            .expectClean()
    }
}
