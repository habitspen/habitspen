package com.habitspen.core.importer

private const val MAX_TEXT = 1_048_576
private const val MAX_FIELD_NAME = 128
private const val MAX_TAG_ITEMS = 50
private const val MAX_ROUTINE_ID_ITEMS = 128
private const val MAX_SCHEDULE_ITEMS = 4_000

/** One value of a row's field, as it stood in the file. */
internal sealed interface FieldValue {
    data class Text(val text: String) : FieldValue

    data class Number(val digits: String) : FieldValue

    data class Flag(val flag: Boolean) : FieldValue

    data class Items(val items: List<FieldValue>) : FieldValue

    data class Members(val members: Map<String, FieldValue>) : FieldValue

    /** `null` in the file. */
    data object Empty : FieldValue

    /** A list or an object where none belongs. */
    data object Wrong : FieldValue
}

/** A row that breaks one of the rules. */
internal class BadRow : RuntimeException()

/** The list fields and the most items each may have (04b §3.4). */
private val LIST_CEILINGS: Map<String, Int> = mapOf(
    BackupFields.TAGS to MAX_TAG_ITEMS,
    BackupFields.ROUTINE_IDS to MAX_ROUTINE_ID_ITEMS,
    BackupFields.SCHEDULE to MAX_SCHEDULE_ITEMS,
)

/**
 * Reads one object, keeping the fields named in [wanted] and walking over every other one. A name
 * that comes twice keeps its last value, as Dart's maps do.
 */
internal fun JsonPull.readRow(wanted: Set<String>): Map<String, FieldValue> {
    val row = HashMap<String, FieldValue>()
    enterObject()
    var isFirst = true
    while (true) {
        val name = nextName(isFirst = isFirst, maxLength = MAX_FIELD_NAME) ?: return row
        isFirst = false
        if (name in wanted) {
            row[name] = readField(name)
        } else {
            skipValue()
        }
    }
}

private fun JsonPull.readField(name: String): FieldValue {
    val ceiling = LIST_CEILINGS[name]
    return if (ceiling != null && kind() == JsonKind.ARRAY) readItems(ceiling) else readScalar()
}

private fun JsonPull.readItems(ceiling: Int): FieldValue {
    val items = ArrayList<FieldValue>()
    enterArray()
    var isFirst = true
    while (nextElement(isFirst)) {
        isFirst = false
        if (items.size >= ceiling) throw JsonBroken()
        items.add(if (kind() == JsonKind.OBJECT) readPart() else readScalar())
    }
    return FieldValue.Items(items)
}

// A part of a schedule: the only object inside a row.
private fun JsonPull.readPart(): FieldValue =
    FieldValue.Members(readRow(setOf(BackupFields.START, BackupFields.WEEKDAYS)))

private fun JsonPull.readScalar(): FieldValue = when (val kind = kind()) {
    JsonKind.STRING -> FieldValue.Text(string(MAX_TEXT))

    JsonKind.NUMBER -> FieldValue.Number(number())

    JsonKind.TRUE, JsonKind.FALSE -> {
        literal(kind)
        FieldValue.Flag(kind == JsonKind.TRUE)
    }

    JsonKind.NULL -> {
        literal(kind)
        FieldValue.Empty
    }

    JsonKind.OBJECT, JsonKind.ARRAY -> {
        skipValue()
        FieldValue.Wrong
    }
}
