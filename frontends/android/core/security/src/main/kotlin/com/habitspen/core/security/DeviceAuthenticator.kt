package com.habitspen.core.security

import android.app.KeyguardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.Executor
import kotlin.coroutines.resume

/**
 * [Authenticator] over Android's own window (`BiometricPrompt`). It lives as long as the process,
 * so a turned phone, which makes a new activity, loses no question that is open: each activity
 * [attach]es itself, and the library hands the open window over to it.
 */
public class DeviceAuthenticator(
    private val context: Context,
    private val main: CoroutineDispatcher = Dispatchers.Main.immediate,
) : Authenticator {

    private var activity: FragmentActivity? = null
    private var prompt: BiometricPrompt? = null
    private var waiting: CancellableContinuation<AuthOutcome>? = null

    private val onMainThread = Executor { Handler(Looper.getMainLooper()).post(it) }

    private val answers = object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            finish(AuthOutcome.SUCCESS)
        }

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
            finish(outcomeOf(errorCode))
        }
        // A wrong finger is no answer: Android's window goes on by itself.
    }

    /** Call in `onCreate` of the activity that is shown. */
    public fun attach(activity: FragmentActivity) {
        this.activity = activity
        prompt = BiometricPrompt(activity, onMainThread, answers)
        activity.lifecycle.addObserver(Gone(activity))
    }

    override fun isAvailable(): Boolean = context.getSystemService(KeyguardManager::class.java).isDeviceSecure

    override suspend fun authenticate(reason: AuthReason): AuthOutcome = withContext(main) {
        val host = activity
        val window = prompt
        when {
            !isAvailable() -> AuthOutcome.NOT_SET_UP

            // Android's window says nothing at all when it is asked for behind another app.
            host == null || window == null || !host.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ->
                AuthOutcome.CANCELLED

            waiting != null -> AuthOutcome.CANCELLED

            else -> suspendCancellableCoroutine { continuation ->
                waiting = continuation
                continuation.invokeOnCancellation {
                    waiting = null
                    window.cancelAuthentication()
                }
                window.authenticate(promptInfo(host, reason))
            }
        }
    }

    private fun promptInfo(host: Context, reason: AuthReason): BiometricPrompt.PromptInfo =
        BiometricPrompt.PromptInfo.Builder()
            .setTitle(host.getString(R.string.security_prompt_title))
            .setSubtitle(host.getString(R.string.security_prompt_subtitle))
            .setDescription(host.getString(reason.text))
            // A face that matches opens at once, without a second tap.
            .setConfirmationRequired(false)
            .setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
            .build()

    private fun finish(outcome: AuthOutcome) {
        val asked = waiting ?: return
        waiting = null
        if (asked.isActive) asked.resume(outcome)
    }

    /** Lets go of an activity that ends. One that ends for good takes its question with it. */
    private inner class Gone(private val host: FragmentActivity) : DefaultLifecycleObserver {
        override fun onDestroy(owner: LifecycleOwner) {
            if (activity !== host) return
            activity = null
            prompt = null
            if (!host.isChangingConfigurations) finish(AuthOutcome.CANCELLED)
        }
    }
}

/** What Android's error number means here (stage-d.md §4.3). */
internal fun outcomeOf(errorCode: Int): AuthOutcome = when (errorCode) {
    BiometricPrompt.ERROR_USER_CANCELED,
    BiometricPrompt.ERROR_CANCELED,
    BiometricPrompt.ERROR_NEGATIVE_BUTTON,
    BiometricPrompt.ERROR_TIMEOUT,
    -> AuthOutcome.CANCELLED

    BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL -> AuthOutcome.NOT_SET_UP

    BiometricPrompt.ERROR_LOCKOUT, BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> AuthOutcome.LOCKED_OUT

    else -> AuthOutcome.FAILED
}
