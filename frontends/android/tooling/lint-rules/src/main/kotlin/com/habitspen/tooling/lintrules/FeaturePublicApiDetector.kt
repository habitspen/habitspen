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
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.uast.UElement
import org.jetbrains.uast.UFile

/** `com.habitspen.feature.<name>`, the root of one feature module. */
private val FEATURE_PACKAGE = Regex("""com\.habitspen\.feature\.\w+(\..+)?""")

/** The one package of a feature other modules may use. */
private val NAVIGATION_PACKAGE = Regex("""com\.habitspen\.feature\.\w+\.navigation(\..+)?""")

/**
 * HP01: in a feature module everything is `internal` or `private`, except what the `navigation`
 * package offers the app (02b §3.2).
 */
public class FeaturePublicApiDetector :
    Detector(),
    SourceCodeScanner {

    override fun getApplicableUastTypes(): List<Class<out UElement>> = listOf(UFile::class.java)

    override fun createUastHandler(context: JavaContext): UElementHandler = object : UElementHandler() {
        override fun visitFile(node: UFile) {
            if (isTestSourcePath(context.file.path)) return
            val file = node.sourcePsi as? KtFile ?: return
            val packageName = file.packageFqName.asString()
            if (!FEATURE_PACKAGE.matches(packageName) || NAVIGATION_PACKAGE.matches(packageName)) return
            file.declarations
                .filterNot { it.hasModifier(KtTokens.INTERNAL_KEYWORD) || it.hasModifier(KtTokens.PRIVATE_KEYWORD) }
                .forEach { declaration ->
                    context.report(
                        issue = ISSUE,
                        location = context.getNameLocation(declaration),
                        message =
                            "`${declaration.name.orEmpty()}` is public outside the feature's `navigation` package; " +
                                "make it `internal` (02b §3.2 / HP01)",
                    )
                }
        }
    }

    public companion object {
        /** HP01 issue definition. */
        public val ISSUE: Issue = Issue.create(
            id = "HpFeaturePublicApi",
            briefDescription = "Public feature declaration (HP01)",
            explanation = "A feature offers the app its navigation keys, one entries function and its tabs. " +
                "Everything else is `internal` or `private` (02b §3.2).",
            category = Category.CORRECTNESS,
            priority = 8,
            severity = Severity.ERROR,
            implementation = Implementation(FeaturePublicApiDetector::class.java, Scope.JAVA_FILE_SCOPE),
        )
    }
}
