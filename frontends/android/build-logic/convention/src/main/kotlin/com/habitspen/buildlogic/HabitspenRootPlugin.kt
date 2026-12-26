package com.habitspen.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Root build hygiene (G8), test-count ratchet (G7), and lock refresh tasks.
 */
class HabitspenRootPlugin : Plugin<Project> {

    override fun apply(target: Project) {
        require(target == target.rootProject) {
            "habitspen.root may only be applied to the root project"
        }
        target.pluginManager.apply("base")
        val rootPath = target.layout.projectDirectory.asFile.absolutePath

        val checkNoBaselines = target.tasks.register("checkNoBaselines", CheckNoBaselinesTask::class.java) { task ->
            task.rootDirPath.set(rootPath)
            task.outputs.upToDateWhen { false }
        }

        val checkNoHardcodedVersions = target.tasks.register(
            "checkNoHardcodedVersions",
            CheckNoHardcodedVersionsTask::class.java,
        ) { task ->
            task.rootDirPath.set(rootPath)
            task.outputs.upToDateWhen { false }
        }

        val checkBuildLogic = target.tasks.register("checkBuildLogic") { task ->
            task.dependsOn(target.gradle.includedBuild("build-logic").task(":convention:check"))
        }

        val verifyTestCounts = target.tasks.register("verifyTestCounts", VerifyTestCountsTask::class.java) { task ->
            task.rootDirPath.set(rootPath)
            task.countsFile.set(target.layout.projectDirectory.file("config/test-counts.properties"))
            task.updateCounts.set(target.providers.gradleProperty("updateTestCounts").isPresent)
            task.outputs.upToDateWhen { false }
            task.dependsOn(checkBuildLogic)
        }

        val checkParityRows = target.tasks.register("checkParityRows", ParityRowsCheckTask::class.java) { task ->
            val root = target.layout.projectDirectory
            task.charter.set(root.file("../../docs/plans/kotlin-android-rebuild/01-charter-and-parity.md"))
            task.withoutTest.set(root.file(ParityRows.FILE))
            task.testSources.from(
                target.fileTree(rootPath) { tree ->
                    tree.include("**/src/test/**/*.kt", "**/src/androidTest/**/*.kt")
                    tree.exclude("**/build/**", "**/.gradle/**", "build-logic/**")
                },
            )
            task.report.set(target.layout.buildDirectory.file("reports/parity-rows.txt"))
        }

        target.tasks.named("check").configure { checkTask ->
            checkTask.dependsOn(checkParityRows)
            checkTask.dependsOn(checkNoBaselines)
            checkTask.dependsOn(checkNoHardcodedVersions)
            checkTask.dependsOn(checkBuildLogic)
            checkTask.dependsOn(verifyTestCounts)
        }

        configureResolveAllDependencies(target)
    }

    private fun configureResolveAllDependencies(root: Project) {
        val libs = root.extensions.getByType(VersionCatalogsExtension::class.java).named("libs")
        val aapt2Version = libs.findVersion("aapt2").get().requiredVersion

        root.tasks.register("resolveAllDependencies") { task ->
            task.notCompatibleWithConfigurationCache(
                "Resolves every configuration for dependency lock and checksum refresh.",
            )
            task.doLast {
                for (config in root.configurations) {
                    if (config.isCanBeResolved) {
                        config.incoming.resolutionResult.root
                        config.incoming.artifactView { view -> view.lenient(true) }.artifacts.artifactFiles.files
                    }
                }
                // Resolve aapt2 for Windows, Linux, and macOS so verification-metadata.xml works in Linux CI.
                for (classifier in listOf("windows", "linux", "osx")) {
                    val dep = root.dependencies.create("com.android.tools.build:aapt2:$aapt2Version:$classifier")
                    val detached = root.configurations.detachedConfiguration(dep)
                    detached.isTransitive = false
                    detached.resolve()
                }
            }
        }
    }
}

abstract class CheckNoBaselinesTask : DefaultTask() {
    @get:Internal
    abstract val rootDirPath: Property<String>

    @TaskAction
    fun run() {
        val rootDir = File(rootDirPath.get())
        val forbidden = listOf("lint-baseline.xml", "detekt-baseline.xml")
        val found = rootDir.walkTopDown()
            .onEnter { dir -> dir.name != "build" && dir.name != ".gradle" && dir.name != ".kotlin" }
            .filter { file -> file.isFile && file.name in forbidden }
            .map { file -> file.relativeTo(rootDir).path }
            .toList()
        if (found.isNotEmpty()) {
            throw GradleException("Baseline files are forbidden (02b G8 / F16): ${found.joinToString(", ")}")
        }
    }
}

abstract class CheckNoHardcodedVersionsTask : DefaultTask() {
    @get:Internal
    abstract val rootDirPath: Property<String>

