package com.habitspen.core.security

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.habitspen.core.data.SessionStore
import com.habitspen.core.model.StoredSession
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val FILE = "habitspen_session"
private const val SESSION = "session"
private const val DEVICE_ID = "device_id"
private const val KEY_ALIAS = "habitspen.session.v1"
private const val KEYSTORE = "AndroidKeyStore"
private const val TRANSFORMATION = "AES/GCM/NoPadding"
private const val KEY_BITS = 256
private const val IV_BYTES = 12
private const val TAG_BITS = 128
private const val DEVICE_ID_BYTES = 24
private const val SERVER = "server"
private const val USER_ID = "userId"
private const val TOKEN = "token"

/**
 * The key values are locked with: [existing] is the one there is, if any, and [fresh] makes a new
 * one in its place.
 */
internal class SealingKey(val existing: () -> SecretKey?, val fresh: () -> SecretKey)

/**
 * The sign-in, kept on the phone locked with a key that never leaves it (04 §6). A value that can't
 * be opened is left where it is and reads as no sign-in; the next log-in replaces it.
 */
// Reason: KTX's edit gives no answer back, and whether the phone wrote it is needed.
@SuppressLint("UseKtx")
public class KeystoreSessionStore internal constructor(
    private val preferences: () -> SharedPreferences,
    private val key: SealingKey,
    private val io: CoroutineDispatcher,
) : SessionStore {
    /** Keeps the sign-in in this app's own private files. */
    public constructor(context: Context, io: CoroutineDispatcher) : this(
        preferences = { context.getSharedPreferences(FILE, Context.MODE_PRIVATE) },
        key = androidKey(),
        io = io,
    )

    // One at a time, so that two first askers get the same number.
    private val deviceTurn = io.limitedParallelism(1)

    override suspend fun read(): StoredSession? = withContext(io) {
        unseal(SESSION)?.let(::sessionFrom)
    }

    override suspend fun save(session: StoredSession): Boolean = withContext(io) {
        val text = JSONObject()
            .put(SERVER, session.server)
            .put(USER_ID, session.userId)
            .put(TOKEN, session.token)
            .toString()
        keep(entry = SESSION, value = text) && unseal(SESSION)?.let(::sessionFrom) == session
    }

    override suspend fun clear(): Unit = withContext(io) {
        // What is left behind if the phone refuses is replaced by the next log-in.
        preferences().edit().remove(SESSION).commit()
    }

    override suspend fun deviceId(): String = withContext(deviceTurn) {
        unseal(DEVICE_ID) ?: newDeviceId().also { keep(entry = DEVICE_ID, value = it) }
    }

    private fun keep(entry: String, value: String): Boolean {
        val sealed = seal(entry, value) ?: return false
        return preferences().edit().putString(entry, sealed).commit()
    }

    /** Null when neither the key there is nor a new one locks it. */
    private fun seal(entry: String, value: String): String? = key.existing.orNull()?.let { sealWith(it, entry, value) }
        ?: key.fresh.orNull()?.let { sealWith(it, entry, value) }

    private fun sealWith(secret: SecretKey, entry: String, value: String): String? = keystore {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secret)
        cipher.updateAAD(entry.toByteArray())
        val sealed = cipher.doFinal(value.toByteArray())
        Base64.getEncoder().encodeToString(cipher.iv + sealed)
    }

    private fun unseal(entry: String): String? {
        val kept = preferences().getString(entry, null) ?: return null
        val secret = key.existing.orNull() ?: return null
        return keystore {
            val bytes = Base64.getDecoder().decode(kept)
            require(bytes.size > IV_BYTES)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
            cipher.updateAAD(entry.toByteArray())
            String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES))
        }
    }

    private fun (() -> SecretKey?).orNull(): SecretKey? = keystore { invoke() }

    private fun sessionFrom(text: String): StoredSession? = try {
        val json = JSONObject(text)
        StoredSession(
            server = json.getString(SERVER),
            userId = json.getLong(USER_ID),
            token = json.getString(TOKEN),
        )
    } catch (_: JSONException) {
        null
    }

    private fun newDeviceId(): String {
        val bytes = ByteArray(DEVICE_ID_BYTES).also(SecureRandom()::nextBytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }
}

/** Null where the phone's key store, or a value that was changed or cut, says no. */
private fun <T> keystore(work: () -> T): T? = try {
    work()
} catch (_: GeneralSecurityException) {
    null
} catch (_: ProviderException) {
    null
} catch (_: IOException) {
    null
} catch (_: IllegalArgumentException) {
    null
}

private fun androidKey(): SealingKey = SealingKey(
    existing = {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        store.getKey(KEY_ALIAS, null) as? SecretKey
    },
    fresh = {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(KEY_BITS)
            .build()
        generator.init(spec)
        generator.generateKey()
    },
)
