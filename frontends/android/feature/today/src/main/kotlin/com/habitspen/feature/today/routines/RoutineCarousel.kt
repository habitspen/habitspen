package com.habitspen.feature.today.routines

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.LocalHpTabSwipe
import com.habitspen.core.designsystem.controls.detectHpSlide
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.RoutineId
import com.habitspen.feature.today.TodayRoutines
import kotlinx.coroutines.CoroutineScope
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/** How much of the width one card takes. */
private const val CARD_SHARE = 0.82f
private const val SIDE_SMALLER = 0.04f
private const val SIDE_FAINTER = 0.28f
private val LEAST_HEIGHT = 172.dp

/** The open cards come after the day, the middle card and whether it was picked. */
private const val OPEN_FROM = 3

/** A flick faster than this turns a card. */
private val FLING = 50.dp

/** What the Routine cards can do. */
internal class CarouselActions(val onTick: (HabitId) -> Unit, val onEdit: (RoutineId) -> Unit)

/**
 * The day's Routines as cards that slide sideways (`TodayRoutineCarousel`): the middle one in full,
 * its neighbours smaller and fainter. The row is as tall as the middle card.
 */
@Composable
internal fun RoutineCarousel(
    routines: TodayRoutines,
    day: LocalDate,
    isFuture: Boolean,
    actions: CarouselActions,
    modifier: Modifier = Modifier,
) {
    val motion by rememberUpdatedState(HpTheme.motion)
    val haptics = HpTheme.haptics
    val scope = rememberCoroutineScope()
    val state = rememberCarousel(routines = routines, day = day, scope = scope)
    val carousel = remember(state, routines, day) { state.apply { follow(routines = routines, shownDay = day) } }
    val goTo = { card: Int -> if (carousel.goTo(card, motion)) haptics.light() }
    Column(modifier = modifier) {
        CardRow(
            carousel = carousel,
            routines = routines,
            motion = { motion },
        ) { index ->
            val card = routines.cards[index]
            val isActive = index == carousel.active
            RoutineCardView(
                card = card,
                isActive = isActive,
                isOpen = card.id in carousel.openIds && card.rows.isNotEmpty(),
                isFuture = isFuture,
                actions = actions,
                onToggle = {
                    if (index != carousel.active) {
                        goTo(index)
                    } else if (card.rows.isNotEmpty()) {
                        haptics.light()
                        carousel.toggle(card.id)
                    }
                },
            )
        }
        if (routines.cards.size > 1) {
            CarouselControls(
                routines = routines,
                active = carousel.active.coerceAtMost(routines.cards.lastIndex),
                onGoTo = goTo,
                modifier = Modifier.padding(top = if (routines.current == null) 6.dp else 4.dp),
            )
        }
    }
}

/** The cards' state. A turned phone builds the screen anew; the middle card and the open ones stay. */
@Composable
private fun rememberCarousel(routines: TodayRoutines, day: LocalDate, scope: CoroutineScope): CarouselState =
    rememberSaveable(
        scope,
        saver = listSaver<CarouselState, String>(
            save = { state ->
                val kept = state.toKeep()
                listOf(kept.day.toString(), kept.active?.value.orEmpty(), kept.picked.toString()) +
                    kept.open.map { it.value }
            },
            restore = { saved ->
                val (keptDay, active, picked) = saved
                val kept = KeptCards(
                    day = LocalDate.parse(keptDay),
                    active = RoutineId(active),
                    open = saved.drop(OPEN_FROM).mapTo(HashSet()) { RoutineId(it) },
                    picked = picked.toBoolean(),
                )
                CarouselState(routines = routines, day = day, scope = scope, kept = kept)
            },
        ),
    ) { CarouselState(routines = routines, day = day, scope = scope) }

@Composable
private fun CardRow(
    carousel: CarouselState,
    routines: TodayRoutines,
    motion: () -> HpMotion,
    card: @Composable (index: Int) -> Unit,
) {
    val near by remember(carousel) {
        derivedStateOf { (floor(carousel.position).toInt() - 1)..(ceil(carousel.position).toInt() + 1) }
    }
    val fling = with(LocalDensity.current) { FLING.toPx() }
    val tabs = LocalHpTabSwipe.current
    Layout(
        content = {
            for (index in routines.cards.indices) {
                if (index !in near) continue
                key(routines.cards[index].id) {
                    val isActive = index == carousel.active
                    Box(
                        modifier = Modifier
                            .layoutId(index)
                            .padding(horizontal = 5.dp, vertical = 4.dp)
                            .then(if (isActive) Modifier else Modifier.clearAndSetSemantics {}),
                    ) { card(index) }
                }
            }
        },
        modifier = Modifier
            // A taller neighbour ends where the middle card does, instead of running over the dots.
            .clipToBounds()
            .pointerInput(carousel, fling, tabs) {
                val stride = { size.width * CARD_SHARE }
                val past = PastTheLastCard(tabs)
                detectHpSlide(
                    mayStart = carousel::mayDrag,
                    onStart = carousel::startDrag,
                    onDrag = {
                        val forCards = past.share(dxPx = it, roomPx = carousel.cardsAhead * stride())
                        carousel.dragBy(cards = -forCards / stride(), motion = motion())
                    },
                    onEnd = {
                        val speed = past.letGo(velocityPx = it)
                        carousel.endDrag(velocityPx = speed, flingPx = fling, stridePx = stride(), motion = motion())
                    },
                )
            },
    ) { measurables, constraints ->
        val stride = constraints.maxWidth * CARD_SHARE
        val fixed = Constraints.fixedWidth(stride.roundToInt())
        val cards = measurables.map { checkNotNull(it.layoutId) as Int to it.measure(fixed) }
        val middle = cards.firstOrNull { it.first == carousel.active }?.second?.height ?: 0
        val height = max(a = carousel.heightFor(middle), b = LEAST_HEIGHT.roundToPx())
        layout(width = constraints.maxWidth, height = height) {
            for ((index, placeable) in cards) {
                placeable.placeWithLayer(x = ((constraints.maxWidth - stride) / 2f).roundToInt(), y = 0) {
                    stand(away = index - carousel.position, stride = stride, isFull = motion().isFull)
                }
            }
        }
    }
}

/** A card [away] from the middle: to its side, smaller and fainter. */
private fun GraphicsLayerScope.stand(away: Float, stride: Float, isFull: Boolean) {
    val far = abs(away).coerceAtMost(1f)
    val share = if (isFull) {
        far
    } else if (far > 0.5f) {
        1f
    } else {
        0f
    }
    translationX = away * stride
    transformOrigin = TransformOrigin(pivotFractionX = 0.5f, pivotFractionY = 0f)
    scaleX = 1f - SIDE_SMALLER * share
    scaleY = scaleX
    alpha = 1f - SIDE_FAINTER * share
}
