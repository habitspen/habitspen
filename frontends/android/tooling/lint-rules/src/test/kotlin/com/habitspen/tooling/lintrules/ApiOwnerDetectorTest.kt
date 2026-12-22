package com.habitspen.tooling.lintrules

import com.android.tools.lint.checks.infrastructure.LintDetectorTest.kotlin
import com.android.tools.lint.checks.infrastructure.TestFile
import com.android.tools.lint.checks.infrastructure.TestLintTask.lint
import com.android.tools.lint.checks.infrastructure.TestMode
import org.junit.Test

public class ApiOwnerDetectorTest {

    private val stubs: Array<TestFile> = arrayOf(
        kotlin(
            "src/test/kotlin/android/database/sqlite/SQLiteDatabase.kt",
            """
            package android.database.sqlite

            class SQLiteDatabase
            """,
        ).indented(),
        kotlin(
            "src/test/kotlin/androidx/sqlite/SQLiteConnection.kt",
            """
            package androidx.sqlite

            interface SQLiteConnection
            """,
        ).indented(),
        kotlin(
            "src/test/kotlin/androidx/sqlite/driver/AndroidSQLiteDriver.kt",
            """
            package androidx.sqlite.driver

            class AndroidSQLiteDriver
            """,
        ).indented(),
        kotlin(
            "src/main/kotlin/com/habitspen/core/database/HabitsDb.kt",
            """
            package com.habitspen.core.database

            class HabitsDb
            """,
        ).indented(),
        kotlin(
            "src/test/kotlin/kotlinx/coroutines/sync/Mutex.kt",
            """
            package kotlinx.coroutines.sync

            interface Mutex
            fun Mutex(): Mutex = object : Mutex {}
            """,
        ).indented(),
        kotlin(
            "src/test/kotlin/kotlinx/coroutines/CoroutineScope.kt",
            """
            package kotlinx.coroutines

            interface CoroutineScope
            fun CoroutineScope(ctx: Any): CoroutineScope = object : CoroutineScope {}
            """,
        ).indented(),
        kotlin(
            "src/test/kotlin/kotlinx/coroutines/channels/Channel.kt",
            """
            package kotlinx.coroutines.channels

            interface Channel<T>
            fun <T> Channel(): Channel<T> = object : Channel<T> {}
            """,
        ).indented(),
        kotlin(
            "src/test/kotlin/kotlinx/coroutines/flow/MutableSharedFlow.kt",
            """
            package kotlinx.coroutines.flow

            interface MutableSharedFlow<T>
            fun <T> MutableSharedFlow(): MutableSharedFlow<T> = object : MutableSharedFlow<T> {}
            """,
        ).indented(),
    )

    @Test
    public fun `flags SQLite, HabitsDb, locks, and coroutine primitives outside owners`() {
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(
                *stubs,
                kotlin(
                    "src/main/kotlin/com/habitspen/feature/today/BadOwners.kt",
                    """
                    package com.habitspen.feature.today

                    import android.database.sqlite.SQLiteDatabase
                    import androidx.sqlite.SQLiteConnection
                    import com.habitspen.core.database.HabitsDb
                    import kotlinx.coroutines.CoroutineScope
                    import kotlinx.coroutines.channels.Channel
                    import kotlinx.coroutines.flow.MutableSharedFlow
                    import kotlinx.coroutines.sync.Mutex

                    fun misuse() {
                        val lock = Mutex()
                        synchronized(lock) { }
                        CoroutineScope(lock)
                        Channel<Int>()
                        MutableSharedFlow<Int>()
                    }
                    """,
                ).indented(),
            )
            .issues(ApiOwnerDetector.ISSUE)
            .run()
            .expectErrorCount(8)
    }

    @Test
    public fun `allows each API inside its designated owner`() {
        lint()
            .allowMissingSdk()
            .testModes(TestMode.DEFAULT)
            .files(
                *stubs,
                kotlin(
                    "src/main/kotlin/com/habitspen/core/database/WriteGate.kt",
                    """
                    package com.habitspen.core.database

                    import androidx.sqlite.SQLiteConnection
                    import kotlinx.coroutines.sync.Mutex

                    class WriteGate {
                        private val lock = Mutex()
                        fun check() {
                            synchronized(lock) { }
                        }
                    }
                    """,
                ).indented(),
                kotlin(
                    "src/main/kotlin/com/habitspen/core/data/Store.kt",
                    """
                    package com.habitspen.core.data

                    import com.habitspen.core.database.HabitsDb
                    import kotlinx.coroutines.CoroutineScope
                    import kotlinx.coroutines.channels.Channel
                    import kotlinx.coroutines.flow.MutableSharedFlow

                    class Store {
                        fun init() {
                            CoroutineScope(Any())
                            Channel<Int>()
                            MutableSharedFlow<Int>()
                        }
                    }
                    """,
                ).indented(),
                kotlin(
                    "src/test/kotlin/com/habitspen/core/database/PlatformSqliteTest.kt",
                    """
                    package com.habitspen.core.database

                    import android.database.sqlite.SQLiteDatabase
                    import androidx.sqlite.driver.AndroidSQLiteDriver

                    class PlatformSqliteTest
                    """,
                ).indented(),
            )
            .issues(ApiOwnerDetector.ISSUE)
            .run()
            .expectClean()
    }
}
