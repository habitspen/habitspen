package com.habitspen.core.domain.journal

import com.habitspen.core.domain.scoring.DayPoint
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.Mood
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate

/** What the mood figures need of one entry. */
public data class MoodMark(
    /** The entry. */
    val id: JournalEntryId,
    /** Its day. */
    val day: LocalDate,
    /** When it was written. */
    val entryAt: Instant,
    /** How it felt, if that was said. */
    val mood: Mood?,
)

/** The mood card of Stats (Flutter `MoodStats`). */
public data class MoodFigures(
    /** Entries for each of the five moods, none left out. */
    val counts: Map<Mood, Int>,
    /** Entries that have a mood. */
    val moodEntries: Int,
    /** All entries. */
    val allEntries: Int,
    /** For each mood the average score of the finished days that ended on it, or null without any. */
    val averages: Map<Mood, Double?>,
)

/**
 * Flutter's `Repository.moodStats`. [marks] are the entries of the window, `today − days … today`;
 * every one counts. The average looks at finished days only: of each day the last entry that has a
 * mood, and that day's score in [scores] where there is one, with one decimal.
 */
public fun moodFigures(marks: List<MoodMark>, scores: List<DayPoint>, today: LocalDate): MoodFigures {
    val counts = Mood.entries.associateWithTo(LinkedHashMap()) { 0 }
    val lastOfDay = LinkedHashMap<LocalDate, MoodMark>()
    var moodEntries = 0
    for (mark in marks) {
        val mood = mark.mood ?: continue
        moodEntries++
        counts[mood] = counts.getValue(mood) + 1
        if (mark.day.isBefore(today)) {
            val previous = lastOfDay[mark.day]
            if (previous == null || mark.isLaterThan(previous)) lastOfDay[mark.day] = mark
        }
    }
    return MoodFigures(
        counts = counts,
        moodEntries = moodEntries,
        allEntries = marks.size,
        averages = averagesOf(lastOfDay.values, scores),
    )
}

private fun MoodMark.isLaterThan(other: MoodMark): Boolean =
    entryAt > other.entryAt || (entryAt == other.entryAt && id.value > other.id.value)

private fun averagesOf(lastOfDay: Collection<MoodMark>, scores: List<DayPoint>): Map<Mood, Double?> {
    val scoreOfDay = scores.associate { it.day to it.totals.score }
    val sums = HashMap<Mood, Double>()
    val days = HashMap<Mood, Int>()
    for (mark in lastOfDay) {
        val score = scoreOfDay[mark.day]
        val mood = mark.mood
        if (score != null && mood != null) {
            sums[mood] = (sums[mood] ?: 0.0) + score
            days[mood] = (days[mood] ?: 0) + 1
        }
    }
    return Mood.entries.associateWith { mood ->
        days[mood]?.let { count -> oneDecimal(sums.getValue(mood) / count) }
    }
}

/** Dart's `toStringAsFixed(1)`: the exact binary value, halves away from zero. */
private fun oneDecimal(value: Double): Double = BigDecimal(value).setScale(1, RoundingMode.HALF_UP).toDouble()
