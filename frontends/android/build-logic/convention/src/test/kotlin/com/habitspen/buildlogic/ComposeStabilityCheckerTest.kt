package com.habitspen.buildlogic

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import kotlin.test.Test

class ComposeStabilityCheckerTest {

    @Test
    fun `stable UiState and stable held type pass`() {
        val report = """
            stable class TrialHabitRow {
              stable val name: String
              <runtime stability> = Stable
            }
            stable class TrialUiState {
              stable val habits: List<TrialHabitRow>
              <runtime stability> = Stable
            }
        """.trimIndent()

        val violations = ComposeStabilityChecker.findViolations(ComposeStabilityChecker.parseReport(report))
        assertEquals(emptyList<String>(), violations)
    }

    @Test
    fun `unstable UiState fails`() {
        val report = """
            unstable class BadUiState {
              unstable val items: MutableList<String>
              <runtime stability> = Unstable
            }
        """.trimIndent()

        val violations = ComposeStabilityChecker.findViolations(ComposeStabilityChecker.parseReport(report))
        assertTrue(violations.any { it.contains("BadUiState") })
    }

    @Test
    fun `unstable type held by UiState fails`() {
        val report = """
            unstable class UnstableRow {
              unstable var count: Int
              <runtime stability> = Unstable
            }
            stable class TodayUiState {
              stable val row: UnstableRow
              <runtime stability> = Stable
            }
        """.trimIndent()

        val violations = ComposeStabilityChecker.findViolations(ComposeStabilityChecker.parseReport(report))
        assertTrue(violations.any { it.contains("UnstableRow") && it.contains("TodayUiState") })
    }
}
