package com.habitspen.core.reminders

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** An alarm's time has come (stage-d-reminders.md §3.5). It needs neither the store nor the database. */
public class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val notice = ringNoticeOf(intent) ?: return
        val pending = goAsync()
        remindersOf(context).ring(notice, done = pending::finish)
    }
}

/** Restart, app update, a new clock or zone, and the permission for exact times (§3.6). */
public class SystemChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in CHANGES) return
        val pending = goAsync()
        remindersOf(context).setAnew(
            afterUpdate = intent.action == Intent.ACTION_MY_PACKAGE_REPLACED,
            done = pending::finish,
        )
    }

    // Reason: before Android 12 nobody sends this one; it is only compared as text.
    @SuppressLint("InlinedApi")
    private companion object {
        val CHANGES = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON",
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
        )
    }
}

private fun remindersOf(context: Context): Reminders = (context.applicationContext as ReminderDependencies).reminders
