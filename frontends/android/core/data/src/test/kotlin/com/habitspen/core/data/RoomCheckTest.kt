package com.habitspen.core.data

import com.habitspen.core.model.StoredSession
import com.habitspen.core.syncprotocol.JournalEntryWire
import com.habitspen.core.syncprotocol.JournalWire
import com.habitspen.core.syncprotocol.PromptWire
import com.habitspen.core.syncprotocol.WireRow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val DAY = "2026-06-10"

/** Each limit of an account (03 §7.5): what just fits, and one too many. */
public class RoomCheckTest {

    private fun phone(
        habits: Int = 0,
        active: Int = 0,
        routines: Int = 0,
        groups: List<String> = emptyList(),
        journals: Int = 0,
        prompts: Int = 0,
        perDay: Map<String, Int> = emptyMap(),
        logs: Int = 0,
        tooLong: String? = null,
    ): GuestPhone = GuestPhone(
        pendingEmail = null,
        habits = habits,
        activeHabits = active,
        routines = routines,
        groupNames = groups,
        journals = journals,
        prompts = prompts,
        entriesPerDay = perDay,
        dayNotes = 0,
        logs = logs,
        tooLongHabit = tooLong,
    )

    private suspend fun SyncWorld.roomFor(phone: GuestPhone): Room {
        val login = this.phone().also { it.logIn() }
        val session = checkNotNull(login.sessions.read())
        return RoomCheck(server.api(StandardTestDispatcher(scope.testScheduler)), session).of(phone)
    }

    private fun check(rows: List<WireRow>, fits: GuestPhone, tooMany: GuestPhone, words: String): Unit = syncTest {
        server.addAccount(EMAIL)
        rows.forEach(account::put)

        assertEquals(expected = Room.Enough, actual = roomFor(fits), message = words)
        val refused = assertIs<Room.TooLittle>(roomFor(tooMany), words)
        assertEquals(expected = "$words Nothing was moved.", actual = refused.message)
    }

    private fun <T> rows(count: Int, row: (Int) -> T): List<T> = (1..count).map(row)

    @Test
    public fun `habits, archived ones included`() {
        check(
            rows = rows(1_000) { habitWire(id = uuid(it), name = "Habit $it", at = 5).copy(archivedOn = DAY) },
            fits = phone(habits = 24),
            tooMany = phone(habits = 25),
            words = "Your account has room for 24 more habits; this phone has 25.",
        )
    }

    @Test
    public fun `active habits`() {
        check(
            rows = rows(500) { habitWire(id = uuid(it), name = "Habit $it", at = 5) },
            fits = phone(habits = 13, active = 12),
            tooMany = phone(habits = 13, active = 13),
            words = "Your account has room for 12 more active habits; this phone has 13.",
        )
    }

    @Test
    public fun `routines`() {
        check(
            rows = rows(120) { routineWire(id = uuid(it), name = "Routine $it", at = 5) },
            fits = phone(routines = 8),
            tooMany = phone(routines = 9),
            words = "Your account has room for 8 more routines; this phone has 9.",
        )
    }

    @Test
    public fun `groups, where one with the same name needs no room`() {
        check(
            rows = rows(127) { groupWire(id = uuid(it), name = "Group $it", at = 5) },
            fits = phone(groups = listOf("New", " group 1", "GROUP 2")),
            tooMany = phone(groups = listOf("New", "Newer", "Group 1")),
            words = "Your account has room for 1 more groups; this phone has 2.",
        )
    }

    @Test
    public fun `journals, where the main one joins the account's`() {
        check(
            rows = rows(29) { JournalWire(id = uuid(it), name = "Journal $it", updatedAt = 5) },
            fits = phone(journals = 2),
            tooMany = phone(journals = 3),
            words = "Your account has room for 2 more journals; this phone has 3.",
        )
    }

    @Test
    public fun `reflection prompts`() {
        check(
            rows = rows(99) { PromptWire(id = uuid(it), text = "Prompt $it", updatedAt = 5) },
            fits = phone(prompts = 1),
            tooMany = phone(prompts = 2),
            words = "Your account has room for 1 more reflection prompts; this phone has 2.",
        )
    }

    @Test
    public fun `journal entries on one day, over several pages`() {
        val others = rows(210) { entry(it, day = "2026-06-${11 + it % 9}") }
        check(
            rows = others + rows(100) { entry(1_000 + it, day = DAY) },
            fits = phone(perDay = mapOf(DAY to 28, "2026-06-20" to 1)),
            tooMany = phone(perDay = mapOf(DAY to 29, "2026-06-20" to 1)),
            words = "On 10 Jun 2026 your account has 100 journal entries and this phone has 29: " +
                "a day holds 128 at most.",
        )
    }

    @Test
    public fun `journal entries in all`() {
        check(
            rows = listOf(entry(1, DAY)),
            fits = phone(perDay = (0 until 390).associate { "day $it" to 128 } + ("last" to 79)),
            tooMany = phone(perDay = (0 until 390).associate { "day $it" to 128 } + ("last" to 80)),
            words = "Your account has room for 49999 more journal entries; this phone has 50000.",
        )
    }

    @Test
    public fun `logged days, and a habit whose days changed too many times`() {
        check(
            rows = emptyList(),
            fits = phone(logs = 365_000),
            tooMany = phone(logs = 365_001),
            words = "An account holds 365000 logged days at most; this phone has 365001.",
        )
        check(
            rows = emptyList(),
            fits = phone(),
            tooMany = phone(tooLong = "Read"),
            words = "Read can't move: its days changed too many times.",
        )
    }

    @Test
    public fun `without an answer nobody knows`(): Unit = syncTest {
        val session = StoredSession(server = server.address, userId = 1, token = "none")
        val api = server.api(StandardTestDispatcher(scope.testScheduler))
        assertIs<Room.Unknown>(RoomCheck(api, session).of(phone(habits = 1)))
        assertTrue(server.requests.isNotEmpty())
    }

    private fun entry(number: Int, day: String) =
        JournalEntryWire(id = uuid(number), day = day, entryAt = 5, title = "Entry", updatedAt = 5)
}
