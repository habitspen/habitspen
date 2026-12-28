package com.habitspen.core.designsystem.theme

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.habitspen.core.designsystem.R
import com.habitspen.core.model.trimWhiteSpace

/**
 * Bundled Habits Pen font families: Outfit for display headings & figures, Urbanist for UI & body
 * (stage-b.md §3).
 */
public object HpFonts {
    /** Display font family (`Outfit`, weights 300–600). */
    public val Outfit: FontFamily = FontFamily(
        Font(R.font.outfit_light, FontWeight.Light),
        Font(R.font.outfit_regular, FontWeight.Normal),
        Font(R.font.outfit_medium, FontWeight.Medium),
        Font(R.font.outfit_semibold, FontWeight.SemiBold),
    )

    /** Body and UI font family (`Urbanist`, weights 400–700, never 800). */
    public val Urbanist: FontFamily = FontFamily(
        Font(R.font.urbanist_regular, FontWeight.Normal),
        Font(R.font.urbanist_medium, FontWeight.Medium),
        Font(R.font.urbanist_semibold, FontWeight.SemiBold),
        Font(R.font.urbanist_bold, FontWeight.Bold),
    )
}

/**
 * Typography builders mirroring Flutter `HpType` in `hp_theme.dart`: enforces the 14 sp floor,
 * caps weight at Bold (700), applies tabular figures in Outfit, and disables Android font padding
 * so baselines match Flutter (stage-b.md §3).
 */
public object HpType {

    private const val MIN_FONT_SP = 14f
    private const val MAX_WEIGHT = 700

    /**
     * The line height today's app inherits from Material where its own style names none, so it is what
     * a style has here too. Pass null where today's app replaces that default or paints the text.
     * It counts in the letters' own size, so text that shrinks to fit keeps its proportions.
     */
    public const val INHERITED_LINE: Float = 1.43f

    /** The same for a text field, whose default in today's app's toolkit is roomier. */
    public const val FIELD_LINE: Float = 1.5f

    /**
     * Today's app inherits Material's 0.25 wherever its own style names no spacing.
     * The segmented control and the toast replace that default, so they pass 0.
     */
    private const val INHERITED_SPACING = 0.25f

    /** The spacing today's app's text fields have where their own style names none: its toolkit's. */
    public const val FIELD_SPACING: Float = 0.5f

    private val platformStyle: PlatformTextStyle = PlatformTextStyle(includeFontPadding = false)

    /** Text stands in the middle of its line, as Material's own text styles ask for in Flutter. */
    private val roomyLine: LineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.None,
    )

    /** A line lower than the font's own height is really that low, as in Flutter. */
    private val tightLine: LineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.Both,
        mode = LineHeightStyle.Mode.Tight,
    )

    /** Today's app spaces letters the same at every text size of the phone; `sp` alone would grow with it. */
    @Composable
    @ReadOnlyComposable
    private fun unscaled(spacing: Float): TextUnit = (spacing / LocalDensity.current.fontScale).sp

    /**
     * A text size of [size] that grows with the phone's text setting as in today's app. Before
     * Android 14 every size grows by the same share; the toolkit would grow large sizes less there.
     * From Android 14 on both follow Android's own curve.
     */
    @Composable
    @ReadOnlyComposable
    public fun sp(size: Float): TextUnit {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return size.sp
        return with(LocalDensity.current) { (size * fontScale).dp.toSp() }
    }

    /** The heights of the two fonts' own lines, as multiples of the size. */
    private const val OUTFIT_LINE = 1.26f
    private const val URBANIST_LINE = 1.2f

    private fun lineStyle(multiple: Float?, own: Float): LineHeightStyle =
        if (multiple != null && multiple < own) tightLine else roomyLine

    /** Display style in [HpFonts.Outfit] with tabular numerals (`tnum`). */
    @Composable
    @ReadOnlyComposable
    public fun display(
        sizeSp: Float,
        weight: FontWeight = FontWeight.SemiBold,
        color: Color = Color.Unspecified,
        letterSpacingSp: Float = INHERITED_SPACING,
        lineHeightMultiple: Float? = INHERITED_LINE,
        textAlign: TextAlign = TextAlign.Unspecified,
    ): TextStyle {
        val clampedSize = sizeSp.coerceAtLeast(MIN_FONT_SP)
        val clampedWeight = if (weight.weight > MAX_WEIGHT) FontWeight.Bold else weight
        return TextStyle(
            fontFamily = HpFonts.Outfit,
            fontSize = sp(clampedSize),
            fontWeight = clampedWeight,
            color = color,
            letterSpacing = unscaled(letterSpacingSp),
            lineHeight = lineHeightMultiple?.em ?: TextUnit.Unspecified,
            fontFeatureSettings = "tnum",
            textAlign = textAlign,
            textMotion = TextMotion.Animated,
            platformStyle = platformStyle,
            lineHeightStyle = lineStyle(multiple = lineHeightMultiple, own = OUTFIT_LINE),
        )
    }

    /** Body and UI style in [HpFonts.Urbanist] (weight capped at 700). */
    @Composable
    @ReadOnlyComposable
    public fun body(
        sizeSp: Float = 15f,
        weight: FontWeight = FontWeight.Medium,
        color: Color = Color.Unspecified,
        letterSpacingSp: Float = INHERITED_SPACING,
        lineHeightMultiple: Float? = INHERITED_LINE,
        tabular: Boolean = false,
        textAlign: TextAlign = TextAlign.Unspecified,
    ): TextStyle {
        val clampedSize = sizeSp.coerceAtLeast(MIN_FONT_SP)
        val clampedWeight = if (weight.weight > MAX_WEIGHT) FontWeight.Bold else weight
        return TextStyle(
            fontFamily = HpFonts.Urbanist,
            fontSize = sp(clampedSize),
            fontWeight = clampedWeight,
            color = color,
            letterSpacing = unscaled(letterSpacingSp),
            lineHeight = lineHeightMultiple?.em ?: TextUnit.Unspecified,
            fontFeatureSettings = if (tabular) "tnum" else null,
            textAlign = textAlign,
            textMotion = TextMotion.Animated,
            platformStyle = platformStyle,
            lineHeightStyle = lineStyle(multiple = lineHeightMultiple, own = URBANIST_LINE),
        )
    }

    /** Section or dialog heading in [HpFonts.Outfit]. */
    @Composable
    @ReadOnlyComposable
    public fun heading(
        sizeSp: Float = 20f,
        color: Color = Color.Unspecified,
        letterSpacingSp: Float = INHERITED_SPACING,
    ): TextStyle = display(sizeSp = sizeSp, color = color, letterSpacingSp = letterSpacingSp)

    /** Tabular numeric figure in [HpFonts.Outfit]. */
    @Composable
    @ReadOnlyComposable
    public fun numeric(sizeSp: Float = 18f, color: Color = Color.Unspecified): TextStyle =
        display(sizeSp = sizeSp, weight = FontWeight.SemiBold, color = color)

    /** Interactive label in [HpFonts.Urbanist] SemiBold. */
    @Composable
    @ReadOnlyComposable
    public fun label(sizeSp: Float = 15f, color: Color = Color.Unspecified): TextStyle =
        body(sizeSp = sizeSp, weight = FontWeight.SemiBold, color = color)

    /** Supporting caption in [HpFonts.Urbanist] (enforces 14 sp floor). */
    @Composable
    @ReadOnlyComposable
    public fun caption(sizeSp: Float = 14f, color: Color = Color.Unspecified): TextStyle =
        body(sizeSp = sizeSp, weight = FontWeight.Medium, color = color)
}

