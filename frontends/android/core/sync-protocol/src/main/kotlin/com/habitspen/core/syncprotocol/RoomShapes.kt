package com.habitspen.core.syncprotocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// What the check for room looks at (stage-e-sync.md §7). The server sends far more of each row; the
// rest is skipped while reading.

/** A habit of the account. */
@Serializable
public data class AccountHabit(
    /** Its ID. */
    val id: String,
    /** Set when it is archived. */
    @SerialName("archived_on") val archivedOn: String? = null,
)

/** A Routine or prompt of the account. */
@Serializable
public data class AccountItem(
    /** Its ID. */
    val id: String,
)

/** A Group of the account. */
@Serializable
public data class AccountGroup(
    /** Its ID. */
    val id: String,
    /** Its name. */
    val name: String = "",
)

/** A journal of the account. */
@Serializable
public data class AccountJournal(
    /** Its ID. */
    val id: String,
    /** True for the main one. */
    @SerialName("is_main") val isMain: Boolean = false,
)

/** A journal entry of the account. */
@Serializable
public data class AccountJournalEntry(
    /** Its ID. */
    val id: String,
    /** Its day, `YYYY-MM-DD`. */
    val day: String,
)

/** One page of the account's journal entries. */
@Serializable
public data class AccountJournalPage(
    /** The entries. */
    val items: List<AccountJournalEntry>,
    /** How many there are on every page together. */
    val total: Int,
    /** Whether there is another page. */
    @SerialName("has_more") val hasMore: Boolean = false,
)
