package com.habitspen.core.data

import com.habitspen.core.database.HabitsDb
import com.habitspen.core.database.MetaKey
import com.habitspen.core.database.WriteTx
import com.habitspen.core.database.unsent
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.Importance
import com.habitspen.core.model.SystemZoneClock
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.network.HabitsApi
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Clock
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

/** The password of the throwaway accounts that scripts/test_live_sync.py makes. */
internal const val THROWAWAY: String = "throwaway-test-password"
internal const val CLIENT: String = "android/5.0.0"

private const val PATIENCE = 1_200
private const val STEP_MS = 50

/** What scripts/test_live_sync.py tells this run. */
private fun setting(name: String): String =
    requireNotNull(System.getenv("HABITS_TEST_$name")) { "Run these with scripts/test_live_sync.py --kotlin." }

/** An answer of the server, read without the app's own code. */
internal class RawAnswer(val status: Int, private val text: String) {
    val json: JsonElement
        get() = Json.parseToJsonElement(text)

    override fun toString(): String = "$status $text"
}

/** The real server of scripts/test_live_sync.py, and phones that talk to it in real time. */
internal class LiveWorld(private val io: CoroutineDispatcher) : AutoCloseable {
    val clock: Clock = SystemZoneClock
    val url: String = setting("API")
    val email: String = setting("EMAIL")
    val password: String = setting("PASSWORD")
    val today: LocalDate = LocalDate.now(clock)
    val yesterday: LocalDate = today.minusDays(1)
    private val http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()
    private val phones = ArrayList<Phone>()

    /**
     * A phone that syncs only when the test says so. One that also [syncsByItself] does it at a moment
     * nobody chose, so what it does in between is the computer's speed, not the app.
     */
    suspend fun phone(syncsByItself: Boolean = false): Phone {
        val temp = TempHabitsDb.create(io = io)
        return Phone(temp, temp.db, syncAfterAChange = if (syncsByItself) AFTER_A_CHANGE else Duration.INFINITE).also {
            phones.add(it)
            it.open()
        }
    }

    suspend fun signedInPhone(address: String = email, secret: String = password): Phone = phone().also {
        assertEquals<LogInResult>(expected = LogInResult.LoggedIn, actual = it.logIn(address, secret))
        it.sync()
    }

    /** Has the script do something to the server, see its own text. Answers what it printed. */
    suspend fun simulate(vararg action: String): String = withContext(io) {
        val command = listOf(setting("PYTHON"), setting("SCRIPT"), "--simulate") + action
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        val printed = process.inputStream.bufferedReader().readText()
        assertTrue(process.waitFor(1, TimeUnit.MINUTES), "$command")
        assertEquals(expected = 0, actual = process.exitValue(), message = printed)
        printed.trim()
    }

    /** A request as some other app would send it. */
    suspend fun raw(
        method: String,
        path: String,
        token: String? = null,
        body: String? = null,
        client: String = CLIENT,
    ): RawAnswer = withContext(io) {
        val content = body?.let { HttpRequest.BodyPublishers.ofString(it) } ?: HttpRequest.BodyPublishers.noBody()
        val request = HttpRequest.newBuilder(URI("$url/api$path"))
            .method(method, content)
            .header("X-Habits-Client", client)
            .header("Content-Type", "application/json")
        token?.let { request.header("Authorization", "Bearer $it") }
        val answer = http.send(request.build(), HttpResponse.BodyHandlers.ofString())
        RawAnswer(answer.statusCode(), answer.body())
    }

    override fun close() {
        phones.forEach { it.close() }
    }

