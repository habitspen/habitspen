package com.habitspen.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * Every row of the parity list is named by a test, or stands in a short list with its reason (02b §3.8 rule 6),
 * and no test names a row that doesn't exist.
 */
object ParityRows {
    private val TABLE_ROW = Regex("""^\| ([A-Z]+-\d{2}) \|""", RegexOption.MULTILINE)
    private val MENTION = Regex("""\b([A-Z]{1,2})-(\d{2})\b(?:\s*(?:to|\.\.|–|-)\s*(?:([A-Z]{1,2})-)?(\d{2})\b)?""")

    /** The IDs in the tables of the charter's section 6, in their order. */
    fun rows(charter: String): List<String> {
        val inventory = charter.lineSequence()
            .dropWhile { !it.startsWith("## 6.") }
            .drop(1)
            .takeWhile { !it.startsWith("## ") }
            .joinToString("\n")
        return TABLE_ROW.findAll(inventory).map { it.groupValues[1] }.toList()
    }

    /** Every ID that [source] names, each of a range such as *T-01 to T-04* too. */
    fun named(source: String): Set<String> = MENTION.findAll(source).flatMap { match ->
        val (letters, first, lastLetters, last) = match.destructured
        val end = if (last.isEmpty() || lastLetters.isNotEmpty() && lastLetters != letters) first else last
        (first.toInt()..end.toInt()).map { number -> "$letters-${number.toString().padStart(2, '0')}" }
    }.toSet()

    /** `ID=reason` lines; `#` starts a comment. */
    fun exceptions(properties: String): Map<String, String> = properties.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        .associate { it.substringBefore('=').trim() to it.substringAfter('=', "").trim() }

    /** What is wrong, one sentence each. */
    fun problems(
        rows: List<String>,
        named: Set<String>,
        exceptions: Map<String, String>,
    ): List<String> = buildList {
        if (rows.isEmpty()) add("The parity list has no rows: were its tables moved?")
        for (row in rows) {
            if (row !in named && row !in exceptions) {
                add("$row: no test names it. Add the ID to the KDoc of its test, or a line with the reason to $FILE")
            }
        }
        val kinds = rows.map { it.substringBefore('-') }.toSet()
        for (id in named.sorted()) {
            if (id !in rows && id.substringBefore('-') in kinds) {
                add("$id: a test names it, but the parity list has no such row")
            }
        }
        for ((row, reason) in exceptions) {
            when {
                row !in rows -> add("$row: stands in $FILE, but not in the parity list")
                row in named -> add("$row: has a test by now, so its line in $FILE goes")
                reason.isEmpty() -> add("$row: its line in $FILE gives no reason")
            }
        }
    }

    const val FILE: String = "config/parity-without-test.properties"
}

abstract class ParityRowsCheckTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val charter: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val withoutTest: RegularFileProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val testSources: ConfigurableFileCollection

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun run() {
        val rows = ParityRows.rows(charter.get().asFile.readText())
        val named = testSources.files.flatMap { ParityRows.named(it.readText()) }.toSet()
        val exceptions = ParityRows.exceptions(withoutTest.get().asFile.readText())
        val problems = ParityRows.problems(rows, named, exceptions)
        if (problems.isNotEmpty()) {
            throw GradleException("Parity rows without a test (02b §3.8 rule 6):\n" + problems.joinToString("\n"))
        }
        report.get().asFile.writeText("${rows.size} rows, ${exceptions.size} without a test of their own\n")
    }
}
