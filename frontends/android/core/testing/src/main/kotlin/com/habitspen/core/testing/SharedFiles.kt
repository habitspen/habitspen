package com.habitspen.core.testing

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

/**
 * Reads shared cross-platform fixture files and server definition files in place (stage-a.md §2.7).
 *
 * Paths come from the `habitspen.shared` and `habitspen.backend` system properties set by
 * `habitspen.quality` for every test task, which also declares them as Gradle task inputs.
 */
public object SharedFiles {

    private const val SHARED_PROP = "habitspen.shared"
    private const val BACKEND_PROP = "habitspen.backend"
    private const val FLUTTER_PROP = "habitspen.flutter"

    /**
     * Resolves [relativePath] inside the repository's `shared/` directory and verifies it exists.
     */
    public fun sharedFile(relativePath: String): Path = resolveChecked(SHARED_PROP, relativePath)

    /**
     * Reads UTF-8 text from [relativePath] inside the repository's `shared/` directory.
     */
    public fun readSharedText(relativePath: String): String =
        Files.readString(sharedFile(relativePath), StandardCharsets.UTF_8)

    /**
     * Resolves [relativePath] inside the repository's `backend/app/` directory and verifies it exists.
     */
    public fun backendFile(relativePath: String): Path = resolveChecked(BACKEND_PROP, relativePath)

    /**
     * Reads UTF-8 text from [relativePath] inside the repository's `backend/app/` directory.
     */
    public fun readBackendText(relativePath: String): String =
        Files.readString(backendFile(relativePath), StandardCharsets.UTF_8)

    /**
     * Resolves [relativePath] inside the repository's `frontends/mobile/lib/` directory and verifies it exists.
     */
    public fun flutterFile(relativePath: String): Path = resolveChecked(FLUTTER_PROP, relativePath)

    /**
     * Reads UTF-8 text from [relativePath] inside the repository's `frontends/mobile/lib/` directory.
     */
    public fun readFlutterText(relativePath: String): String =
        Files.readString(flutterFile(relativePath), StandardCharsets.UTF_8)

    private fun resolveChecked(propertyName: String, relativePath: String): Path {
        val baseDir = checkNotNull(System.getProperty(propertyName)) {
            "System property `$propertyName` is not set; run tests through Gradle (`habitspen.quality`)."
        }
        val path = Path.of(baseDir).resolve(relativePath).normalize()
        check(Files.isRegularFile(path)) {
            "Expected file not found at $path (from $propertyName + $relativePath)."
        }
        return path
    }
}
