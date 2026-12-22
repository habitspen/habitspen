package com.habitspen.app

import android.app.Application
import android.os.StatFs
import android.os.StrictMode
import android.os.storage.StorageManager
import java.io.File
import java.io.IOException

/**
 * Process entry point owning the single [AppGraph] instance.
 */
class HabitsApplication : Application() {

    val graph: AppGraph by lazy {
        val dbFile = getDatabasePath(DB_FILE_NAME)
        AppGraph(
            dbFile = dbFile,
            freeBytes = { availableStorageBytes(dbFile) },
        )
    }

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectAll()
                    .penaltyLog()
                    .penaltyDeath()
                    .build(),
            )
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectAll()
                    .penaltyLog()
                    .penaltyDeath()
                    .build(),
            )
        }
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
        const val DB_FILE_NAME = "habits.db"
    }
}
