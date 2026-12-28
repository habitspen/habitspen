package com.habitspen.core.data

import com.habitspen.core.database.MetaKey
import com.habitspen.core.testing.MutableClock
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.CoroutineDispatcher
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Instant
import kotlin.test.assertIs

/** The moment at which the files in `flutter-answers/` were read and written. */
internal fun backupClock(): MutableClock = MutableClock(initialInstant = Instant.parse("2026-12-24T09:30:00Z"))

/** The main journal the answers name for a file without one. */
internal const val MADE_JOURNAL: String = "00000000-0000-4000-8000-0000000000aa"

internal fun source(bytes: ByteArray, size: Long? = bytes.size.toLong()): FileSource =
    FileSource(sizeBytes = size) { ByteArrayInputStream(bytes) }

internal fun source(text: String): FileSource = source(text.toByteArray(Charsets.UTF_8))

internal suspend fun HabitStore.becomeGuest() {
    applyTurn { meta.set(MetaKey.MODE, MODE_GUEST) }
}

internal suspend fun HabitStore.stage(source: FileSource): Staged =
    assertIs<StageResult.Ready>(backups.stageBackup(source)).staged

internal suspend fun HabitStore.restore(text: String) {
    assertIs<WriteResult.Saved<Unit>>(backups.restore(stage(source(text))))
}

internal suspend fun HabitStore.savedText(): String {
    val out = ByteArrayOutputStream()
    assertIs<FileResult.Written>(backups.save(out))
    return out.toString(Charsets.UTF_8.name())
}

internal val HABITS_CSV: String = """
    date,habit,routine,value,note
    2026-12-01,Read,Morning,100,first
    2026-12-02,Read,Morning,0,
""".trimIndent() + "\n"

internal suspend fun HabitStore.picked(text: String): Staged =
    assertIs<StageResult.Ready>(backups.stageImport(source(text))).staged

internal suspend fun HabitStore.habitsCsv(): String {
    val out = ByteArrayOutputStream()
    assertIs<FileResult.Written>(backups.exportHabits(out))
    return out.toString(Charsets.UTF_8.name())
}

internal suspend fun HabitStore.journalCsv(): String {
    val out = ByteArrayOutputStream()
    assertIs<FileResult.Written>(backups.exportJournal(out))
    return out.toString(Charsets.UTF_8.name())
}

/** An open guest store with the answers' clock and journal id. */
internal suspend fun withGuestStore(
    dispatcher: CoroutineDispatcher,
    block: suspend (store: HabitStore, temp: TempHabitsDb) -> Unit,
) {
    TempHabitsDb.create(io = dispatcher).use { temp ->
        val store = openStore(
            db = temp.db,
            writer = dispatcher,
            clock = backupClock(),
            idGenerator = { MADE_JOURNAL },
        )
        try {
            store.becomeGuest()
            block(store, temp)
        } finally {
            store.close()
        }
    }
}