    @TaskAction
    fun run() {
        val rootDir = File(rootDirPath.get())
        val hardcodedRegex = Regex("""["'][a-zA-Z0-9._-]+:[a-zA-Z0-9._-]+:[0-9][^"']*["']""")
        val dynamicRegex = Regex("""["'][^"']*(:|\b)(latest\.[a-z]+|\+|[^"']*-SNAPSHOT)["']""")
        val violations = mutableListOf<String>()

        rootDir.walkTopDown()
            .onEnter { dir -> dir.name != "build" && dir.name != ".gradle" && dir.name != ".kotlin" }
            .filter { file -> file.isFile && file.name.endsWith(".gradle.kts") }
            .forEach { file ->
                val rel = file.relativeTo(rootDir).path
                file.readLines().forEachIndexed { idx, line ->
                    val stripped = line.substringBefore("//")
                    if (hardcodedRegex.containsMatchIn(stripped)) {
                        violations += "$rel:${idx + 1}: hardcoded version coordinate (use libs.* catalog, 02b G8)"
                    }
                    if (dynamicRegex.containsMatchIn(stripped)) {
                        violations += "$rel:${idx + 1}: dynamic version is forbidden (02b G8)"
                    }
                }
            }

        val catalogFile = File(rootDir, "gradle/libs.versions.toml")
        if (catalogFile.exists()) {
            catalogFile.readLines().forEachIndexed { idx, line ->
                val stripped = line.substringBefore("#")
                if (dynamicRegex.containsMatchIn(stripped)) {
                    violations += "gradle/libs.versions.toml:${idx + 1}: dynamic version is forbidden (02b G8)"
                }
            }
        }

        if (violations.isNotEmpty()) {
            throw GradleException(
                "Build hygiene check failed (02b G8):\n" + violations.joinToString("\n"),
            )
        }
    }
}

abstract class VerifyTestCountsTask : DefaultTask() {
    @get:Internal
    abstract val rootDirPath: Property<String>

    @get:InputFile
    abstract val countsFile: RegularFileProperty

    @get:Input
    abstract val updateCounts: Property<Boolean>

    @TaskAction
    fun run() {
        val rootDir = File(rootDirPath.get())
        val actualCounts = collectCounts(rootDir)
        val file = countsFile.get().asFile

        if (updateCounts.get()) {
            val header = "# Recorded minimum test count per module (02b §3.8 G7).\n" +
                "# Run `./gradlew check -PupdateTestCounts` after adding tests intentionally.\n"
            val body = actualCounts.toSortedMap()
                .entries
                .joinToString("\n") { (module, count) -> "$module=$count" }
            file.writeText(header + body + "\n")
            return
        }

        val recorded = if (file.exists()) {
            file.readLines()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") }
                .associate { line ->
                    val sep = line.indexOf('=')
                    require(sep > 0) { "Invalid line in ${file.name}: '$line'" }
                    line.substring(0, sep).trim() to line.substring(sep + 1).trim().toInt()
                }
        } else {
            emptyMap()
        }
        val failures = mutableListOf<String>()
        for ((moduleName, minExpected) in recorded.toSortedMap()) {
            val actual = actualCounts[moduleName] ?: 0
            if (actual < minExpected) {
                failures += "$moduleName: ran $actual test(s), below recorded floor $minExpected"
            }
        }
        if (failures.isNotEmpty()) {
            throw GradleException(
                "Test-count ratchet failed (02b G7 / F17):\n" +
                    failures.joinToString("\n") +
                    "\nNever delete tests to make a build pass.",
            )
        }
    }

    private fun collectCounts(rootDir: File): Map<String, Int> {
        val counts = mutableMapOf<String, Int>()
        val dbFactory = DocumentBuilderFactory.newInstance()
        val xmlFiles = rootDir.walkTopDown()
            .onEnter { dir -> dir.name != ".gradle" && dir.name != ".kotlin" }
            .filter { file ->
                file.isFile &&
                    file.name.startsWith("TEST-") &&
                    file.name.endsWith(".xml") &&
                    file.parentFile?.name in COUNTED_TEST_TASKS &&
                    file.parentFile?.parentFile?.name == "test-results"
            }
            .toList()

        for (xml in xmlFiles) {
            val moduleDir = xml.parentFile.parentFile.parentFile.parentFile
            val rel = moduleDir.relativeTo(rootDir).path.replace(File.separatorChar, '/')
            val moduleKey = if (rel.startsWith("build-logic/")) {
                "build-logic:" + rel.removePrefix("build-logic/").replace('/', ':')
            } else {
                ":" + rel.replace('/', ':')
            }
            val doc = dbFactory.newDocumentBuilder().parse(xml)
            val testsAttr = doc.documentElement.getAttribute("tests").toIntOrNull() ?: 0
            val skippedAttr = doc.documentElement.getAttribute("skipped").toIntOrNull() ?: 0
            counts[moduleKey] = (counts[moduleKey] ?: 0) + (testsAttr - skippedAttr)
        }
        return counts
    }

    private companion object {
        val COUNTED_TEST_TASKS: Set<String> = setOf("test", "testDebugUnitTest")
    }
}
