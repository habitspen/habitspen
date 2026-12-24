package com.habitspen.core.importer

import com.habitspen.core.domain.limits.MAX_HABITS
import com.habitspen.core.domain.limits.MAX_JOURNALS
import com.habitspen.core.domain.limits.MAX_JOURNAL_ENTRIES
import com.habitspen.core.domain.limits.MAX_LOGGED_HABIT_DAYS
import com.habitspen.core.domain.limits.MAX_ROUTINES
import com.habitspen.core.model.CountedThing
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.foldCase
import com.habitspen.core.model.isInDayBounds
import com.habitspen.core.model.parseWireDay
import com.habitspen.core.model.trimWhiteSpace
import java.security.MessageDigest
import java.time.LocalDate

private const val NUMBER_MAX_CHARS = 400
private const val PLAIN_KEY_MAX_CHARS = 200
internal const val FULL_VALUE = 100
private val YES = setOf("yes", "true", "done", "clean")
private val NO = setOf("no", "false", "skip", "slip")

/** The most an imported file may hold of [what]: what an account may (04b §3.4). */
internal fun ceilingOf(what: CountedThing): Int = when (what) {
    CountedThing.CHECK_INS -> MAX_LOGGED_HABIT_DAYS
    CountedThing.JOURNAL_ENTRIES -> MAX_JOURNAL_ENTRIES
    CountedThing.HABITS -> MAX_HABITS
    CountedThing.ROUTINES -> MAX_ROUTINES
    CountedThing.JOURNALS -> MAX_JOURNALS
}

internal fun tooMany(what: CountedThing): ImportProblem = ImportProblem.TooMany(max = ceilingOf(what), what = what)

/** A day of a CSV file: real, within the app's years, and not ahead of tomorrow (04b §8). */
internal fun csvDay(text: String, moment: BackupMoment): LocalDate? =
    parseWireDay(text)?.takeIf { it.isInDayBounds() && !it.isAfter(moment.latestDay) }

/** A number of a CSV cell, as Dart reads one; null for anything else. */
internal fun csvNumber(text: String): Double? =
    if (text.length > NUMBER_MAX_CHARS) null else DartNum.tryParse(text)?.takeIf { it.isFinite() }

/** A percent value: rounded as Dart does and kept within 0–100. */
internal fun percentOf(number: Double): Int =
    DartNum.round(number).coerceIn(minimumValue = 0.0, maximumValue = FULL_VALUE.toDouble()).toInt()

/** The value of a habits CSV cell (Flutter's `_parseHabitValue`). */
internal fun csvValue(raw: String, kind: HabitKind): Int {
    val text = raw.trimWhiteSpace().foldCase()
    if (text in YES) return FULL_VALUE
    val number = if (text in NO) null else csvNumber(text)
    val value = if (number == null) 0 else percentOf(number)
    return when {
        kind == HabitKind.PERCENT -> value
        value > 0 -> FULL_VALUE
        else -> 0
    }
}

/** Tells names apart without keeping a very long one. */
internal fun nameKey(name: String): String {
    if (name.length <= PLAIN_KEY_MAX_CHARS) return name
    val digest = MessageDigest.getInstance("SHA-256").digest(name.toByteArray())
    return "\u0000" + digest.joinToString(",")
}

/** The columns of a CSV header, found by name. */
internal class CsvColumns(private val headers: List<String>) {
    operator fun contains(name: String): Boolean = name in headers

    /** The cell of [row] under [name], or null when there's no such column or the row is short. */
    fun cell(row: List<String>, name: String): String? = row.getOrNull(headers.indexOf(name))
}

internal fun columnsOf(header: List<String>): CsvColumns = CsvColumns(header.map { it.trimWhiteSpace().foldCase() })
