package com.habitspen.tooling.lintrules

import com.android.tools.lint.client.api.UElementHandler
import com.android.tools.lint.detector.api.Category
import com.android.tools.lint.detector.api.Detector
import com.android.tools.lint.detector.api.Implementation
import com.android.tools.lint.detector.api.Issue
import com.android.tools.lint.detector.api.JavaContext
import com.android.tools.lint.detector.api.Scope
import com.android.tools.lint.detector.api.Severity
import com.android.tools.lint.detector.api.SourceCodeScanner
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.uast.UCallExpression
import org.jetbrains.uast.UElement
import org.jetbrains.uast.UImportStatement

/**
 * HP10: enforces API ownership boundaries (02b F23 / §4, stage-a.md §2.6).
 *
 * Stage A5 rows:
 * - `android.database.sqlite` / `AndroidSQLiteDriver`: test sources only
 * - `androidx.sqlite`: `:core:database` and `AppGraph.kt` only
 * - `HabitsDb`: `:core:database`, `:core:data`, `:core:testing`, and `AppGraph.kt` only
 * - `Mutex(...)` / `synchronized(...)`: `WriteGate.kt`, `HabitsDb.kt`, `Figures.kt` only
 * - `CoroutineScope(...)` / `Channel(...)` / `MutableSharedFlow(...)`: `*Graph.kt` and `:core:data` only
 */
