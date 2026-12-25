package com.habitspen.app

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import com.habitspen.core.reminders.AlarmReceiver
import com.habitspen.core.reminders.SystemChangeReceiver
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

private val SOUNDS = listOf("hp_sunrise", "hp_chime", "hp_soft_bell", "hp_marimba")

/** What the finished app tells Android about reminders and backups (stage-d.md §7, stage-d-reminders.md §3.7). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
public class ReminderManifestTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val packages: PackageManager = context.packageManager

    @Test
    public fun `the app asks for the permissions of reminders and of the lock, and no more`() {
        val asked = packages.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty()
            .filter { it.startsWith("android.permission.") }

        // The last two come with Android's own fingerprint library.
        assertEquals(
            setOf(
                "POST_NOTIFICATIONS",
                "RECEIVE_BOOT_COMPLETED",
                "SCHEDULE_EXACT_ALARM",
                "VIBRATE",
                "USE_BIOMETRIC",
                "USE_FINGERPRINT",
            ),
            asked.map { it.removePrefix("android.permission.") }.toSet(),
        )
    }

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
    public fun `the sounds are today's, byte for byte`() {
        val flutter = File(checkNotNull(System.getProperty("habitspen.flutter")), "../android/app/src/main/res/raw")
        for (sound in SOUNDS) {
            val number = context.resources.getIdentifier(sound, "raw", context.packageName)
            val ours = context.resources.openRawResource(number).use { it.readBytes() }
            assertArrayEquals(sound, File(flutter, "$sound.wav").readBytes(), ours)
        }
    }
}
