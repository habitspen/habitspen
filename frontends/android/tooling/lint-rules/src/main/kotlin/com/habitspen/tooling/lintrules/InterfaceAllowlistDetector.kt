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
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtClass
import org.jetbrains.uast.UClass
import org.jetbrains.uast.UElement

/**
 * HP05: forbids non-sealed, non-fun interfaces outside the §5 allowlist in main sources (02b F11).
 */
public class InterfaceAllowlistDetector :
    Detector(),
    SourceCodeScanner {

    override fun getApplicableUastTypes(): List<Class<out UElement>> = listOf(UClass::class.java)

    override fun createUastHandler(context: JavaContext): UElementHandler = object : UElementHandler() {
        override fun visitClass(node: UClass) {
            if (isTestSourcePath(context.file.path)) return
            if (!node.isInterface || node.isAnnotationType) return
            val ktClass = node.sourcePsi as? KtClass
            if (ktClass != null && isExemptKotlinInterface(ktClass)) return
            val name = node.javaPsi.name ?: return
            if (name in ALLOWED_INTERFACES) return

            context.report(
                issue = ISSUE,
                scope = node as UElement,
                location = context.getNameLocation(node),
                message = "Interface `$name` is not on the 02b §5 allowlist; use a concrete class, " +
                    "`sealed interface`, or `fun interface` (02b F11 / HP05)",
            )
        }
    }

    private fun isExemptKotlinInterface(ktClass: KtClass): Boolean =
        ktClass.isSealed() || ktClass.hasModifier(KtTokens.FUN_KEYWORD)

    public companion object {
        private val ALLOWED_INTERFACES: Set<String> = setOf(
            "SessionStore",
            "Authenticator",
            "ReminderDependencies",
        )

        /** HP05 issue definition. */
        public val ISSUE: Issue = Issue.create(
            id = "HpInterfaceAllowlist",
            briefDescription = "Interface outside §5 allowlist (HP05)",
            explanation = "Avoid interfaces with a single implementation. Use concrete classes, `sealed interface`, " +
                "or `fun interface`, unless the interface is on the 02b §5 seam allowlist (02b F11).",
            category = Category.CORRECTNESS,
            priority = 8,
            severity = Severity.ERROR,
            implementation = Implementation(
                InterfaceAllowlistDetector::class.java,
                Scope.JAVA_FILE_SCOPE,
            ),
        )
    }
}
