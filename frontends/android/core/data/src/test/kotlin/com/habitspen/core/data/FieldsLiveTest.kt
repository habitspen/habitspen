package com.habitspen.core.data

import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.Importance
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.Mood
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.RoutineTime
import com.habitspen.core.model.TileSize
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val WATER = "Live multi-routine water"

/** Every field survives the way through a real server, also past an older app (SY-01, SY-07). */
public class FieldsLiveTest {
    @Test
    public fun `an answer with fields left out wipes nothing`(): Unit = liveTest {
        val a = signedInPhone()
        val habit = a.addHabit("Fields") {
            copy(
                description = "kept",
                importance = Importance.HIGH,
                reminderTime = LocalTime.of(6, 45),
                color = ColorKey.SKY,
            )
        }
        a.sync()

        // An app that doesn't know these settings renames the habit.
        val stamp = clock.millis() + 1
        val rename = """{"id":"${habit.id.value}","name":"Fields renamed","updated_at":$stamp}"""
        val reply = a.post(path = "/sync", body = """{"cursor":0,"changes":{"habits":[$rename]}}""")
        assertTrue(reply.getValue("rejected").jsonArray.isEmpty())

        val b = signedInPhone()
        assertEquals(
            expected = habit.copy(name = "Fields renamed", updatedAt = stamp),
            actual = b.habit(habit.id.value),
        )
        b.store.habits.delete(habit.id).saved()
        b.sync()
    }

    @Test
    public fun `a habit keeps its extra Routines and icon`(): Unit = liveTest {
        val a = signedInPhone()
        val morning = a.createRoutine(
            """{"name":"Live morning","color":"orange","start_time":"06:30","weekdays":31,"sound":"sunrise",
                "vibration":"heartbeat"}""",
        )
        val midday = a.createRoutine("""{"name":"Live midday","color":"aqua","start_time":"13:00"}""")
        val evening = a.createRoutine("""{"name":"Live evening","color":"violet","start_time":"21:00"}""")
        val body = """{"name":"$WATER","kind":"check","icon":"water","category_ids":["$morning","$midday"],
            "start_date":"$yesterday"}"""
        val water = a.post("/habits", body, wanted = 201).text("id")

        a.sync()
        val pulled = assertNotNull(a.habit(water))
        assertEquals(expected = listOf(morning, midday), actual = pulled.routines())
        assertEquals(expected = "water" to TileSize.COMPACT, actual = pulled.icon.wire to pulled.tileSize)

        // Edited here: everything goes up, and a second phone sees all of it.
        a.store.habits.setTileSize(HabitId(water), TileSize.WIDE).saved()
        a.store.habits.save(HabitId(water), HabitEdit(name = "$WATER 2L"), today).saved()
        a.sync()
        val onServer = a.serverHabits().getValue("$WATER 2L")
        assertEquals(expected = "water" to "wide", actual = onServer.text("icon") to onServer.text("tile_size"))
        assertEquals(expected = listOf(morning, midday), actual = onServer.texts("category_ids"))
        assertEquals(expected = a.habit(water), actual = signedInPhone().habit(water))

        val moved = HabitEdit(routineIds = listOf(RoutineId(evening), RoutineId(midday)))
        a.store.habits.save(HabitId(water), moved, today).saved()
        a.sync()
        assertEquals(
            expected = listOf(evening, midday),
            actual = a.serverHabits().getValue("$WATER 2L").texts("category_ids"),
        )

        olderPhoneRenames(a, water = water, morning = morning, evening = evening)
        assertEquals(
            expected = listOf(evening, midday),
            actual = a.serverHabits().getValue("Water, older phone").texts("category_ids"),
        )

        a.sync()
        a.store.habits.delete(HabitId(water)).saved()
        for (id in listOf(morning, midday, evening)) a.store.routines.delete(RoutineId(id)).saved()
        a.sync()
    }

    /** A phone that never sends the newer fields renames both: the server keeps them. */
    private suspend fun LiveWorld.olderPhoneRenames(
        a: LiveWorld.Phone,
        water: String,
        morning: String,
        evening: String,
    ) {
        val stamp = clock.millis() + 5000
        val routine = """{"id":"$morning","name":"Morning, older phone","color":"orange","start_time":"06:30",
            "updated_at":$stamp}"""
        val habit = """{"id":"$water","category_id":"$evening","name":"Water, older phone","updated_at":$stamp}"""
        val reply = a.post(
            path = "/sync",
            body = """{"cursor":0,"changes":{"categories":[$routine],"habits":[$habit]}}""",
        )
        assertTrue(reply.getValue("rejected").jsonArray.isEmpty())
        val kept = a.serverHabits().getValue("Water, older phone")
        assertEquals(expected = "water" to "wide", actual = kept.text("icon") to kept.text("tile_size"))
        val first = a.get("/categories").jsonArray.map { it.jsonObject }.single { it.text("id") == morning }
        assertEquals(
            expected = listOf("Morning, older phone", "31", "sunrise", "heartbeat"),
            actual = listOf("name", "weekdays", "sound", "vibration").map(first::text),
        )
    }

