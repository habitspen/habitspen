package com.habitspen.tooling.lintrules

import com.android.tools.lint.checks.infrastructure.LintDetectorTest.kotlin
import com.android.tools.lint.checks.infrastructure.TestLintTask.lint
import com.android.tools.lint.checks.infrastructure.TestMode
import org.junit.Test

public class ViewModelShapeDetectorTest {

    private val viewModelStub = kotlin(
        "src/main/kotlin/androidx/lifecycle/ViewModel.kt",
        """
        package androidx.lifecycle

        abstract class ViewModel {
            protected open fun onCleared() {}
        }
        """,
    ).indented()

    @Test
    public fun `flags a second public member and a seventh constructor parameter`() {
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(
                viewModelStub,
                kotlin(
                    "src/main/kotlin/com/habitspen/sample/EditorViewModel.kt",
                    """
                    package com.habitspen.sample

                    import androidx.lifecycle.ViewModel

                    internal class EditorViewModel(
                        val a: Int, b: Int, c: Int, d: Int, e: Int, f: Int, g: Int,
                    ) : ViewModel() {
                        val state = 1
                        fun onEvent(event: Int) {}
                        fun save() {}
                    }
                    """,
                ).indented(),
            )
            .issues(ViewModelShapeDetector.ISSUE)
            .run()
            .expectErrorCount(3)
    }

    @Test
    public fun `allows state, onEvent, private members and overrides`() {
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(
                viewModelStub,
                kotlin(
                    "src/main/kotlin/com/habitspen/sample/EditorViewModel.kt",
                    """
                    package com.habitspen.sample

                    import androidx.lifecycle.ViewModel

                    internal class EditorViewModel(private val a: Int, b: Int) : ViewModel() {
                        val state = 1
                        private var busy = false
                        fun onEvent(event: Int) {}
                        private fun save() {}
                        override fun onCleared() {}
                        private data class Session(val id: Int)
                    }
                    """,
                ).indented(),
            )
            .issues(ViewModelShapeDetector.ISSUE)
            .run()
            .expectClean()
    }
}
