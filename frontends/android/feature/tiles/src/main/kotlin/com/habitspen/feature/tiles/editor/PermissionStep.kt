package com.habitspen.feature.tiles.editor

import android.Manifest
import android.annotation.SuppressLint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect

/** Where Android's question about notifications stands; the editor closes after its answer. */
internal enum class PermissionStep {
    /** To be asked now. */
    WANTED,

    /** On the screen, so a turned phone doesn't ask twice. */
    SHOWN,
}

/** Asks Android once [step] says so. The answer comes even if the phone was turned meanwhile. */
// Reason: only WANTED asks, which comes from `Reminders.shouldAsk`: never before Android 13.
@SuppressLint("InlinedApi")
@Composable
internal fun AskPermission(step: PermissionStep?, onShown: () -> Unit, onAnswered: (Boolean) -> Unit) {
    val question = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), onAnswered)
    if (step == PermissionStep.WANTED) {
        LaunchedEffect(Unit) {
            question.launch(Manifest.permission.POST_NOTIFICATIONS)
            onShown()
        }
    }
}
