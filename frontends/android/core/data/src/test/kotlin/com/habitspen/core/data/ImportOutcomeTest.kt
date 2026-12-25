package com.habitspen.core.data

import com.habitspen.core.domain.limits.LimitRefusal
import com.habitspen.core.testing.FakeAnswer
import com.habitspen.core.testing.Fate
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val IMPORT = "POST /import"

/** An import into an account is sent once, whatever comes back (H7, 04c §6). */
public class ImportOutcomeTest {

    /** On the day the file was made for: a phone takes no days that are still to come. */
    private fun importTest(block: suspend SyncWorld.() -> Unit): Unit = syncTest {
        clock.setInstant(Instant.parse("2026-12-24T09:30:00Z"))
        block()
    }

    private val SyncWorld.sent: Int
        get() = server.asked.count { it == IMPORT }

    @Test
    public fun `the file goes to the account and comes down with the next sync`(): Unit = importTest {
        val phone = signedInPhone()
        phone.addHabit("Keep")
        val picked = phone.store.picked(HABITS_CSV)

        val outcome = phone.store.backups.applyToAccount(picked, ImportMode.MERGE)

        assertEquals(expected = ImportOutcome.Imported(isSynced = true), actual = outcome)
        assertEquals(expected = 1, actual = server.imports)
        val body = server.requests.last { it.asked == IMPORT }.body
        assertTrue(body.startsWith("""{"mode":"merge","categories":[{"""), body)
        val wanted = listOf(
            """"name":"Read"""",
            """"day":"2026-12-01"""",
            """"note":"first"""",
            """"journal_prompts":[]""",
        )
        for (part in wanted) assertTrue(part in body, part)
        assertEquals(expected = listOf("Keep"), actual = account.habitNames)
        assertEquals(
            expected = ImportOutcome.Gone,
            actual = phone.store.backups.applyToAccount(picked, ImportMode.MERGE),
        )
    }

    @Test
    public fun `replace all says so`(): Unit = importTest {
        val phone = signedInPhone()
        phone.store.backups.applyToAccount(phone.store.picked(HABITS_CSV), ImportMode.REPLACE_ALL)
        assertTrue(server.requests.last { it.asked == IMPORT }.body.startsWith("""{"mode":"replace""""))
    }

    @Test
    public fun `an answer that got lost, before or after the import was saved, leaves it open`() {
        for ((lost, saved) in listOf(Fate.LOST_ON_THE_WAY to 0, Fate.ANSWER_LOST to 1)) {
            importTest {
                val phone = signedInPhone()
                server.fate = { if (it.asked == IMPORT) lost else Fate.ANSWERED }

                val outcome = phone.store.backups.applyToAccount(phone.store.picked(HABITS_CSV), ImportMode.MERGE)
                moment()

                assertEquals(expected = ImportOutcome.Unknown, actual = outcome)
                assertEquals(expected = saved, actual = server.imports)
                assertEquals(expected = 1, actual = sent)
                assertEquals(expected = "POST /sync", actual = server.asked.last())
            }
        }
    }

    @Test
    public fun `a server that is being restarted leaves it open`(): Unit = importTest {
        val phone = signedInPhone()
        server.answerInstead = { FakeAnswer(status = 502).takeIf { _ -> it.asked == IMPORT } }

        val outcome = phone.store.backups.applyToAccount(phone.store.picked(HABITS_CSV), ImportMode.MERGE)

        assertEquals(expected = ImportOutcome.Unknown, actual = outcome)
        assertEquals(expected = 1, actual = sent)
    }

    @Test
    public fun `a file the server refuses can be tried the other way`(): Unit = importTest {
        val phone = signedInPhone()
        val no = FakeAnswer(status = 422, body = """{"detail":"Too many habits."}""")
        server.answerInstead = { no.takeIf { _ -> it.asked == IMPORT } }
        val picked = phone.store.picked(HABITS_CSV)

        val refused = phone.store.backups.applyToAccount(picked, ImportMode.MERGE)
        server.answerInstead = { null }

        assertEquals(expected = "Too many habits.", actual = assertIs<ImportOutcome.Refused>(refused).message)
        val again = phone.store.backups.applyToAccount(picked, ImportMode.REPLACE_ALL)
        assertEquals(expected = ImportOutcome.Imported(isSynced = true), actual = again)
    }

    @Test
    public fun `imported, and the sync after it failed`(): Unit = importTest {
        val phone = signedInPhone()
        server.fate = { if (it.asked == "POST /sync") Fate.LOST_ON_THE_WAY else Fate.ANSWERED }

        val outcome = phone.store.backups.applyToAccount(phone.store.picked(HABITS_CSV), ImportMode.MERGE)

        assertEquals(expected = ImportOutcome.Imported(isSynced = false), actual = outcome)
    }

    @Test
    public fun `what the account has no room for isn't sent`(): Unit = importTest {
        server.addAccount(EMAIL)
        for (number in 1..512) account.put(habitWire(id = uuid(number), name = "Habit $number", at = 5))
        val phone = signedInPhone()

        val outcome = phone.store.backups.applyToAccount(phone.store.picked(HABITS_CSV), ImportMode.MERGE)

        val refusal = assertIs<ImportOutcome.OverLimit>(outcome).refusal
        assertEquals(expected = LimitRefusal.ActiveHabits(LimitRefusal.Action.ADD), actual = refusal)
        assertEquals(expected = 0, actual = sent)
        assertEquals(expected = 512, actual = phone.snapshot.habits.size)
    }

    @Test
    public fun `a guest's file never goes to a server`(): Unit = importTest {
        val phone = phone()
        phone.store.startGuest().saved()
        val outcome = phone.store.backups.applyToAccount(phone.store.picked(HABITS_CSV), ImportMode.MERGE)
        assertIs<ImportOutcome.Refused>(outcome)
        assertTrue(server.requests.isEmpty())
    }
}
