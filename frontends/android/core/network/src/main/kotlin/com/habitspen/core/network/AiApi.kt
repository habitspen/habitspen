package com.habitspen.core.network

import com.habitspen.core.model.StoredSession
import com.habitspen.core.syncprotocol.AiPermission
import com.habitspen.core.syncprotocol.ConnectionWire
import com.habitspen.core.syncprotocol.ConnectionsReply
import com.habitspen.core.syncprotocol.NewKeyBody
import com.habitspen.core.syncprotocol.NewKeyReply
import com.habitspen.core.syncprotocol.PermissionsWire
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** AI connections and access keys of a session's account. */
public class AiApi internal constructor(private val calls: ApiCalls) {

    /** What is connected. */
    public suspend fun connections(session: StoredSession): ApiResult<ConnectionsReply> =
        calls.send(Target(session), Ask.get("/mcp/connections"), ConnectionsReply.serializer())

    /** Makes an access key. Its secret comes back this once. */
    public suspend fun createKey(
        session: StoredSession,
        name: String,
        permissions: PermissionsWire,
    ): ApiResult<NewKeyReply> = calls.send(
        to = Target(session),
        ask = Ask.post("/mcp/keys", NewKeyBody.serializer(), NewKeyBody(name = name, permissions = permissions)),
        reply = NewKeyReply.serializer(),
    )

    /** Changes one thing a connection may do, and leaves the others alone. */
    public suspend fun setPermission(
        session: StoredSession,
        id: String,
        permission: AiPermission,
        on: Boolean,
    ): ApiResult<ConnectionWire> = calls.send(
        to = Target(session),
        ask = Ask.patch(
            path = "/mcp/connections/$id",
            serializer = MapSerializer(String.serializer(), Boolean.serializer()),
            body = mapOf(permission.wire to on),
        ),
        reply = ConnectionWire.serializer(),
    )

    /** Ends a connection or access key. */
    public suspend fun revoke(session: StoredSession, id: String): ApiResult<Unit> =
        calls.sendOnly(Target(session), Ask.delete("/mcp/connections/$id"))
}
