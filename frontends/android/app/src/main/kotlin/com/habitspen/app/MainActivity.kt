package com.habitspen.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.habitspen.core.domain.scoring.HabitLog
import com.habitspen.core.domain.scoring.dayView
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.model.weekdayMonthDay
import java.time.LocalDate

private const val SAMPLE_HABIT_COUNT = 4
private const val SAMPLE_DONE_COUNT = 3
private const val SAMPLE_COMPLETE_VALUE = 100
private const val LINE_SPACING_DP = 8

/**
 * Launcher activity for Habits Pen. Kept at com.habitspen.app.MainActivity (ADR 0001 rule 2).
 */
class MainActivity : ComponentActivity() {

    private val todayLabel = mutableStateOf("")
    private val scoreLabel = mutableStateOf("")
    private val savedHabitsLabel = mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        refreshLabels()
        val graph = (application as HabitsApplication).graph
        setContent {
            LaunchedEffect(graph) {
                val count = graph.savedHabitCount()
                savedHabitsLabel.value = if (count >= 0) "Habits saved: $count" else "Habits saved: error"
            }
            StageAPreviewScreen(
                dateText = todayLabel.value,
                scoreText = scoreLabel.value,
                savedHabitsText = savedHabitsLabel.value,
            )
        }
    }

    override fun onResume() {
        super.onResume()
        refreshLabels()
    }

    private fun refreshLabels() {
        val clock = (application as HabitsApplication).graph.clock
        val today = LocalDate.now(clock)
        todayLabel.value = weekdayMonthDay(day = today, today = today)
        scoreLabel.value = computeSampleScoreLine(today)
    }

    private fun computeSampleScoreLine(today: LocalDate): String {
        val habits = List(SAMPLE_HABIT_COUNT) { index ->
            Habit(
                id = HabitId("sample-$index"),
                name = "Habit ${index + 1}",
                kind = HabitKind.CHECK,
                startDate = today,
                schedule = listOf(ScheduleSegment(today, WeekdayMask.EVERY_DAY)),
            )
        }
        val logs = habits.take(SAMPLE_DONE_COUNT).associate { habit ->
            habit.id to HabitLog.of(mapOf(today to SAMPLE_COMPLETE_VALUE))
        }
        val totals = dayView(
            day = today,
            habits = habits,
            logs = logs,
            withNote = emptySet(),
        ).totals
        val score = checkNotNull(totals.score) { "Sample habits always produce a daily score" }
        return "${totals.complete} of ${totals.due} habits done: $score"
    }
}

@Composable
private fun StageAPreviewScreen(
    dateText: String,
    scoreText: String,
    savedHabitsText: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.White),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(LINE_SPACING_DP.dp),
        ) {
            BasicText(
                text = dateText,
                style = TextStyle(color = Color.Black),
            )
            BasicText(
                text = scoreText,
                style = TextStyle(color = Color.Black),
            )
            if (savedHabitsText.isNotEmpty()) {
                BasicText(
                    text = savedHabitsText,
                    style = TextStyle(color = Color.Black),
                )
            }
        }
    }
}
