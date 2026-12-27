package com.habitspen.app

import android.app.ActivityManager
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.StatFs
import android.os.StrictMode
import android.os.SystemClock
import android.os.storage.StorageManager
import android.os.strictmode.DiskReadViolation
import android.os.strictmode.UntaggedSocketViolation
import com.habitspen.core.reminders.ReminderDependencies
import com.habitspen.core.reminders.Reminders
import java.io.File
import java.io.IOException

internal const val TRIM_LEVEL_RUNNING_LOW = 10
internal const val TRIM_LEVEL_RUNNING_CRITICAL = 15

/**
 * Decides whether [HabitsApplication.onTrimMemory] should drop cached figures for [level] (04 §9).
 *
 * Ignores `RUNNING_MODERATE` (5) and `UI_HIDDEN` (20) so routine app switches keep figures warm,
 * and trims on `RUNNING_LOW` (10), `RUNNING_CRITICAL` (15), `BACKGROUND` (40), and higher.
 */
internal fun shouldTrimMemory(level: Int): Boolean = level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
    level == TRIM_LEVEL_RUNNING_LOW ||
    level == TRIM_LEVEL_RUNNING_CRITICAL

/** Android reads its profile, wakes the file picker or checks whether to restore the keyboard. */
internal fun isSystemRead(frame: StackTraceElement): Boolean = when (frame.className) {
    "android.app.ActivityThread" -> frame.methodName == "getProfileSizeOfApp"
    "com.android.server.am.FreecessController" -> frame.methodName == "getAllRunningPackagePids"
    "com.android.server.wm.TaskSnapshotLoader" -> frame.methodName == "loadTask"
    else -> false
}

/**
 * Process entry point owning the single [AppGraph] instance (02 §5.4, 04 §9).
 */
class HabitsApplication :
    Application(),
    ReminderDependencies {

    private val isDebuggable: Boolean
        get() = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    val graph: AppGraph by lazy {
        val dbFile = File(File(applicationInfo.dataDir, DB_DIR_NAME), DB_FILE_NAME)
        val activityManager = getSystemService(ActivityManager::class.java)
        val memoryClassMb = activityManager?.memoryClass ?: DEFAULT_MEMORY_CLASS_MB
        AppGraph(
            context = this,
            dbFile = dbFile,
            freeBytes = { availableStorageBytes(dbFile) },
            memoryClassMb = memoryClassMb,
            // `cacheDir/import/`, named without asking Android for the folder on the main thread.
            importDir = File(applicationInfo.dataDir, IMPORT_DIR),
            clientName = "android/${packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()}",
            // A server on the PC, for the debug build only. The network security config says the same.
            allowPlainHttp = isDebuggable,
        )
    }

    override val reminders: Reminders
        get() = graph.reminders

    override fun onCreate() {
        super.onCreate()
        // Before StrictMode, because it looks at the disk on this thread, and before anything of the graph.
        OldAppCleanup(
            dataDir = File(applicationInfo.dataDir),
            clearUserData = { getSystemService(ActivityManager::class.java)?.clearApplicationUserData() == true },
            waitForTheEnd = { SystemClock.sleep(LONGEST_CLEARING_MS) },
        ).run()
        if (isDebuggable) {
            enableStrictMode()
        }
        graph.store.open()
    }

    private fun enableStrictMode() {
        val threadPolicy = StrictMode.ThreadPolicy.Builder()
            .detectAll()
            .penaltyLog()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            threadPolicy.penaltyListener(mainExecutor) { violation ->
                val frames = violation.stackTrace
                val isAppFrame = frames.any { it.className.startsWith(APP_PACKAGE_PREFIX) }
                val isSamsungOemFrame = frames.any { frame ->
                    frame.className == SAMSUNG_IDS_CONTROLLER ||
                        frame.className.startsWith(SAMSUNG_OEM_PREFIX)
                }
                // Samsung checks the package from inside the system's own process whenever another
                // app's page is asked for, as for saving a backup. Its read comes back to this thread.
                val isSamsungPackageCheck = frames.any { it.className.startsWith(SAMSUNG_PACKAGE_CHECK) }
                val systemRead = violation is DiskReadViolation && frames.any { isSystemRead(it) }
                if (!isSamsungPackageCheck && (isAppFrame || !(isSamsungOemFrame || systemRead))) {
                    throw IllegalStateException("StrictMode ThreadPolicy violation", violation)
                }
            }
        } else {
            threadPolicy.penaltyDeath()
        }
        StrictMode.setThreadPolicy(threadPolicy.build())
        StrictMode.setVmPolicy(vmPolicy())
    }

    /** Ends the app at any finding but one: OkHttp doesn't label its connections for Android's traffic figures. */
    private fun vmPolicy(): StrictMode.VmPolicy {
        val policy = StrictMode.VmPolicy.Builder().detectAll().penaltyLog()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            policy.penaltyListener(mainExecutor) { violation ->
                if (violation !is UntaggedSocketViolation) {
                    throw IllegalStateException("StrictMode VmPolicy violation", violation)
                }
            }
        }
        return policy.build()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (shouldTrimMemory(level)) {
            graph.store.trimMemory()
        }
    }

    // Reason: onLowMemory is still invoked on older Android devices alongside onTrimMemory (04 §9).
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onLowMemory() {
        super.onLowMemory()
        graph.store.trimMemory()
    }

    private fun availableStorageBytes(dbFile: File): Long {
        val dir = existingAncestor(dbFile) ?: return 0L
        val storageManager = getSystemService(StorageManager::class.java)
        if (storageManager != null) {
            try {
                return storageManager.getAllocatableBytes(storageManager.getUuidForPath(dir))
            } catch (_: IOException) {
                // Fall back to StatFs when the storage volume UUID cannot be resolved.
            }
        }
        return try {
            StatFs(dir.path).availableBytes
        } catch (_: IllegalArgumentException) {
            0L
        }
    }

    private fun existingAncestor(file: File): File? {
        var dir = file.absoluteFile.parentFile
        while (dir != null && !dir.exists()) {
            dir = dir.parentFile
        }
        return dir
    }

    private companion object {
        const val APP_PACKAGE_PREFIX = "com.habitspen."
        const val SAMSUNG_IDS_CONTROLLER = "android.app.IdsController"
        const val SAMSUNG_OEM_PREFIX = "com.samsung."
        const val SAMSUNG_PACKAGE_CHECK = "com.android.server.asks."
        const val DB_DIR_NAME = "databases"
        const val IMPORT_DIR = "cache/import"
        const val DB_FILE_NAME = "habits.db"
        const val DEFAULT_MEMORY_CLASS_MB = 64
        const val LONGEST_CLEARING_MS = 3_000L
    }
}
