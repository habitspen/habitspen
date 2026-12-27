package com.habitspen.app

import java.io.File

private const val OLD_APP_DATABASE = "files/habits.db"
private const val OWN_DATABASE = "databases/habits.db"

/**
 * Empties the phone's copy of the Flutter app once, when this app was installed over it, as *Clear
 * storage* in Android's settings does (ADR 0014 rule 6, stage-f-release.md §5, choices C19 and C51).
 *
 * The old database is only asked whether it exists. As soon as this app has a database of its own,
 * nothing is ever cleared again: those habits are worth more than a tidy phone.
 *
 * @param dataDir the app's data folder.
 * @param clearUserData asks Android to clear everything; `true` means that it ends the app in a moment.
 * @param waitForTheEnd keeps this thread still meanwhile, so that nothing writes into a folder
 * that is being emptied.
 */
internal class OldAppCleanup(
    private val dataDir: File,
    private val clearUserData: () -> Boolean,
    private val waitForTheEnd: () -> Unit,
) {
    /** Has to run before anything else opens or writes a file. When it returns, the start goes on as always. */
    fun run() {
        if (!File(dataDir, OLD_APP_DATABASE).exists() || File(dataDir, OWN_DATABASE).exists()) return
        val clearing = try {
            clearUserData()
        } catch (_: SecurityException) {
            // Android refuses: the old files stay, and this app starts with a database of its own.
            false
        }
        if (clearing) waitForTheEnd()
    }
}
