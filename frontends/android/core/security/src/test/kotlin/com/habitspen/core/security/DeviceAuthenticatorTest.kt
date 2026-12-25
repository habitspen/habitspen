package com.habitspen.core.security

import android.app.KeyguardManager
import androidx.biometric.BiometricPrompt
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What Android's window answers, and the two cases in which none is opened (stage-d.md §4.3). */
// Reason: the window's thread is a test dispatcher.
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
public class DeviceAuthenticatorTest {

    private val app = RuntimeEnvironment.getApplication()
    private fun TestScope.authenticator() =
        DeviceAuthenticator(context = app, main = UnconfinedTestDispatcher(testScheduler))

    private fun screenLock(isSet: Boolean) {
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(isSet)
    }

    @Test
    public fun `each of Android's error numbers has its meaning`() {
        val meanings = mapOf(
            BiometricPrompt.ERROR_USER_CANCELED to AuthOutcome.CANCELLED,
            BiometricPrompt.ERROR_CANCELED to AuthOutcome.CANCELLED,
            BiometricPrompt.ERROR_NEGATIVE_BUTTON to AuthOutcome.CANCELLED,
            BiometricPrompt.ERROR_TIMEOUT to AuthOutcome.CANCELLED,
            BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL to AuthOutcome.NOT_SET_UP,
            BiometricPrompt.ERROR_LOCKOUT to AuthOutcome.LOCKED_OUT,
            BiometricPrompt.ERROR_LOCKOUT_PERMANENT to AuthOutcome.LOCKED_OUT,
            BiometricPrompt.ERROR_HW_NOT_PRESENT to AuthOutcome.FAILED,
            BiometricPrompt.ERROR_UNABLE_TO_PROCESS to AuthOutcome.FAILED,
            BiometricPrompt.ERROR_VENDOR to AuthOutcome.FAILED,
        )
        for ((code, outcome) in meanings) assertEquals("error $code", outcome, outcomeOf(code))
    }

    @Test
    public fun `a phone without a screen lock is told so without a window`() = runTest {
        screenLock(isSet = false)
        val authenticator = authenticator()

        assertFalse(authenticator.isAvailable())
        assertEquals(AuthOutcome.NOT_SET_UP, authenticator.authenticate(AuthReason.UNLOCK))
    }

    @Test
    public fun `with no activity in front the question is closed at once, not waited for`() = runTest {
        screenLock(isSet = true)
        val authenticator = authenticator()

        assertTrue(authenticator.isAvailable())
        assertEquals(AuthOutcome.CANCELLED, authenticator.authenticate(AuthReason.UNLOCK))
    }
}
