package com.habitspen.core.designsystem.motion

import android.view.HapticFeedbackConstants
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/**
 * The three haptic tick strengths matching Flutter's `HapticFeedback.lightImpact`,
 * `mediumImpact`, and `heavyImpact` on Android (stage-b.md §6.1, SH-02).
 */
public enum class HapticTick(
    /** Android [HapticFeedbackConstants] value performed on the window view. */
    internal val viewConstant: Int,
) {
    /** Light tick (`VIRTUAL_KEY`): tab switches, minor toggles. */
    LIGHT(HapticFeedbackConstants.VIRTUAL_KEY),

    /** Medium tick (`KEYBOARD_TAP`): habit ticks, selections. */
    MEDIUM(HapticFeedbackConstants.KEYBOARD_TAP),

    /** Heavy tick (`CONTEXT_CLICK`): long-press, drag pickup, destructive confirmation. */
    HEAVY(HapticFeedbackConstants.CONTEXT_CLICK),
}

/**
 * Single haptic dispatcher obeying the user's Vibrate on ticks setting (02b §4 HP10, stage-b.md §6.1).
 */
@Immutable
public class HpHaptics(
    /** Whether haptics are enabled in Appearance settings. */
    public val enabled: Boolean,
    private val onPerform: (HapticTick) -> Unit,
) {
    /** Performs [kind] when [enabled] is true; does nothing when disabled. */
    public fun tick(kind: HapticTick) {
        if (enabled) {
            onPerform(kind)
        }
    }

    /** Performs a [HapticTick.LIGHT] tick when enabled. */
    public fun light() {
        tick(HapticTick.LIGHT)
    }

    /** Performs a [HapticTick.MEDIUM] tick when enabled. */
    public fun medium() {
        tick(HapticTick.MEDIUM)
    }

    /** Performs a [HapticTick.HEAVY] tick when enabled. */
    public fun heavy() {
        tick(HapticTick.HEAVY)
    }
}

/**
 * Remembers an [HpHaptics] bound to the current Compose [LocalView].
 */
@Composable
public fun rememberHpHaptics(enabled: Boolean): HpHaptics {
    val view = LocalView.current
    return remember(enabled, view) {
        HpHaptics(enabled = enabled) { tick ->
            view.performHapticFeedback(tick.viewConstant)
        }
    }
}
