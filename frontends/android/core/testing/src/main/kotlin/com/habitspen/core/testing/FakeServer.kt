package com.habitspen.core.testing

import com.habitspen.core.network.HabitsApi
import com.habitspen.core.syncprotocol.JournalWire
import com.habitspen.core.syncprotocol.SyncTable
import com.habitspen.core.syncprotocol.WireRow
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.time.Clock
import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.TimeUnit
import kotlin.time.Duration

/** What becomes of a request on its way. */
public enum class Fate {
    /** It is answered. */
    ANSWERED,

    /** It never reaches the server. */
    LOST_ON_THE_WAY,

    /** The server does it, and its answer never arrives. */
    ANSWER_LOST,
}

/** A request as the server saw it. */
public data class FakeRequest(
    /** Its place among all requests, from 0. */
    val number: Int,
    /** Method and path, such as `POST /sync`. */
    val asked: String,
    /** The token it came with. */
    val token: String?,
    /** What was sent. */
    val body: String,
)

/**
 * A Habits Pen server in memory (02b §3.8, the twin of Flutter's `test/support/guest_server.dart`).
 * It keeps accounts, rows and cursors and answers as the real one does. Requests go through OkHttp
 * up to where the network begins, so they take only virtual time.
 */
public class FakeServer(private val scope: CoroutineScope, internal val clock: Clock) {
    private val people = LinkedHashMap<String, FakeAccount>()
    private val seen = ArrayList<FakeRequest>()
    private val refused = ArrayList<Pair<String, String>>()
    private val written = LinkedHashMap<String, Int>()

    /** Its address. */
    public val address: String = "https://habits.example"

    /** Every account by address. */
    public val accounts: Map<String, FakeAccount>
        get() = people

    /** Every request, in order. */
    public val requests: List<FakeRequest>
        get() = seen

    /** Refused rows: table and reason. */
    public val refusals: List<Pair<String, String>>
        get() = refused

    /** How often each row was written by an upload, by `table:key`. */
    public val writes: Map<String, Int>
        get() = written

    /** False: nothing gets through. */
    public var online: Boolean = true

    /** How long each request takes. */
    public var latency: Duration = Duration.ZERO

    /** Decides what becomes of each request. */
    public var fate: (FakeRequest) -> Fate = { Fate.ANSWERED }

    /** Answers a request in the server's place: status, body and `Retry-After`. */
    public var answerInstead: (FakeRequest) -> FakeAnswer? = { null }

    /** Runs before each request arrives: something the person does meanwhile. */
    public var meanwhile: suspend (number: Int) -> Unit = { }

    /** Refuses a row for good, with these words. */
    public var refuse: (WireRow) -> String? = { null }

    /** Rows in one answer. */
    public var pageRows: Int = 1_000

    /** Habits an account has room for. */
    public var maxHabits: Int = 1_024

    /** Imports that were saved. */
    public var imports: Int = 0
        internal set

    /** The database's ID. */
    public var databaseId: String = "database-1"
        private set

    internal var afterRestore = "resend"
        private set
    private var backup: Map<String, Pair<Map<RowKey, StoredRow>, Long>> = emptyMap()
    private var databases = 1
    private var started = 0

    /** Journal IDs that belong to someone on another account. */
    public var takenJournalIds: Set<String> = emptySet()

    private val routes = FakeRoutes(this)

    /** An app's way to this server, on [io]. */
    public fun api(io: CoroutineDispatcher): HabitsApi {
        val executor = object : AbstractExecutorService() {
            override fun execute(command: Runnable) {
                scope.launch {
                    delay(latency)
                    meanwhile(started++)
                    command.run()
                }
            }

            override fun shutdown(): Unit = Unit

            override fun shutdownNow(): List<Runnable> = emptyList()

            override fun isShutdown(): Boolean = false

            override fun isTerminated(): Boolean = false

            override fun awaitTermination(timeout: Long, unit: TimeUnit): Boolean = true
        }
        val client = lazy {
            OkHttpClient.Builder().dispatcher(Dispatcher(executor)).addInterceptor(routes).build()
        }
        return HabitsApi(client = client, clientName = "android/5.0.0", allowPlainHttp = false, io = io)
    }

    /** Makes a confirmed account with an empty main journal. */
    public fun addAccount(email: String, password: String = "right", mainJournalId: String? = null): FakeAccount {
        val account = FakeAccount(id = accounts.size + 1L, email = email)
        account.password = password
        people[email] = account
        val wanted = mainJournalId?.takeIf { it !in takenJournalIds }
        val journal = JournalWire(
            id = wanted ?: "33333333-3333-4333-8333-" + "${account.id}".padStart(length = 12, padChar = '0'),
            name = "Journal",
            isMain = true,
            updatedAt = clock.millis() - 60_000,
        )
        account.put(journal)
        return account
    }

    /** The account called [email]. */
    public fun account(email: String): FakeAccount = accounts.getValue(email)

    /** Ends every session of [email], as "sign out other devices" does. */
    public fun endSessions(email: String) {
        routes.endSessions(email)
    }

    /** How many devices are signed in to [email]. */
    public fun sessionCount(email: String): Int = routes.sessionCount(email)

    /** Deletes the account [email]; its devices are told so. */
    public fun deleteAccount(email: String) {
        people.remove(email)
    }

    /** Remembers every row, as a backup does. */
    public fun backUp() {
        backup = accounts.mapValues { (_, account) -> account.rows.toMap() to account.rev }
    }

    /** Puts the backup back, which gives the database a new ID. [afterRestore] is `resend` or `discard`. */
    public fun restore(afterRestore: String) {
        for ((email, kept) in backup) {
            val account = accounts.getValue(email)
            account.putBack(rows = kept.first, rev = kept.second)
        }
        this.afterRestore = afterRestore
        databaseId = "database-${++databases}"
    }

    /** What requests asked for, such as `POST /sync`. */
    public val asked: List<String>
        get() = requests.map { it.asked }

    internal fun saw(request: FakeRequest) {
        seen += request
    }

    internal fun refused(table: SyncTable, reason: String) {
        refused += table.wire to reason
    }

    internal fun wrote(row: String) {
        written.merge(row, 1, Int::plus)
    }

    internal fun belongsToAnother(account: FakeAccount, key: RowKey): Boolean =
        key.table != SyncTable.DAY_NOTES && accounts.values.any { it !== account && key in it.rows }
}
