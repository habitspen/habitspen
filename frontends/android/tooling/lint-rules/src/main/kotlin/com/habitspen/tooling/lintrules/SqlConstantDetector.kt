package com.habitspen.tooling.lintrules

import com.android.tools.lint.client.api.UElementHandler
import com.android.tools.lint.detector.api.Category
import com.android.tools.lint.detector.api.ConstantEvaluator
import com.android.tools.lint.detector.api.Detector
import com.android.tools.lint.detector.api.Implementation
import com.android.tools.lint.detector.api.Issue
import com.android.tools.lint.detector.api.JavaContext
import com.android.tools.lint.detector.api.Scope
import com.android.tools.lint.detector.api.Severity
import com.android.tools.lint.detector.api.SourceCodeScanner
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiField
import com.intellij.psi.PsiModifier
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtObjectDeclaration
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.uast.UCallExpression
import org.jetbrains.uast.UElement
import org.jetbrains.uast.UExpression
import org.jetbrains.uast.UField
import org.jetbrains.uast.ULiteralExpression
import org.jetbrains.uast.UParenthesizedExpression
import org.jetbrains.uast.UPolyadicExpression
import org.jetbrains.uast.UQualifiedReferenceExpression
import org.jetbrains.uast.UReferenceExpression
import org.jetbrains.uast.USimpleNameReferenceExpression

/**
 * HP14: requires every SQL statement in `:core:database` to live as a `const val` in a `*Sql`
 * object, and every `prepare(...)` / `execSQL(...)` call to reference one of those constants
 * (ADR 0007, 02b §4).
 */
