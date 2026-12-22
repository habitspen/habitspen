package com.habitspen.app

import android.app.Application
import android.os.StrictMode

/**
 * Process entry point owning the single [AppGraph] instance.
 */
class HabitsApplication : Application() {

    val graph: AppGraph by lazy { AppGraph() }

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
}
