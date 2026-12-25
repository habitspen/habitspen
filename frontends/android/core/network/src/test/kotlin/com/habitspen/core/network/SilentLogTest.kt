package com.habitspen.core.network

import com.habitspen.core.syncprotocol.LogInBody
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.util.logging.Handler
import java.util.logging.Level
import java.util.logging.LogRecord
import java.util.logging.Logger
import kotlin.test.assertEquals

/** Nothing about a request is written anywhere, whether it works or not (stage-e.md §2). */
public class SilentLogTest {

    @Test
    public fun `requests leave no trace in the log or on the console`() {
        val lines = ArrayList<String>()
        val listener = object : Handler() {
            override fun publish(record: LogRecord) {
                lines += "${record.loggerName}: ${record.message}"
            }

            override fun flush(): Unit = Unit

            override fun close(): Unit = Unit
        }
        // MockWebServer writes its own lines; only what the app's side writes counts.
        val okHttp = Logger.getLogger("okhttp3")
        val before = okHttp.level
        val console = ByteArrayOutputStream()
        val out = System.out
        okHttp.addHandler(listener)
        okHttp.level = Level.INFO
        System.setOut(PrintStream(console, true))
        try {
            withBench { bench ->
                bench.answer(body = """{"token": "t", "user": {"id": 1, "email": "a@example.com"}}""")
                bench.api.auth.logIn(
                    bench.server,
                    LogInBody(email = "a@example.com", password = "pw", deviceName = "Android phone"),
                )
                bench.answer(status = 401, body = """{"detail": "Not signed in"}""")
                bench.api.sync.habits(bench.session)
                bench.answer(body = "<html>")
                bench.api.sync.habits(bench.session)
                bench.web.close()
                bench.api.sync.habits(bench.session)
            }
        } finally {
            System.setOut(out)
            okHttp.removeHandler(listener)
            okHttp.level = before
        }

        assertEquals(expected = emptyList(), actual = lines)
        assertEquals(expected = "", actual = console.toString())
    }
}
