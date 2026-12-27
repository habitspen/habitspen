package com.habitspen.feature.settings.page

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.designsystem.theme.hpRaised
import com.habitspen.core.designsystem.theme.hpSurface
import com.habitspen.core.designsystem.theme.hpTopHighlight
import com.habitspen.core.ui.ScaleDown
import com.habitspen.feature.settings.R

internal val CARD_RADIUS = 24.dp
private val BUTTON_HEIGHT = 48.dp
private const val DISABLED = 0.45f
private const val DANGER_EDGE = 0.45f

/** The surface of a card on a Settings page. */
internal fun Modifier.settingsCard(colors: HpColors): Modifier =
    hpSurface(colors, CARD_RADIUS, colors.card).hpInsideEdge()

/**
 * One row's part of a card that is as long as a list: only the first is round above, only the last
 * round below. Each draws the whole card's edge past its own bounds, which are cut.
 */
internal fun Modifier.cardSlice(colors: HpColors, isFirst: Boolean, isLast: Boolean): Modifier =
    clipToBounds().drawWithCache {
        val beyond = CARD_RADIUS.toPx()
        val line = 1.dp.toPx()
        val top = if (isFirst) 0f else -beyond
        val bottom = if (isLast) size.height else size.height + beyond
        val fillSize = Size(width = size.width, height = bottom - top)
        val edgeSize = Size(width = size.width - line, height = fillSize.height - line)
        onDrawBehind {
            drawRoundRect(
                color = colors.card,
                topLeft = Offset(x = 0f, y = top),
                size = fillSize,
                cornerRadius = CornerRadius(beyond),
            )
            drawRoundRect(
                color = colors.hairBorder,
                topLeft = Offset(x = line / 2f, y = top + line / 2f),
                size = edgeSize,
                cornerRadius = CornerRadius(beyond - line / 2f),
                style = Stroke(line),
            )
        }
    }.then(if (isFirst) Modifier.hpTopHighlight(colors.hairTopHighlight, CARD_RADIUS) else Modifier)
        .padding(start = 1.dp, top = if (isFirst) 1.dp else 0.dp, end = 1.dp, bottom = if (isLast) 1.dp else 0.dp)

// The plan's "large text": 14 sp drawn as 20 dp or more.
private const val LARGE_PROBE_SP = 14
private val LARGE_FROM = 20.dp

/** True when the phone's text is large enough that things side by side move under each other. */
@Composable
internal fun isLargeText(): Boolean = with(LocalDensity.current) { LARGE_PROBE_SP.sp.toDp() >= LARGE_FROM }

/** A heading, a line under it, and what belongs to it (`_SettingsSection`). */
@Composable
internal fun SettingsSection(
    title: String,
    description: String?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = HpTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        SectionHeading(title)
        if (description != null) {
            BasicText(
                text = description,
                style = HpType.body(sizeSp = 14f, color = colors.muted, lineHeightMultiple = 1.45f),
                modifier = Modifier.padding(top = 5.dp),
            )
        }
        Column(modifier = Modifier.fillMaxWidth().padding(top = HpSpace.M), content = content)
    }
}

/** The heading of a part of a page. */
@Composable
internal fun SectionHeading(title: String, modifier: Modifier = Modifier) {
    BasicText(
        text = title,
        modifier = modifier.semantics { heading() },
        style = HpType.display(sizeSp = 20f, color = HpTheme.colors.ink, letterSpacingSp = -0.2f),
    )
}

/** A card with a bold line, a quiet one and, under them, what can be done. */
@Composable
internal fun SettingsCard(
    title: String,
    line: String?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = HpTheme.colors
    Column(modifier = modifier.fillMaxWidth().settingsCard(colors).padding(HpSpace.L)) {
        BasicText(text = title, style = HpType.body(sizeSp = 16f, weight = FontWeight.Bold, color = colors.ink))
        if (line != null) {
            BasicText(
                text = line,
                style = HpType.body(sizeSp = 14f, color = colors.muted, lineHeightMultiple = 1.4f),
                modifier = Modifier.padding(top = HpSpace.XS),
            )
        }
        Column(modifier = Modifier.fillMaxWidth().padding(top = 14.dp), content = content)
    }
}

/** A note with an icon that explains why something isn't on the page (`_InfoNote`). */
@Composable
internal fun InfoNote(icon: HpIconName, text: String, modifier: Modifier = Modifier) {
    InfoNote(icon = icon, text = AnnotatedString(text), modifier = modifier)
}

