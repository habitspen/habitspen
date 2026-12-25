package com.habitspen.app.navigation

import androidx.navigation3.runtime.NavKey
import com.habitspen.feature.journal.navigation.JournalWriterKey
import com.habitspen.feature.stats.navigation.BackTo
import com.habitspen.feature.stats.navigation.HabitPageKey
import com.habitspen.feature.tiles.navigation.HabitEditorKey
import org.junit.jupiter.api.Assertions.assertEquals
import kotlin.test.Test

/** Opening, replacing and closing what lies over Home (stage-c.md §3.5). */
public class PageStackTest {

    private val page = HabitPageKey("h", BackTo.TODAY)
    private val editor = HabitEditorKey("h")
    private val stack = mutableListOf<NavKey>(HomeKey)
    private val pages = PageStack(stack)

    @Test
    public fun `a second tap on the same thing opens nothing`() {
        pages.open(HomeKey, page)
        pages.open(HomeKey, page)
        pages.open(HomeKey, JournalWriterKey())

        assertEquals(listOf(HomeKey, page), stack)
    }

    @Test
    public fun `a page opens a sheet over itself`() {
        pages.open(HomeKey, page)
        pages.open(page, JournalWriterKey(habitId = "h"))

        assertEquals(listOf(HomeKey, page, JournalWriterKey(habitId = "h")), stack)
    }

    @Test
    public fun `the history takes the editor's place`() {
        pages.open(HomeKey, editor)
        pages.replace(editor, page)

        assertEquals(listOf(HomeKey, page), stack)
    }

    @Test
    public fun `nothing is replaced once it is no longer on top`() {
        pages.open(HomeKey, editor)
        pages.close()
        pages.replace(editor, page)

        assertEquals(listOf<NavKey>(HomeKey), stack)
    }

    @Test
    public fun `a habit deleted in the editor takes its page along`() {
        pages.open(HomeKey, page)
        pages.open(page, editor)
        pages.closeEditor(habitDeleted = true)

        assertEquals(listOf<NavKey>(HomeKey), stack)
    }

    @Test
    public fun `a habit that was only changed keeps its page`() {
        pages.open(HomeKey, page)
        pages.open(page, editor)
        pages.closeEditor(habitDeleted = false)

        assertEquals(listOf(HomeKey, page), stack)
    }

    @Test
    public fun `Home is never closed or replaced`() {
        pages.close()
        pages.replace(HomeKey, page)
        pages.open(HomeKey, page)
        pages.closeAll()

        assertEquals(listOf<NavKey>(HomeKey), stack)
    }
}
