package com.habitspen.core.data

import com.habitspen.core.database.MetaKey
import com.habitspen.core.model.AccentId
import com.habitspen.core.model.ThemeId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Every way a sign-in ends (AC-05, AC-07). */
public class SignOutTest {

    @Test
    public fun `logging out empties the phone at once and tells the server`(): Unit = syncTest {
        val phone = signedInPhone()
        phone.store.settings.set(DeviceSetting.Theme(ThemeId.BLACK)).saved()
        phone.store.settings.set(DeviceSetting.Accent(AccentId.GREEN)).saved()
        phone.addHabit("Read")
        moment()
        server.latency = 3.seconds

        assertEquals(expected = SignOutResult.SignedOut, actual = phone.store.account.signOut())

        val snapshot = phone.snapshot
        assertEquals(expected = Mode.SIGNED_OUT, actual = snapshot.meta.mode)
        assertNull(snapshot.meta.sessionEnded)
        assertTrue(snapshot.habits.isEmpty() && snapshot.journals.isEmpty())
        assertNull(snapshot.meta.userEmail)
        assertEquals(expected = ThemeId.BLACK, actual = snapshot.meta.appearance.theme)
        assertEquals(expected = AccentId.GREEN, actual = snapshot.meta.appearance.accent)
        assertEquals(expected = server.address, actual = snapshot.meta.server)
        assertNull(phone.sessions.read())
        assertEquals(expected = SyncStatus(), actual = phone.status)
        moment(5.seconds)
        assertEquals(expected = 0, actual = server.sessionCount(EMAIL))
        assertEquals(expected = listOf("Read"), actual = account.habits.map { it.name })
        val asked = server.requests.size
        moment(5.minutes)
        assertEquals(expected = asked, actual = server.requests.size)
    }

    @Test
    public fun `logging out works without a connection`(): Unit = syncTest {
        val phone = signedInPhone()
        server.online = false
        assertEquals(expected = SignOutResult.SignedOut, actual = phone.store.account.signOut())
        moment()
        assertEquals(expected = Mode.SIGNED_OUT, actual = phone.snapshot.meta.mode)
        assertNull(phone.meta(MetaKey.USER_ID))
    }

    @Test
    public fun `an answer that comes after logging out is not saved`(): Unit = syncTest {
        server.addAccount(EMAIL).put(habitWire(id = uuid(1), name = "Read", at = 5))
        server.latency = 1.seconds
        val phone = phone()
        phone.logIn()
        moment(1_500.milliseconds)

        phone.store.account.signOut()
        moment(10.seconds)

        assertTrue(phone.snapshot.habits.isEmpty())
        assertNull(phone.meta(MetaKey.CURSOR))
        assertFalse(phone.status.running)
    }

    @Test
    public fun `signed out by the server, every row stays`(): Unit = syncTest {
        val phone = signedInPhone()
        phone.addHabit("Read")
        moment()
        server.endSessions(EMAIL)
        phone.addHabit("Swim")
        moment()

        assertEquals(expected = Mode.SIGNED_OUT, actual = phone.snapshot.meta.mode)
        assertEquals(expected = SessionEnd.SIGNED_OUT, actual = phone.snapshot.meta.sessionEnded)
        assertEquals(expected = 2, actual = phone.snapshot.habits.size)
        assertNull(phone.sessions.read())
        assertTrue(phone.waiting() > 0)
    }

    @Test
    public fun `an account deleted elsewhere takes its data with it`(): Unit = syncTest {
        val phone = signedInPhone()
        phone.addHabit("Read")
        moment()
        server.deleteAccount(EMAIL)
        phone.store.sync.syncNow()
        moment()

        assertEquals(expected = Mode.SIGNED_OUT, actual = phone.snapshot.meta.mode)
        assertEquals(expected = SessionEnd.ACCOUNT_DELETED, actual = phone.snapshot.meta.sessionEnded)
        assertTrue(phone.snapshot.habits.isEmpty())
        assertNull(phone.meta(MetaKey.USER_ID))
    }

    @Test
    public fun `starting without an account forgets why`(): Unit = syncTest {
        val phone = signedInPhone()
        server.endSessions(EMAIL)
        phone.store.sync.syncNow()
        moment()

        phone.store.startGuest().saved()

        assertEquals(expected = Mode.GUEST, actual = phone.snapshot.meta.mode)
        assertNull(phone.snapshot.meta.sessionEnded)
        assertNull(phone.meta(MetaKey.USER_ID))
    }
}
