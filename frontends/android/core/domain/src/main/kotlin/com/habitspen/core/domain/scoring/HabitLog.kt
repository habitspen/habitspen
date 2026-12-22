package com.habitspen.core.domain.scoring

import com.habitspen.core.model.Entry
import java.time.LocalDate

/**
 * One habit's logged values, stored immutably as ascending epoch days and `0..100` bytes (03b §1).
 */
public class HabitLog private constructor(private val days: IntArray, private val values: ByteArray) {
    /** Earliest logged calendar day, or null when nothing is logged. */
    public val firstDay: LocalDate?
        get() = if (days.isEmpty()) null else LocalDate.ofEpochDay(days[0].toLong())

    internal val size: Int
        get() = days.size

    internal fun dayAt(index: Int): Int = days[index]

    internal fun valueAt(index: Int): Int = values[index].toInt()

    internal fun firstEpochDayOrNull(): Int? = if (days.isEmpty()) null else days[0]

    /**
     * Returns the value logged on [day], or null if nothing was logged that day.
     */
    public fun valueOn(day: LocalDate): Int? = valueOnEpochDay(day.toDayNumber())

    internal fun valueOnEpochDay(epochDay: Int): Int? {
        val index = days.binarySearch(epochDay)
        return if (index >= 0) values[index].toInt() else null
    }

    internal fun indexOfFirstAtOrAfter(epochDay: Int): Int {
        val index = days.binarySearch(epochDay)
        return if (index >= 0) index else -(index + 1)
    }

    internal fun indexOfLastAtOrBefore(epochDay: Int): Int {
        val index = days.binarySearch(epochDay)
        return if (index >= 0) index else -(index + 1) - 1
    }

    /**
     * Returns an updated [HabitLog] with [day] set to [value], or removed when [value] is null.
     */
    public fun with(day: LocalDate, value: Int?): HabitLog {
        if (value != null) {
            require(value in 0..COMPLETE_VALUE) { "HabitLog value must be in 0..100, was $value" }
        }
        val epochDay = day.toDayNumber()
        val index = days.binarySearch(epochDay)
        return when {
            value == null -> removeAt(index)
            index >= 0 -> replaceAt(index, value)
            else -> insertAt(-(index + 1), epochDay, value)
        }
    }

    private fun removeAt(index: Int): HabitLog {
        if (index < 0) return this
        val nextSize = days.size - 1
        if (nextSize == 0) return EMPTY
        val nextDays = IntArray(nextSize)
        val nextValues = ByteArray(nextSize)
        days.copyInto(nextDays, destinationOffset = 0, startIndex = 0, endIndex = index)
        days.copyInto(nextDays, destinationOffset = index, startIndex = index + 1, endIndex = days.size)
        values.copyInto(nextValues, destinationOffset = 0, startIndex = 0, endIndex = index)
        values.copyInto(nextValues, destinationOffset = index, startIndex = index + 1, endIndex = values.size)
        return HabitLog(nextDays, nextValues)
    }

    private fun replaceAt(index: Int, value: Int): HabitLog {
        val byteValue = value.toByte()
        if (values[index] == byteValue) return this
        val nextValues = values.copyOf()
        nextValues[index] = byteValue
        return HabitLog(days, nextValues)
    }

    private fun insertAt(insertIndex: Int, epochDay: Int, value: Int): HabitLog {
        val nextSize = days.size + 1
        val nextDays = IntArray(nextSize)
        val nextValues = ByteArray(nextSize)
        days.copyInto(nextDays, destinationOffset = 0, startIndex = 0, endIndex = insertIndex)
        nextDays[insertIndex] = epochDay
        days.copyInto(nextDays, destinationOffset = insertIndex + 1, startIndex = insertIndex, endIndex = days.size)
        values.copyInto(nextValues, destinationOffset = 0, startIndex = 0, endIndex = insertIndex)
        nextValues[insertIndex] = value.toByte()
        values.copyInto(
            nextValues,
            destinationOffset = insertIndex + 1,
            startIndex = insertIndex,
            endIndex = values.size,
        )
        return HabitLog(nextDays, nextValues)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is HabitLog) return false
        return days.contentEquals(other.days) && values.contentEquals(other.values)
    }

    override fun hashCode(): Int {
        var result = days.contentHashCode()
        result = HASH_PRIME * result + values.contentHashCode()
        return result
    }

    override fun toString(): String = "HabitLog(size=${days.size}, firstDay=${firstDay?.toString() ?: "none"})"

    /** Constructors for [HabitLog]. */
    public companion object {
        private const val HASH_PRIME = 31

        /** Empty log with no recorded days. */
        public val EMPTY: HabitLog = HabitLog(IntArray(0), ByteArray(0))

        /**
         * Builds an immutable [HabitLog] from [entries]. When multiple entries share a day,
         * the last one in iteration order wins.
         */
        public fun of(entries: Iterable<Entry>): HabitLog {
            val byEpoch = HashMap<Int, Int>()
            for (entry in entries) {
                byEpoch[entry.day.toDayNumber()] = entry.value
            }
            return fromEpochMap(byEpoch)
        }

        /**
         * Builds an immutable [HabitLog] from a map of calendar days to `0..100` values.
         */
        public fun of(valuesByDay: Map<LocalDate, Int>): HabitLog {
            if (valuesByDay.isEmpty()) return EMPTY
            val byEpoch = HashMap<Int, Int>(valuesByDay.size)
            for ((day, value) in valuesByDay) {
                require(value in 0..COMPLETE_VALUE) { "HabitLog value must be in 0..100, was $value" }
                byEpoch[day.toDayNumber()] = value
            }
            return fromEpochMap(byEpoch)
        }

        private fun fromEpochMap(byEpoch: Map<Int, Int>): HabitLog {
            if (byEpoch.isEmpty()) return EMPTY
            val sortedDays = IntArray(byEpoch.size)
            var idx = 0
            for (epochDay in byEpoch.keys) {
                sortedDays[idx++] = epochDay
            }
            sortedDays.sort()
            val sortedValues = ByteArray(sortedDays.size)
            for (i in sortedDays.indices) {
                val value = checkNotNull(byEpoch[sortedDays[i]]) { "Missing value for epoch day ${sortedDays[i]}" }
                sortedValues[i] = value.toByte()
            }
            return HabitLog(sortedDays, sortedValues)
        }
    }
}
