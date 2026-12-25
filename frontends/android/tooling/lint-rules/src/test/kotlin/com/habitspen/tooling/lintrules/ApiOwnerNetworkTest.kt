package com.habitspen.tooling.lintrules

import com.android.tools.lint.checks.infrastructure.LintDetectorTest.kotlin
import com.android.tools.lint.checks.infrastructure.TestLintResult
import com.android.tools.lint.checks.infrastructure.TestLintTask.lint
import com.android.tools.lint.checks.infrastructure.TestMode
import org.junit.Test

/** Verifies the rows HP10 got with the server: requests, JSON and the two doors of the store. */
public class ApiOwnerNetworkTest {

    private fun check(vararg files: Pair<String, String>): TestLintResult = lint()
        .allowMissingSdk()
        .allowCompilationErrors()
        .testModes(TestMode.DEFAULT)
        .files(*files.map { (path, source) -> kotlin(path, source).indented() }.toTypedArray())
        .issues(ApiOwnerDetector.ISSUE)
        .run()

    @Test
    public fun `requests belong to the network module and the graph`() {
        check(
            "src/main/kotlin/A.kt" to "package com.habitspen.core.data\nimport okhttp3.OkHttpClient",
            "src/main/kotlin/B.kt" to "package com.habitspen.feature.auth\nimport okhttp3.Request",
        ).expectErrorCount(2)
        check(
            "src/main/kotlin/C.kt" to "package com.habitspen.core.network\nimport okhttp3.OkHttpClient",
            "src/main/kotlin/AppGraph.kt" to "package com.habitspen.app\nimport okhttp3.OkHttpClient",
            "src/main/kotlin/D.kt" to "package com.habitspen.core.testing\nimport okhttp3.Interceptor",
            "src/test/kotlin/ETest.kt" to "package com.habitspen.app\nimport okhttp3.OkHttpClient",
        ).expectClean()
    }

    @Test
    public fun `JSON is read where its shapes are`() {
        val json = "import kotlinx.serialization.json.Json"
        check(
            "src/main/kotlin/A.kt" to "package com.habitspen.core.domain\n$json",
            "src/main/kotlin/B.kt" to "package com.habitspen.app\n$json",
        ).expectErrorCount(2)
        check(
            "src/main/kotlin/C.kt" to "package com.habitspen.core.syncprotocol\n$json",
            "src/main/kotlin/D.kt" to "package com.habitspen.core.network\n$json",
            "src/main/kotlin/E.kt" to "package com.habitspen.core.database\n$json",
            "src/main/kotlin/F.kt" to "package com.habitspen.feature.tiles.habit\n$json",
        ).expectClean()
    }

    @Test
    public fun `a composable never gets the doors to the account`() {
        check(
            "src/main/kotlin/androidx/compose/runtime/Composable.kt" to """
                package androidx.compose.runtime

                annotation class Composable
            """,
            "src/main/kotlin/Page.kt" to """
                package com.habitspen.feature.settings

                import androidx.compose.runtime.Composable

                class AccountDoor
                class SyncDoor

                @Composable
                fun Page(account: AccountDoor, sync: SyncDoor) {
                }
            """,
        ).expectErrorCount(2)
    }
}
