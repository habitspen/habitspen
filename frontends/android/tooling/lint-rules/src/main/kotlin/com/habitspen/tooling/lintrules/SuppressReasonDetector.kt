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
import org.jetbrains.uast.UAnnotation
import org.jetbrains.uast.UCallExpression
import org.jetbrains.uast.UElement
import org.jetbrains.uast.UExpression

/**
 * HP08: requires a `// Reason:` comment directly above @Suppress, @SuppressLint, or @OptIn,
 * and forbids suppressing project gate rules (02b F16).
 */
public class SuppressReasonDetector :
    Detector(),
    SourceCodeScanner {

    override fun getApplicableUastTypes(): List<Class<out UElement>> = listOf(UAnnotation::class.java)

    override fun createUastHandler(context: JavaContext): UElementHandler = object : UElementHandler() {
        override fun visitAnnotation(node: UAnnotation) {
            val qualifiedName = node.qualifiedName ?: return
            if (qualifiedName !in CHECKED_ANNOTATIONS) return

            if (qualifiedName in SUPPRESS_ANNOTATIONS) {
                for (id in extractStringArguments(context, node)) {
                    if (isForbiddenGateRule(id)) {
                        context.report(
                            issue = ISSUE,
                            scope = node,
                            location = context.getLocation(node),
                            message = "Suppressing gate rule `$id` is forbidden (02b F16 / HP08)",
                        )
                        return
                    }
                }
            }

            if (!hasReasonCommentAbove(context, node)) {
                val shortName = qualifiedName.substringAfterLast('.')
                context.report(
                    issue = ISSUE,
                    scope = node,
                    location = context.getLocation(node),
                    message = "`@$shortName` requires `// Reason: <why>` on the line above (02b F16 / HP08)",
                )
            }
        }
    }

    private fun extractStringArguments(context: JavaContext, node: UAnnotation): List<String> {
        val result = mutableListOf<String>()
        for (attr in node.attributeValues) {
            collectStrings(context, attr.expression, result)
        }
        return result
    }

    private fun collectStrings(context: JavaContext, expression: UExpression, out: MutableList<String>) {
        if (expression is UCallExpression) {
            for (arg in expression.valueArguments) {
                collectStrings(context, arg, out)
            }
            return
        }
        val value = ConstantEvaluator.evaluateString(context, expression, false)
        if (value != null) {
            out.add(value)
        }
    }

    private fun isForbiddenGateRule(id: String): Boolean =
        id.startsWith("Hp") || id.startsWith("HP") || id in FORBIDDEN_GATE_RULES

    private fun hasReasonCommentAbove(context: JavaContext, node: UAnnotation): Boolean {
        val startLine = context.getLocation(node).start?.line ?: return false
        if (startLine <= 0) return false
        val contents = context.getContents() ?: return false
        val previousLine = lineAt(contents, startLine - 1) ?: return false
        val markerIndex = previousLine.indexOf(REASON_MARKER)
        if (markerIndex < 0) return false
        val afterMarker = previousLine.substring(markerIndex + REASON_MARKER.length)
        return hasNonWhitespace(afterMarker)
    }

    private fun lineAt(text: CharSequence, targetLine: Int): String? {
        var currentLine = 0
        var lineStart = 0
        val length = text.length
        for (i in 0 until length) {
            if (text[i] == '\n') {
                if (currentLine == targetLine) {
                    val lineEnd = if (i > lineStart && text[i - 1] == '\r') i - 1 else i
                    return text.subSequence(startIndex = lineStart, endIndex = lineEnd).toString()
                }
                currentLine++
                lineStart = i + 1
            }
        }
        return if (currentLine == targetLine) {
            text.subSequence(startIndex = lineStart, endIndex = length).toString()
        } else {
            null
        }
    }

    private fun hasNonWhitespace(text: String): Boolean {
        for (ch in text) {
            if (!ch.isWhitespace()) return true
        }
        return false
    }

    public companion object {
        private const val REASON_MARKER = "// Reason:"

        private val SUPPRESS_ANNOTATIONS: Set<String> = setOf(
            "kotlin.Suppress",
            "android.annotation.SuppressLint",
        )

        private val CHECKED_ANNOTATIONS: Set<String> = SUPPRESS_ANNOTATIONS + setOf(
            "kotlin.OptIn",
            "androidx.annotation.OptIn",
        )

        private val FORBIDDEN_GATE_RULES: Set<String> = setOf(
            "NewApi",
            "HardcodedText",
            "ModifierParameter",
            "ForbiddenSuppress",
            "UnsafeCallOnNullableType",
            "GlobalCoroutineUsage",
            "SuspendFunSwallowedCancellation",
            "ForbiddenImport",
            "ForbiddenAnnotation",
            "LateinitUsage",
            "ElseCaseInsteadOfExhaustiveWhen",
            "DataClassShouldBeImmutable",
            "ForbiddenComment",
            "PrintStackTrace",
            "SwallowedException",
            "SleepInsteadOfDelay",
        )

        /** HP08 issue definition. */
        public val ISSUE: Issue = Issue.create(
            id = "HpSuppressReason",
            briefDescription = "Missing reason or forbidden gate suppression (HP08)",
            explanation = "Every @Suppress, @SuppressLint, or @OptIn must have a `// Reason: ...` comment on the " +
                "line immediately above, and gate rules (HP*, NewApi, etc.) may never be suppressed (02b F16).",
            category = Category.CORRECTNESS,
            priority = 9,
            severity = Severity.ERROR,
            implementation = Implementation(
                SuppressReasonDetector::class.java,
                Scope.JAVA_FILE_SCOPE,
            ),
        )
    }
}
