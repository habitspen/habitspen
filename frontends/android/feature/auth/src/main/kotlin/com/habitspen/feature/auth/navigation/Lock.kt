package com.habitspen.feature.auth.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.habitspen.core.security.LockProblem
import com.habitspen.feature.auth.lock.LockPage

/**
 * The page that covers a locked app. [problem] says why the last try didn't work; while
 * [isAsking], Android's question is open and the button waits.
 */
@Composable
public fun LockScreen(problem: LockProblem?, isAsking: Boolean, onUnlock: () -> Unit, modifier: Modifier = Modifier) {
    LockPage(problem = problem, isAsking = isAsking, onUnlock = onUnlock, modifier = modifier)
}