public class SqlConstantDetector :
    Detector(),
    SourceCodeScanner {

    override fun getApplicableUastTypes(): List<Class<out UElement>> = listOf(
        UCallExpression::class.java,
        ULiteralExpression::class.java,
        UPolyadicExpression::class.java,
    )

    override fun createUastHandler(context: JavaContext): UElementHandler = object : UElementHandler() {
        override fun visitCallExpression(node: UCallExpression) {
            if (!isDatabaseMainSource(context)) return
            val methodName = node.methodName ?: return
            if (methodName !in CHECKED_SQL_METHODS) return
            val sqlArg = node.valueArguments.firstOrNull() ?: return
            if (!isSqlObjectConstReference(sqlArg)) {
                context.report(
                    issue = ISSUE,
                    scope = sqlArg,
                    location = context.getLocation(sqlArg),
                    message = "`$methodName(...)` must receive a `const val` from a `*Sql` object (ADR 0007 / HP14)",
                )
            }
        }

        override fun visitLiteralExpression(node: ULiteralExpression) {
            if (!isDatabaseMainSource(context)) return
            if (node.uastParent is UPolyadicExpression) return
            val value = node.value as? String ?: return
            checkSqlStringExpression(context, node, value)
        }

        override fun visitPolyadicExpression(node: UPolyadicExpression) {
            if (!isDatabaseMainSource(context)) return
            if (node.uastParent is UPolyadicExpression) return
            val value = ConstantEvaluator.evaluateString(context, node, false) ?: return
            checkSqlStringExpression(context, node, value)
        }
    }

    private fun checkSqlStringExpression(context: JavaContext, node: UElement, text: String) {
        if (!looksLikeSql(text)) return
        if (isInsideSqlObjectConstVal(node)) return
        context.report(
            issue = ISSUE,
            scope = node,
            location = context.getLocation(node),
            message = "SQL text must be declared as a `const val` inside a `*Sql` object (ADR 0007 / HP14)",
        )
    }

    private fun isDatabaseMainSource(context: JavaContext): Boolean {
        if (isTestSourcePath(context.file.path)) return false
        val ktFile = context.uastFile?.sourcePsi as? KtFile ?: return false
        val pkg = ktFile.packageFqName.asString()
        return pkg == DATABASE_PACKAGE || pkg.startsWith("$DATABASE_PACKAGE.")
    }

    private fun isInsideSqlObjectConstVal(node: UElement): Boolean {
        var current: UElement? = node.uastParent
        while (current != null) {
            if (current is UField) {
                val ktProp = current.sourcePsi as? KtProperty
                if (ktProp != null) {
                    return isSqlObjectConstProperty(ktProp)
                }
            }
            current = current.uastParent
        }
        return false
    }

    private fun isSqlObjectConstReference(rawArg: UExpression): Boolean {
        val expr = unwrapParens(rawArg) ?: return false
        val ref = when (expr) {
            is UQualifiedReferenceExpression -> expr.selector as? UReferenceExpression ?: expr
            is USimpleNameReferenceExpression -> expr
            else -> return false
        }
        val resolved = ref.resolve()
        if (resolved != null) {
            return isResolvedSqlConst(resolved)
        }
        // Fallback when UAST cannot resolve across synthetic Kotlin object constants in unit tests.
        if (expr is UQualifiedReferenceExpression) {
            val receiverName = (expr.receiver as? USimpleNameReferenceExpression)?.identifier ?: return false
            val selectorName = (expr.selector as? USimpleNameReferenceExpression)?.identifier ?: return false
            return receiverName.endsWith(
                SQL_OBJECT_SUFFIX,
            ) && selectorName.all { it.isUpperCase() || it == '_' || it.isDigit() }
        }
        return false
    }

    private fun isResolvedSqlConst(resolved: PsiElement): Boolean {
        val ktProp = resolved as? KtProperty
        if (ktProp != null) {
            return isSqlObjectConstProperty(ktProp)
        }
        if (resolved is PsiField) {
            val ownerName = resolved.containingClass?.name ?: return false
            val isConst = resolved.hasModifierProperty(PsiModifier.STATIC) &&
                resolved.hasModifierProperty(PsiModifier.FINAL)
            return isConst && ownerName.endsWith(SQL_OBJECT_SUFFIX)
        }
        return false
    }

    private fun isSqlObjectConstProperty(property: KtProperty): Boolean {
        if (!property.hasModifier(KtTokens.CONST_KEYWORD)) return false
        val owner = property.parent?.parent as? KtObjectDeclaration ?: return false
        val ownerName = owner.name ?: return false
        return ownerName.endsWith(SQL_OBJECT_SUFFIX)
    }

    private fun looksLikeSql(raw: String): Boolean {
        var start = 0
        while (start < raw.length && raw[start].isWhitespace()) {
            start++
        }
        if (start >= raw.length) return false
        val upper = raw.substring(start).uppercase()
        return SQL_PREFIXES.any { prefix -> upper.startsWith(prefix) } || upper in EXACT_SQL_STATEMENTS
    }

    private fun unwrapParens(expr: UExpression?): UExpression? {
        var current = expr
        while (current is UParenthesizedExpression) {
            current = current.expression
        }
        return current
    }

    public companion object {
        private const val DATABASE_PACKAGE = "com.habitspen.core.database"
        private const val SQL_OBJECT_SUFFIX = "Sql"

        private val CHECKED_SQL_METHODS: Set<String> = setOf("prepare", "execSQL")

        private val SQL_PREFIXES: List<String> = listOf(
            "SELECT ",
            "INSERT ",
            "UPDATE ",
            "DELETE ",
            "CREATE ",
            "ALTER ",
            "DROP ",
            "PRAGMA ",
            "BEGIN ",
        )

        private val EXACT_SQL_STATEMENTS: Set<String> = setOf(
            "BEGIN",
            "COMMIT",
            "ROLLBACK",
            "VACUUM",
        )

        /** HP14 issue definition. */
        public val ISSUE: Issue = Issue.create(
            id = "HpSqlConstant",
            briefDescription = "SQL outside a *Sql const val (HP14)",
            explanation = "Every SQL string in `:core:database` must be a `const val` inside a `*Sql` object, " +
                "and every `prepare` or `execSQL` call must pass one of those constants (ADR 0007, 02b §4).",
            category = Category.CORRECTNESS,
            priority = 9,
            severity = Severity.ERROR,
            implementation = Implementation(
                SqlConstantDetector::class.java,
                Scope.JAVA_FILE_SCOPE,
            ),
        )
    }
}
