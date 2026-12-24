package com.habitspen.core.data

import com.habitspen.core.database.MetaKey
import com.habitspen.core.database.PhoneCounts
import com.habitspen.core.database.StageCounts
import com.habitspen.core.database.WriteTx
import com.habitspen.core.database.busiestMergedDay
import com.habitspen.core.database.mergeFromStage
import com.habitspen.core.database.phoneCounts
import com.habitspen.core.database.replaceAllFromStage
import com.habitspen.core.domain.limits.HeldCounts
import com.habitspen.core.domain.limits.LimitRefusal
import com.habitspen.core.domain.limits.checkImport
import java.time.Clock

/** How an imported file meets what is on the phone. */
public enum class ImportMode {
    /** The file's records are added to the phone's. */
    MERGE,

    /** The file's records take the place of the phone's. */
    REPLACE_ALL,
}

/**
 * Everything goes and the attached stage comes in, with a main journal when it brought none
 * (04b §3.3): a restore, and "Replace all" of an import.
 */
internal fun WriteTx.replaceWithStage(clock: Clock, idGenerator: () -> String) {
    check(replaceAllFromStage()) { "A table of the restore doesn't hold what the file did" }
    ensureMainJournal(clock, idGenerator)
    meta.remove(MetaKey.CURSOR)
    meta.remove(MetaKey.DATABASE_ID)
    meta.remove(MetaKey.FRESH_START)
}

/** The attached stage is added to what the phone holds (04b §5.7). */
internal fun WriteTx.addStage(clock: Clock, idGenerator: () -> String) {
    ensureMainJournal(clock, idGenerator)
    mergeFromStage()
}

private fun WriteTx.ensureMainJournal(clock: Clock, idGenerator: () -> String) {
    if (reads.journals().none { it.isMain }) {
        journals.put(journal = buildMainJournal(clock, idGenerator), dirty = true)
    }
}

/** Why the file can't be taken in under [mode], or null; looked at before anything is written (C11). */
internal fun WriteTx.importRefusal(file: StageCounts, mode: ImportMode): LimitRefusal? = when (mode) {
    // The file stands alone: its own journals and the main one.
    ImportMode.REPLACE_ALL -> checkImport(
        held = HeldCounts(),
        adding = file.added().copy(journals = file.otherJournals + 1, storedJournals = file.otherJournals + 1),
        busiestDay = file.busiestDay,
    )

    ImportMode.MERGE -> checkImport(
        held = reads.phoneCounts().held(mainToCome = if (reads.journals().none { it.isMain }) 1 else 0),
        adding = file.added(),
        busiestDay = reads.busiestMergedDay(),
    )
}

private fun StageCounts.added(): HeldCounts = HeldCounts(
    activeHabits = activeHabits,
    habits = habits,
    routines = routines,
    journals = otherJournals,
    storedJournals = otherJournals,
    journalEntries = journalEntries,
    prompts = prompts,
    loggedDays = entries,
)

private fun PhoneCounts.held(mainToCome: Int): HeldCounts = HeldCounts(
    activeHabits = activeHabits,
    habits = habits,
    routines = routines,
    journals = journals + mainToCome,
    storedJournals = storedJournals + mainToCome,
    journalEntries = journalEntries,
    prompts = prompts,
    loggedDays = storedEntries,
)
