package com.habitspen.tooling.lintrules

import com.android.tools.lint.checks.infrastructure.LintDetectorTest.kotlin
import com.android.tools.lint.checks.infrastructure.TestFile
import com.android.tools.lint.checks.infrastructure.TestLintTask.lint
import com.android.tools.lint.checks.infrastructure.TestMode
import org.junit.Test

public class HardcodedTextDetectorTest {

    private val stubs: Array<TestFile> = arrayOf(
        kotlin(
            "src/test/kotlin/androidx/compose/foundation/text/BasicText.kt",
            """
            package androidx.compose.foundation.text

            fun BasicText(text: String) {}
            fun Text(text: String) {}
            fun Icon(contentDescription: String?) {}
            fun Button(label: String, title: String = "") {}
            fun stringResource(id: Int): String = ""
            """,
        ).indented(),
    )

    @Test
    public fun `flags hardcoded strings in UI main sources`() {
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(
                *stubs,
                kotlin(
                    "src/main/kotlin/com/habitspen/app/BadScreen.kt",
                    """
                    package com.habitspen.app

                    import androidx.compose.foundation.text.BasicText
                    import androidx.compose.foundation.text.Button
                    import androidx.compose.foundation.text.Icon
                    import androidx.compose.foundation.text.Text

                    fun bad(count: Int) {
                        BasicText("Hello")
                        Text("Items: ${'$'}count")
                        Icon(contentDescription = "Close")
                        Button(label = "Save", title = "Edit")
                    }
                    """,
                ).indented(),
            )
            .issues(HardcodedTextDetector.ISSUE)
            .run()
            .expectErrorCount(5)
    }

    @Test
    public fun `allows stringResource, empty strings, animation labels, and tests`() {
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(
                *stubs,
                kotlin(
                    "src/main/kotlin/com/habitspen/app/GoodScreen.kt",
                    """
                    package com.habitspen.app

                    import androidx.compose.foundation.text.BasicText
                    import androidx.compose.foundation.text.Button
                    import androidx.compose.foundation.text.Icon
                    import androidx.compose.foundation.text.stringResource

                    fun animateFloatAsState(target: Float, label: String = ""): Float = target

                    fun good(value: String) {
                        BasicText(stringResource(1))
                        BasicText(value)
                        Icon(contentDescription = null)
                        Icon(contentDescription = "")
                        Button(label = stringResource(2), title = "")
                        animateFloatAsState(1f, label = "press")
                    }
                    """,
                ).indented(),
                kotlin(
                    "src/test/kotlin/com/habitspen/app/ScreenTest.kt",
                    """
                    package com.habitspen.app

                    import androidx.compose.foundation.text.BasicText

                    fun testPreview() {
                        BasicText("Test fixture text")
                    }
                    """,
                ).indented(),
            )
            .issues(HardcodedTextDetector.ISSUE)
            .run()
            .expectClean()
    }
}
