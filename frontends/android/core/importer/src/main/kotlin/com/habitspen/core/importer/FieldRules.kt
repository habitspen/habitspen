package com.habitspen.core.importer

import com.habitspen.core.domain.limits.MAX_POSITION
import com.habitspen.core.model.codePointLength
import com.habitspen.core.model.isInDayBounds
import com.habitspen.core.model.parseWireDay
import com.habitspen.core.model.parseWireTime
import com.habitspen.core.model.trimWhiteSpace
import java.time.LocalDate
import java.time.LocalTime

/** 2020-01-01: the earliest change time the server takes. */
internal const val EARLIEST_CHANGE_MS: Long = 1_577_836_800_000

/** 2000-01-01: the earliest moment of a journal entry. */
internal const val EARLIEST_ENTRY_MS: Long = 946_684_800_000

/** The largest whole number every program on the way keeps exact (2^53 − 1). */
internal const val MAX_SAFE_INTEGER: Long = 9_007_199_254_740_991

private val UUID_TEXT = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")

internal fun isWireId(id: String): Boolean = UUID_TEXT.matches(id)

internal fun required(isMet: Boolean) {
    if (!isMet) throw BadRow()
}

/** A missing field and `null` read the same. */
internal fun Map<String, FieldValue>.present(name: String): FieldValue? =
    get(name)?.takeUnless { it == FieldValue.Empty }

internal fun FieldValue?.asText(max: Int = Int.MAX_VALUE, trim: Boolean = false): String {
    val value = (this as? FieldValue.Text)?.text ?: throw BadRow()
    required('\u0000' !in value)
    val text = if (trim) value.trimWhiteSpace() else value
    required(text.codePointLength() <= max)
    return text
}

internal fun Map<String, FieldValue>.text(name: String, max: Int, fallback: String? = null): String {
    val value = present(name)
    return if (value == null && fallback != null) fallback else value.asText(max = max)
}

/** A trimmed, non-empty name. */
internal fun Map<String, FieldValue>.name(field: String, max: Int): String {
    val name = present(field).asText(max = max, trim = true)
    required(name.isNotEmpty())
    return name
}

/** A whole number as Dart reads one: no fraction, no exponent, within 64 bits. */
internal fun FieldValue?.asWhole(range: LongRange): Long {
    val digits = (this as? FieldValue.Number)?.digits ?: throw BadRow()
    val value = digits.toLongOrNull() ?: throw BadRow()
    required(value in range)
    return value
}

internal fun Map<String, FieldValue>.whole(name: String, range: IntRange, fallback: Int? = null): Int {
    val value = present(name)
    if (value == null && fallback != null) return fallback
    return value.asWhole(range.first.toLong()..range.last.toLong()).toInt()
}

internal fun Map<String, FieldValue>.position(): Int = whole(BackupFields.POSITION, 0..MAX_POSITION, fallback = 0)

internal fun Map<String, FieldValue>.flag(name: String): Boolean {
    val value = present(name) ?: return false
    return (value as? FieldValue.Flag)?.flag ?: throw BadRow()
}

/** One of the words the app knows. */
internal fun <T : Any> Map<String, FieldValue>.oneOf(name: String, find: (String) -> T?, fallback: T? = null): T {
    val value = present(name)
    if (value == null && fallback != null) return fallback
    return find(value.asText()) ?: throw BadRow()
}

internal fun Map<String, FieldValue>.id(name: String = BackupFields.ID): String {
    val id = present(name).asText()
    required(isWireId(id))
    return id
}

internal fun Map<String, FieldValue>.optionalId(name: String): String? = if (present(name) == null) null else id(name)

internal fun FieldValue?.asDay(): LocalDate {
    val day = parseWireDay(asText()) ?: throw BadRow()
    required(day.isInDayBounds())
    return day
}

internal fun Map<String, FieldValue>.clockTime(name: String): LocalTime? {
    val value = present(name) ?: return null
    return parseWireTime(value.asText()) ?: throw BadRow()
}

internal fun Map<String, FieldValue>.items(name: String): List<FieldValue> {
    val value = present(name) ?: return emptyList()
    return (value as? FieldValue.Items)?.items ?: throw BadRow()
}

/** The moment the file is read or written: what "past" and "not too far ahead" are measured from. */
public data class BackupMoment(
    /** Change times and entry times may be at most this. */
    val latestMillis: Long,
    /** Nothing may be logged past this day. */
    val latestDay: LocalDate,
) {
    /** Builds the moment from a clock's now. */
    public companion object {
        private const val AHEAD_MS: Long = 366L * 24 * 60 * 60 * 1_000

        /** [utcToday] and [localToday] of the same instant [nowMillis]. */
        public fun of(nowMillis: Long, utcToday: LocalDate, localToday: LocalDate): BackupMoment = BackupMoment(
            latestMillis = nowMillis + AHEAD_MS,
            latestDay = maxOf(a = utcToday, b = localToday).plusDays(1),
        )
    }
}

internal fun Map<String, FieldValue>.pastDay(name: String, moment: BackupMoment): LocalDate {
    val day = present(name).asDay()
    required(!day.isAfter(moment.latestDay))
    return day
}

internal fun Map<String, FieldValue>.changedAt(moment: BackupMoment): Long = present(BackupFields.UPDATED_AT)
    .asWhole(EARLIEST_CHANGE_MS..MAX_SAFE_INTEGER)
    .also { required(it <= moment.latestMillis) }
