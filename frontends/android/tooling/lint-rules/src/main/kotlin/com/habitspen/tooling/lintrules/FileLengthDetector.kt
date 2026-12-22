package com.habitspen.tooling.lintrules

import com.android.tools.lint.client.api.UElementHandler
import com.android.tools.lint.detector.api.Category
import com.android.tools.lint.detector.api.Detector
import com.android.tools.lint.detector.api.Implementation
import com.android.tools.lint.detector.api.Issue
import com.android.tools.lint.detector.api.JavaContext
import com.android.tools.lint.detector.api.Location
import com.android.tools.lint.detector.api.Scope
import com.android.tools.lint.detector.api.Severity
import com.android.tools.lint.detector.api.SourceCodeScanner
import org.jetbrains.uast.UElement
import org.jetbrains.uast.UFile

/**
 * HP09: enforces maximum Kotlin file length (400 lines main, 600 lines tests) (02b §4).
 */
public class FileLengthDetector :
    Detector(),
    SourceCodeScanner {

    override fun getApplicableUastTypes(): List<Class<out UElement>> = listOf(UFile::class.java)

    override fun createUastHandler(context: JavaContext): UElementHandler = object : UElementHandler() {
        override fun visitFile(node: UFile) {
            val file = context.file
            if (!file.name.endsWith(".kt")) return

            val contents = context.getContents() ?: return
            val lineCount = countLines(contents)
            val isTest = isTestPath(file.path)
            val limit = if (isTest) MAX_TEST_LINES else MAX_MAIN_LINES
            if (lineCount > limit) {
                context.report(
                    issue = ISSUE,
                    location = Location.create(file),
                    message = "File `${file.name}` has $lineCount lines, exceeding the $limit-line limit " +
                        "(02b §4 / HP09)",
                )
            }
        }
    }

    private fun countLines(contents: CharSequence): Int {
        if (contents.isEmpty()) return 0
        var newlines = 0
        for (i in 0 until contents.length) {
            if (contents[i] == '\n') newlines++
        }
        return if (contents[contents.length - 1] == '\n') newlines else newlines + 1
    }

    private fun isTestPath(rawPath: String): Boolean {
        val normalized = rawPath.replace(oldChar = '\\', newChar = '/')
        return TEST_SEGMENTS.any { segment -> normalized.contains(segment) }
    }

    public companion object {
        private const val MAX_MAIN_LINES = 400
        private const val MAX_TEST_LINES = 600
        private val TEST_SEGMENTS: List<String> = listOf(
            "/src/test/",
            "/src/androidTest/",
            "/src/jvmTest/",
            "/src/androidUnitTest/",
            "/src/androidInstrumentedTest/",
        )

        /** HP09 issue definition. */
        public val ISSUE: Issue = Issue.create(
            id = "HpFileLength",
            briefDescription = "Kotlin file exceeds line limit (HP09)",
            explanation = "Keep Kotlin files at or under 400 lines (600 lines in tests) to prevent god files " +
                "(02b §4 / F09).",
            category = Category.CORRECTNESS,
            priority = 7,
            severity = Severity.ERROR,
            implementation = Implementation(
                FileLengthDetector::class.java,
                Scope.JAVA_FILE_SCOPE,
            ),
        )
    }
}
