package com.habitspen.core.data

import com.habitspen.core.database.ChangeSet
import java.time.Clock

private const val LEAST_BETWEEN_MS = 1_000L

/** Who writes, and so when the screens see it. */
internal enum class Writing {
    /** The person: at once, and it goes to the server soon. */
    PERSON,

    /** A sync: at once. */
    SYNC,

    /** The first download: at most once a second, because every page may change every figure. */
    DOWNLOAD,

    /** A part of a page: with the next one. */
    PART,
}

/**
 * Decides when a committed change reaches the screens. What waits goes out with whatever is
 * published next, a tick of the person's included, so nobody sees half of a change. Used only
 * inside the gate, on its one thread.
 */
internal class Publishing(private val clock: Clock) {
    private var waiting = ChangeSet.EMPTY
    private var next = Writing.PERSON
    private var publishedAt = 0L

    /** True while something committed hasn't been shown. */
    val isWaiting: Boolean
        get() = !waiting.isEmpty

    /** Runs the [block] of a turn that [who] writes. */
    fun <T> by(who: Writing, block: () -> T): T {
        next = who
        var isDone = false
        try {
            return block().also { isDone = true }
        } finally {
            // Nothing will be committed, so the next turn mustn't be taken for this one.
            if (!isDone) next = Writing.PERSON
        }
    }

    /** Who wrote; the turn after this one is a person's again unless it says otherwise. */
    fun takeWriter(): Writing = next.also { next = Writing.PERSON }

    /** What to publish now with [changes], or null while it waits. */
    fun due(who: Writing, changes: ChangeSet): ChangeSet? {
        val since = clock.millis() - publishedAt
        val waits = who == Writing.PART || (who == Writing.DOWNLOAD && since in 0 until LEAST_BETWEEN_MS)
        return if (waits) null else waiting.plus(changes)
    }

    fun keep(changes: ChangeSet) {
        waiting = waiting.plus(changes)
    }

    fun published() {
        waiting = ChangeSet.EMPTY
        publishedAt = clock.millis()
    }
}

/** True for what a sync has to send: the settings of this phone aren't synced. */
internal fun ChangeSet.holdsRecords(): Boolean = !isEmpty && !reload && !copy(metaChanges = emptySet()).isEmpty
