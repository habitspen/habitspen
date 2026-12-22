package com.habitspen.tooling.lintrules

import com.android.tools.lint.checks.infrastructure.LintDetectorTest.kotlin
import com.android.tools.lint.checks.infrastructure.TestLintTask.lint
import com.android.tools.lint.checks.infrastructure.TestMode
import org.junit.Test

public class GlossaryWordsDetectorTest {

    @Test
    public fun `flags avoided glossary words in main sources`() {
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(
                kotlin(
                    "src/main/kotlin/com/habitspen/sample/BadNames.kt",
                    """
                    package com.habitspen.sample

                    class HabitCategory
                    class DailyTask
                    class HabitGroup
                    val inEditMode: Boolean = false
                    fun rearrangeItems(): Unit = Unit
                    """,
                ).indented(),
            )
            .issues(GlossaryWordsDetector.ISSUE)
            .run()
            .expectErrorCount(5)
    }

    @Test
    public fun `allows glossary words, wire category fields in database or sync, and test sources`() {
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(
                kotlin(
                    "src/main/kotlin/com/habitspen/core/model/GoodNames.kt",
                    """
                    package com.habitspen.core.model

                    data class Routine(val name: String)
                    data class Group(val name: String)
                    enum class IconSet { HEALTH }
                    val inEditLayout: Boolean = false
                    """,
                ).indented(),
                kotlin(
                    "src/main/kotlin/com/habitspen/core/database/HabitRow.kt",
                    """
                    package com.habitspen.core.database

                    data class HabitRow(val categoryId: String?)
                    """,
                ).indented(),
                kotlin(
                    "src/test/kotlin/com/habitspen/sample/CategoryTest.kt",
                    """
                    package com.habitspen.sample

                    class CategoryTest
                    """,
                ).indented(),
            )
            .issues(GlossaryWordsDetector.ISSUE)
            .run()
            .expectClean()
    }
}
