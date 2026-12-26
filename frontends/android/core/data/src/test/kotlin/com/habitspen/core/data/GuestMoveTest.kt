package com.habitspen.core.data

import com.habitspen.core.database.MetaKey
import com.habitspen.core.syncprotocol.DayNoteWire
import kotlinx.coroutines.delay
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** A guest's data on its way into an account (GU-03 to GU-05). */
public class GuestMoveTest {

    @Test
    public fun `a guest keeps a habit whose ID another account has already used`(): Unit = syncTest {
        server.addAccount(EMAIL)
        val phone = phone()
        phone.store.startGuest().saved()
        val habit = phone.addHabit("Read")
        val other = server.addAccount("other@example.org")
        other.put(habitWire(id = habit.id.value, name = "Private", at = 5))
        phone.store.logEntry(habit.id, GUEST_DAY, value = 100).saved()

        assertEquals(expected = LogInResult.Moving, actual = phone.moveIn())
        moment()

        assertEquals(expected = listOf("habits" to "not_found", "entries" to "unknown_habit"), actual = server.refusals)
        assertEquals(expected = listOf("Read"), actual = phone.snapshot.names())
        assertEquals(expected = listOf("Private"), actual = other.habitNames)
        val copied = account.habits.single()
        assertTrue(copied.id != habit.id.value)
        assertEquals(expected = copied.id, actual = account.entries.single().habitId)
        assertEquals(expected = 0, actual = phone.waiting())
        assertNull(phone.status.refused)
        phone.restart()
        moment()
        assertEquals(expected = copied.id, actual = phone.snapshot.habits.single().id.value)
        phone.assertShowsItsFile()
    }

    @Test
    public fun `a pending signup follows its own server after restart`(): Unit = syncTest {
        val phone = phone()
        phone.startAsGuest()
        val door = phone.store.account
        assertIs<Answer.Ok<String>>(
            door.signUp(server = server.address, email = EMAIL, password = "right", name = "Sam"),
        )
        phone.restart()
        assertEquals(expected = server.address, actual = phone.snapshot.meta.server)
    }

    @Test
    public fun `the same email on another server still asks before moving the guest`(): Unit = syncTest {
        val phone = phone()
        phone.startAsGuest()
        val door = phone.store.account
        assertIs<Answer.Ok<String>>(
            door.signUp(server = server.address, email = EMAIL, password = "right", name = "Sam"),
        )
        account.confirmed = true

        assertIs<LogInResult.Choose>(
            door.logIn(server = "https://elsewhere.example", email = EMAIL, password = "right"),
        )
        assertEquals(expected = Mode.GUEST, actual = phone.snapshot.meta.mode)
        assertNull(phone.sessions.read())
    }

    @Test
    public fun `an account made on this phone takes everything without asking`(): Unit = syncTest {
        val phone = phone()
        val guest = phone.startAsGuest()
        val main = phone.snapshot.journals.single { it.isMain }.id.value
        val door = phone.store.account
        assertIs<Answer.Ok<String>>(
            door.signUp(server = server.address, email = EMAIL, password = "right", name = "Sam"),
        )
        assertEquals(expected = EMAIL, actual = phone.snapshot.meta.guestPendingEmail)
        account.confirmed = true

        assertEquals(
            expected = LogInResult.Moving,
            actual = phone.logIn(email = " ${EMAIL.replaceFirstChar { it.uppercaseChar() }}"),
        )
        moment()

        assertEquals(expected = listOf("Read", "Swim"), actual = account.habitNames)
        assertEquals(
            expected = setOf(guest.read.value, guest.swim.value),
            actual = account.habits.map { it.id }.toSet(),
        )
        assertEquals(expected = listOf("First", "Second"), actual = account.titles)
        assertEquals(expected = main, actual = account.journals.single { !it.deleted }.id)
        assertEquals(expected = "sunny", actual = account.dayNotes.single().note)
        assertEquals(expected = 1, actual = account.entries.size)
        assertEquals(expected = "Health", actual = account.groups.single().name)
        assertEquals(expected = Mode.SIGNED_IN, actual = phone.snapshot.meta.mode)
        assertEquals(expected = 0, actual = phone.waiting())
        assertNull(phone.meta(MetaKey.GUEST_MOVE))
        assertNull(phone.meta(MetaKey.GUEST_PENDING_EMAIL))
        phone.assertShowsItsFile()
    }

