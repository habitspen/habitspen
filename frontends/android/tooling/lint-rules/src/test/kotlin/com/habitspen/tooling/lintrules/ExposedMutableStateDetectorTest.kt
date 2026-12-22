package com.habitspen.tooling.lintrules

import com.android.tools.lint.checks.infrastructure.LintDetectorTest.kotlin
import com.android.tools.lint.checks.infrastructure.TestLintTask.lint
import com.android.tools.lint.checks.infrastructure.TestMode
import org.junit.Test

public class ExposedMutableStateDetectorTest {

    @Test
    public fun `flags exposed mutable collections, MutableStateFlow, and core model vars`() {
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(
                kotlin(
                    "src/main/kotlin/kotlinx/coroutines/flow/MutableStateFlow.kt",
                    """
                    package kotlinx.coroutines.flow

                    interface MutableStateFlow<T>
                    """,
                ).indented(),
                kotlin(
                    "src/main/kotlin/com/habitspen/sample/LeakyState.kt",
                    """
                    package com.habitspen.sample

                    import kotlinx.coroutines.flow.MutableStateFlow

                    class LeakyState(val flow: MutableStateFlow<Int>) {
                        val tags: MutableList<String> = mutableListOf()
                        val inferred = mutableSetOf<String>()
                    }
                    """,
                ).indented(),
                kotlin(
                    "src/main/kotlin/com/habitspen/core/model/MutableRecord.kt",
                    """
                    package com.habitspen.core.model

                    class MutableRecord(var name: String) {
                        var count: Int = 0
                    }
                    """,
                ).indented(),
            )
            .issues(ExposedMutableStateDetector.ISSUE)
            .run()
            .expectErrorCount(5)
    }

    @Test
    public fun `allows private mutable backing state and immutable core model records`() {
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(
                kotlin(
                    "src/main/kotlin/com/habitspen/core/model/ImmutableRecord.kt",
                    """
                    package com.habitspen.core.model

                    data class ImmutableRecord(val name: String, val tags: List<String>) {
                        fun countLocal(): Int {
                            var total = 0
                            for (tag in tags) {
                                total += tag.length
                            }
                            return total
                        }
                    }
                    """,
                ).indented(),
                kotlin(
                    "src/main/kotlin/com/habitspen/sample/Encapsulated.kt",
                    """
                    package com.habitspen.sample

                    class Encapsulated {
                        private val backing = mutableListOf<String>()
                        val items: List<String> = backing
                        private var counter = 0
                    }
                    """,
                ).indented(),
            )
            .issues(ExposedMutableStateDetector.ISSUE)
            .run()
            .expectClean()
    }
}
