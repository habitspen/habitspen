package com.habitspen.core.syncprotocol

import kotlinx.serialization.json.Json

/** The two ways JSON is handled on the wire (stage-e-sync.md §1). */
public object WireJson {
    /**
     * Reads the server's answers: a field this version doesn't know is skipped, one that is missing
     * or null takes its default, because the server only ever adds fields.
     */
    public val reading: Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }

    /**
     * Writes requests: every field goes out, nulls included. The server leaves a field alone that
     * isn't there, so a reminder that was taken away has to be sent as `null`.
     */
    public val writing: Json = Json { encodeDefaults = true }
}
