package com.habitspen.core.model

private const val MAX_TAG_COUNT = 10

/**
 * Pattern matching inline `#tags` inside a journal body, matching server `schemas.py` `_INLINE_TAG`
 * and Flutter `models.dart` character for character (03 §6).
 */
public val INLINE_TAG: Regex =
    Regex("""(?<![A-Za-z0-9_/])#([A-Za-z0-9][A-Za-z0-9_-]{0,29})(?![A-Za-z0-9_-])""")

private val VALID_TAG: Regex = Regex("""^[a-z0-9][a-z0-9_-]{0,29}$""")

/**
 * Extracts up to 10 unique, case-folded inline `#tags` from [body] in order of appearance (03 §6).
 */
public fun extractInlineTags(body: String): List<String> {
    val out = ArrayList<String>()
    val seen = HashSet<String>()
    for (match in INLINE_TAG.findAll(body)) {
        val tag = match.groupValues[1].foldCase()
        if (seen.add(tag)) {
            out.add(tag)
            if (out.size >= MAX_TAG_COUNT) break
        }
    }
    return out.toList()
}

/**
 * Normalizes [raw] tags: trims Dart whitespace, case-folds, strips all leading `#`, skips any
 * invalid tag, deduplicates in order, and stops at 10 tags (03 §6).
 */
public fun normalizeTags(raw: Iterable<String>): List<String> {
    val out = ArrayList<String>()
    val seen = HashSet<String>()
    for (item in raw) {
        val tag = item.trimWhiteSpace().foldCase().dropWhile { it == '#' }
        if (VALID_TAG.matches(tag) && seen.add(tag)) {
            out.add(tag)
            if (out.size >= MAX_TAG_COUNT) break
        }
    }
    return out.toList()
}

/**
 * Combines inline `#tags` extracted from [body] (first) with explicit [tags], normalized and
 * capped at 10 (03 §6).
 */
public fun mergeEntryTags(body: String, tags: Iterable<String>): List<String> =
    normalizeTags(extractInlineTags(body) + tags)

/**
 * Returns stored tags on [entry] that do not appear inline in its body, in stored order
 * (Flutter `legacyTagsNotInBody`, 03 §6).
 */
public fun tagsNotInBody(entry: JournalEntry): List<String> {
    if (entry.tags.isEmpty()) return emptyList()
    val inline = extractInlineTags(entry.body).toSet()
    return entry.tags.filter { it !in inline }
}