/** The same note with a word of it drawn another way. */
@Composable
internal fun InfoNote(icon: HpIconName, text: AnnotatedString, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    Row(
        modifier = modifier.fillMaxWidth().settingsCard(colors).padding(HpSpace.L),
        horizontalArrangement = Arrangement.spacedBy(HpSpace.M),
    ) {
        HpIcon(icon = icon, size = 20.dp, tint = colors.muted, modifier = Modifier.padding(top = 1.dp))
        BasicText(text = text, style = HpType.body(color = colors.muted, lineHeightMultiple = 1.45f))
    }
}

/** The outlined pill the data page is made of, as wide as its words (`_OutlinePillButton`). */
@Composable
internal fun OutlinePill(
    label: String,
    icon: HpIconName?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructive: Boolean = false,
) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(CARD_RADIUS)
    val ink = if (destructive) colors.destructive else colors.ink
    val edge = if (destructive) colors.destructive.copy(alpha = DANGER_EDGE) else colors.lineStrong
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else DISABLED)
            .hpPress(onClick = onClick, enabled = enabled, pressedScale = 0.96f)
            // Raised in colour and lit on top, but it casts no shadow and has this edge alone.
            .background(color = colors.raised, shape = shape)
            .border(width = 1.5.dp, color = edge, shape = shape)
            .hpTopHighlight(color = colors.raisedTopHighlight, cornerRadius = CARD_RADIUS)
            .heightIn(min = BUTTON_HEIGHT)
            .hpInsideEdge(1.5.dp)
            .padding(horizontal = 18.dp, vertical = HpSpace.S),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
    ) {
        if (icon != null) HpIcon(icon = icon, size = 18.dp, tint = ink)
        BasicText(
            text = label,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = HpType.body(weight = FontWeight.Bold, color = ink),
        )
    }
}

/** The quiet pill for what a page lets a person do, as wide as its words (`_TonalPillButton`). */
@Composable
internal fun TonalPill(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = HpTheme.colors
    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else DISABLED)
            .hpPress(onClick = onClick, enabled = enabled, pressedScale = 0.96f)
            .hpRaised(colors, CARD_RADIUS)
            .heightIn(min = BUTTON_HEIGHT)
            .hpInsideEdge()
            .padding(horizontal = 18.dp, vertical = HpSpace.S),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = HpType.body(
                weight = FontWeight.Bold,
                color = colors.onSurfaceStrong,
                textAlign = TextAlign.Center,
            ),
        )
    }
}

/** **Log in** and **Create account**, side by side as everywhere a guest meets them (GU-06). */
@Composable
internal fun GuestButtons(
    onLogIn: () -> Unit,
    onCreateAccount: () -> Unit,
    pendingEmail: String?,
    modifier: Modifier = Modifier,
) {
    if (pendingEmail != null) {
        GuestButton(
            label = stringResource(R.string.settings_guest_finish),
            isReversed = true,
            onClick = onLogIn,
            modifier = modifier.fillMaxWidth(),
        )
        return
    }
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        GuestButton(
            label = stringResource(R.string.settings_log_in),
            isReversed = false,
            onClick = onLogIn,
            modifier = Modifier.weight(weight = 2f),
        )
        GuestButton(
            label = stringResource(R.string.settings_create_account),
            isReversed = true,
            onClick = onCreateAccount,
            modifier = Modifier.weight(weight = 3f),
        )
    }
}

@Composable
private fun GuestButton(label: String, isReversed: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(CARD_RADIUS)
    val surface = if (isReversed) {
        val filled = Modifier.background(color = colors.reverse, shape = shape)
        if (colors.isGlass) filled.border(width = 1.dp, color = colors.raisedBorder, shape = shape) else filled
    } else {
        Modifier
            .background(color = colors.raised, shape = shape)
            .border(width = 1.5.dp, color = colors.lineStrong, shape = shape)
    }
    Box(
        modifier = modifier
            .hpPress(onClick = onClick, pressedScale = 0.96f)
            .then(surface)
            .heightIn(min = BUTTON_HEIGHT)
            .hpInsideEdge(1.5.dp)
            .padding(horizontal = HpSpace.M, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        ScaleDown {
            BasicText(
                text = label,
                maxLines = 1,
                style = HpType.body(
                    weight = FontWeight.Bold,
                    color = if (isReversed) colors.reverseInk else colors.ink,
                ),
            )
        }
    }
}
