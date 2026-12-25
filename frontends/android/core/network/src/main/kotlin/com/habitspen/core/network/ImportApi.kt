package com.habitspen.core.network

import com.habitspen.core.model.StoredSession
import okhttp3.MediaType
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source
import java.io.File

/** What became of an import. */
public class ImportSent(
    /** The server's answer, or why there is none. */
    public val result: ApiResult<Unit>,
    /** False when not one byte of the file left the phone: then it can't have been imported. */
    public val sent: Boolean,
)

/** Importing a file into a session's account. */
public class ImportApi internal constructor(private val calls: ApiCalls) {

    /** Sends the request in [file], once. It is never sent again by itself (04c §6). */
    public suspend fun import(session: StoredSession, file: File): ImportSent {
        val body = FileOnce(file)
        val result = calls.sendOnly(
            to = Target(session),
            ask = Ask(method = "POST", path = "/import", body = body),
            within = calls.times.large,
        )
        return ImportSent(result = result, sent = body.started)
    }
}

private class FileOnce(private val file: File) : RequestBody() {
    @Volatile
    var started: Boolean = false
        private set

    override fun contentType(): MediaType = JSON_TYPE

    override fun contentLength(): Long = file.length()

    override fun isOneShot(): Boolean = true

    override fun writeTo(sink: BufferedSink) {
        started = true
        file.source().use(sink::writeAll)
    }
}
