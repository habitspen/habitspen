package com.habitspen.buildlogic

import java.io.File

/**
 * Parsed entry from a Compose compiler `*-classes.txt` stability report (02b §1 G6, stage-b.md §6.2 S2).
 */
internal data class ReportedClass(
    val stability: String,
    val name: String,
    val properties: List<ReportedProperty>,
)

internal data class ReportedProperty(
    val stability: String,
    val declaration: String,
    val typeName: String,
)

/**
 * Reads Compose compiler class stability reports and verifies that no `*UiState` class, nor any
 * type it holds, is reported `unstable` (02b G6 / stage-b.md S2).
 */
internal object ComposeStabilityChecker {

    private val CLASS_HEADER = Regex("""^(stable|unstable|runtime)\s+class\s+([A-Za-z0-9_$.]+)\s*\{""")
    private val PROPERTY_LINE = Regex("""^\s*(stable|unstable|runtime)\s+(val|var)\s+([^:]+):\s*(.+)$""")
    private val TYPE_TOKEN = Regex("""[A-Z][A-Za-z0-9_]*""")

    fun parseReport(content: String): List<ReportedClass> {
        val result = mutableListOf<ReportedClass>()
        var currentStability: String? = null
        var currentName: String? = null
        var currentProps = mutableListOf<ReportedProperty>()

        for (line in content.lineSequence()) {
            val header = CLASS_HEADER.find(line.trim())
            if (header != null) {
                currentStability = header.groupValues[1]
                currentName = header.groupValues[2]
                currentProps = mutableListOf()
                continue
            }
            if (currentName != null) {
                if (line.trim() == "}") {
                    result += ReportedClass(
                        stability = checkNotNull(currentStability),
                        name = currentName,
                        properties = currentProps.toList(),
                    )
                    currentStability = null
                    currentName = null
                    continue
                }
                val prop = PROPERTY_LINE.find(line)
                if (prop != null) {
                    currentProps += ReportedProperty(
                        stability = prop.groupValues[1],
                        declaration = "${prop.groupValues[2]} ${prop.groupValues[3].trim()}",
                        typeName = prop.groupValues[4].trim(),
                    )
                }
            }
        }
        return result
    }

    fun findViolations(reportsDir: File): List<String> {
        if (!reportsDir.exists()) return emptyList()
        val files = reportsDir.walkTopDown()
            .filter { it.isFile && it.name.endsWith("-classes.txt") }
            .toList()
        val classes = files.flatMap { parseReport(it.readText()) }
        return findViolations(classes)
    }

    fun findViolations(classes: List<ReportedClass>): List<String> {
        val byName = classes.associateBy { it.name }
        val bySimpleName = classes.groupBy { it.name.substringAfterLast('.') }
        val violations = mutableListOf<String>()
        val uiStates = classes.filter { it.name.substringAfterLast('.').endsWith("UiState") }
        val visited = mutableSetOf<String>()
        val queue = ArrayDeque<Pair<ReportedClass, String>>()

        for (uiState in uiStates) {
            queue.add(uiState to uiState.name)
        }

        while (queue.isNotEmpty()) {
            val (reported, origin) = queue.removeFirst()
            if (!visited.add(reported.name)) continue

            if (reported.stability == "unstable") {
                val context = if (reported.name == origin) reported.name else "${reported.name} (held by $origin)"
                violations += "Unstable Compose type: $context (02b G6 / stage-b.md S2)"
            }
            for (prop in reported.properties) {
                if (prop.stability == "unstable") {
                    violations += "Unstable field in ${reported.name}: ${prop.declaration}: ${prop.typeName} " +
                        "(02b G6 / stage-b.md S2)"
                }
                for (match in TYPE_TOKEN.findAll(prop.typeName)) {
                    val candidates = listOfNotNull(byName[match.value]) + (bySimpleName[match.value].orEmpty())
                    for (referenced in candidates) {
                        if (referenced.name !in visited) {
                            queue.add(referenced to origin)
                        }
                    }
                }
            }
        }
        return violations
    }
}
