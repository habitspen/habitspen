package com.habitspen.core.domain.limits

import com.habitspen.core.testing.SharedFiles
import org.junit.jupiter.api.Assertions.assertEquals
import kotlin.test.Test

/**
 * Verifies every limit constant in `Limits.kt` matches `backend/app/config.py`, `schemas.py`,
 * and `services/store.py` in place (SH-20, 03 §7.1, §8).
 */
public class LimitsMatchServerTest {

    @Test
    public fun `account and storage limits match backend config and store`() {
        val config = SharedFiles.readBackendText("config.py")
        val store = SharedFiles.readBackendText("services/store.py")

        assertEquals(config.parseIntAssignment("max_active_habits"), MAX_ACTIVE_HABITS)
        assertEquals(config.parseIntAssignment("max_habits"), MAX_HABITS)
        assertEquals(config.parseIntAssignment("max_categories"), MAX_ROUTINES)
        assertEquals(config.parseIntAssignment("max_groups"), MAX_GROUPS)
        assertEquals(config.parseIntAssignment("max_journals"), MAX_JOURNALS)
        assertEquals(config.parseIntAssignment("max_journal_entries_per_day"), MAX_JOURNAL_ENTRIES_PER_DAY)
        assertEquals(config.parseIntAssignment("max_journal_entries"), MAX_JOURNAL_ENTRIES)
        assertEquals(config.parseIntAssignment("max_entries"), MAX_LOGGED_HABIT_DAYS)
        assertEquals(config.parseIntAssignment("max_journal_prompts"), MAX_PROMPTS)
        assertEquals(config.parseIntAssignment("max_devices"), MAX_DEVICES)
        assertEquals(config.parseImportBytes(), MAX_IMPORT_REQUEST_BYTES)

        val storedFactor = store.parseIntAssignment("STORED_FACTOR")
        assertEquals(storedFactor * MAX_GROUPS, MAX_GROUPS_STORED)
        assertEquals(store.parseIntAssignment("JOURNALS_STORED"), MAX_JOURNALS_STORED)
    }

    @Test
    public fun `schema range and text code-point limits match backend schemas`() {
        val schemas = SharedFiles.readBackendText("schemas.py")

        assertEquals(schemas.parseIntAssignment("MAX_POSITION"), MAX_POSITION)
        assertEquals(schemas.parseFieldMaxLength("CategoryIds"), MAX_ROUTINES_PER_HABIT)
        assertEquals(schemas.parseScheduleMaxLength(), MAX_SCHEDULE_SEGMENTS)
        assertEquals(schemas.parseMaxTags(), MAX_TAGS)

        assertEquals(schemas.parseStringMaxLength("HabitName"), MAX_HABIT_NAME)
        assertEquals(schemas.parseStringMaxLength("Description"), MAX_DESCRIPTION)
        assertEquals(schemas.parseStringMaxLength("CategoryName"), MAX_ROUTINE_NAME)
        assertEquals(schemas.parseStringMaxLength("JournalName"), MAX_JOURNAL_NAME)
        assertEquals(schemas.parseStringMaxLength("JournalTitle"), MAX_ENTRY_TITLE)
        assertEquals(schemas.parseStringMaxLength("JournalBody"), MAX_ENTRY_BODY)
        assertEquals(schemas.parseStringMaxLength("JournalCustomPromptText"), MAX_PROMPT_TEXT)
        assertEquals(schemas.parseStringMaxLength("JournalPromptText"), MAX_PROMPT_TEXT)
        assertEquals(schemas.parseStringMaxLength("Note"), MAX_NOTE)
        assertEquals(schemas.parseStringMaxLength("SourceLabel"), MAX_SOURCE_LABEL)
        assertEquals(schemas.parseTagMaxLength(), MAX_TAG_LENGTH)
    }

    private fun String.parseIntAssignment(name: String): Int {
        val regex = Regex("""^\s*$name(?:\s*:\s*int)?\s*=\s*([0-9_]+)""", RegexOption.MULTILINE)
        val match = checkNotNull(regex.find(this)) { "Could not locate integer `$name`" }
        return match.groupValues[1].parsePythonInt()
    }

    private fun String.parseImportBytes(): Int {
        val regex = Regex("""^\s*max_import_bytes\s*:\s*int\s*=\s*(.+)$""", RegexOption.MULTILINE)
        val expr = checkNotNull(regex.find(this)) { "Could not locate max_import_bytes" }.groupValues[1]
            .substringBefore('#')
            .trim()
        return expr.split('*')
            .map { part -> part.trim().parsePythonInt() }
            .reduce { acc, factor -> acc * factor }
    }

    private fun String.parseFieldMaxLength(typeName: String): Int {
        val regex = Regex("""^$typeName\s*=.*Field\([^)]*max_length\s*=\s*([0-9_]+)""", RegexOption.MULTILINE)
        val match = checkNotNull(regex.find(this)) { "Could not locate Field max_length for `$typeName`" }
        return match.groupValues[1].parsePythonInt()
    }

    private fun String.parseScheduleMaxLength(): Int {
        val regex = Regex("""schedule:\s*Annotated\[list\[SegmentIn],\s*Field\([^)]*max_length\s*=\s*([0-9_]+)""")
        val match = checkNotNull(regex.find(this)) { "Could not locate HabitIn.schedule max_length" }
        return match.groupValues[1].parsePythonInt()
    }

    private fun String.parseStringMaxLength(typeName: String): Int {
        val pattern = """^$typeName\s*=.*StringConstraints\([^)]*max_length\s*=\s*([0-9_]+)"""
        val regex = Regex(pattern, RegexOption.MULTILINE)
        val match = checkNotNull(regex.find(this)) {
            "Could not locate StringConstraints max_length for `$typeName`"
        }
        return match.groupValues[1].parsePythonInt()
    }

    private fun String.parseMaxTags(): Int {
        val regex = Regex("""if\s+len\(out\)\s*>\s*([0-9]+):""")
        val match = checkNotNull(regex.find(this)) { "Could not locate _normalize_tags cap" }
        return match.groupValues[1].toInt()
    }

    private fun String.parseTagMaxLength(): Int {
        val regex = Regex("""_JOURNAL_TAG\s*=\s*re\.compile\(r"\^\[a-z0-9]\[a-z0-9_-]\{0,([0-9]+)\}\$"\)""")
        val match = checkNotNull(regex.find(this)) { "Could not locate _JOURNAL_TAG pattern" }
        return 1 + match.groupValues[1].toInt()
    }

    private fun String.parsePythonInt(): Int = replace(oldValue = "_", newValue = "").toInt()
}
