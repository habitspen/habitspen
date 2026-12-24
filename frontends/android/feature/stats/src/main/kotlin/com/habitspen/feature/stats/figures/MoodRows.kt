package com.habitspen.feature.stats.figures

import androidx.compose.runtime.Immutable
import com.habitspen.core.domain.journal.MoodFigures
import com.habitspen.core.model.Mood

/** One mood's line of the mood card. */
@Immutable
internal data class MoodRow(val mood: Mood, val entries: Int, val average: Int?)

/** The mood card (S-05): always all five moods, Great first. */
@Immutable
internal data class MoodSummary(val rows: List<MoodRow>, val tagged: Int, val entries: Int)

/** The card's lines from the stored figures. */
internal fun moodSummary(figures: MoodFigures): MoodSummary = MoodSummary(
    rows = Mood.entries.map { mood ->
        MoodRow(mood = mood, entries = figures.counts[mood] ?: 0, average = figures.averages[mood]?.let(::shownPercent))
    },
    tagged = figures.moodEntries,
    entries = figures.allEntries,
)
