package com.habitspen.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import com.habitspen.core.model.weekdayMonthDay
import java.time.LocalDate

/**
 * Launcher activity for Habits Pen. Kept at com.habitspen.app.MainActivity (ADR 0001 rule 2).
 */
class MainActivity : ComponentActivity() {

    private val todayLabel = mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        refreshTodayLabel()
        setContent {
            TodayDateScreen(dateText = todayLabel.value)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshTodayLabel()
    }

    private fun refreshTodayLabel() {
        val clock = (application as HabitsApplication).graph.clock
        val today = LocalDate.now(clock)
        todayLabel.value = weekdayMonthDay(day = today, today = today)
    }
}

@Composable
private fun TodayDateScreen(dateText: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.White),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = dateText,
            style = TextStyle(color = Color.Black),
        )
    }
}
