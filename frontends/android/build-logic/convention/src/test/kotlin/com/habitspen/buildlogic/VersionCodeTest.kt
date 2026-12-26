package com.habitspen.buildlogic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class VersionCodeTest {

    @Test
    fun `5_0_0 for phone computes 5000000`() {
        assertEquals(5_000_000, VersionCode.compute("5.0.0"))
    }

    @Test
    fun `5_1_0 for watch computes 5010001`() {
        assertEquals(5_010_001, VersionCode.compute("5.1.0", target = 1))
    }

    @Test
    fun `version code at or below last accepted Play code fails`() {
        assertFailsWith<IllegalArgumentException> {
            VersionCode.compute("0.0.0", minAcceptedCode = 44)
        }
        assertFailsWith<IllegalArgumentException> {
            VersionCode.compute("5.0.0", minAcceptedCode = 5_000_000)
        }
    }

    @Test
    fun `malformed version name fails`() {
        assertFailsWith<IllegalArgumentException> {
            VersionCode.compute("5.0")
        }
        assertFailsWith<IllegalArgumentException> {
            VersionCode.compute("5.0.0-alpha.1")
        }
    }
}
