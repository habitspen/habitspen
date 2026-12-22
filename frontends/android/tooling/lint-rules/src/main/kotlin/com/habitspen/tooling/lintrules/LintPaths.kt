package com.habitspen.tooling.lintrules

private val TEST_PATH_SEGMENTS: List<String> = listOf(
    "/src/test/",
    "/src/androidTest/",
    "/src/jvmTest/",
    "/src/androidUnitTest/",
    "/src/androidInstrumentedTest/",
)

internal fun isTestSourcePath(rawPath: String): Boolean {
    val normalized = rawPath.replace(oldChar = '\\', newChar = '/')
    return TEST_PATH_SEGMENTS.any { segment -> normalized.contains(segment) }
}
