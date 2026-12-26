package com.habitspen.core.data

import com.habitspen.core.database.MetaKey
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.Importance
import com.habitspen.core.model.JournalLink
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A guest's data on its way into an account of a real server (GU-03, GU-04). */
public class GuestLiveTest {
    @Test
    public fun `a backup from another account keeps its habit after the guest moves`(): Unit = liveTest {
        val source = "backup.source@example.com"
        val target = "backup.target@example.com"
        simulate("account", source)
        simulate("account", target)
        val first = signedInPhone(address = source, secret = THROWAWAY)
        val original = first.addHabit("Read", today)
        first.store.routines.add(NewRoutine(name = "Morning"), setOf(original.id)).saved()
        first.store.groups.add("Books", setOf(original.id)).saved()
        first.store.logEntry(original.id, today, value = 100).saved()
        val work = first.store.journal.addJournal("Work").saved()
        first.store.journal.addPrompt("What did I learn?").saved()
        first.store.journal.addEntry(
            NewJournalEntry(
                day = today,
                body = "Chapter one",
                link = JournalLink.ToHabit(original.id),
                journal = work.id,
            ),
        ).saved()
        first.sync()

        val guest = phone()
        guest.store.startGuest().saved()
        guest.store.restore(first.store.savedText())
        assertEquals(expected = listOf("Read"), actual = guest.snapshot.names())
        val choice = guest.logIn(address = target, secret = THROWAWAY).become<LogInResult.Choose>().choice
        val result = guest.store.account.finishGuestLogIn(choice, addPhoneData = true)
        assertEquals<LogInResult>(expected = LogInResult.Moving, actual = result)
        guest.sync()

        assertEquals(expected = listOf("Read"), actual = guest.snapshot.names())
        guest.assertMoved()
        val exported = guest.get("/export").jsonObject
        val copy = exported.rows("habits").single()
        assertEquals(expected = "Read", actual = copy.text("name"))
        assertTrue(copy.text("id") != original.id.value)
        assertEquals(expected = exported.rows("groups").single().text("id"), actual = copy.text("group_id"))
        assertEquals(expected = exported.rows("categories").single().text("id"), actual = copy.text("category_id"))
        assertEquals(expected = copy.text("id"), actual = exported.rows("entries").single().text("habit_id"))
        val entry = exported.rows("journal_entries").single()
        assertEquals(expected = "Chapter one", actual = entry.text("body"))
        assertEquals(expected = copy.text("id"), actual = entry.text("habit_id"))
        val journal = exported.rows("journals").single { it.text("name") == "Work" }
        assertEquals(expected = journal.text("id"), actual = entry.text("journal_id"))
        assertEquals(expected = "What did I learn?", actual = exported.rows("journal_prompts").single().text("text"))
        assertEquals(
            expected = original.id.value,
            actual = first.get("/export").jsonObject.rows("habits").single().text("id"),
        )
        guest.restart()
        guest.sync()
        assertEquals(expected = copy.text("id"), actual = guest.snapshot.habits.single().id.value)
        assertEquals(expected = 1, actual = guest.snapshot.logs.size)
        guest.assertMoved()
    }

    @Test
    public fun `a guest's data goes into a new account with nothing refused`(): Unit = liveTest {
        val mail = "guest.moved@example.com"
        val secret = "guest-moves-to-cloud"
        val phone = phone()
        phone.store.startGuest().saved()
        phone.usualData(this)
        val before = phone.all(this)
        val main = phone.snapshot.journals.single { it.isMain }.id

        // Signing up leaves the phone a guest's until the address is confirmed and it logs in.
        assertEquals(
            expected = true,
            actual = phone.store.account.signUp(
                server = url,
                email = mail,
                password = secret,
                name = "Guest",
            ) is Answer.Ok,
        )
        assertEquals(
            expected = Mode.GUEST to mail,
            actual = phone.snapshot.meta.mode to phone.snapshot.meta.guestPendingEmail,
        )
        assertNull(phone.token())
        val confirm = """{"token":"${simulate("token", mail)}"}"""
        assertEquals(expected = 200, actual = raw(method = "POST", path = "/auth/verify", body = confirm).status)

        assertEquals<LogInResult>(expected = LogInResult.Moving, actual = phone.logIn(mail, secret))
        phone.sync()
        phone.assertMoved()

        // Nothing was lost or changed on the phone, and its main journal is the account's.
        assertEquals(expected = before, actual = phone.all(this))
        assertEquals(expected = main, actual = phone.snapshot.journals.single().id)
        val export = phone.get("/export").jsonObject
        assertEquals(
            expected = listOf("Old", "Read", "Water"),
            actual = export.rows("habits").map { it.text("name") }.sorted(),
        )
        assertEquals(expected = listOf("Morning"), actual = export.rows("categories").map { it.text("name") })
        assertEquals(expected = 6, actual = export.rows("entries").size)
        assertEquals(expected = listOf("A good day."), actual = export.rows("day_notes").map { it.text("note") })
        assertEquals(
            expected = listOf("What went well?"),
            actual = export.rows("journal_prompts").map { it.text("text") },
        )
        val journal = export.rows("journals").single()
        assertEquals(expected = main.value to "true", actual = journal.text("id") to journal.text("is_main"))
        assertEquals(expected = listOf(main.value, main.value), actual = export.journalsOfEntries())
    }

