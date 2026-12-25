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
import org.jetbrains.uast.UCallExpression
import org.jetbrains.uast.UElement
import org.jetbrains.uast.UImportStatement
import org.jetbrains.uast.UMethod
import org.jetbrains.uast.UQualifiedReferenceExpression
import org.jetbrains.uast.USimpleNameReferenceExpression
import org.jetbrains.uast.getParentOfType

/**
 * HP10: enforces API ownership boundaries (02b F23 / F26 / §4, stage-a.md §2.6, stage-b.md §2).
 */
public class ApiOwnerDetector :
    Detector(),
    SourceCodeScanner {

    override fun getApplicableUastTypes(): List<Class<out UElement>> = listOf(
        UImportStatement::class.java,
        UCallExpression::class.java,
        UMethod::class.java,
        UQualifiedReferenceExpression::class.java,
        USimpleNameReferenceExpression::class.java,
    )

    override fun createUastHandler(context: JavaContext): UElementHandler = object : UElementHandler() {
        override fun visitImportStatement(node: UImportStatement) {
            val reference = node.importReference?.asSourceString() ?: return
            checkImport(context, node, reference, ApiFileLocation.from(context))
        }

        override fun visitCallExpression(node: UCallExpression) {
            val methodName = node.methodName ?: return
            val resolvedFqn = resolveApiCallFqn(node)
            checkCall(context, node, methodName, resolvedFqn, ApiFileLocation.from(context))
        }

        override fun visitMethod(node: UMethod) {
            if (!isComposableMethod(node)) return
            for (param in node.uastParameters) {
                val typeName = param.type.canonicalText
                if (ApiOwnerMatchers.isForbiddenStoreType(typeName)) {
                    report(
                        context,
                        param,
                        "`$typeName` must never be passed to a `@Composable` function; read state from a ViewModel " +
                            "(02b §3.3 / HP10)",
                    )
                }
            }
        }

        override fun visitQualifiedReferenceExpression(node: UQualifiedReferenceExpression) {
            val loc = ApiFileLocation.from(context)
            val receiver = node.receiver.asSourceString()
            if (receiver == "HapticFeedbackConstants" && !loc.isDesignSystem) {
                report(context, node, "Haptic ticks belong in `:core:designsystem` (`HpHaptics`) (02b §4 / HP10)")
            }
            val selector = node.selector.asSourceString()
            if (UiApiMatchers.isWindowDisplayMember(selector) && !loc.isApp) {
                report(context, node, "`$selector` window/display API is owned by `:app` (stage-b.md §2 / HP10)")
            }
            checkStoreAccessInsideComposable(context, node, node.getExpressionType()?.canonicalText)
        }

        override fun visitSimpleNameReferenceExpression(node: USimpleNameReferenceExpression) {
            val loc = ApiFileLocation.from(context)
            if (node.identifier == "LocalHapticFeedback" && !loc.isDesignSystem) {
                report(context, node, "Haptic ticks belong in `:core:designsystem` (`HpHaptics`) (02b §4 / HP10)")
            }
            checkStoreAccessInsideComposable(context, node, node.getExpressionType()?.canonicalText)
        }
    }

    private fun checkImport(context: JavaContext, node: UElement, imported: String, loc: ApiFileLocation) {
        val message = checkDataImport(imported, loc) ?: checkUiImport(imported, loc)
        if (message != null) report(context, node, message)
    }

    private fun checkDataImport(imported: String, loc: ApiFileLocation): String? = when {
        ApiOwnerMatchers.isPlatformSqliteReference(imported) && !loc.isTest ->
            "`$imported` (platform SQLite) is allowed in test sources only (02b F23 / HP10)"

        ApiOwnerMatchers.isAndroidxSqliteReference(imported) && !loc.allowsAndroidxSqlite ->
            "`$imported` is owned by `:core:database` and `AppGraph.kt` (02b F23 / HP10)"

        imported == ApiOwnerMatchers.HABITS_DB_FQN && !loc.allowsHabitsDb ->
            "`HabitsDb` is owned by `:core:database`, `:core:data`, and `AppGraph.kt` (02b F23 / HP10)"

        else -> null
    }

    private fun checkUiImport(imported: String, loc: ApiFileLocation): String? = when {
        UiApiMatchers.isHapticImport(imported) && !loc.isDesignSystem ->
            "`$imported` is owned by `:core:designsystem` (`HpHaptics`) (02b §4 / HP10)"

        UiApiMatchers.isVibratorImport(imported) && !loc.isDesignSystem && !loc.isReminders ->
            "`$imported` is owned by `:core:reminders` and `:core:designsystem` (02b §4 / HP10)"

        UiApiMatchers.isReminderImport(imported) && !loc.isReminders && !loc.isTest ->
            "`$imported` is owned by `:core:reminders` (02b §4 / HP10)"

        UiApiMatchers.isLockImport(imported) && !loc.isSecurity && !loc.isTest ->
            "`$imported` is owned by `:core:security` (02b §4 / HP10)"

        else -> networkImportProblem(imported, loc)
    }

    private fun networkImportProblem(imported: String, loc: ApiFileLocation): String? = when {
        ApiOwnerMatchers.isOkHttpReference(imported) && !loc.allowsOkHttp ->
            "`$imported` is owned by `:core:network` and `AppGraph.kt` (02b §4 / HP10)"

        imported == ApiOwnerMatchers.JSON_FQN && !loc.allowsJson ->
            "`Json` is for the server's shapes, what the database keeps and a ViewModel's draft (02b §4 / HP10)"

        else -> null
    }

    private fun checkCall(
        context: JavaContext,
        node: UCallExpression,
        methodName: String,
        resolvedFqn: String?,
        loc: ApiFileLocation,
    ) {
        val message = checkDataCall(methodName, resolvedFqn, loc)
            ?: checkUiCall(node, methodName, resolvedFqn, loc)
        if (message != null) report(context, node, message)
    }

    private fun checkDataCall(methodName: String, resolvedFqn: String?, loc: ApiFileLocation): String? = when {
        ApiOwnerMatchers.isPlatformSqliteCall(methodName, resolvedFqn) && !loc.isTest ->
            "`$methodName` (platform SQLite) is allowed in test sources only (02b F23 / HP10)"

        ApiOwnerMatchers.isLockCall(methodName, resolvedFqn) && !loc.allowsLocks ->
            "`$methodName` is allowed only in `WriteGate.kt`, `HabitsDb.kt`, and `Figures.kt` (02b §3.4 / HP10)"

        ApiOwnerMatchers.isCoroutinePrimitiveCall(methodName, resolvedFqn) && !loc.allowsCoroutinePrimitives ->
            "`$methodName` is allowed only in graphs and `:core:data` (02b §3.3-3.4 / HP10)"

        methodName == "HabitsDb" &&
            (resolvedFqn == null || resolvedFqn.startsWith(ApiOwnerMatchers.HABITS_DB_FQN)) &&
            !loc.allowsHabitsDb ->
            "`HabitsDb` is owned by `:core:database`, `:core:data`, and `AppGraph.kt` (02b F23 / HP10)"

        else -> null
    }

    private fun checkUiCall(
        node: UCallExpression,
        methodName: String,
        resolvedFqn: String?,
        loc: ApiFileLocation,
    ): String? = when {
        UiApiMatchers.isAnimationSpecCall(methodName, resolvedFqn) && !loc.isDesignSystem ->
            "`$methodName` animation spec is owned by `:core:designsystem` (`HpMotion`) (02b F26 / HP10)"

        UiApiMatchers.isAnimationWithoutSpec(node, methodName) && !loc.isDesignSystem ->
            "`$methodName` must pass an explicit spec from `HpMotion` outside `:core:designsystem` (02b F26 / HP10)"

        UiApiMatchers.isHapticCall(methodName) && !loc.isDesignSystem ->
            "`$methodName` is owned by `:core:designsystem` (`HpHaptics`) (02b §4 / HP10)"

        UiApiMatchers.isWindowDisplayCall(methodName, resolvedFqn) && !loc.isApp ->
            "`$methodName` window/display API is owned by `:app` (stage-b.md §2 / HP10)"

        else -> null
    }

    private fun checkStoreAccessInsideComposable(context: JavaContext, node: UElement, typeText: String?) {
        val nonNullType = typeText ?: return
        if (!ApiOwnerMatchers.isForbiddenStoreType(nonNullType)) return
        val enclosingMethod = node.getParentOfType<UMethod>(strict = true) ?: return
        if (!isComposableMethod(enclosingMethod)) return
        report(
            context,
            node,
            "`$nonNullType` must never be accessed inside a `@Composable` function; use a ViewModel (02b §3.3 / HP10)",
        )
    }

    private fun isComposableMethod(method: UMethod): Boolean = method.uAnnotations.any { annotation ->
        annotation.qualifiedName == ApiOwnerMatchers.COMPOSABLE_ANNOTATION_FQN ||
            annotation.qualifiedName == "Composable"
    }

    private fun report(context: JavaContext, node: UElement, message: String) {
        context.report(
            issue = ISSUE,
            scope = node,
            location = context.getLocation(node),
            message = message,
        )
    }

    public companion object {
        /** HP10 issue definition. */
        public val ISSUE: Issue = Issue.create(
            id = "HpApiOwner",
            briefDescription = "API used outside its owning module or file (HP10)",
            explanation = "Restricted platform, SQLite, locking, coroutine, animation, haptic, and store APIs may " +
                "only be used inside their designated owning module or file (02b F23 / F26 / §4).",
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
