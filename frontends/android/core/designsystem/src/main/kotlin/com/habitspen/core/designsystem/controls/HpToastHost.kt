package com.habitspen.core.designsystem.controls

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import kotlinx.coroutines.delay

/** Standard toast display durations (`stage-b.md §5.2`). */
public enum class HpToastDuration(
    /** Milliseconds before auto-dismissal. */
    public val millis: Long,
) {
    /** Plain informational toast (4.5 s). */
    DEFAULT(4_500L),

    /** Toast offering an action button such as Undo (6 s). */
    WITH_ACTION(6_000L),

    /** Toast offering Undo for a cleared note (6.5 s). */
    CLEARED_NOTE_UNDO(6_500L),
}

/**
 * Single toast payload shown by [HpToastHost].
 */
@Immutable
public data class HpToastMessage(
    /** Monotonic identifier so repeated identical texts still reset the timer. */
    val id: Long,
    /** Plain-language message text. */
    val text: String,
    /** Optional action pill text (e.g. `"Undo"`). */
    val actionLabel: String? = null,
    /** Display duration in milliseconds. */
    val durationMs: Long = if (actionLabel != null) {
        HpToastDuration.WITH_ACTION.millis
    } else {
        HpToastDuration.DEFAULT.millis
    },
    /** Leading icon rendered in `colors.toastIcon`: the tick, or [HpUiIcons.INFO] for an error. */
    val icon: HpIconName = HpUiIcons.CHECK,
    /** Callback invoked when the action pill is tapped. */
    val onAction: (() -> Unit)? = null,
)

/**
 * Mutable host state for [HpToastHost]. Showing a new toast replaces any active toast immediately.
 */
@Stable
public class HpToastState {
    private var nextId by mutableLongStateOf(1L)

    private var isVisible by mutableStateOf(false)

    /** The toast shown last; it keeps its text while it fades out. */
    internal var latest: HpToastMessage? by mutableStateOf(null)
        private set

    /** Currently visible toast, or `null` when hidden. */
    public val current: HpToastMessage?
        get() = latest.takeIf { isVisible }

    /** Shows [text], replacing any visible toast immediately (`stage-b.md §5.2`). */
    public fun show(
        text: String,
        actionLabel: String? = null,
        duration: HpToastDuration = if (actionLabel != null) {
            HpToastDuration.WITH_ACTION
        } else {
            HpToastDuration.DEFAULT
        },
        icon: HpIconName = HpUiIcons.CHECK,
        onAction: (() -> Unit)? = null,
    ) {
        latest = HpToastMessage(
            id = nextId++,
            text = text,
            actionLabel = actionLabel,
            durationMs = duration.millis,
            icon = icon,
            onAction = onAction,
        )
        isVisible = true
    }

    /** Dismisses the currently visible toast if its id matches [id] (or unconditionally if null). */
    public fun dismiss(id: Long? = null) {
        if (id == null || current?.id == id) isVisible = false
    }
}

/** Remembers a scoped [HpToastState]. */
@Composable
public fun rememberHpToastState(): HpToastState = remember { HpToastState() }

private val BOTTOM_BAR_CLEARANCE: Dp = 68.dp + 12.dp + 14.dp
private val NO_BAR_BOTTOM_MARGIN: Dp = 24.dp
private val SIDE_MARGIN: Dp = 20.dp
private val CARD_RADIUS: Dp = 16.dp
private val SHADOW_BLUR = 14.dp
private val SHADOW_DROP = 6.dp
private val ACTION_HEIGHT: Dp = 36.dp
private const val ICON_STROKE = 2.3f

/**
 * Floating black toast host (`showHpToast`, stage-b.md §5.2):
 * - `#0A0A0A` card sitting 14 dp above the bottom bar (when [hasBottomBar]) or 24 dp above the
 *   bottom edge.
 * - Polite live region for TalkBack with an accessible action pill.
 */
@Composable
public fun HpToastHost(state: HpToastState, hasBottomBar: Boolean, modifier: Modifier = Modifier) {
    val message = state.current
    val motion = HpTheme.motion
    LaunchedEffect(message?.id) {
        val active = message ?: return@LaunchedEffect
        delay(active.durationMs)
        state.dismiss(active.id)
    }

    val bottomPadding = if (hasBottomBar) BOTTOM_BAR_CLEARANCE else NO_BAR_BOTTOM_MARGIN
    Box(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .hpSideInsets()
            .padding(start = SIDE_MARGIN, end = SIDE_MARGIN, bottom = bottomPadding),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = message != null,
            enter = fadeIn(animationSpec = motion.fade()) +
                slideInVertically(animationSpec = motion.slide(), initialOffsetY = { it / 2 }),
            exit = fadeOut(animationSpec = motion.fade()),
        ) {
            val active = state.latest ?: return@AnimatedVisibility
            ToastCard(
                message = active,
                onActionClick = {
                    if (state.current?.id == active.id) {
                        state.dismiss(active.id)
                        active.onAction?.invoke()
                    }
                },
            )
        }
    }
}

@Composable
private fun ToastCard(message: HpToastMessage, onActionClick: () -> Unit) {
    val colors = HpTheme.colors
    val hasAction = message.actionLabel != null
    val shape = RoundedCornerShape(CARD_RADIUS)
    val borderMod = if (colors.isDark) {
        Modifier.border(width = 1.dp, color = HpColors.ToastDarkBorder, shape = shape)
    } else {
        Modifier
    }
    Row(
        modifier = Modifier
            .widthIn(max = 440.dp)
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
            // Today's app raises its toast by 10, and Flutter's shadow is darker than Android's own.
            .dropShadow(shape) {
                radius = SHADOW_BLUR.toPx()
                offset = Offset(x = 0f, y = SHADOW_DROP.toPx())
                color = HpColors.RaisedShadow
            }
            .background(color = HpColors.ToastBackground, shape = shape)
            .then(borderMod)
            .padding(
                start = 18.dp,
                end = if (hasAction) 10.dp else 18.dp,
                top = if (hasAction) 4.dp else 12.dp,
                bottom = if (hasAction) 4.dp else 12.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HpIcon(
            icon = message.icon,
            size = 17.dp,
            tint = colors.toastIcon,
            accent = colors.toastIcon,
            strokeWidth = ICON_STROKE,
        )
        BasicText(
            text = message.text,
            style = HpType.body(
                weight = FontWeight.SemiBold,
                color = HpColors.ToastText,
                letterSpacingSp = 0f,
                lineHeightMultiple = null,
            ),
            modifier = Modifier.weight(1f),
        )
        message.actionLabel?.let { ToastAction(label = it, onClick = onActionClick) }
    }
}

@Composable
private fun ToastAction(label: String, onClick: () -> Unit) {
    // The touch area is higher than the pill, so the two are two boxes.
    Box(modifier = Modifier.hpPress(onClick = onClick, minTapSize = 48.dp), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .height(ACTION_HEIGHT)
                .background(color = HpColors.ToastActionBackground, shape = RoundedCornerShape(HpRadii.FULL))
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = label,
                style = HpType.body(
                    weight = FontWeight.Bold,
                    color = HpTheme.colors.toastAction,
                    letterSpacingSp = 0f,
                    lineHeightMultiple = null,
                ),
            )
        }
    }
}
