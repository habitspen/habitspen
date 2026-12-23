package com.habitspen.tooling.lintrules

import com.android.tools.lint.checks.infrastructure.LintDetectorTest.kotlin
import com.android.tools.lint.checks.infrastructure.TestLintTask.lint
import com.android.tools.lint.checks.infrastructure.TestMode
import org.junit.Test

public class FeaturePublicApiDetectorTest {

    @Test
    public fun `flags public declarations outside the navigation package`() {
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(
                kotlin(
                    "src/main/kotlin/com/habitspen/feature/tiles/editor/Form.kt",
                    """
                    package com.habitspen.feature.tiles.editor

                    class Form
                    public fun open(): Int = 1
                    internal class Draft
                    private val count = 1
                    """,
                ).indented(),
            )
            .issues(FeaturePublicApiDetector.ISSUE)
            .run()
            .expectErrorCount(2)
    }

    @Test
    public fun `allows the navigation package, other modules and tests`() {
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(
                kotlin(
                    "src/main/kotlin/com/habitspen/feature/tiles/navigation/Keys.kt",
                    """
                    package com.habitspen.feature.tiles.navigation

                    public sealed interface TilesKey
                    """,
                ).indented(),
                kotlin(
                    "src/main/kotlin/com/habitspen/core/ui/Texts.kt",
                    """
                    package com.habitspen.core.ui

                    public fun text(): Int = 1
                    """,
                ).indented(),
                kotlin(
                    "src/test/kotlin/com/habitspen/feature/tiles/FormTest.kt",
                    """
                    package com.habitspen.feature.tiles

                    class FormTest
                    """,
                ).indented(),
            )
            .issues(FeaturePublicApiDetector.ISSUE)
            .run()
            .expectClean()
    }
}
