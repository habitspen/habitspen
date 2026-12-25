package com.habitspen.feature.settings.notifications

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/** Opens Android's page for this app's notifications. */
internal fun openNotificationSettings(context: Context) {
    open(
        context,
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
    )
}

/** Opens Android's switch *Alarms & reminders* for this app. Before Android 12 there is none to switch. */
internal fun openOnTimeSettings(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    open(context, Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, addressOf(context)))
}

/** Opens [page], or the app's own page if the phone doesn't have it. */
private fun open(context: Context, page: Intent) {
    try {
        context.startActivity(page)
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, addressOf(context)))
    }
}

private fun addressOf(context: Context): Uri = Uri.fromParts("package", context.packageName, null)
