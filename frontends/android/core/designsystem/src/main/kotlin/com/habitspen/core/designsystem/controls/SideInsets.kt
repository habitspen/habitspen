package com.habitspen.core.designsystem.controls

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Keeps content clear of the camera and of Android's own buttons at the sides of a phone that is
 * turned sideways, like Flutter's `SafeArea`. Backgrounds and shades go behind it and fill the screen.
 */
@Composable
public fun Modifier.hpSideInsets(): Modifier {
    val taken = WindowInsets.navigationBars.union(WindowInsets.displayCutout)
    return windowInsetsPadding(taken.only(WindowInsetsSides.Horizontal))
}
