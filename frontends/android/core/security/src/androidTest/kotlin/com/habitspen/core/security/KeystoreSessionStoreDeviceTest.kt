package com.habitspen.core.security

import android.annotation.SuppressLint
import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.habitspen.core.model.StoredSession
import com.habitspen.core.testing.checkSessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.security.KeyStore

private val SIGN_IN = StoredSession(server = "https://habits.example", userId = 7, token = "secret-token")

/** The sign-in store on a real phone, with Android's own key store (stage-e.md E4). */
// Reason: written at once, so that what comes next does not read what was there before.
@SuppressLint("ApplySharedPref", "UseKtx")
internal class KeystoreSessionStoreDeviceTest {
    // The test APK's own files, so nothing of an installed app is near it.
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences = context.getSharedPreferences("habitspen_session", Context.MODE_PRIVATE)

    private fun store() = KeystoreSessionStore(context, Dispatchers.IO)

    private fun dropKey() {
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry("habitspen.session.v1")
    }

    @Before
    fun empty() {
        preferences.edit().clear().commit()
        dropKey()
    }

    @Test
    fun itDoesWhatEverySessionStoreDoes() = runBlocking {
        checkSessionStore(store())
    }

    @Test
    fun aKeyThatIsGoneReadsAsSignedOutAndTheNextLogInReplacesIt() = runBlocking {
        assertTrue(store().save(SIGN_IN))
        val sealed = preferences.getString("session", null)

        dropKey()

        assertNull(store().read())
        assertEquals(sealed, preferences.getString("session", null))
        assertTrue(store().save(SIGN_IN))
        assertEquals(SIGN_IN, store().read())
    }

    @Test
    fun aDamagedValueReadsAsSignedOut() = runBlocking {
        assertTrue(store().save(SIGN_IN))
        preferences.edit().putString("session", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA").commit()

        assertNull(store().read())
    }
}