    /** One phone: its own file and sign-in, and the app's own way to the server. */
    inner class Phone(
        private val temp: TempHabitsDb,
        private var db: HabitsDb,
        private val syncAfterAChange: Duration,
    ) : AutoCloseable {
        val sessions: SessionStore = MemorySessionStore()

        /** Flight mode. */
        @Volatile
        var isOffline: Boolean = false
        var store: HabitStore = make()
            private set

        val snapshot: Snapshot
            get() = store.requireSnapshot()

        val status: SyncStatus
            get() = store.sync.status.value

        suspend fun open() {
            store.open()
            store.state.first { it !is StoreState.Opening }
        }

        suspend fun restart() {
            store.close()
            db = temp.reopen(ioDispatcher = io)
            store = make()
            open()
        }

        suspend fun logIn(address: String = email, secret: String = password): LogInResult =
            store.account.logIn(server = url, email = address, password = secret)

        /** Everything there and back; a round that is already under way is waited for. */
        suspend fun sync() {
            assertTrue(trySync(), "$status")
        }

        suspend fun trySync(): Boolean {
            var isRefused = false
            eventually("a round ends") {
                val isDone = store.sync.syncNow()
                isRefused = !isDone && !status.running && status.problem != null
                isDone || isRefused || snapshot.meta.mode != Mode.SIGNED_IN
            }
            return !isRefused && snapshot.meta.mode == Mode.SIGNED_IN
        }

        suspend fun waiting(): Int = db.readOnReader { unsent.count() }

        suspend fun meta(key: MetaKey): String? = db.readOnReader { meta(key) }

        suspend fun write(block: WriteTx.() -> Unit) {
            store.applyTurn(block)
        }

        suspend fun addHabit(
            name: String,
            start: LocalDate = yesterday,
            change: NewHabit.() -> NewHabit = { this },
        ): Habit {
            val new = NewHabit(
                name = name,
                kind = HabitKind.CHECK,
                weekdays = WeekdayMask.EVERY_DAY,
                startDate = start,
                importance = Importance.MEDIUM,
            )
            return store.habits.add(new.change()).saved()
        }

        fun habit(id: String): Habit? = snapshot.habits.singleOrNull { it.id.value == id }

        suspend fun get(path: String): JsonElement = ask("GET", path, wanted = 200)

        suspend fun post(path: String, body: String, wanted: Int = 200): JsonObject =
            ask("POST", path, body, wanted).jsonObject

        /** The server's habits by name. */
        suspend fun serverHabits(): Map<String, JsonObject> =
            get("/habits").jsonArray.associate { it.jsonObject.text("name") to it.jsonObject }

        suspend fun token(): String? = sessions.read()?.token

        override fun close() {
            store.close()
            db.close()
            temp.close()
        }

        private suspend fun ask(method: String, path: String, body: String? = null, wanted: Int): JsonElement {
            val answer = raw(method = method, path = path, token = token(), body = body)
            assertEquals(expected = wanted, actual = answer.status, message = "$answer")
            return answer.json
        }

        private fun make(): HabitStore {
            val api = HabitsApi(
                client = lazy {
                    HabitsApi.httpClient(allowPlainHttp = true).newBuilder().addInterceptor { chain ->
                        if (isOffline) throw IOException("flight mode")
                        chain.proceed(chain.request())
                    }.build()
                },
                clientName = CLIENT,
                allowPlainHttp = true,
                io = io,
            )
            return HabitStore(
                db = db,
                clock = clock,
                writer = io.limitedParallelism(1),
                figureBudgetBytes = DEFAULT_TEST_BUDGET_BYTES,
                backupFiles = testBackupFiles(io),
                server = ServerAccess(api = api, sessions = sessions),
                inside = StoreInside(syncAfterAChange = syncAfterAChange),
            )
        }
    }
}

/** Runs [block] against the real server, in real time. */
internal fun liveTest(io: CoroutineDispatcher = Dispatchers.IO, block: suspend LiveWorld.() -> Unit): Unit =
    runTest(timeout = 10.minutes) {
        withContext(io) { LiveWorld(io).use { it.block() } }
    }

/** Waits until [check] is true, at most 60 seconds. */
internal suspend fun eventually(what: String, check: suspend () -> Boolean) {
    repeat(PATIENCE) {
        if (check()) return
        delay(STEP_MS.milliseconds)
    }
    error("Waited too long until $what.")
}

internal fun JsonObject.text(name: String): String = getValue(name).jsonPrimitive.content

internal fun JsonObject.texts(name: String): List<String> = getValue(name).jsonArray.map { it.jsonPrimitive.content }

internal fun JsonObject.rows(name: String): List<JsonObject> = getValue(name).jsonArray.map { it.jsonObject }

internal fun Snapshot.names(): List<String> = habits.map { it.name }.sorted()

internal inline fun <reified T : LogInResult> LogInResult.become(): T = assertIs<T>(this)