    @Test
    public fun `journal entries and prompts go both ways`(): Unit = liveTest {
        val mail = "journal.live@example.com"
        simulate("account", mail)
        val a = signedInPhone(address = mail, secret = THROWAWAY)
        val b = signedInPhone(address = mail, secret = THROWAWAY)
        val habit = a.addHabit("Journaled run")
        val prompt = a.store.journal.addPrompt("What made today count?").saved()
        val entry = a.store.journal.addEntry(
            NewJournalEntry(
                day = yesterday,
                body = "**Great** run this morning",
                mood = Mood.GREAT,
                tags = listOf("#Running", "morning"),
                link = JournalLink.ToHabit(habit.id),
                promptText = prompt.text,
            ),
        ).saved()
        a.sync()
        assertEquals(expected = 0, actual = a.waiting())

        b.sync()
        assertEquals(expected = listOf(prompt.text), actual = b.snapshot.prompts.map { it.text })
        val onB = b.entry(entry.id)
        assertEquals(expected = "**Great** run this morning" to Mood.GREAT, actual = onB.body to onB.mood)
        assertEquals(expected = listOf("running", "morning"), actual = onB.tags)
        assertEquals(expected = JournalLink.ToHabit(habit.id), actual = onB.link)

        // Without its habit the entry stays, and is linked to nothing.
        b.store.habits.delete(habit.id).saved()
        b.sync()
        a.sync()
        assertNull(a.entry(entry.id).link)

        // One an assistant wrote keeps saying so after an edit.
        simulate("ai_journal", mail)
        a.sync()
        val assisted = a.store.reads.journalRows().single { it.sourceLabel == "Claude" }
        assertEquals(expected = "AI-assisted evening check-in", actual = a.entry(assisted.id).body)
        a.store.journal.saveEntry(assisted.id, JournalEntryEdit(body = Change("Edited AI check-in"))).saved()
        a.sync()
        b.sync()
        assertEquals(
            expected = "Edited AI check-in" to "Claude",
            actual = b.entry(assisted.id).let { it.body to it.sourceLabel },
        )
    }

    @Test
    public fun `a Routine's end and icon and an entry's title sync and clear`(): Unit = liveTest {
        val mail = "v8.fields@example.com"
        simulate("account", mail)
        val a = signedInPhone(address = mail, secret = THROWAWAY)
        val b = signedInPhone(address = mail, secret = THROWAWAY)
        val start = LocalTime.of(6, 30)
        val routine = a.store.routines.add(
            NewRoutine(
                name = "V8 Routine",
                color = ColorKey.ORANGE,
                time = RoutineTime(start = start, end = LocalTime.of(8, 0)),
                icon = IconKey("sunrise"),
            ),
            habits = emptySet(),
        ).saved()
        val body = "Felt focused #clarity #morning"
        val entry = a.store.journal.addEntry(
            NewJournalEntry(day = today, title = "Morning check-in", body = body),
        ).saved()
        a.sync()
        b.sync()
        assertEquals(expected = routine, actual = b.snapshot.routines.single())
        assertEquals(expected = "Morning check-in", actual = b.entry(entry.id).title)
        assertEquals(expected = listOf("clarity", "morning"), actual = b.entry(entry.id).tags)

        val export = a.get("/export").jsonObject
        val exported = export.rows("categories").single()
        assertEquals(expected = "08:00" to "sunrise", actual = exported.text("end_time") to exported.text("icon"))
        assertEquals(expected = "Morning check-in", actual = export.rows("journal_entries").single().text("title"))

        val cleared = RoutineEdit(time = Change(RoutineTime(start)), icon = IconKey.AUTOMATIC)
        a.store.routines.save(routine.id, cleared, habits = null).saved()
        a.store.journal.saveEntry(entry.id, JournalEntryEdit(title = Change(""))).saved()
        a.sync()
        b.sync()
        val onB = b.snapshot.routines.single()
        assertEquals(expected = RoutineTime(start) to IconKey.AUTOMATIC, actual = onB.time to onB.icon)
        assertEquals(expected = "", actual = b.entry(entry.id).title)
    }
}

private fun Habit.routines(): List<String> = routineIds.map { it.value }

private suspend fun LiveWorld.Phone.createRoutine(body: String): String =
    post("/categories", body, wanted = 201).text("id")

private suspend fun LiveWorld.Phone.entry(id: JournalEntryId): JournalEntry =
    assertNotNull(store.reads.journalEntry(id))
