package com.habitspen.benchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import org.junit.Rule
import org.junit.Test

/** Writes `app/src/main/generated/baselineProfiles/` with `:app:generateBaselineProfile` (stage-f-compare.md §4). */
class StartUpProfile {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun walk() = rule.collect(packageName = APP, includeInStartupProfile = true) {
        pressHome()
        // Every round walks the same way: without this, each one adds a habit and an entry.
        device.executeShellCommand("pm clear $APP")
        startActivityAndWait()
        walkThroughTheApp()
    }
}
