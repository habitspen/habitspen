package com.habitspen.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/**
 * Runs [block] once for each new [number]: how the app asks a screen to do something. The last one
 * met is kept, so that coming back from a page doesn't do it again. Zero asks for nothing.
 */
@Composable
public fun OnNewNumber(number: Int, block: () -> Unit) {
    var met by rememberSaveable { mutableIntStateOf(0) }
    val latest by rememberUpdatedState(block)
    LaunchedEffect(number) {
        if (number <= met) return@LaunchedEffect
        met = number
        latest()
    }
}
