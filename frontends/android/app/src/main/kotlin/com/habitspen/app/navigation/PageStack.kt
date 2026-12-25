package com.habitspen.app.navigation

import androidx.navigation3.runtime.NavKey
import com.habitspen.feature.stats.navigation.HabitPageKey

/**
 * What lies over Home, last on top. A small class around the back stack, so that the rules for
 * opening and closing can be tested without a screen. Home itself is never closed.
 */
internal class PageStack(private val backStack: MutableList<NavKey>) {

    val top: NavKey?
        get() = backStack.lastOrNull()

    /** Puts [key] on top, only while [from] still is: a second tap on the same thing opens nothing. */
    fun open(from: NavKey, key: NavKey) {
        if (top == from) backStack.add(key)
    }

    /** Puts [key] in the place of [from], only while [from] is on top. */
    fun replace(from: NavKey, key: NavKey) {
        if (top == from && backStack.size > 1) backStack[backStack.lastIndex] = key
    }

    /** Closes what is on top. */
    fun close() {
        if (backStack.size > 1) backStack.removeLastOrNull()
    }

    /** Closes the editor on top. A habit that was deleted in it takes its page along. */
    fun closeEditor(habitDeleted: Boolean) {
        close()
        if (habitDeleted && top is HabitPageKey) close()
    }

    /** Closes what lies over the last page that [isIt]; with no such page, nothing. */
    fun closeDownTo(isIt: (NavKey) -> Boolean) {
        if (backStack.none(isIt)) return
        while (backStack.size > 1 && !isIt(backStack.last())) backStack.removeLastOrNull()
    }

    /** Closes everything down to Home. */
    fun closeAll() {
        while (backStack.size > 1) backStack.removeLastOrNull()
    }
}
