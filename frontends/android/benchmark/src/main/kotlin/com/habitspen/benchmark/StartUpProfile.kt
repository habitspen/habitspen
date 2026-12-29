package com.habitspen.benchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import org.junit.Rule
import org.junit.Test

/** One round takes more than a minute; Android's own number, 15, would keep the phone busy for half an hour. */
private const val ROUNDS = 5

/** Writes `app/src/main/generated/baselineProfiles/` with `:app:generateBaselineProfile` (stage-f-compare.md §4). */
class StartUpProfile {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun walk() = rule.collect(packageName = APP, maxIterations = ROUNDS, includeInStartupProfile = true) {
        pressHome()
        // Every round walks the same way: without this, each one adds a habit and an entry.
        device.executeShellCommand("pm clear $APP")
        startActivityAndWait()
        walkThroughTheApp()
    }
}
