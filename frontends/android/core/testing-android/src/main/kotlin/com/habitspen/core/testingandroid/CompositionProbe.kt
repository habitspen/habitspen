package com.habitspen.core.testingandroid

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable

/**
 * Counts how many times a composable executes during a test (stage-b.md §6.2 S1, S3).
 */
@Stable
public class CompositionProbe {
    private var count: Int = 0

    /** Number of compositions recorded since construction or the last [reset]. */
    public val compositions: Int
        get() = count

    /** Increments [compositions] by one. */
    public fun record() {
        count++
    }

    /** Resets [compositions] back to zero. */
    public fun reset() {
        count = 0
    }
}

/**
 * Records a composition in [probe] whenever the enclosing scope recomposes.
 */
@Composable
public fun TrackComposition(probe: CompositionProbe) {
    probe.record()
}
