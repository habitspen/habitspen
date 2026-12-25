package com.habitspen.core.data

import com.habitspen.core.database.JournalEntryRow
import com.habitspen.core.model.HabitId
import com.habitspen.core.syncprotocol.WireRow
import com.habitspen.core.testing.FakeAccount
import java.time.LocalDate
import kotlin.test.assertIs

internal val GUEST_DAY: LocalDate = LocalDate.of(2026, 6, 10)

/** A guest with two habits, a log, a Group, a day note and two journal entries. */
internal class GuestData(val read: HabitId, val swim: HabitId)

internal suspend fun SyncWorld.Phone.startAsGuest(): GuestData {
    store.startGuest().saved()
    val read = addHabit("Read")
    val swim = addHabit("Swim")
    store.logEntry(read.id, GUEST_DAY, value = 100).saved()
    store.setDayNote(GUEST_DAY, "sunny").saved()
    put(groupWire(id = uuid(70), name = "Health", at = 5))
    val main = snapshot.journals.single { it.isMain }.id.value
    putEntry(id = uuid(80), journal = main, title = "First")
    putEntry(id = uuid(81), journal = main, title = "Second")
    return GuestData(read = read.id, swim = swim.id)
}

/** Stores [row] as something the person made on this phone. */
internal suspend fun SyncWorld.Phone.put(row: WireRow) {
    store.applyTurn {
        putServerRow(row)
        sync.resendEverything()
    }
}

internal suspend fun SyncWorld.Phone.putEntry(id: String, journal: String, title: String, day: LocalDate = GUEST_DAY) {
    store.applyTurn {
        val row = JournalEntryRow(
            id = id,
            journalId = journal,
            day = day.toString(),
            entryAt = 5,
            title = title,
            body = "words",
            updatedAt = 5,
        )
        journalEntries.put(row = row, dirty = true)
    }
}

/** Logs in and answers the question with "add this phone's data". */
internal suspend fun SyncWorld.Phone.moveIn(email: String = EMAIL): LogInResult = when (val result = logIn(email)) {
    is LogInResult.Choose -> store.account.finishGuestLogIn(result.choice, addPhoneData = true)

    is LogInResult.LoggedIn,
    is LogInResult.Moving,
    is LogInResult.UnfinishedMove,
    is LogInResult.DoesNotFit,
    is LogInResult.Failed,
    -> result
}

internal suspend fun SyncWorld.Phone.choice(email: String = EMAIL): GuestChoice =
    assertIs<LogInResult.Choose>(logIn(email)).choice

internal val FakeAccount.titles: List<String>
    get() = journalEntries.filter { !it.deleted }.map { it.title }.sorted()

internal val FakeAccount.habitNames: List<String>
    get() = habits.filter { !it.deleted }.map { it.name }.sorted()
