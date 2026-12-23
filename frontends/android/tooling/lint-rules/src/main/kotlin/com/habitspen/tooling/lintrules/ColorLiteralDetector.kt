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
import org.jetbrains.uast.UQualifiedReferenceExpression

/**
 * HP02: forbids colour literals outside `:core:designsystem` (02b F13 / §4).
 *
 * Flags Compose `Color(...)` calls, `Color.Red`-style constants (except `Transparent` and
 * `Unspecified`), and `android.graphics.Color` usage outside `:core:designsystem`.
 */
public class ColorLiteralDetector :
    Detector(),
    SourceCodeScanner {

    override fun getApplicableUastTypes(): List<Class<out UElement>> = listOf(
        UImportStatement::class.java,
        UCallExpression::class.java,
        UQualifiedReferenceExpression::class.java,
    )

    override fun createUastHandler(context: JavaContext): UElementHandler = object : UElementHandler() {
        override fun visitImportStatement(node: UImportStatement) {
            if (isExempt(context)) return
            val imported = node.importReference?.asSourceString() ?: return
            if (imported == ANDROID_COLOR_FQN || imported.startsWith("$ANDROID_COLOR_FQN.")) {
                report(
                    context,
                    node,
                    "`android.graphics.Color` is forbidden outside `:core:designsystem` (02b F13 / HP02)",
                )
            }
        }

        override fun visitCallExpression(node: UCallExpression) {
            if (isExempt(context)) return
            val rawName = node.methodName
            val name = if (rawName == null || rawName == "<init>") {
                node.classReference?.resolvedName ?: return
            } else {
                rawName
            }
            val resolvedFqn = resolveFqn(node)
            when {
                name == "Color" && (resolvedFqn == null || resolvedFqn.startsWith(COMPOSE_GRAPHICS_PKG)) -> {
                    report(
                        context,
                        node,
                        "`Color(...)` literal is forbidden outside `:core:designsystem`; " +
                            "use `HpTheme.colors` (02b F13 / HP02)",
                    )
                }

                resolvedFqn?.startsWith("$ANDROID_COLOR_FQN.") == true -> {
                    report(
                        context,
                        node,
                        "`android.graphics.Color` is forbidden outside `:core:designsystem` (02b F13 / HP02)",
                    )
                }
            }
        }

        override fun visitQualifiedReferenceExpression(node: UQualifiedReferenceExpression) {
            if (isExempt(context)) return
            val receiver = node.receiver.asSourceString()
            if (receiver != "Color" && receiver != COMPOSE_COLOR_FQN && receiver != ANDROID_COLOR_FQN) return
            val selector = node.selector.asSourceString()
            if (selector in ALLOWED_SENTINELS || selector.contains("(")) return
            val receiverType = node.receiver.getExpressionType()?.canonicalText
            val isColorType = receiverType == null ||
                receiverType == COMPOSE_COLOR_FQN ||
                receiverType == "$COMPOSE_COLOR_FQN.Companion" ||
                receiverType == ANDROID_COLOR_FQN
            if (isColorType) {
                report(
                    context,
                    node,
                    "`$receiver.$selector` colour literal is forbidden outside `:core:designsystem`; " +
                        "use `HpTheme.colors` (02b F13 / HP02)",
                )
            }
        }
    }

    private fun isExempt(context: JavaContext): Boolean {
        val path = context.file.path.replace(oldChar = '\\', newChar = '/')
        if (path.contains("/core/designsystem/")) return true
        val ktFile = context.uastFile?.sourcePsi as? KtFile
        val pkg = ktFile?.packageFqName?.asString().orEmpty()
        return pkg == DESIGN_SYSTEM_PKG || pkg.startsWith("$DESIGN_SYSTEM_PKG.")
    }

    private fun resolveFqn(node: UCallExpression): String? {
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

    public companion object {
        private const val DESIGN_SYSTEM_PKG = "com.habitspen.core.designsystem"
        private const val COMPOSE_GRAPHICS_PKG = "androidx.compose.ui.graphics."
        private const val COMPOSE_COLOR_FQN = "androidx.compose.ui.graphics.Color"
        private const val ANDROID_COLOR_FQN = "android.graphics.Color"
        private val ALLOWED_SENTINELS: Set<String> = setOf("Transparent", "Unspecified", "Companion")

        /** HP02 issue definition. */
        public val ISSUE: Issue = Issue.create(
            id = "HpColorLiteral",
            briefDescription = "Colour literal outside :core:designsystem (HP02)",
            explanation = "All UI colours must come from `HpTheme` tokens in `:core:designsystem` (02b F13 / §4).",
            category = Category.CORRECTNESS,
            priority = 9,
            severity = Severity.ERROR,
            implementation = Implementation(
                ColorLiteralDetector::class.java,
                Scope.JAVA_FILE_SCOPE,
            ),
        )
    }
}
