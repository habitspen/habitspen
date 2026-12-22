package com.habitspen.core.model

import org.junit.jupiter.api.Assertions.assertEquals
import java.time.Instant
import java.time.LocalDate
import kotlin.test.Test

/**
 * Verifies inline tag extraction, normalization, merging, and legacy tag filtering (03 §6, §8).
 */
public class TagsTest {

    @Test
    public fun `extractInlineTags matches every 03 section 6 table case`() {
        assertEquals(listOf("gym", "run-5k"), extractInlineTags("#Gym and #gym, #run-5k"))
        assertEquals(listOf("ok_1"), extractInlineTags("a#b x/#no http://x.y/#frag #ok_1"))
        assertEquals(
            listOf("paren", "br", "emoji", "accent"),
            extractInlineTags("(#paren) [#br] 👍#emoji é#accent #über"),
        )
        assertEquals(listOf("double"), extractInlineTags("##double #-dash #_under"))
        assertEquals(
            listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "10"),
            extractInlineTags("#1 #2 #3 #4 #5 #6 #7 #8 #9 #10 #11"),
        )
        assertEquals(emptyList<String>(), extractInlineTags("#" + "a".repeat(31)))
        assertEquals(listOf("a".repeat(30)), extractInlineTags("#" + "a".repeat(30)))
    }

    @Test
    public fun `normalizeTags trims, strips hashes, skips invalid, deduplicates, and caps at 10`() {
        assertEquals(
            listOf("gym", "focus_1"),
            normalizeTags(listOf(" ##Gym ", "bad tag", "a".repeat(31), "#gym", "\u00A0#Focus_1\uFEFF", "-bad", "")),
        )
        val twelve = (1..12).map { "tag$it" }
        assertEquals((1..10).map { "tag$it" }, normalizeTags(twelve))
    }

    @Test
    public fun `mergeEntryTags puts inline tags first and tagsNotInBody filters stored tags`() {
        assertEquals(
            listOf("inline", "stored"),
            mergeEntryTags("Did #Inline today", listOf("Stored", "#inline")),
        )

        val entry = JournalEntry(
            id = JournalEntryId("e1"),
            journalId = null,
            day = LocalDate.of(2026, 12, 22),
            entryAt = Instant.parse("2026-12-22T09:00:00Z"),
            body = "Went to #gym",
            tags = listOf("gym", "legacy", "old-tag"),
        )
        assertEquals(listOf("legacy", "old-tag"), tagsNotInBody(entry))
        assertEquals(emptyList<String>(), tagsNotInBody(entry.copy(tags = emptyList())))
    }
}