public class ApiOwnerDetector :
    Detector(),
    SourceCodeScanner {

    override fun getApplicableUastTypes(): List<Class<out UElement>> = listOf(
        UImportStatement::class.java,
        UCallExpression::class.java,
    )

    override fun createUastHandler(context: JavaContext): UElementHandler = object : UElementHandler() {
        override fun visitImportStatement(node: UImportStatement) {
            val reference = node.importReference?.asSourceString() ?: return
            val location = FileLocation.from(context)
            checkImport(context, node, reference, location)
        }

        override fun visitCallExpression(node: UCallExpression) {
            val location = FileLocation.from(context)
            val methodName = node.methodName ?: return
            val resolvedFqn = resolveCallFqn(node)
            checkCall(context, node, methodName, resolvedFqn, location)
        }
    }

    private fun checkImport(context: JavaContext, node: UElement, imported: String, location: FileLocation) {
        when {
            isPlatformSqliteReference(imported) -> {
                if (!location.isTest) {
                    report(
                        context,
                        node,
                        "`$imported` (platform SQLite) is allowed in test sources only (02b F23 / HP10)",
                    )
                }
            }

            isAndroidxSqliteReference(imported) -> {
                if (!location.allowsAndroidxSqlite) {
                    report(
                        context,
                        node,
                        "`$imported` is owned by `:core:database` and `AppGraph.kt` (02b F23 / HP10)",
                    )
                }
            }

            imported == HABITS_DB_FQN -> {
                if (!location.allowsHabitsDb) {
                    report(
                        context,
                        node,
                        "`HabitsDb` is owned by `:core:database`, `:core:data`, and `AppGraph.kt` (02b F23 / HP10)",
                    )
                }
            }
        }
    }

    private fun checkCall(
        context: JavaContext,
        node: UCallExpression,
        methodName: String,
        resolvedFqn: String?,
        location: FileLocation,
    ) {
        when {
            isPlatformSqliteCall(methodName, resolvedFqn) -> {
                if (!location.isTest) {
                    report(
                        context,
                        node,
                        "`$methodName` (platform SQLite) is allowed in test sources only (02b F23 / HP10)",
                    )
                }
            }

            isLockCall(methodName, resolvedFqn) -> {
                if (!location.allowsLocks) {
                    report(
                        context,
                        node,
                        "`$methodName` is allowed only in `WriteGate.kt`, `HabitsDb.kt`, and `Figures.kt` " +
                            "(02b §3.4 / HP10)",
                    )
                }
            }

            isCoroutinePrimitiveCall(methodName, resolvedFqn) -> {
                if (!location.allowsCoroutinePrimitives) {
                    report(
                        context,
                        node,
                        "`$methodName` is allowed only in graphs and `:core:data` (02b §3.3-3.4 / HP10)",
                    )
                }
            }

            methodName == "HabitsDb" && (resolvedFqn == null || resolvedFqn.startsWith(HABITS_DB_FQN)) -> {
                if (!location.allowsHabitsDb) {
                    report(
                        context,
                        node,
                        "`HabitsDb` is owned by `:core:database`, `:core:data`, and `AppGraph.kt` (02b F23 / HP10)",
                    )
                }
            }
        }
    }

    private fun resolveCallFqn(node: UCallExpression): String? {
        val method = node.resolve() ?: return null
        val owner = method.containingClass?.qualifiedName
        return if (owner != null) "$owner.${method.name}" else method.name
    }

    private fun report(context: JavaContext, node: UElement, message: String) {
        context.report(
            issue = ISSUE,
            scope = node,
            location = context.getLocation(node),
            message = message,
        )
    }

    private fun isPlatformSqliteReference(imported: String): Boolean = imported == ANDROID_SQLITE_DRIVER_FQN ||
        imported == "android.database.sqlite" ||
        imported.startsWith("android.database.sqlite.")

    private fun isAndroidxSqliteReference(imported: String): Boolean =
        imported == "androidx.sqlite" || imported.startsWith("androidx.sqlite.")

    private fun isPlatformSqliteCall(methodName: String, resolvedFqn: String?): Boolean =
        methodName == "AndroidSQLiteDriver" ||
            resolvedFqn?.startsWith("android.database.sqlite.") == true ||
            resolvedFqn?.startsWith(ANDROID_SQLITE_DRIVER_FQN) == true

    private fun isLockCall(methodName: String, resolvedFqn: String?): Boolean = when (methodName) {
        "Mutex" -> resolvedFqn == null || resolvedFqn.startsWith("kotlinx.coroutines.sync.")
        "synchronized" -> resolvedFqn == null || resolvedFqn.startsWith("kotlin.")
        else -> false
    }

    private fun isCoroutinePrimitiveCall(methodName: String, resolvedFqn: String?): Boolean = when (methodName) {
        "CoroutineScope" -> resolvedFqn == null || resolvedFqn.startsWith("kotlinx.coroutines.")
        "Channel" -> resolvedFqn == null || resolvedFqn.startsWith("kotlinx.coroutines.channels.")
        "MutableSharedFlow" -> resolvedFqn == null || resolvedFqn.startsWith("kotlinx.coroutines.flow.")
        else -> false
    }

    private data class FileLocation(
        val fileName: String,
        val pkg: String,
        val normalizedPath: String,
        val isTest: Boolean,
    ) {
        val isDatabase: Boolean
            get() = isInModule(packagePrefix = DATABASE_PKG, pathSegment = "/core/database/")

        val isData: Boolean
            get() = isInModule(packagePrefix = DATA_PKG, pathSegment = "/core/data/")

        val isTesting: Boolean
            get() = isInModule(packagePrefix = TESTING_PKG, pathSegment = "/core/testing/")

        val isAppGraph: Boolean
            get() = fileName == "AppGraph.kt"

        val isAnyGraph: Boolean
            get() = fileName.endsWith("Graph.kt")

        val allowsAndroidxSqlite: Boolean
            get() = isDatabase || isAppGraph

        val allowsHabitsDb: Boolean
            get() = isDatabase || isData || isTesting || isAppGraph

        val allowsLocks: Boolean
            get() = (isDatabase && (fileName == "WriteGate.kt" || fileName == "HabitsDb.kt")) ||
                (isData && fileName == "Figures.kt")

        val allowsCoroutinePrimitives: Boolean
            get() = isData || isAnyGraph

        private fun isInModule(packagePrefix: String, pathSegment: String): Boolean =
            pkg == packagePrefix || pkg.startsWith("$packagePrefix.") || normalizedPath.contains(pathSegment)

        companion object {
            fun from(context: JavaContext): FileLocation {
                val path = context.file.path.replace(oldChar = '\\', newChar = '/')
                val ktFile = context.uastFile?.sourcePsi as? KtFile
                return FileLocation(
                    fileName = context.file.name,
                    pkg = ktFile?.packageFqName?.asString().orEmpty(),
                    normalizedPath = path,
                    isTest = isTestSourcePath(path),
                )
            }
        }
    }

    public companion object {
        private const val DATABASE_PKG = "com.habitspen.core.database"
        private const val DATA_PKG = "com.habitspen.core.data"
        private const val TESTING_PKG = "com.habitspen.core.testing"
        private const val HABITS_DB_FQN = "com.habitspen.core.database.HabitsDb"
        private const val ANDROID_SQLITE_DRIVER_FQN = "androidx.sqlite.driver.AndroidSQLiteDriver"

        /** HP10 issue definition. */
        public val ISSUE: Issue = Issue.create(
            id = "HpApiOwner",
            briefDescription = "API used outside its owning module or file (HP10)",
            explanation = "Restricted platform, SQLite, locking, and coroutine APIs may only be used inside " +
                "their designated owning module or file (02b F23 / §4).",
            category = Category.CORRECTNESS,
            priority = 9,
            severity = Severity.ERROR,
            implementation = Implementation(
                ApiOwnerDetector::class.java,
                Scope.JAVA_FILE_SCOPE,
            ),
        )
    }
}
