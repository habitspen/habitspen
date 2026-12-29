package com.habitspen.benchmark

import android.os.SystemClock
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until

/** The copy of the app these builds install (`HabitspenAndroidApplicationPlugin`). */
internal const val APP = "com.habitspen.app.bench"

private const val APPEAR_MS = 10_000L
private const val LOOK_AGAIN_MS = 200L

/** A person's pause between two steps. In it the app takes over what was typed, and drawers slide open. */
private const val PAUSE_MS = 500L

/** A quick finger, 5 ms a step, so that the page glides on after it. */
private const val FLING_STEPS = 25
private const val FLINGS = 4
private const val GLIDE_MS = 900L
private const val LOW = 0.77
private const val HIGH = 0.27

/** Enough for every page to be longer than the screen: Android learns nothing of a scroll that doesn't happen. */
private const val HABITS = 10

/**
 * What a person does in the first days: start as a guest, make habits, write a line, scroll through
 * each tab. It begins on a fresh install.
 */
internal fun MacrobenchmarkScope.walkThroughTheApp() {
    device.tap(By.desc("Start without an account"))
    repeat(HABITS) { number ->
        device.tap(By.desc("Create"))
        device.tap(By.desc("Habit, Something to do or avoid"))
        device.type("Walk ${number + 1}")
        device.tap(By.text("Add"))
        if (number == 0) device.writeALine()
    }

    for (tab in listOf("Tiles", "Journal", "Stats", "Settings", "Today")) {
        device.tap(By.descStartsWith("$tab, tab"))
        device.flingUpAndDown()
    }
}

/** After the first habit, while the button is on the screen without scrolling. */
private fun UiDevice.writeALine() {
    tap(By.text("Write about today"))
    // The first field is the title; an entry needs a text.
    type("A good day.", field = 1)
    tap(By.text("Add"))
}

private fun UiDevice.find(selector: BySelector) =
    checkNotNull(wait(Until.findObject(selector), APPEAR_MS)) { "Not on the screen: $selector" }

private fun UiDevice.type(words: String, field: Int = 0) {
    val fields = By.clazz("android.widget.EditText")
    find(fields)
    findObjects(fields)[field].text = words
    find(By.text(words))
    waitForIdle()
    SystemClock.sleep(PAUSE_MS)
}

private fun UiDevice.tap(selector: BySelector) {
    val end = SystemClock.uptimeMillis() + APPEAR_MS
    while (!tapOnce(selector)) check(SystemClock.uptimeMillis() < end) { "Never stood still: $selector" }
    waitForIdle()
    SystemClock.sleep(PAUSE_MS)
}

/** False when it was drawn anew between looking and tapping, as while a sheet closes or a list fills. */
private fun UiDevice.tapOnce(selector: BySelector): Boolean = try {
    find(selector).click()
    true
} catch (_: StaleObjectException) {
    SystemClock.sleep(LOOK_AGAIN_MS)
    false
}

private fun UiDevice.flingUpAndDown() {
    val x = displayWidth / 2
    val low = (displayHeight * LOW).toInt()
    val high = (displayHeight * HIGH).toInt()
    repeat(FLINGS) {
        swipe(x, low, x, high, FLING_STEPS)
        SystemClock.sleep(GLIDE_MS)
    }
    repeat(FLINGS) {
        swipe(x, high, x, low, FLING_STEPS)
        SystemClock.sleep(GLIDE_MS)
    }
}
