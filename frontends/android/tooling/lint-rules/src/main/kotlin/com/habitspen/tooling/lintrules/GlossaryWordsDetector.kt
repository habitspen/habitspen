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
import com.intellij.psi.PsiElement
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtDeclaration
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtTypeAlias
import org.jetbrains.uast.UElement
import org.jetbrains.uast.UFile

/**
 * HP11: forbids retired/avoided glossary terms in main-source code identifiers (02b F27).
 */
public class GlossaryWordsDetector :
    Detector(),
    SourceCodeScanner {

    override fun getApplicableUastTypes(): List<Class<out UElement>> = listOf(UFile::class.java)

    override fun createUastHandler(context: JavaContext): UElementHandler = object : UElementHandler() {
        override fun visitFile(node: UFile) {
            if (isTestSourcePath(context.file.path)) return
            val ktFile = node.sourcePsi as? KtFile ?: return
            val allowCategory = isWireOrTablePackage(ktFile.packageFqName.asString())
            inspectDeclarations(context, ktFile.declarations, allowCategory)
        }
    }

    private fun inspectDeclarations(context: JavaContext, declarations: List<KtDeclaration>, allowCategory: Boolean) {
        for (declaration in declarations) {
            when (declaration) {
                is KtClassOrObject -> {
                    checkIdentifier(context, declaration, declaration.name, allowCategory)
                    for (param in declaration.primaryConstructorParameters) {
                        checkIdentifier(context, param, param.name, allowCategory)
                    }
                    inspectDeclarations(context, declaration.declarations, allowCategory)
                }

                is KtNamedFunction -> {
                    checkIdentifier(context, declaration, declaration.name, allowCategory)
                    for (param in declaration.valueParameters) {
                        checkIdentifier(context, param, param.name, allowCategory)
                    }
                }

                is KtProperty -> checkIdentifier(context, declaration, declaration.name, allowCategory)

                is KtTypeAlias -> checkIdentifier(context, declaration, declaration.name, allowCategory)
            }
        }
    }

    private fun checkIdentifier(context: JavaContext, element: PsiElement, name: String?, allowCategory: Boolean) {
        if (name.isNullOrEmpty()) return
        val violation = findViolation(name, allowCategory) ?: return
        context.report(
            issue = ISSUE,
            scope = element,
            location = context.getNameLocation(element),
            message = "Identifier `$name` uses avoided glossary word `${violation.forbidden}`; " +
                "use `${violation.preferred}` instead (02b F27 / HP11)",
        )
    }

    private fun findViolation(identifier: String, allowCategory: Boolean): GlossaryRule? {
        val tokens = splitIdentifierTokens(identifier)
        if (tokens.isEmpty()) return null

        for (rule in COMPOUND_RULES) {
            if (containsTokenSequence(tokens, rule.tokens)) {
                return rule
            }
        }
        for (rule in SINGLE_WORD_RULES) {
            if (allowCategory && rule.forbidden == "Category") continue
            if (tokens.any { it == rule.tokens.first() }) {
                return rule
            }
        }
        return null
    }

    private fun splitIdentifierTokens(identifier: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        for (i in identifier.indices) {
            val ch = identifier[i]
            if (ch == '_' || ch == '-') {
                flushToken(current, result)
                continue
            }
            if (current.isNotEmpty() && ch.isUpperCase() && !identifier[i - 1].isUpperCase()) {
                flushToken(current, result)
            }
            current.append(asciiLower(ch))
        }
        flushToken(current, result)
        return result
    }

    private fun flushToken(buffer: StringBuilder, out: MutableList<String>) {
        if (buffer.isNotEmpty()) {
            out.add(buffer.toString())
            buffer.setLength(0)
        }
    }

    private fun asciiLower(ch: Char): Char = if (ch in 'A'..'Z') (ch.code + ASCII_CASE_DELTA).toChar() else ch

    private fun containsTokenSequence(tokens: List<String>, sequence: List<String>): Boolean {
        if (sequence.size > tokens.size) return false
        for (start in 0..(tokens.size - sequence.size)) {
            var matched = true
            for (offset in sequence.indices) {
                if (tokens[start + offset] != sequence[offset]) {
                    matched = false
                    break
                }
            }
            if (matched) return true
        }
        return false
    }

    private fun isWireOrTablePackage(pkg: String): Boolean =
        CATEGORY_EXEMPT_PREFIXES.any { prefix -> pkg == prefix || pkg.startsWith("$prefix.") }

    private data class GlossaryRule(val forbidden: String, val preferred: String, val tokens: List<String>)

    public companion object {
        private const val ASCII_CASE_DELTA = 'a'.code - 'A'.code

        private val CATEGORY_EXEMPT_PREFIXES: List<String> = listOf(
            "com.habitspen.core.database",
            "com.habitspen.core.syncprotocol",
        )

        private val COMPOUND_RULES: List<GlossaryRule> = listOf(
            GlossaryRule(forbidden = "EditMode", preferred = "EditLayout", tokens = listOf("edit", "mode")),
            GlossaryRule(forbidden = "SelectMode", preferred = "GroupMode", tokens = listOf("select", "mode")),
            GlossaryRule(forbidden = "HabitGroup", preferred = "Group", tokens = listOf("habit", "group")),
            GlossaryRule(forbidden = "IconGroup", preferred = "IconSet", tokens = listOf("icon", "group")),
            GlossaryRule(forbidden = "DoneSection", preferred = "CompletedSection", tokens = listOf("done", "section")),
            GlossaryRule(
                forbidden = "IncompleteSection",
                preferred = "ungrouped/not-done tiles",
                tokens = listOf("incomplete", "section"),
            ),
            GlossaryRule(forbidden = "SortOrder", preferred = "HabitOrder", tokens = listOf("sort", "order")),
        )

        private val SINGLE_WORD_RULES: List<GlossaryRule> = listOf(
            GlossaryRule(forbidden = "Category", preferred = "Routine", tokens = listOf("category")),
            GlossaryRule(forbidden = "Categories", preferred = "Routines", tokens = listOf("categories")),
            GlossaryRule(forbidden = "Task", preferred = "Habit", tokens = listOf("task")),
            GlossaryRule(forbidden = "Tasks", preferred = "Habits", tokens = listOf("tasks")),
            GlossaryRule(forbidden = "Goal", preferred = "Habit", tokens = listOf("goal")),
            GlossaryRule(forbidden = "Goals", preferred = "Habits", tokens = listOf("goals")),
            GlossaryRule(forbidden = "Rearrange", preferred = "Reorder / EditLayout", tokens = listOf("rearrange")),
        )

        /** HP11 issue definition. */
        public val ISSUE: Issue = Issue.create(
            id = "HpGlossaryWords",
            briefDescription = "Avoided glossary term in identifier (HP11)",
            explanation = "Use the project glossary words (`Routine`, `Group`, `IconSet`, `EditLayout`, " +
                "`GroupMode`, `CompletedSection`, `HabitOrder`, `Reorder`) instead of avoided aliases (02b F27).",
            category = Category.CORRECTNESS,
            priority = 7,
            severity = Severity.ERROR,
            implementation = Implementation(
                GlossaryWordsDetector::class.java,
                Scope.JAVA_FILE_SCOPE,
            ),
        )
    }
}
