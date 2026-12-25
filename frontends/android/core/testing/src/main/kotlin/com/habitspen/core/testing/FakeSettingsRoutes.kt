package com.habitspen.core.testing

import com.habitspen.core.syncprotocol.ActivityPage
import com.habitspen.core.syncprotocol.ConnectionWire
import com.habitspen.core.syncprotocol.ConnectionsReply
import com.habitspen.core.syncprotocol.DeviceWire
import com.habitspen.core.syncprotocol.NewKeyReply
import com.habitspen.core.syncprotocol.PermissionsWire
import com.habitspen.core.syncprotocol.WireJson
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl

private const val OK = 200
private const val CREATED = 201
private const val NO_CONTENT = 204
private const val SHOWN_OF_KEY = 10
private const val SESSIONS = "DELETE /auth/sessions/"
private const val PATCH_CONNECTION = "PATCH /mcp/connections/"
private const val DELETE_CONNECTION = "DELETE /mcp/connections/"

/** What Settings asks about devices, activity and connected AI apps; null for anything else. */
internal fun settingsRoute(request: FakeRequest, url: HttpUrl, account: FakeAccount): FakeAnswer? {
    val asked = request.asked
    return when {
        asked == "GET /auth/sessions" -> {
            val serializer = ListSerializer(DeviceWire.serializer())
            FakeAnswer(OK, WireJson.writing.encodeToString(serializer, account.devices))
        }

        asked == "POST /auth/sessions/revoke-others" -> gone { account.signOut { !it.current } }

        asked.startsWith(SESSIONS) -> gone { account.signOut { it.id == asked.removePrefix(SESSIONS) } }

        asked == "GET /auth/activity" -> activity(url, account)

        asked == "GET /mcp/connections" -> FakeAnswer(
            OK,
            WireJson.writing.encodeToString(
                ConnectionsReply.serializer(),
                ConnectionsReply(connections = account.connections.toList()),
            ),
        )

        asked == "POST /mcp/keys" -> newKey(body(request), account)

        asked.startsWith(PATCH_CONNECTION) ->
            permitted(account, asked.removePrefix(PATCH_CONNECTION), body(request))

        asked.startsWith(DELETE_CONNECTION) ->
            gone { account.disconnect(asked.removePrefix(DELETE_CONNECTION)) }

        else -> null
    }
}

private fun gone(remove: () -> Unit): FakeAnswer {
    remove()
    return FakeAnswer(NO_CONTENT)
}

private fun body(request: FakeRequest): JsonObject = WireJson.reading.parseToJsonElement(request.body).jsonObject

private fun activity(url: HttpUrl, account: FakeAccount): FakeAnswer {
    val offset = url.queryParameter("offset")?.toInt() ?: 0
    val limit = url.queryParameter("limit")?.toInt() ?: account.activity.size
    val page = ActivityPage(
        items = account.activity.drop(offset).take(limit),
        more = offset + limit < account.activity.size,
    )
    return FakeAnswer(OK, WireJson.writing.encodeToString(ActivityPage.serializer(), page))
}

private fun newKey(fields: JsonObject, account: FakeAccount): FakeAnswer {
    val number = account.connections.size + 1
    val secret = "hp_pat_secret-$number"
    val connection = ConnectionWire(
        id = "connection-$number",
        name = (fields.getValue("name") as JsonPrimitive).content,
        tokenPrefix = secret.take(SHOWN_OF_KEY),
        permissions = permissions(PermissionsWire(), fields.getValue("permissions").jsonObject),
        createdAt = 0,
    )
    account.connect(connection)
    val reply = NewKeyReply(connection = connection, secret = secret)
    return FakeAnswer(CREATED, WireJson.writing.encodeToString(NewKeyReply.serializer(), reply))
}

private fun permitted(account: FakeAccount, id: String, changes: JsonObject): FakeAnswer? {
    val old = account.connections.firstOrNull { it.id == id } ?: return null
    val new = ConnectionWire(
        id = old.id,
        kind = old.kind,
        name = old.name,
        clientId = old.clientId,
        tokenPrefix = old.tokenPrefix,
        permissions = permissions(old.permissions, changes),
        createdAt = old.createdAt,
        lastUsedAt = old.lastUsedAt,
    )
    account.connect(new)
    return FakeAnswer(OK, WireJson.writing.encodeToString(ConnectionWire.serializer(), new))
}

/** [old] with what [changes] names, as the server changes only what it was sent. */
private fun permissions(old: PermissionsWire, changes: JsonObject): PermissionsWire {
    fun value(name: String, was: Boolean) = (changes[name] as? JsonPrimitive)?.booleanOrNull ?: was
    return PermissionsWire(
        canLogHabits = value("can_log_habits", old.canLogHabits),
        canWriteHabits = value("can_write_habits", old.canWriteHabits),
        canReadJournal = value("can_read_journal", old.canReadJournal),
        canWriteJournal = value("can_write_journal", old.canWriteJournal),
        canArchiveHabits = value("can_archive_habits", old.canArchiveHabits),
    )
}
