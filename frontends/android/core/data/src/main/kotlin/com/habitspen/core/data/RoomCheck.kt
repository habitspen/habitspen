package com.habitspen.core.data

import com.habitspen.core.model.StoredSession
import com.habitspen.core.model.dayMonthYear
import com.habitspen.core.model.foldCase
import com.habitspen.core.model.parseWireDay
import com.habitspen.core.model.trimWhiteSpace
import com.habitspen.core.network.ApiFailure
import com.habitspen.core.network.ApiResult
import com.habitspen.core.network.HabitsApi

// The server's limits (backend/app/config.py), 03 §7.5.
private const val HABITS = 1024
private const val ACTIVE_HABITS = 512
private const val ROUTINES = 128
private const val GROUPS = 128
private const val JOURNALS = 32
private const val PROMPTS = 100
private const val JOURNAL_ENTRIES = 50_000
private const val JOURNAL_ENTRIES_A_DAY = 128
private const val LOGGED_DAYS = 365_000

/** How many entries one page of the account's journal holds at most. */
private const val PAGE = 200

/** Whether something fits into an account. */
internal sealed interface Room {
    /** All of it. */
    data object Enough : Room

    /** Not all of it; [message] says what doesn't, ready to show. */
    data class TooLittle(val message: String) : Room

    /** The account couldn't be asked. */
    data class Unknown(val failure: ApiFailure) : Room
}

/**
 * Asks, before anything is moved, whether the account of [session] has room for what a guest's phone
 * holds (GU-05, 03 §7.5). It only reads; the first thing that doesn't fit is the answer.
 */
internal class RoomCheck(private val api: HabitsApi, private val session: StoredSession) {

    suspend fun of(phone: GuestPhone): Room {
        val own = ownLimits(phone)
        if (own != null) return Room.TooLittle(own)
        val checks: List<suspend () -> Room> = listOf(
            { habits(phone) },
            {
                ask(api.sync.routines(session)) {
                    over(account = it.size, adding = phone.routines, limit = ROUTINES, what = "routines")
                }
            },
            { groups(phone) },
            { journals(phone) },
            {
                ask(api.sync.prompts(session)) {
                    over(account = it.size, adding = phone.prompts, limit = PROMPTS, what = "reflection prompts")
                }
            },
            { journalEntries(phone) },
        )
        for (check in checks) {
            val room = check()
            if (room != Room.Enough) return room
        }
        return Room.Enough
    }

    private fun ownLimits(phone: GuestPhone): String? = when {
        phone.logs > LOGGED_DAYS ->
            "An account holds $LOGGED_DAYS logged days at most; this phone has ${phone.logs}. Nothing was moved."

        phone.tooLongHabit != null ->
            "${phone.tooLongHabit} can't move: its days changed too many times. Nothing was moved."

        else -> null
    }

    private suspend fun habits(phone: GuestPhone): Room = ask(api.sync.habits(session)) { account ->
        val active = account.count { it.archivedOn == null }
        over(account = account.size, adding = phone.habits, limit = HABITS, what = "habits")
            ?: over(account = active, adding = phone.activeHabits, limit = ACTIVE_HABITS, what = "active habits")
    }

    /** A Group with a name the account has joins that one, so it needs no room. */
    private suspend fun groups(phone: GuestPhone): Room {
        if (phone.groupNames.isEmpty()) return Room.Enough
        return ask(api.sync.groups(session)) { account ->
            val there = account.mapTo(HashSet()) { sameName(it.name) }
            val adding = phone.groupNames.map(::sameName).filterNot(there::contains).distinct().size
            over(account = account.size, adding = adding, limit = GROUPS, what = "groups")
        }
    }

    /** The phone's main journal joins the account's, unless that has none. */
    private suspend fun journals(phone: GuestPhone): Room = ask(api.sync.journals(session)) { account ->
        val adding = phone.journals + if (account.any { it.isMain }) 0 else 1
        over(account = account.size, adding = adding, limit = JOURNALS, what = "journals")
    }

    private suspend fun journalEntries(phone: GuestPhone): Room {
        if (phone.journalEntries == 0) return Room.Enough
        val inAll = api.sync.journalPage(session = session, start = null, end = null, offset = 0, limit = 1)
        val room = ask(inAll) {
            over(
                account = it.total,
                adding = phone.journalEntries,
                limit = JOURNAL_ENTRIES,
                what = "journal entries",
            )
        }
        return if (room == Room.Enough) journalDays(phone) else room
    }

    private suspend fun journalDays(phone: GuestPhone): Room {
        val days = phone.entriesPerDay.keys.sorted()
        val account = HashMap<String, Int>()
        var offset = 0
        var hasMore = true
        while (hasMore) {
            val asked = api.sync.journalPage(
                session = session,
                start = days.first(),
                end = days.last(),
                offset = offset,
                limit = PAGE,
            )
            when (asked) {
                is ApiResult.Failed -> return Room.Unknown(asked.failure)

                is ApiResult.Ok -> {
                    val page = asked.value
                    for (entry in page.items) account.merge(entry.day, 1, Int::plus)
                    offset += page.items.size
                    hasMore = page.hasMore && page.items.isNotEmpty()
                }
            }
        }
        return days.firstNotNullOfOrNull {
            fullDay(
                day = it,
                account = account[it] ?: 0,
                adding = phone.entriesPerDay[it] ?: 0,
            )
        }
            ?.let(Room::TooLittle)
            ?: Room.Enough
    }

    private fun fullDay(day: String, account: Int, adding: Int): String? {
        if (account + adding <= JOURNAL_ENTRIES_A_DAY) return null
        val name = parseWireDay(day)?.let(::dayMonthYear) ?: day
        return "On $name your account has $account journal entries and this phone has $adding: " +
            "a day holds $JOURNAL_ENTRIES_A_DAY at most. Nothing was moved."
    }

    private fun over(account: Int, adding: Int, limit: Int, what: String): String? {
        if (adding == 0 || account + adding <= limit) return null
        val room = (limit - account).coerceAtLeast(0)
        return "Your account has room for $room more $what; this phone has $adding. Nothing was moved."
    }

    private fun sameName(name: String): String = name.trimWhiteSpace().foldCase()

    private inline fun <T> ask(result: ApiResult<T>, problem: (T) -> String?): Room = when (result) {
        is ApiResult.Failed -> Room.Unknown(result.failure)
        is ApiResult.Ok -> problem(result.value)?.let(Room::TooLittle) ?: Room.Enough
    }
}
