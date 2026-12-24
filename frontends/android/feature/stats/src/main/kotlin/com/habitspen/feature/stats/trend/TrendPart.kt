package com.habitspen.feature.stats.trend

import androidx.compose.runtime.staticCompositionLocalOf

/** The parts of the trend card that can be composed, by name. */
internal enum class TrendPart { CARD, CHART, SPEECH, LEGEND }

/** Hears of every part of the trend card that is composed, for the test of a drag over the chart. */
internal val LocalTrendProbe = staticCompositionLocalOf<((TrendPart) -> Unit)?> { null }
