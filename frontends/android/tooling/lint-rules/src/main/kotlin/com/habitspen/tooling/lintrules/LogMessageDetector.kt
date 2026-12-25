package com.habitspen.tooling.lintrules

import com.android.tools.lint.detector.api.Category
import com.android.tools.lint.detector.api.ConstantEvaluator
import com.android.tools.lint.detector.api.Detector
import com.android.tools.lint.detector.api.Implementation
import com.android.tools.lint.detector.api.Issue
import com.android.tools.lint.detector.api.JavaContext
import com.android.tools.lint.detector.api.Scope
import com.android.tools.lint.detector.api.Severity
import com.android.tools.lint.detector.api.SourceCodeScanner
import com.intellij.psi.PsiMethod
import org.jetbrains.uast.UCallExpression

private const val LOG_CLASS = "android.util.Log"
private const val MESSAGE_PLACE = 1

/**
 * HP07: whatever is logged is a constant text, so that no name, ID or time can get into the phone's
 * log (02b F21).
 */
public class LogMessageDetector :
    Detector(),
    SourceCodeScanner {

    override fun getApplicableMethodNames(): List<String> = listOf("v", "d", "i", "w", "e", "wtf")

    override fun visitMethodCall(context: JavaContext, node: UCallExpression, method: PsiMethod) {
        if (isTestSourcePath(context.file.path)) return
        if (!context.evaluator.isMemberInClass(method, LOG_CLASS)) return
        val message = node.valueArguments.getOrNull(MESSAGE_PLACE)
        if (message != null && ConstantEvaluator.evaluateString(context, message, false) != null) return
        context.report(
            issue = ISSUE,
            scope = node,
            location = context.getLocation(node),
            message = "`Log.${method.name}` must get a constant message: names, IDs and times never reach the " +
                "phone's log (02b F21 / HP07)",
        )
    }

    public companion object {
        /** HP07 issue definition. */
        public val ISSUE: Issue = Issue.create(
            id = "HpLogMessage",
            briefDescription = "Log message built from data (HP07)",
            explanation = "A log message must be a constant string, as habit names, journal text, emails and tokens " +
                "must never reach logcat (02b F21).",
            category = Category.SECURITY,
            priority = 9,
            severity = Severity.ERROR,
            implementation = Implementation(
                LogMessageDetector::class.java,
                Scope.JAVA_FILE_SCOPE,
            ),
        )
    }
}