    @Test
    public fun `another account asks first, and until then nothing changes`(): Unit = syncTest {
        server.addAccount(EMAIL)
        val phone = phone()
        phone.startAsGuest()

        val choice = phone.choice()

        assertEquals(expected = "2 habits, 1 group, 2 journal entries and 1 day note", actual = choice.summary)
        assertEquals(expected = EMAIL, actual = choice.email)
        assertEquals(expected = Mode.GUEST, actual = phone.snapshot.meta.mode)
        assertNull(phone.sessions.read())
        assertEquals(expected = 1, actual = server.sessionCount(EMAIL))
        phone.store.account.cancelGuestLogIn(choice)
        moment()
        assertEquals(expected = 0, actual = server.sessionCount(EMAIL))
        assertEquals(expected = 2, actual = phone.snapshot.habits.size)
        assertTrue(server.asked.none { it == "POST /sync" })
    }

    @Test
    public fun `the phone's data joins a full account`(): Unit = syncTest {
        val theirs = server.addAccount(EMAIL)
        val main = theirs.journals.single().id
        theirs.put(habitWire(id = uuid(1), name = "There", at = 5))
        theirs.put(groupWire(id = uuid(2), name = " health ", at = 5))
        val phone = phone()
        val guest = phone.startAsGuest()
        phone.store.applyTurn {
            val habit = checkNotNull(habits.findRow(guest.read))
            habits.put(row = habit.copy(groupId = uuid(70)), dirty = true)
        }

        assertEquals(expected = LogInResult.Moving, actual = phone.moveIn())
        moment()

        assertEquals(expected = listOf("Read", "Swim", "There"), actual = account.habitNames)
        assertEquals(expected = listOf(uuid(2)), actual = account.groups.filter { !it.deleted }.map { it.id })
        assertEquals(expected = uuid(2), actual = account.habits.single { it.name == "Read" }.groupId)
        assertEquals(expected = main, actual = account.journals.single { !it.deleted }.id)
        assertEquals(expected = setOf(main), actual = account.journalEntries.map { it.journalId }.toSet())
        assertEquals(expected = listOf("First", "Second"), actual = account.titles)
        assertEquals(expected = 1, actual = phone.snapshot.journals.size)
        assertEquals(expected = 1, actual = phone.snapshot.groups.size)
        assertEquals(expected = 3, actual = phone.snapshot.habits.size)
        assertTrue(server.refusals.isEmpty())
        phone.assertShowsItsFile()
    }

    @Test
    public fun `only the account's data`(): Unit = syncTest {
        server.addAccount(EMAIL).put(habitWire(id = uuid(1), name = "There", at = 5))
        val phone = phone()
        phone.startAsGuest()

        assertEquals(
            expected = LogInResult.LoggedIn,
            actual = phone.store.account.finishGuestLogIn(phone.choice(), addPhoneData = false),
        )
        moment()

        assertEquals(expected = listOf("There"), actual = phone.snapshot.habits.map { it.name })
        assertEquals(expected = listOf("There"), actual = account.habitNames)
        assertTrue(account.titles.isEmpty())
    }

    @Test
    public fun `a phone without anything logs in like a new one`(): Unit = syncTest {
        server.addAccount(EMAIL).put(habitWire(id = uuid(1), name = "There", at = 5))
        val phone = phone()
        phone.store.startGuest().saved()

        assertEquals(expected = LogInResult.LoggedIn, actual = phone.logIn())
        moment()

        assertEquals(expected = listOf("There"), actual = phone.snapshot.habits.map { it.name })
        assertEquals(expected = 1, actual = phone.snapshot.journals.size)
        assertEquals(expected = 1, actual = account.journals.size)
    }

