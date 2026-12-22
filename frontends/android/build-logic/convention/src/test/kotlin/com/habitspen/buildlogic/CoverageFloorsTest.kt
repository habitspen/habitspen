package com.habitspen.buildlogic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CoverageFloorsTest {

    @Test
    fun `core model has 90 line and 85 branch coverage floor`() {
        val floor = CoverageFloors.floorFor(":core:model")
        assertEquals(CoverageFloors.Floor(linePercent = 90, branchPercent = 85), floor)
    }

    @Test
    fun `modules without a configured floor return null`() {
        assertNull(CoverageFloors.floorFor(":tooling:lint-rules"))
        assertNull(CoverageFloors.floorFor(":core:testing"))
    }
}
