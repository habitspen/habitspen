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
import org.jetbrains.kotlin.psi.KtStringTemplateExpression
import org.jetbrains.kotlin.psi.KtValueArgument
import org.jetbrains.uast.UCallExpression
import org.jetbrains.uast.UElement
import org.jetbrains.uast.UExpression
import org.jetbrains.uast.ULiteralExpression
import org.jetbrains.uast.UPolyadicExpression
import org.jetbrains.uast.UastBinaryOperator

/**
 * HP03: forbids hardcoded visible strings in UI module main sources (02b F14 / §4).
 *
 * Flags non-empty string literals or templates passed to `Text`/`BasicText` or to parameters
 * named `text`, `contentDescription`, `label`, `title`, `placeholder`, `onClickLabel`, or
 * `stateDescription`.
 */
public class HardcodedTextDetector :
    Detector(),
    SourceCodeScanner {

    override fun getApplicableUastTypes(): List<Class<out UElement>> = listOf(UCallExpression::class.java)

    override fun createUastHandler(context: JavaContext): UElementHandler = object : UElementHandler() {
        override fun visitCallExpression(node: UCallExpression) {
            if (!isCheckedUiMainSource(context)) return
            val methodName = node.methodName ?: return
            if (methodName in EXEMPT_CALLS) return

            val checkFirstPositional = methodName in TEXT_CALLS
            val args = node.valueArguments
            val resolvedParams = node.resolve()?.parameterList?.parameters
            for (index in args.indices) {
                val arg = args[index]
                val paramName = parameterNameOf(resolvedParams, index, arg)
                val shouldCheck = (checkFirstPositional && index == 0 && paramName == null) ||
                    paramName in CHECKED_PARAMS
                if (shouldCheck && isHardcodedVisibleString(arg)) {
                    report(context, arg, methodName, paramName)
                }
            }
        }
    }

    private fun isCheckedUiMainSource(context: JavaContext): Boolean {
        val path = context.file.path.replace(oldChar = '\\', newChar = '/')
        if (isTestSourcePath(path)) return false
        val ktFile = context.uastFile?.sourcePsi as? KtFile
        val pkg = ktFile?.packageFqName?.asString().orEmpty()
        return UI_PATH_SEGMENTS.any { path.contains(it) } ||
            UI_PACKAGE_PREFIXES.any { pkg == it || pkg.startsWith("$it.") }
    }

    private fun parameterNameOf(
        resolvedParams: Array<com.intellij.psi.PsiParameter>?,
        index: Int,
        arg: UExpression,
    ): String? {
        val ktArg = arg.sourcePsi?.parent as? KtValueArgument
        val explicitName = ktArg?.getArgumentName()?.asName?.asString()
        if (explicitName != null) return explicitName
        return resolvedParams?.getOrNull(index)?.name
    }

    private fun isHardcodedVisibleString(expr: UExpression): Boolean {
        val ktTemplate = expr.sourcePsi as? KtStringTemplateExpression
        if (ktTemplate != null) {
            return hasNonEmptyStringContent(ktTemplate.text)
        }
        if (expr is ULiteralExpression) {
            val value = expr.value as? String ?: return false
            return value.isNotEmpty()
        }
        if (expr is UPolyadicExpression && expr.operator == UastBinaryOperator.PLUS) {
            return expr.operands.any { isHardcodedVisibleString(it) }
        }
        return false
    }

    private fun hasNonEmptyStringContent(rawQuoted: String): Boolean {
        val inner = when {
            rawQuoted.startsWith("\"\"\"") && rawQuoted.endsWith("\"\"\"") && rawQuoted.length >= TRIPLE_QUOTE_MIN ->
                rawQuoted.substring(startIndex = TRIPLE_QUOTE_LEN, endIndex = rawQuoted.length - TRIPLE_QUOTE_LEN)

            rawQuoted.startsWith("\"") && rawQuoted.endsWith("\"") && rawQuoted.length >= DOUBLE_QUOTE_MIN ->
                rawQuoted.substring(startIndex = 1, endIndex = rawQuoted.length - 1)

            else -> rawQuoted
        }
        return inner.isNotEmpty()
    }

    private fun report(context: JavaContext, arg: UExpression, callName: String, paramName: String?) {
        val target = if (paramName != null) "`$paramName` of `$callName`" else "`$callName`"
        context.report(
            issue = ISSUE,
            scope = arg,
            location = context.getLocation(arg),
            message = "Hardcoded text passed to $target; move user-visible text to `strings.xml` (02b F14 / HP03)",
        )
    }

    public companion object {
        private const val DOUBLE_QUOTE_MIN = 2
        private const val TRIPLE_QUOTE_LEN = 3
        private const val TRIPLE_QUOTE_MIN = 6

        private val UI_PATH_SEGMENTS: List<String> = listOf(
            "/core/designsystem/",
            "/core/ui/",
            "/feature/",
            "/app/",
        )

        private val UI_PACKAGE_PREFIXES: List<String> = listOf(
            "com.habitspen.core.designsystem",
            "com.habitspen.core.ui",
            "com.habitspen.feature",
            "com.habitspen.app",
        )

        private val TEXT_CALLS: Set<String> = setOf("Text", "BasicText")

        private val EXEMPT_CALLS: Set<String> = setOf(
            "stringResource",
            "pluralStringResource",
            "testTag",
            "rememberTransition",
            "updateTransition",
            "animateFloatAsState",
            "animateDpAsState",
            "animateColorAsState",
            "animateIntAsState",
            "animateOffsetAsState",
            "animateValueAsState",
            "animateFloat",
            "animateDp",
            "animateColor",
            "rememberInfiniteTransition",
            "AnimatedContent",
            "AnimatedVisibility",
            "Crossfade",
        )

        private val CHECKED_PARAMS: Set<String> = setOf(
            "text",
            "contentDescription",
            "label",
            "title",
            "placeholder",
            "onClickLabel",
            "stateDescription",
        )

        /** HP03 issue definition. */
        public val ISSUE: Issue = Issue.create(
            id = "HpHardcodedText",
            briefDescription = "Hardcoded visible text in Kotlin (HP03)",
            explanation = "User-visible strings must live in `strings.xml` rather than Kotlin literals (02b F14 / §4).",
            category = Category.I18N,
            priority = 9,
            severity = Severity.ERROR,
            implementation = Implementation(
                HardcodedTextDetector::class.java,
                Scope.JAVA_FILE_SCOPE,
            ),
        )
    }
}