    @Test
    public fun `what doesn't fit isn't moved, and the phone stays a guest's`(): Unit = syncTest {
        val theirs = server.addAccount(EMAIL)
        for (number in 1..511) theirs.put(habitWire(id = uuid(1_000 + number), name = "Habit $number", at = 5))
        val phone = phone()
        phone.startAsGuest()

        val choice = phone.choice()
        val result = phone.store.account.finishGuestLogIn(choice, addPhoneData = true)
        moment()

        assertEquals(
            expected = "Your account has room for 1 more active habits; this phone has 2. Nothing was moved.",
            actual = assertIs<LogInResult.DoesNotFit>(result).message,
        )
        assertEquals(expected = Mode.GUEST, actual = phone.snapshot.meta.mode)
        assertEquals(expected = 2, actual = phone.snapshot.habits.size)
        assertNull(phone.sessions.read())
        assertFalse("POST /sync" in server.asked)
        // The question is still open: the account's data only is another answer to it.
        assertEquals(
            expected = LogInResult.LoggedIn,
            actual = phone.store.account.finishGuestLogIn(choice, addPhoneData = false),
        )
        assertEquals(expected = 1, actual = server.sessionCount(EMAIL))
    }

    @Test
    public fun `without a connection for the room check nothing is moved`(): Unit = syncTest {
        server.addAccount(EMAIL)
        val phone = phone()
        phone.startAsGuest()
        val choice = phone.choice()
        server.online = false

        val result = phone.store.account.finishGuestLogIn(choice, addPhoneData = true)

        assertTrue(assertIs<LogInResult.Failed>(result).problem.offline)
        assertEquals(expected = Mode.GUEST, actual = phone.snapshot.meta.mode)
        assertEquals(expected = 2, actual = phone.snapshot.habits.size)
    }

    @Test
    public fun `what is ticked while the account comes down goes up with the rest`(): Unit = syncTest {
        val theirs = server.addAccount(EMAIL)
        for (number in 1..20) theirs.put(habitWire(id = uuid(1_000 + number), name = "Habit $number", at = 5))
        server.pageRows = 5
        val phone = phone()
        val guest = phone.startAsGuest()
        val choice = phone.choice()
        var pages = 0
        server.meanwhile = {
            if (++pages == 9) phone.store.logEntry(guest.swim, GUEST_DAY, value = 100).saved()
        }

        assertEquals(
            expected = LogInResult.Moving,
            actual = phone.store.account.finishGuestLogIn(choice, addPhoneData = true),
        )
        moment()

        assertTrue(pages > 9)
        assertEquals(expected = 2, actual = account.entries.size)
        assertEquals(expected = 22, actual = account.habitNames.size)
        phone.assertShowsItsFile()
    }

    @Test
    public fun `an account that exists already is named when signing up`(): Unit = syncTest {
        server.addAccount(EMAIL)
        val phone = phone()
        phone.startAsGuest()

        val answer = phone.store.account
            .signUp(server = server.address, email = EMAIL, password = "right", name = "Sam")

        assertEquals(
            expected = "An account already exists on this email. Log in to it, or choose another.",
            actual = assertIs<Answer.No>(answer).problem.message,
        )
        assertNull(phone.snapshot.meta.guestPendingEmail)
    }

    /** Today's app sends the guest's rows when a sync comes due while it looks for room. */
    @Test
    public fun `nothing goes up while the account is searched for room`(): Unit = syncTest {
        val theirs = server.addAccount(EMAIL)
        theirs.put(DayNoteWire(day = GUEST_DAY.toString(), note = "From the web.", updatedAt = 5))
        val phone = phone()
        phone.startAsGuest()
        server.meanwhile = {
            if (server.asked.lastOrNull() == "GET /habits") {
                phone.store.sync.appOpened()
                phone.store.logEntry(phone.snapshot.habits.first().id, GUEST_DAY.plusDays(1), value = 100)
                delay(5.seconds)
            }
        }

        assertEquals(expected = LogInResult.Moving, actual = phone.moveIn())
        moment()

        val firstSync = server.requests.first { it.asked == "POST /sync" }.body
        assertFalse("sunny" in firstSync, firstSync)
        assertEquals(expected = "From the web.\n\nsunny", actual = account.dayNotes.single().note)
        assertEquals(expected = 2, actual = account.entries.size)
    }
}
