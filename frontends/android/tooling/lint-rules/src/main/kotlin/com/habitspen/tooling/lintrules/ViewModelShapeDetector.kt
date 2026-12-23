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
import org.jetbrains.kotlin.psi.KtModifierListOwner
import org.jetbrains.kotlin.psi.KtNamedDeclaration
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.uast.UClass
import org.jetbrains.uast.UElement

private const val MAX_CONSTRUCTOR_PARAMETERS = 6
private val ALLOWED_MEMBERS = setOf("state", "onEvent")

/**
 * HP12: a ViewModel offers only `state` and `onEvent` and takes at most six constructor parameters
 * (02b §3.3).
 */
public class ViewModelShapeDetector :
    Detector(),
    SourceCodeScanner {

    override fun getApplicableUastTypes(): List<Class<out UElement>> = listOf(UClass::class.java)

    override fun createUastHandler(context: JavaContext): UElementHandler = object : UElementHandler() {
        override fun visitClass(node: UClass) {
            if (isTestSourcePath(context.file.path)) return
            val viewModel = node.sourcePsi as? KtClass ?: return
            if (!viewModel.isViewModel()) return
            val name = viewModel.name.orEmpty()

            if (viewModel.primaryConstructorParameters.size > MAX_CONSTRUCTOR_PARAMETERS) {
                report(
                    node,
                    "`$name` takes more than $MAX_CONSTRUCTOR_PARAMETERS constructor parameters (HP12)",
                )
            }
            val properties = viewModel.primaryConstructorParameters.filter { it.hasValOrVar() }
            (properties + viewModel.declarations.filterIsInstance<KtNamedDeclaration>())
                .filterNot { it.isHidden() || it.name in ALLOWED_MEMBERS }
                .forEach { member ->
                    report(
                        node,
                        "`$name.${member.name ?: "companion"}` must be private: a ViewModel offers only " +
                            "`state` and `onEvent` (02b §3.3 / HP12)",
                    )
                }
        }

        private fun report(node: UClass, message: String) {
            context.report(
                issue = ISSUE,
                scope = node as UElement,
                location = context.getNameLocation(node),
                message = message,
            )
        }
    }

    private fun KtClass.isViewModel(): Boolean =
        name?.endsWith("ViewModel") == true && superTypeListEntries.any { it.text.startsWith("ViewModel(") }

    /** Private, or a framework method it overrides without showing it. */
    private fun KtModifierListOwner.isHidden(): Boolean =
        hasModifier(KtTokens.PRIVATE_KEYWORD) || hasModifier(KtTokens.PROTECTED_KEYWORD) ||
            (this is KtNamedFunction && hasModifier(KtTokens.OVERRIDE_KEYWORD))

    public companion object {
        /** HP12 issue definition. */
        public val ISSUE: Issue = Issue.create(
            id = "HpViewModelShape",
            briefDescription = "ViewModel with more than state and onEvent (HP12)",
            explanation = "One ViewModel per screen; its only public members are `state` and `onEvent`, and it " +
                "takes at most $MAX_CONSTRUCTOR_PARAMETERS constructor parameters (02b §3.3).",
            category = Category.CORRECTNESS,
            priority = 8,
            severity = Severity.ERROR,
            implementation = Implementation(ViewModelShapeDetector::class.java, Scope.JAVA_FILE_SCOPE),
        )
    }
}
