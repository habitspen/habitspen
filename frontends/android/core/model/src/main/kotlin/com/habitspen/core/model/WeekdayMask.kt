package com.habitspen.core.model

import java.time.DayOfWeek

/**
 * Bitmask of weekdays in `0..127` where bit 0 is Monday and bit 6 is Sunday.
 *
 * Schedule segments use `1..127`; routine reminder days may also be [NONE] (`0`, muted).
 */
@JvmInline
public value class WeekdayMask(
    /** Raw 7-bit mask (`0..127`). */
    public val bits: Int,
) {
    init {
        require(bits in MIN_BITS..MAX_BITS) { "WeekdayMask bits must be in 0..127, was $bits" }
    }

    /** True when [dayOfWeek] is set in this mask. */
    public operator fun contains(dayOfWeek: DayOfWeek): Boolean = ((bits shr dayOfWeek.ordinal) and 1) == 1

    /** Set of [DayOfWeek] values enabled in this mask, in Monday-to-Sunday order. */
    public val days: Set<DayOfWeek>
        get() = DayOfWeek.entries.filter { it in this }.toSet()

    /** Named masks and constructors for [WeekdayMask]. */
    public companion object {
        private const val MIN_BITS = 0
        private const val MAX_BITS = 127
        private const val WEEKDAYS_BITS = 31
        private const val WEEKENDS_BITS = 96

        /** No days enabled (`0`, muted routine). */
        public val NONE: WeekdayMask = WeekdayMask(MIN_BITS)

        /** Monday through Friday (`31`). */
        public val WEEKDAYS: WeekdayMask = WeekdayMask(WEEKDAYS_BITS)

        /** Saturday and Sunday (`96`). */
        public val WEEKENDS: WeekdayMask = WeekdayMask(WEEKENDS_BITS)

        /** All seven days (`127`). */
        public val EVERY_DAY: WeekdayMask = WeekdayMask(MAX_BITS)

        /** Builds a [WeekdayMask] containing the given [days]. */
        public fun of(vararg days: DayOfWeek): WeekdayMask = of(days.asList())

        /** Builds a [WeekdayMask] containing the given [days]. */
        public fun of(days: Iterable<DayOfWeek>): WeekdayMask {
            var mask = 0
            for (day in days) {
                mask = mask or (1 shl day.ordinal)
            }
            return WeekdayMask(mask)
        }

        /**
         * Parses routine `weekdays` from wire value [raw], falling back to [EVERY_DAY]
         * when null or outside `0..127`.
         */
        public fun ringDaysFromWire(raw: Int?): WeekdayMask =
            if (raw != null && raw in MIN_BITS..MAX_BITS) WeekdayMask(raw) else EVERY_DAY
    }
}
