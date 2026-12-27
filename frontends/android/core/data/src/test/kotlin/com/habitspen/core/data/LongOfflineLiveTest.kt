package com.habitspen.core.data

import com.habitspen.core.database.MetaKey
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Order
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val OTHER_DEVICE = "1 change couldn't be saved on the server: It was deleted on another device."

/** Last on purpose: the whole server is made to believe that 91 days have passed (SY-04). */
@Order(Int.MAX_VALUE)
public class LongOfflineLiveTest {
    @Test
    public fun `a phone offline for longer than deletions are kept starts fresh`(): Unit = liveTest {
        val mail = "old.phone@example.com"
        simulate("account", mail)
        val old = signedInPhone(address = mail, secret = THROWAWAY)
        val kept = old.addHabit("Kept")
        val deleted = old.addHabit("Qzv deleted elsewhere")
        val edited = old.addHabit("Qzv edited here, deleted elsewhere")
        old.store.logEntry(deleted.id, yesterday, value = 100, note = "Qzv note").saved()
        old.store.setDayNote(yesterday, "Qzv day note").saved()
        old.sync()
        old.isOffline = true

        // Another device deletes two of the habits and the note. Their text is gone from the server at once.
        val other = signedInPhone(address = mail, secret = THROWAWAY)
        other.store.habits.delete(deleted.id).saved()
        other.store.habits.delete(edited.id).saved()
        other.store.setDayNote(yesterday, "").saved()
        other.sync()
        simulate("scan", "Qzv")

        // Offline, the old phone is still used: a habit deleted elsewhere edited, one made, a day logged.
        old.store.habits.save(edited.id, HabitEdit(name = "Qzv edited offline"), today).saved()
        old.addHabit("Made offline")
        old.store.logEntry(kept.id, yesterday, value = 100, note = "logged offline").saved()

        // 91 days later the server knows neither the deletions nor the phone's sign-in any more.
        simulate("housekeeping", "91")
        old.isOffline = false
        old.trySync()
        eventually("the phone is signed out") { old.snapshot.meta.mode == Mode.SIGNED_OUT }
        assertEquals(expected = SessionEnd.SIGNED_OUT, actual = old.snapshot.meta.sessionEnded)
        assertEquals(expected = 3, actual = old.waiting())
        tooOldAnAppSavesNothing(mail)

        assertEquals<LogInResult>(
            expected = LogInResult.LoggedIn,
            actual = old.logIn(address = mail, secret = THROWAWAY),
        )
        eventually("the round ends") { !old.status.running }
        assertEquals(expected = OTHER_DEVICE, actual = old.status.refused)
        assertEquals(expected = listOf("Kept", "Made offline"), actual = old.snapshot.names())
        assertEquals(expected = "logged offline", actual = old.store.entryNote(kept.id, yesterday))
        assertNull(old.store.dayNote(yesterday))
        assertEquals(expected = 0, actual = old.waiting())
        assertNull(old.meta(MetaKey.FRESH_START))

        // The server agrees, and no deleted text came back.
        assertEquals(expected = setOf("Kept", "Made offline"), actual = old.serverHabits().keys)
        val logged = old.get("/habits/${kept.id.value}/entries").jsonArray.single().jsonObject
        assertEquals(expected = "logged offline", actual = logged.text("note"))
        simulate("scan", "Qzv")

        // The next round is an ordinary one.
        old.sync()
        assertEquals(expected = 2, actual = old.snapshot.habits.size)
    }

    /** An app from before 1.3.0 in this state is told to update, and nothing of its changes is saved. */
    private suspend fun LiveWorld.tooOldAnAppSavesNothing(mail: String) {
        val fresh = signedInPhone(address = mail, secret = THROWAWAY)
        val habit = """{"id":"${uuid(1)}","name":"Qzv","kind":"check","start_date":"$today","updated_at":1}"""
        val answer = raw(
            method = "POST",
            path = "/sync",
            token = fresh.token(),
            body = """{"cursor":1,"changes":{"habits":[$habit]}}""",
            client = "android/1.2.0+4",
        )
        assertEquals(expected = 426, actual = answer.status, message = "$answer")
        assertEquals(expected = setOf("Kept"), actual = fresh.serverHabits().keys)
    }
}
