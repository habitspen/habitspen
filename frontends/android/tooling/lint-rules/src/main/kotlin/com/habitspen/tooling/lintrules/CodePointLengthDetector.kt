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
import com.intellij.psi.PsiClassType
import com.intellij.psi.PsiType
import org.jetbrains.uast.UBinaryExpression
import org.jetbrains.uast.UCallExpression
import org.jetbrains.uast.UElement
import org.jetbrains.uast.UExpression
import org.jetbrains.uast.UParenthesizedExpression
import org.jetbrains.uast.UQualifiedReferenceExpression
import org.jetbrains.uast.USimpleNameReferenceExpression
import org.jetbrains.uast.UastBinaryOperator

/**
 * HP13: forbids comparing or passing `String.length` / `CharSequence.length` against a `MAX_*` limit (02b F28).
 */
public class CodePointLengthDetector :
    Detector(),
    SourceCodeScanner {

    override fun getApplicableUastTypes(): List<Class<out UElement>> = listOf(
        UBinaryExpression::class.java,
        UCallExpression::class.java,
    )

    override fun createUastHandler(context: JavaContext): UElementHandler = object : UElementHandler() {
        override fun visitBinaryExpression(node: UBinaryExpression) {
            if (isTestSourcePath(context.file.path)) return
            if (node.operator !in CHECKED_BINARY_OPERATORS) return
            val leftIsLength = isCharSequenceLength(context, node.leftOperand)
            val rightIsLength = isCharSequenceLength(context, node.rightOperand)
            val flagged = (leftIsLength && referencesMaxConstant(node.rightOperand)) ||
                (rightIsLength && referencesMaxConstant(node.leftOperand))
            if (flagged) {
                report(context, node)
            }
        }

        override fun visitCallExpression(node: UCallExpression) {
            if (isTestSourcePath(context.file.path)) return
            val receiverIsLength = isCharSequenceLength(context, node.receiver)
            val args = node.valueArguments
            if (receiverIsLength && args.any { referencesMaxConstant(it) }) {
                report(context, node)
                return
            }
            val lengthArg = args.firstOrNull { isCharSequenceLength(context, it) } ?: return
            val pairedWithMax = args.any { it !== lengthArg && referencesMaxConstant(it) } ||
                isPassedToMaxParameter(call = node, arg = lengthArg)
            if (pairedWithMax) {
                report(context, lengthArg)
            }
        }
    }

    private fun report(context: JavaContext, node: UElement) {
        context.report(
            issue = ISSUE,
            scope = node,
            location = context.getLocation(node),
            message = "Use `codePointLength()` instead of UTF-16 `.length` against a `MAX_*` limit " +
                "(02b F28 / HP13)",
        )
    }

    private fun isCharSequenceLength(context: JavaContext, rawExpr: UExpression?): Boolean {
        val expr = unwrapParens(rawExpr) ?: return false
        if (expr is UQualifiedReferenceExpression) {
            val selector = expr.selector as? USimpleNameReferenceExpression ?: return false
            if (selector.identifier != "length") return false
            return isCharSequenceType(context, expr.receiver.getExpressionType())
        }
        return false
    }

    private fun isCharSequenceType(context: JavaContext, type: PsiType?): Boolean {
        val classType = type as? PsiClassType ?: return false
        val psiClass = classType.resolve() ?: return false
        val qualifiedName = psiClass.qualifiedName ?: return false
        if (qualifiedName == "java.lang.String" || qualifiedName == "java.lang.CharSequence") {
            return true
        }
        return context.evaluator.extendsClass(psiClass, "java.lang.CharSequence", false)
    }

    private fun referencesMaxConstant(rawExpr: UExpression?): Boolean {
        val expr = unwrapParens(rawExpr) ?: return false
        return when (expr) {
            is USimpleNameReferenceExpression -> expr.identifier.startsWith(MAX_PREFIX)

            is UQualifiedReferenceExpression -> referencesMaxConstant(expr.selector)

            is UBinaryExpression -> referencesMaxConstant(expr.leftOperand) || referencesMaxConstant(expr.rightOperand)

            is UCallExpression -> referencesMaxConstant(expr.receiver) ||
                expr.valueArguments.any { referencesMaxConstant(it) }

            else -> false
        }
    }

    private fun isPassedToMaxParameter(call: UCallExpression, arg: UExpression): Boolean {
        val resolvedMethod = call.resolve() ?: return false
        val index = call.valueArguments.indexOf(arg)
        if (index < 0) return false
        val params = resolvedMethod.parameterList.parameters
        if (index >= params.size) return false
        val paramName = params[index].name
        return paramName.startsWith("max") &&
            paramName.length > MAX_WORD_LENGTH &&
            paramName[MAX_WORD_LENGTH].isUpperCase()
    }

    private fun unwrapParens(expr: UExpression?): UExpression? {
        var current = expr
        while (current is UParenthesizedExpression) {
            current = current.expression
        }
        return current
    }

    public companion object {
        private const val MAX_PREFIX = "MAX_"
        private const val MAX_WORD_LENGTH = 3

        private val CHECKED_BINARY_OPERATORS: Set<UastBinaryOperator> = setOf(
            UastBinaryOperator.LESS,
            UastBinaryOperator.LESS_OR_EQUALS,
            UastBinaryOperator.GREATER,
            UastBinaryOperator.GREATER_OR_EQUALS,
            UastBinaryOperator.EQUALS,
            UastBinaryOperator.NOT_EQUALS,
            UastBinaryOperator.IDENTITY_EQUALS,
            UastBinaryOperator.IDENTITY_NOT_EQUALS,
        )

        /** HP13 issue definition. */
        public val ISSUE: Issue = Issue.create(
            id = "HpCodePointLength",
            briefDescription = "String.length used with a MAX_* limit (HP13)",
            explanation = "Measure text limits in Unicode code points with `:core:model`'s `codePointLength()`, " +
                "never UTF-16 `.length` (ADR 0006, 02b F28).",
            category = Category.CORRECTNESS,
            priority = 9,
            severity = Severity.ERROR,
            implementation = Implementation(
                CodePointLengthDetector::class.java,
                Scope.JAVA_FILE_SCOPE,
            ),
        )
    }
}
