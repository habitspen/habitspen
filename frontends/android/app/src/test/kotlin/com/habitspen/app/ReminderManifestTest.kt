package com.habitspen.app

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import com.habitspen.core.reminders.AlarmReceiver
import com.habitspen.core.reminders.SystemChangeReceiver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.security.MessageDigest

/** The SHA-256 of each sound as the Flutter app had it (`tool/generate_sounds.py` makes them). */
private val SOUNDS = mapOf(
    "hp_sunrise" to "9b5ac19e4f2295cfc8d9ef69b8fb3defdf71af031fc4fdc5f1611cbb26680bb0",
    "hp_chime" to "e461a7f4e0741a1f4d892a7ea21eedfe9294ac548e08595eb2b2a22abed23519",
    "hp_soft_bell" to "e9f2a4cf29f1d152d9e4fec1f0e75c976655050ab6dc48c7a74d268024191651",
    "hp_marimba" to "3a403d4af6be135465e855e14c3dd6719b4ea076680d404f811a2982fd4df8bd",
)

/** What the finished app tells Android about reminders and backups (R-04, stage-d.md §7, stage-d-reminders.md §3.7). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
public class ReminderManifestTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val packages: PackageManager = context.packageManager

    @Test
    public fun `no other app can call the receivers`() {
        for (receiver in listOf(AlarmReceiver::class.java, SystemChangeReceiver::class.java)) {
            assertFalse(packages.getReceiverInfo(ComponentName(context, receiver), 0).exported)
        }
    }

    @Test
    public fun `nothing goes into Android's cloud backup`() {
        assertEquals(0, context.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
    }

    // Reason: Android finds a channel's sound by its name too.
    @SuppressLint("DiscouragedApi")
    @Test
    public fun `the sounds are the Flutter app's, byte for byte`() {
        for ((sound, fingerprint) in SOUNDS) {
            val number = context.resources.getIdentifier(sound, "raw", context.packageName)
            val ours = context.resources.openRawResource(number).use { it.readBytes() }
            assertEquals(sound, fingerprint, MessageDigest.getInstance("SHA-256").digest(ours).toHexString())
        }
    }
}
