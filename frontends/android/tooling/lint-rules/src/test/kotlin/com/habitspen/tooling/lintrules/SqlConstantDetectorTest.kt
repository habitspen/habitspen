package com.habitspen.tooling.lintrules

import com.android.tools.lint.checks.infrastructure.LintDetectorTest.kotlin
import com.android.tools.lint.checks.infrastructure.TestLintTask.lint
import com.android.tools.lint.checks.infrastructure.TestMode
import org.junit.Test

public class SqlConstantDetectorTest {

    @Test
    public fun `flags inline SQL strings and non-Sql-object prepare calls in core database`() {
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(
                kotlin(
                    "src/main/kotlin/com/habitspen/core/database/BadQueries.kt",
                    """
                    package com.habitspen.core.database

                    class FakeConn {
                        fun prepare(sql: String) {}
                        fun execSQL(sql: String) {}
                    }

                    private const val LOOSE_SQL = "SELECT * FROM habits"

                    fun runBad(conn: FakeConn, dynamicSql: String) {
                        conn.prepare(dynamicSql)
                        conn.execSQL("DELETE FROM habits")
                        conn.prepare(LOOSE_SQL)
                    }
                    """,
                ).indented(),
            )
            .issues(SqlConstantDetector.ISSUE)
            .run()
            .expectErrorCount(5)
    }

    @Test
    public fun `allows const vals inside Sql objects passed to prepare`() {
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(
                kotlin(
                    "src/main/kotlin/com/habitspen/core/database/GoodQueries.kt",
                    """
                    package com.habitspen.core.database

                    class FakeConn {
                        fun prepare(sql: String) {}
                    }

                    object HabitSql {
                        const val SELECT_LIVE: String = "SELECT id FROM habits WHERE deleted = 0"
                    }

                    fun runGood(conn: FakeConn) {
                        conn.prepare(HabitSql.SELECT_LIVE)
                    }
                    """,
                ).indented(),
            )
            .issues(SqlConstantDetector.ISSUE)
            .run()
            .expectClean()
    }
}
