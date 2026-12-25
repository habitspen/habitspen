package com.habitspen.buildlogic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CoverageFloorsTest {

    @Test
    fun `core model and domain have 90 line and 85 branch coverage floors`() {
        val expected = CoverageFloors.Floor(linePercent = 90, branchPercent = 85)
        assertEquals(expected, CoverageFloors.floorFor(":core:model"))
        assertEquals(expected, CoverageFloors.floorFor(":core:domain"))
    }

    @Test
    fun `core database, data and reminders have 80 line and 70 branch coverage floors`() {
        val expected = CoverageFloors.Floor(linePercent = 80, branchPercent = 70)
        assertEquals(expected, CoverageFloors.floorFor(":core:database"))
        assertEquals(expected, CoverageFloors.floorFor(":core:data"))
        assertEquals(expected, CoverageFloors.floorFor(":core:reminders"))
    }

    @Test
    fun `modules without a configured floor return null`() {
        assertNull(CoverageFloors.floorFor(":tooling:lint-rules"))
        assertNull(CoverageFloors.floorFor(":core:testing"))
    }
}
