package com.habitspen.core.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.isDirectory
import kotlin.io.path.name
import kotlin.test.Test

/**
 * Enforces internal `:core:domain` package boundaries: `groups` and `limits` must stay free of
 * `scoring` and `routine` (02 §4, stage-a.md A4).
 */
public class DomainPackagesTest {

    private val domainRoot: Path = Path.of("src/main/kotlin/com/habitspen/core/domain")

    @Test
    public fun `domain module contains only the five planned packages`() {
        assertTrue(Files.isDirectory(domainRoot), "Expected domain root at ${domainRoot.toAbsolutePath()}")
        val packages = Files.list(domainRoot).use { stream ->
            stream.filter { it.isDirectory() }.map { it.name }.sorted().toList()
        }
        assertEquals(listOf("groups", "journal", "limits", "routine", "scoring"), packages)
    }

    @Test
    public fun `groups and limits never depend on scoring or routine`() {
        val violations = listOf("groups", "limits").flatMap(::checkPackage)
        assertEquals(emptyList<String>(), violations, "Forbidden cross-package references in :core:domain")
    }

    private fun checkPackage(pkg: String): List<String> {
        val dir = domainRoot.resolve(pkg)
        assertTrue(Files.isDirectory(dir), "Missing package directory: $dir")
        val kotlinFiles = Files.walk(dir).use { stream ->
            stream.filter { Files.isRegularFile(it) && it.extension == "kt" }.toList()
        }
        assertTrue(kotlinFiles.isNotEmpty(), "Expected Kotlin files in $dir")
        return kotlinFiles.flatMap(::findForbiddenReferences)
    }

    private fun findForbiddenReferences(file: Path): List<String> {
        val out = ArrayList<String>()
        Files.readAllLines(file, StandardCharsets.UTF_8).forEachIndexed { idx, line ->
            val stripped = line.trim()
            if (isCommentLine(stripped)) return@forEachIndexed
            for (forbidden in FORBIDDEN_PREFIXES) {
                if (stripped.contains(forbidden)) {
                    out.add("${file.name}:${idx + 1}: references `$forbidden`")
                }
            }
        }
        return out
    }

    private fun isCommentLine(stripped: String): Boolean =
        stripped.startsWith("*") || stripped.startsWith("//") || stripped.startsWith("/*")

    private companion object {
        private val FORBIDDEN_PREFIXES = listOf(
            "com.habitspen.core.domain.scoring",
            "com.habitspen.core.domain.routine",
        )
    }
}
