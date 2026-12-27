package com.habitspen.core.data

import com.habitspen.core.database.MetaKey
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.Importance
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.model.RoutineTime
import com.habitspen.core.model.RoutineVibration
import com.habitspen.core.model.WeekdayMask
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds

private val WORKDAYS = WeekdayMask(31)
private val MON_WED_FRI = WeekdayMask(21)

/** Two phones on one account, and figures equal to the server's, against a real server (SY-01, SY-02, SH-17). */
public class TwoPhonesLiveTest {
    @Test
    public fun `two phones stay in step through the server`(): Unit = liveTest {
        val a = signedInPhone()
        val b = signedInPhone()

        val habit = createdOnOne(a, b)
        laterEditWins(a, b, habit)
        val history = fourMonths(a)
        a.sync()
        assertEquals(expected = 0, actual = a.waiting())
        sameFigures(a)

        // Deletions travel too, and clean up.
        b.sync()
        b.store.clearEntry(habit.id, yesterday).saved()
        b.store.setDayNote(yesterday, "").saved()
        for (old in history + habit) b.store.habits.delete(old.id).saved()
        for (routine in b.snapshot.routines) b.store.routines.delete(routine.id).saved()
        b.sync()
        a.sync()
        val left = a.snapshot.habits.filter { it.id == habit.id || it.name.startsWith("History") }
        assertEquals(
            expected = emptyList(),
            actual = left,
            message = "${a.status} ${b.status} ${b.waiting()} ${b.snapshot.names()}",
        )
        assertEquals(expected = emptyList(), actual = a.snapshot.routines)
        assertNull(a.store.dayNote(yesterday))

        // Signing the others out on the server ends the session on this phone.
        assertEquals(expected = Answer.Ok(Unit), actual = a.store.account.actions.signOutOthers())
        b.trySync()
        eventually("phone B is signed out") { b.snapshot.meta.mode == Mode.SIGNED_OUT }
        assertEquals(expected = SessionEnd.SIGNED_OUT, actual = b.snapshot.meta.sessionEnded)
        assertEquals(expected = email, actual = b.meta(MetaKey.USER_EMAIL))
        assertEquals(expected = SignOutResult.SignedOut, actual = a.store.account.signOut())
    }

    private suspend fun LiveWorld.createdOnOne(a: LiveWorld.Phone, b: LiveWorld.Phone): Habit {
        val routine = a.store.routines.add(
            NewRoutine(
                name = "Sync test",
                color = ColorKey.VIOLET,
                time = RoutineTime(LocalTime.of(18, 40)),
                ringDays = WORKDAYS,
                sound = RoutineSound.SUNRISE,
                vibration = RoutineVibration.HEARTBEAT,
            ),
            habits = emptySet(),
        ).saved()
        val habit = a.addHabit("Synced habit") {
            copy(
                kind = HabitKind.PERCENT,
                importance = Importance.HIGH,
                reminderTime = LocalTime.of(7, 30),
                routineIds = listOf(routine.id),
            )
        }
        a.store.logEntry(habit.id, yesterday, value = 80, note = "from phone A").saved()
        a.store.setDayNote(yesterday, "Synced note").saved()
        a.sync()
        assertEquals(expected = 0, actual = a.waiting())

        b.sync()
        assertEquals(expected = a.snapshot.habits, actual = b.snapshot.habits)
        assertEquals(expected = a.snapshot.routines, actual = b.snapshot.routines)
        assertEquals(expected = LocalTime.of(18, 40), actual = b.snapshot.routines.single().time?.start)
        assertEquals(expected = 80, actual = valueOf(b, habit, yesterday))
        assertEquals(expected = "from phone A", actual = b.store.entryNote(habit.id, yesterday))
        assertEquals(expected = "Synced note", actual = b.store.dayNote(yesterday)?.note)
        return habit
    }