/**
 * Leading title body and trailing accent punctuation mark returned by [splitTrailingStop].
 */
public data class TrailingStopParts(
    /** Title text before the trailing punctuation mark. */
    val text: String,
    /** Trailing punctuation mark (`.`, `?`, `!`, or `…`). */
    val stop: String,
)

/**
 * Splits trailing punctuation (`.`, `?`, `!`, `…`) so adding the accent full stop never doubles
 * punctuation (`hpSplitTrailingStop` in `hp_theme.dart`).
 */
public fun splitTrailingStop(title: String): TrailingStopParts {
    val trimmed = title.trimWhiteSpace()
    if (trimmed.isEmpty()) return TrailingStopParts(text = "", stop = ".")
    val last = trimmed[trimmed.length - 1]
    return if (last == '.' || last == '?' || last == '!' || last == '…') {
        TrailingStopParts(
            text = trimmed.substring(startIndex = 0, endIndex = trimmed.length - 1),
            stop = last.toString(),
        )
    } else {
        TrailingStopParts(text = trimmed, stop = ".")
    }
}

/**
 * Large Outfit page heading whose trailing punctuation mark (`.`, `?`, `!`, `…`, or added `.`) is
 * painted in the active accent colour (`HpPageTitle` in `hp_theme.dart`, stage-b.md §3).
 */
@Composable
public fun HpPageTitle(
    title: String,
    modifier: Modifier = Modifier,
    fontSizeSp: Float = 40f,
    letterSpacingSp: Float = -0.8f,
    maxLines: Int = Int.MAX_VALUE,
    textAlign: TextAlign = TextAlign.Start,
) {
    val colors = HpTheme.colors
    val parts = splitTrailingStop(title)
    val annotated = buildAnnotatedString {
        append(parts.text)
        withStyle(SpanStyle(color = colors.accent)) {
            append(parts.stop)
        }
    }
    BasicText(
        text = annotated,
        modifier = modifier,
        style = HpType.display(
            sizeSp = fontSizeSp,
            weight = FontWeight.SemiBold,
            color = colors.ink,
            letterSpacingSp = letterSpacingSp,
            lineHeightMultiple = 1.04f,
            textAlign = textAlign,
        ).forName(title),
        maxLines = maxLines,
        overflow = if (maxLines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis,
    )
}

/**
 * Top header row shared by all five tabs (`HpTabHeader` in `hp_theme.dart`): keeps a 56 dp
 * minimum title row height so tab titles never jump horizontally or vertically between tabs.
 */
@Composable
public fun HpTabHeader(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
    subtitle: (@Composable () -> Unit)? = null,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = HpSpace.TAB_TITLE_ROW_HEIGHT),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                title()
            }
            trailing()
        }
        if (subtitle != null) {
            subtitle()
        }
    }
}
