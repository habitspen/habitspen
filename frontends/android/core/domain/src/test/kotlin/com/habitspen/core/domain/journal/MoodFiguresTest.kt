package com.habitspen.core.domain.journal

import com.habitspen.core.domain.scoring.DayPoint
import com.habitspen.core.domain.scoring.DayTotals
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.Mood
import org.junit.jupiter.api.Assertions.assertEquals
import java.time.Instant
import java.time.LocalDate
import kotlin.test.Test

/** S-04: how the mood card counts (Flutter `moodStats`). */
public class MoodFiguresTest {

    private val today: LocalDate = LocalDate.of(2026, 12, 8)

    private fun mark(id: String, daysAgo: Long, mood: Mood?, at: Long = 0) =
        MoodMark(JournalEntryId(id), today.minusDays(daysAgo), Instant.ofEpochMilli(at), mood)

    private fun score(daysAgo: Long, value: Double?) =
        DayPoint(today.minusDays(daysAgo), DayTotals(value, due = 1, done = 0, complete = 0, logged = 0))

    @Test
    public fun `every entry counts, the average takes each finished day's last mood`() {
        val marks = listOf(
            mark("a", 0, Mood.GREAT),
            mark("b", 1, Mood.LOW, at = 1),
            mark("c", 1, Mood.GOOD, at = 2),
            mark("d", 1, null, at = 3),
            mark("e", 2, Mood.GOOD),
            mark("f", 3, Mood.ROUGH),
            mark("g", 4, null),
        )
        val scores = listOf(score(1, 80.0), score(2, 65.5), score(3, null))
        val figures = moodFigures(marks, scores, today)
        assertEquals(7, figures.allEntries)
        assertEquals(5, figures.moodEntries)
        assertEquals(
            mapOf(Mood.GREAT to 1, Mood.GOOD to 2, Mood.OKAY to 0, Mood.LOW to 1, Mood.ROUGH to 1),
            figures.counts,
        )
        // Today isn't finished, a day without a score doesn't count, and c is later than b.
        assertEquals(72.8, figures.averages[Mood.GOOD])
        assertEquals(null, figures.averages[Mood.GREAT])
        assertEquals(null, figures.averages[Mood.LOW])
        assertEquals(null, figures.averages[Mood.ROUGH])
    }

    @Test
    public fun `entries written at the same moment are decided by their ID`() {
        val marks = listOf(mark("b", 1, Mood.OKAY), mark("a", 1, Mood.LOW))
        val figures = moodFigures(marks, listOf(score(1, 50.0)), today)
        assertEquals(50.0, figures.averages[Mood.OKAY])
        assertEquals(null, figures.averages[Mood.LOW])
    }

    @Test
    public fun `one decimal rounds as Dart does`() {
        // 0.15 is a little below in binary and 0.25 is exact: down, then up.
        val low = moodFigures(listOf(mark("a", 1, Mood.OKAY)), listOf(score(1, 0.15)), today)
        val up = moodFigures(listOf(mark("a", 1, Mood.OKAY)), listOf(score(1, 0.25)), today)
        assertEquals(0.1, low.averages[Mood.OKAY])
        assertEquals(0.3, up.averages[Mood.OKAY])
    }
}