    @Test
    public fun `a guest's data added to an account it already had, both are kept`(): Unit = liveTest {
        val mail = "guest.joins@example.com"
        simulate("account", mail)
        val web = signedInPhone(address = mail, secret = THROWAWAY)
        val webHabit = web.addHabit("Web habit", start = today.minusDays(5))
        web.store.logEntry(webHabit.id, yesterday, value = 100).saved()
        web.store.setDayNote(today, "From the web.").saved()
        web.store.journal.addEntry(NewJournalEntry(day = yesterday, body = "Web entry")).saved()
        web.sync()
        val accountMain = web.snapshot.journals.single { it.isMain }.id

        val phone = phone()
        phone.store.startGuest().saved()
        val read = phone.addHabit("Read", start = today.minusDays(5))
        phone.store.logEntry(read.id, today, value = 100).saved()
        phone.store.setDayNote(today, "A good day.").saved()
        phone.store.journal.addPrompt("What went well?").saved()
        phone.store.journal.addEntry(NewJournalEntry(day = today, body = "Phone entry")).saved()

        // Cancel: the phone stays a guest's, and the session that log-in made ends on the server.
        val asked = phone.logIn(address = mail, secret = THROWAWAY).become<LogInResult.Choose>().choice
        assertTrue("1 habit" in asked.summary, asked.summary)
        phone.store.account.cancelGuestLogIn(asked)
        eventually("the session ends") {
            raw(method = "GET", path = "/habits", token = asked.session.token).status == 401
        }
        assertEquals(expected = Mode.GUEST, actual = phone.snapshot.meta.mode)
        assertNull(phone.token())
        assertEquals(expected = listOf("Read"), actual = phone.snapshot.names())

        val choice = phone.logIn(address = mail, secret = THROWAWAY).become<LogInResult.Choose>().choice
        val finished = phone.store.account.finishGuestLogIn(choice, addPhoneData = true)
        assertEquals<LogInResult>(expected = LogInResult.Moving, actual = finished)
        phone.sync()
        phone.assertMoved()

        val joined = "From the web.\n\nA good day."
        val export = phone.get("/export").jsonObject
        assertEquals(
            expected = listOf("Read", "Web habit"),
            actual = export.rows("habits").map { it.text("name") }.sorted(),
        )
        assertEquals(
            expected = listOf("$today" to joined),
            actual = export.rows("day_notes").map { it.text("day") to it.text("note") },
        )
        assertEquals(expected = listOf(accountMain.value), actual = export.rows("journals").map { it.text("id") })
        assertEquals(
            expected = listOf("Phone entry", "Web entry"),
            actual = export.rows("journal_entries").map { it.text("body") }.sorted(),
        )
        assertEquals(expected = listOf(accountMain.value, accountMain.value), actual = export.journalsOfEntries())
        assertContains(export.rows("journal_prompts").map { it.text("text") }, "What went well?")
        assertEquals(expected = listOf("Read", "Web habit"), actual = phone.snapshot.names())
        assertEquals(expected = accountMain, actual = phone.snapshot.journals.single { it.isMain }.id)
        assertEquals(expected = joined, actual = phone.store.dayNote(today)?.note)
    }
}

private fun JsonObject.journalsOfEntries(): List<String> = rows("journal_entries").map { it.text("journal_id") }

private suspend fun LiveWorld.Phone.assertMoved() {
    assertNull(status.refused)
    assertEquals(expected = emptyList(), actual = status.onlyOnThisPhone)
    assertEquals(expected = 0, actual = waiting())
    assertNull(meta(MetaKey.GUEST_MOVE))
}

/** A Routine, habits of which one is archived and one deleted, three days logged, notes and entries. */
private suspend fun LiveWorld.Phone.usualData(world: LiveWorld) {
    val morning = store.routines.add(NewRoutine(name = "Morning", color = ColorKey.ORANGE), habits = emptySet()).saved()
    val start = world.today.minusDays(10)
    val read = addHabit("Read", start) { copy(routineIds = listOf(morning.id)) }
    val water = addHabit("Water", start) {
        copy(kind = HabitKind.PERCENT, importance = Importance.LOW, reminderTime = LocalTime.of(8, 30))
    }
    store.habits.archive(addHabit("Old", start).id, world.today).saved()
    store.habits.delete(addHabit("Gone", start).id).saved()
    for (ago in 0L..2L) {
        store.logEntry(read.id, world.today.minusDays(ago), value = 100).saved()
        store.logEntry(water.id, world.today.minusDays(ago), value = 50).saved()
    }
    store.setDayNote(world.today, "A good day.").saved()
    store.journal.addPrompt("What went well?").saved()
    val link = JournalLink.ToHabit(read.id)
    store.journal.addEntry(NewJournalEntry(day = world.today, body = "First entry", link = link)).saved()
    store.journal.addEntry(NewJournalEntry(day = world.yesterday, body = "Earlier entry")).saved()
}

/** Everything the phone holds. The main journal's stamp is left out: the move makes it newer on purpose. */
private suspend fun LiveWorld.Phone.all(world: LiveWorld): List<Any?> = listOf(
    snapshot.habits,
    snapshot.logs,
    snapshot.routines,
    snapshot.prompts,
    snapshot.journals.map { it.copy(updatedAt = 0) },
    store.reads.journalRows().map { store.reads.journalEntry(it.id) },
    store.dayNote(world.today),
)
