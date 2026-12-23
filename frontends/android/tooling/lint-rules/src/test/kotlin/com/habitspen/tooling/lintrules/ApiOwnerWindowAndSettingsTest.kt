package com.habitspen.tooling.lintrules

import com.android.tools.lint.checks.infrastructure.LintDetectorTest.kotlin
import com.android.tools.lint.checks.infrastructure.TestLintTask.lint
import com.android.tools.lint.checks.infrastructure.TestMode
import org.junit.Test

/**
 * Verifies HP10 rules added in Stage B3: window/display APIs belong strictly to `:app`, and
 * `DeviceSettings` must never be passed to or accessed inside `@Composable`s.
 */
public class ApiOwnerWindowAndSettingsTest {

    private val stubs = arrayOf(
        kotlin(
            "src/main/kotlin/androidx/compose/runtime/Composable.kt",
            """
            package androidx.compose.runtime

            annotation class Composable
            """,
        ).indented(),
        kotlin(
            "src/main/kotlin/com/habitspen/core/data/DeviceSettings.kt",
            """
            package com.habitspen.core.data

            class DeviceSettings
            """,
        ).indented(),
        kotlin(
            "src/main/kotlin/android/view/WindowStub.kt",
            """
            package android.view

            class Window {
                fun setFlags(flags: Int, mask: Int) {}
                class LayoutParams {
                    var preferredRefreshRate: Float = 0f
                    companion object {
                        const val FLAG_SECURE: Int = 1
                    }
                }
            }
            """,
        ).indented(),
    )

    @Test
    public fun `flags window display APIs outside app and DeviceSettings inside composables`() {
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(
                *stubs,
                kotlin(
                    "src/main/kotlin/com/habitspen/feature/today/BadWindowAndSettings.kt",
                    """
                    package com.habitspen.feature.today

                    import android.view.Window
                    import androidx.compose.runtime.Composable
                    import com.habitspen.core.data.DeviceSettings

                    @Composable
                    fun BadFeature(settings: DeviceSettings, window: Window, lp: Window.LayoutParams) {
                        window.setFlags(Window.LayoutParams.FLAG_SECURE, Window.LayoutParams.FLAG_SECURE)
                        val rate = lp.preferredRefreshRate
                    }
                    """,
                ).indented(),
                kotlin(
                    "src/main/kotlin/com/habitspen/app/GoodWindowOwner.kt",
                    """
                    package com.habitspen.app

                    import android.view.Window

                    fun applyAppWindow(window: Window, lp: Window.LayoutParams) {
                        window.setFlags(Window.LayoutParams.FLAG_SECURE, Window.LayoutParams.FLAG_SECURE)
                        val rate = lp.preferredRefreshRate
                    }
                    """,
                ).indented(),
            )
            .issues(ApiOwnerDetector.ISSUE)
            .run()
            .expectErrorCount(5)
    }
}
