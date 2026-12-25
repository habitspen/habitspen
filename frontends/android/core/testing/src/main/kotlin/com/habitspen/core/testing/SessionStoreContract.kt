package com.habitspen.core.testing

import com.habitspen.core.data.SessionStore
import com.habitspen.core.model.StoredSession

/**
 * What every [SessionStore] must do (04 §6). Call it with an empty store; it throws at the first
 * thing that is wrong, so that it also works on a phone, with JUnit 4.
 */
public suspend fun checkSessionStore(store: SessionStore) {
    check(store.read() == null) { "An empty store has no sign-in" }
    val device = store.deviceId()
    check(device.length in DEVICE_ID_LENGTH) { "The server takes a device ID of $DEVICE_ID_LENGTH characters" }

    val first = StoredSession(server = "https://habits.example", userId = 1, token = "x".repeat(LONG_TOKEN))
    check(store.save(first)) { "Saving works" }
    check(store.read() == first) { "What was saved comes back" }
    val second = StoredSession(server = first.server, userId = 2, token = "\u00e4 \" { } \n")
    check(store.save(second)) { "Saving over another works" }
    check(store.read() == second) { "The newer one took its place, as it was written" }

    store.clear()
    check(store.read() == null) { "Nothing is left after clearing" }
    store.clear()
    check(store.deviceId() == device) { "The device ID outlives every sign-in" }
}

private const val LONG_TOKEN = 4_000
private val DEVICE_ID_LENGTH = 8..64
