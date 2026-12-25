package com.habitspen.core.security

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import com.habitspen.core.model.StoredSession
import com.habitspen.core.testing.checkSessionStore
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.security.ProviderException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val SIGN_IN = StoredSession(server = "https://habits.example", userId = 7, token = "secret-token")

/** A key store held in memory, which can lose its key or refuse to work. */
private class Keys {
    var key: SecretKey? = null
    var made = 0
    var refuses: SecretKey? = null

    val sealing = SealingKey(
        existing = {
            key?.takeIf { it !== refuses } ?: refuses?.let { throw ProviderException("The old key is gone") }
        },
        fresh = {
            made++
            KeyGenerator.getInstance("AES").apply { init(256) }.generateKey().also { key = it }
        },
    )
}

/**
 * How the sign-in is kept (04 §6), with a key store in memory. The phone's own key store is tried by
 * `KeystoreSessionStoreDeviceTest`.
 */
// Reason: written at once and without KTX, so that the next line reads what this one wrote.
@SuppressLint("ApplySharedPref", "UseKtx")
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
internal class KeystoreSessionStoreTest {
    private val preferences: SharedPreferences =
        RuntimeEnvironment.getApplication().getSharedPreferences("sign_in_test", Context.MODE_PRIVATE)
    private val keys = Keys()

    private fun TestScope.store() =
        KeystoreSessionStore({ preferences }, keys.sealing, StandardTestDispatcher(testScheduler))

    private fun kept(entry: String): String? = preferences.getString(entry, null)

    @Test
    fun `it does what every session store does`() = runTest {
        checkSessionStore(store())
    }

    @Test
    fun `the sign-in outlives the app and is never written as it is`() = runTest {
        assertTrue(store().save(SIGN_IN))

        assertEquals(expected = SIGN_IN, actual = store().read())
        assertFalse(preferences.all.values.joinToString().contains(SIGN_IN.token))
        assertFalse(preferences.all.values.joinToString().contains(SIGN_IN.server))
    }

    @Test
    fun `a lost key reads as signed out, deletes nothing, and the next log-in replaces the value`() = runTest {
        store().save(SIGN_IN)
        val sealed = kept("session")

        keys.key = null

        assertNull(store().read())
        assertEquals(expected = sealed, actual = kept("session"))
        assertEquals(expected = 1, actual = keys.made, message = "Reading never makes a key")
        assertTrue(store().save(SIGN_IN))
        assertEquals(expected = 2, actual = keys.made)
        assertEquals(expected = SIGN_IN, actual = store().read())
    }

    @Test
    fun `a damaged value reads as signed out and stays where it is`() = runTest {
        store().save(SIGN_IN)
        for (damaged in listOf("not Base64 at all!", "AAAA", kept("session").orEmpty().reversed())) {
            preferences.edit().putString("session", damaged).commit()

            assertNull(store().read())
            assertEquals(expected = damaged, actual = kept("session"))
        }
    }

    @Test
    fun `one entry's value can't stand in for another's`() = runTest {
        store().save(SIGN_IN)
        preferences.edit().putString("device_id", kept("session")).commit()

        assertFalse(store().deviceId().contains(SIGN_IN.token))
    }

    @Test
    fun `an old key that refuses is replaced by the next log-in`() = runTest {
        store().save(SIGN_IN)
        keys.refuses = keys.key

        assertNull(store().read())
        assertTrue(store().save(SIGN_IN))
        assertEquals(expected = 2, actual = keys.made)
    }
}