    private suspend fun LiveWorld.laterEditWins(a: LiveWorld.Phone, b: LiveWorld.Phone, habit: Habit) {
        a.store.habits.save(habit.id, HabitEdit(name = "Edited on A"), today).saved()
        delay(20.milliseconds)
        b.store.habits.save(habit.id, HabitEdit(name = "Edited on B, later"), today).saved()
        a.sync()
        b.sync()
        a.sync()
        assertEquals(expected = "Edited on B, later", actual = a.habit(habit.id.value)?.name)
        assertEquals(expected = "Edited on B, later", actual = b.habit(habit.id.value)?.name)
    }

    /** A weekday habit that changed its days, a percentage and an avoid habit, with gaps and slips. */
    private suspend fun LiveWorld.fourMonths(a: LiveWorld.Phone): List<Habit> {
        val gym = a.addHabit("History gym", start = today.minusDays(119)) {
            copy(importance = Importance.HIGH, weekdays = MON_WED_FRI)
        }
        val study = a.addHabit("History study", start = today.minusDays(100)) {
            copy(kind = HabitKind.PERCENT, importance = Importance.LOW)
        }
        val sugar = a.addHabit("History no sugar", start = today.minusDays(80)) { copy(kind = HabitKind.AVOID) }
        a.store.habits.save(gym.id, HabitEdit(weekdays = WeekdayMask.EVERY_DAY), today.minusDays(30)).saved()
        for (ago in 119 downTo 1) {
            val day = today.minusDays(ago.toLong())
            if (ago % 7 != 3) a.store.logEntry(gym.id, day, value = 100).saved()
            if (ago <= 100 && ago % 5 != 0) a.store.logEntry(study.id, day, value = (ago * 35) % 105 / 5 * 5).saved()
            if (ago <= 80 && ago % 11 != 0) {
                a.store.logEntry(sugar.id, day, value = if (ago % 9 == 0) 0 else 100).saved()
            }
        }
        return listOf(gym, study, sugar)
    }

    private suspend fun LiveWorld.sameFigures(a: LiveWorld.Phone) {
        val here = a.snapshot.dayView(yesterday).totals
        val there = a.get("/days/$yesterday").jsonObject
        assertEquals(
            expected = listOf(there.number("score"), there.number("due"), there.number("done"), there.number("logged")),
            actual = listOf(here.score, here.due.toDouble(), here.done.toDouble(), here.logged.toDouble()),
        )

        val start = today.minusDays(120)
        val scores = a.get("/stats/scores?start=$start&end=$today").jsonArray.map { it.jsonObject }
        assertEquals(
            expected = scores.map { listOf(it.text("day"), it.number("score"), it.number("due"), it.number("done")) },
            actual = a.snapshot.scores(start, today).map {
                listOf("${it.day}", it.totals.score, it.totals.due.toDouble(), it.totals.done.toDouble())
            },
        )

        val habits = a.get("/stats/habits?today=$today").jsonArray.map { it.jsonObject }
        val figures = a.snapshot.habitStats(today).mapKeys { it.key.value }
        assertEquals(expected = habits.map { it.text("habit_id") }.toSet(), actual = figures.keys)
        for (row in habits) {
            val own = figures.getValue(row.text("habit_id"))
            assertEquals(
                expected = listOf("current_streak", "best_streak", "rate_7", "rate_30", "rate_90").map(row::number),
                actual = listOf(
                    own.streaks.current.toDouble(),
                    own.streaks.best.toDouble(),
                    own.rate7,
                    own.rate30,
                    own.rate90,
                ),
                message = row.text("habit_id"),
            )
        }
    }

    private fun valueOf(phone: LiveWorld.Phone, habit: Habit, day: LocalDate): Int? =
        phone.snapshot.dayView(day).items.single { it.habit.id == habit.id }.value
}

private fun JsonObject.number(name: String): Double? = getValue(name).numberOrNull()

private fun JsonElement.numberOrNull(): Double? = jsonPrimitive.content.toDoubleOrNull()
