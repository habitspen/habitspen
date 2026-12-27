package com.habitspen.benchmark

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until

/** The copy of the app these builds install (`HabitspenAndroidApplicationPlugin`). */
internal const val APP = "com.habitspen.app.bench"

private const val APPEAR_MS = 10_000L
private const val SWIPE_STEPS = 20
private const val THIRDS = 3

/**
 * What a person does first: start, one scroll, each tab once, one editor, the writer. It begins on
 * a fresh install: it starts as a guest and makes one habit, so that there is a Tile to draw.
 */
internal fun MacrobenchmarkScope.walkThroughTheApp() {
    device.tap(By.desc("Start without an account"))
    device.tap(By.desc("Create"))
    device.tap(By.desc("Habit, Something to do or avoid"))
    device.find(By.clazz("android.widget.EditText")).text = "Walk"
    device.tap(By.text("Add"))
    device.scroll()

    for (tab in listOf("Tiles", "Journal", "Stats", "Settings", "Today")) {
        device.tap(By.descStartsWith("$tab, tab"))
        device.scroll()
    }

    device.tap(By.text("Write about today"))
    device.find(By.clazz("android.widget.EditText")).text = "A good day."
    device.pressBack()
    device.pressBack()
    device.waitForIdle()
}

private fun UiDevice.find(selector: BySelector) =
    checkNotNull(wait(Until.findObject(selector), APPEAR_MS)) { "Not on the screen: $selector" }

private fun UiDevice.tap(selector: BySelector) {
    find(selector).click()
    waitForIdle()
}

private fun UiDevice.scroll() {
    val x = displayWidth / 2
    val third = displayHeight / THIRDS
    swipe(x, 2 * third, x, third, SWIPE_STEPS)
    swipe(x, third, x, 2 * third, SWIPE_STEPS)
    waitForIdle()
}
