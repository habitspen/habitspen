package com.habitspen.core.testing

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

/**
 * Controllable [Clock] for deterministic JVM tests (02b §3.6, 03 §4).
 */
public class MutableClock(initialInstant: Instant = DEFAULT_INSTANT, initialZone: ZoneId = ZoneOffset.UTC) : Clock() {

    private var currentInstant: Instant = initialInstant
    private var currentZone: ZoneId = initialZone

    /**
     * Creates a clock positioned at [date] and [time] in [zone].
     */
    public constructor(
        date: LocalDate,
        time: LocalTime = LocalTime.NOON,
        zone: ZoneId = ZoneOffset.UTC,
    ) : this(
        initialInstant = ZonedDateTime.of(date, time, zone).toInstant(),
        initialZone = zone,
    )

    override fun getZone(): ZoneId = currentZone

    override fun withZone(zone: ZoneId): Clock = MutableClock(currentInstant, zone)

    override fun instant(): Instant = currentInstant

    /**
     * Moves the clock to [instant], keeping its current time zone.
     */
    public fun setInstant(instant: Instant) {
        currentInstant = instant
    }

    /**
     * Moves the clock to [date] and [time] in [zone] and updates the active zone to [zone].
     */
    public fun setDateTime(date: LocalDate, time: LocalTime = LocalTime.NOON, zone: ZoneId = currentZone) {
        currentZone = zone
        currentInstant = ZonedDateTime.of(date, time, zone).toInstant()
    }

    /**
     * Switches the active time zone without changing the underlying [Instant].
     */
    public fun setZone(zone: ZoneId) {
        currentZone = zone
    }

    /**
     * Advances the clock by [duration].
     */
    public fun advance(duration: Duration) {
        currentInstant = currentInstant.plus(duration)
    }

    /**
     * Advances the clock by [days] calendar days in the current time zone.
     */
    public fun advanceDays(days: Long) {
        currentInstant = ZonedDateTime.ofInstant(currentInstant, currentZone).plusDays(days).toInstant()
    }

    /**
     * Default starting instant for [MutableClock].
     */
    public companion object {
        /** Noon UTC on 22 December 2026. */
        public val DEFAULT_INSTANT: Instant = Instant.parse("2026-12-22T12:00:00Z")
    }
}
