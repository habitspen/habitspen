package com.habitspen.app.notyet

import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.NewHabit
import com.habitspen.core.data.NewRoutine
import com.habitspen.core.data.WriteResult
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.Importance
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.model.RoutineTime
import com.habitspen.core.model.RoutineVibration
import com.habitspen.core.model.TileSize
import com.habitspen.core.model.WeekdayMask
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime

/**
 * Writes the sample backup of `tool/make_sample_backup.py` into a store with no habits
 * (`stage-b.md §7.2`), through the same writes the screens use. It reads only what that script
 * writes and is thrown away when Stage C builds the real import.
 */
internal class SampleLoader(
    private val store: HabitStore,
    private val io: CoroutineDispatcher,
    private val file: () -> File,
) {
    /** False when the phone has no sample file. */
    suspend fun load(): Boolean {
        val text = withContext(io) {
            try {
                file().readText()
            } catch (_: IOException) {
                null
            }
        } ?: return false
        val backup = Json.parseToJsonElement(text).jsonObject
        val routines = routines(backup.rows("categories"))
        val groups = groups(backup.rows("groups"))
        val rows = backup.rows("habits")
        val habits = habits(rows, routines, groups)
        entries(backup.rows("entries"), habits)
        archive(rows, habits)
        return true
    }

    private suspend fun routines(rows: List<JsonObject>): Map<String, RoutineId> = rows.mapNotNull { row ->
        val new = NewRoutine(
            name = row.text("name"),
            color = ColorKey.fromWire(row.text("color")),
            time = RoutineTime.fromWire(start = row.textOrNull("start_time"), end = row.textOrNull("end_time")),
            icon = IconKey(row.text("icon")),
            ringDays = WeekdayMask(row.number("weekdays")),
            sound = RoutineSound.fromWire(row.textOrNull("sound")),
            vibration = RoutineVibration.fromWire(row.textOrNull("vibration")),
        )
        val saved = store.routines.add(new, emptySet()) as? WriteResult.Saved
        saved?.let { row.text("id") to it.value.id }
    }.toMap()

    private suspend fun groups(rows: List<JsonObject>): Map<String, GroupId> = rows.mapNotNull { row ->
        val saved = store.groups.add(row.text("name")) as? WriteResult.Saved
        saved?.let { row.text("id") to it.value.id }
    }.toMap()

    private suspend fun habits(
        rows: List<JsonObject>,
        routines: Map<String, RoutineId>,
        groups: Map<String, GroupId>,
    ): Map<String, HabitId> = rows.mapNotNull { row ->
        val schedule = row.getValue("schedule").jsonArray.first().jsonObject
        val new = NewHabit(
            name = row.text("name"),
            kind = HabitKind.fromWire(row.text("kind")),
            weekdays = WeekdayMask(schedule.number("weekdays")),
            startDate = LocalDate.parse(row.text("start_date")),
            importance = Importance.fromWire(row.number("weight")),
            description = row.text("description"),
            reminderTime = row.textOrNull("reminder_time")?.let(LocalTime::parse),
            color = ColorKey.fromWire(row.text("color")),
            icon = IconKey(row.text("icon")),
            tileSize = TileSize.fromWire(row.text("tile_size")),
            routineIds = row.getValue("category_ids").jsonArray.mapNotNull { routines[it.jsonPrimitive.content] },
            groupId = row.textOrNull("group_id")?.let(groups::get),
        )
        val saved = store.habits.add(new) as? WriteResult.Saved
        saved?.let { row.text("id") to it.value.id }
    }.toMap()

    private suspend fun entries(rows: List<JsonObject>, habits: Map<String, HabitId>) {
        for (row in rows) {
            val habit = habits[row.text("habit_id")] ?: continue
            val value = row.number("value")
            val note = row.text("note")
            if (value > 0 || note.isNotEmpty()) {
                store.logEntry(habit, LocalDate.parse(row.text("day")), value, note)
            }
        }
    }

    private suspend fun archive(rows: List<JsonObject>, habits: Map<String, HabitId>) {
        for (row in rows) {
            val day = row.textOrNull("archived_on") ?: continue
            habits[row.text("id")]?.let { store.habits.archive(it, LocalDate.parse(day)) }
        }
    }
}

private fun JsonObject.rows(name: String): List<JsonObject> = getValue(name).jsonArray.map { it.jsonObject }

private fun JsonObject.textOrNull(name: String): String? = (get(name) as? JsonPrimitive)?.contentOrNull

private fun JsonObject.text(name: String): String = textOrNull(name).orEmpty()

private fun JsonObject.number(name: String): Int = getValue(name).jsonPrimitive.int
