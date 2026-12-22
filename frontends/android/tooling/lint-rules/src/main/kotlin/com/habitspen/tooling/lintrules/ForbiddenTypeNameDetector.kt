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
import com.intellij.psi.PsiModifier
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtClass
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtTypeAlias
import org.jetbrains.uast.UClass
import org.jetbrains.uast.UElement
import org.jetbrains.uast.UFile

/**
 * HP04: forbids vague type names and Base* inheritance hierarchies (02b F10).
 */
public class ForbiddenTypeNameDetector :
    Detector(),
    SourceCodeScanner {

    override fun getApplicableUastTypes(): List<Class<out UElement>> = listOf(UClass::class.java, UFile::class.java)

    override fun createUastHandler(context: JavaContext): UElementHandler = object : UElementHandler() {
        override fun visitClass(node: UClass) {
            val name = node.javaPsi.name ?: return
            if (name.isEmpty()) return

            val matchedSuffix = FORBIDDEN_SUFFIXES.firstOrNull { suffix -> name.endsWith(suffix) }
            if (matchedSuffix != null) {
                context.report(
                    issue = ISSUE,
                    scope = node as UElement,
                    location = context.getNameLocation(node),
                    message = "Type `$name` uses forbidden suffix `$matchedSuffix`; name it for what it is " +
                        "(02b F10 / HP04)",
                )
                return
            }

            if (name.startsWith("Base") && isOpenOrAbstractClass(node)) {
                context.report(
                    issue = ISSUE,
                    scope = node as UElement,
                    location = context.getNameLocation(node),
                    message = "Abstract or open class `$name` uses forbidden `Base*` prefix; prefer composition " +
                        "(02b F10 / HP04)",
                )
            }
        }

        override fun visitFile(node: UFile) {
            val ktFile = node.sourcePsi as? KtFile ?: return
            for (declaration in ktFile.declarations) {
                if (declaration is KtTypeAlias) {
                    val name = declaration.name ?: continue
                    val matchedSuffix = FORBIDDEN_SUFFIXES.firstOrNull { suffix -> name.endsWith(suffix) }
                    if (matchedSuffix != null) {
                        context.report(
                            issue = ISSUE,
                            scope = declaration,
                            location = context.getNameLocation(declaration),
                            message = "Typealias `$name` uses forbidden suffix `$matchedSuffix`; name it for " +
                                "what it is (02b F10 / HP04)",
                        )
                    }
                }
            }
        }
    }

    private fun isOpenOrAbstractClass(node: UClass): Boolean {
        val ktClass = node.sourcePsi as? KtClass
        if (ktClass != null) {
            return ktClass.hasModifier(KtTokens.ABSTRACT_KEYWORD) || ktClass.hasModifier(KtTokens.OPEN_KEYWORD)
        }
        return node.javaPsi.hasModifierProperty(PsiModifier.ABSTRACT)
    }

    public companion object {
        private val FORBIDDEN_SUFFIXES: List<String> = listOf(
            "UseCase",
            "Interactor",
            "Impl",
            "Helper",
            "Manager",
            "Utils",
            "Util",
        )

        /** HP04 issue definition. */
        public val ISSUE: Issue = Issue.create(
            id = "HpForbiddenTypeName",
            briefDescription = "Forbidden vague type name (HP04)",
            explanation = "Avoid vague suffixes (`*UseCase`, `*Interactor`, `*Impl`, `*Helper`, `*Manager`, " +
                "`*Util`, `*Utils`) and abstract/open `Base*` hierarchies (02b F10).",
            category = Category.CORRECTNESS,
            priority = 8,
            severity = Severity.ERROR,
            implementation = Implementation(
                ForbiddenTypeNameDetector::class.java,
                Scope.JAVA_FILE_SCOPE,
            ),
        )
    }
}
