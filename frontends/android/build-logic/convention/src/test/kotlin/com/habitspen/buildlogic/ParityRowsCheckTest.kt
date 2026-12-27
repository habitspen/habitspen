package com.habitspen.buildlogic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ParityRowsCheckTest {

    private val rows = listOf("T-01", "T-02", "T-03", "SH-14")

    @Test
    fun `the rows are the IDs of the tables of section 6 and of no other`() {
        val charter = """
            ## 5. Before
            | X-01 | not a row |
            ## 6. Parity Inventory
            | ID | What |
            |---|---|
            | T-01 | the header, see T-09 |
            ### 6.2 More
            | SH-14 | steady 60 Hz |
            ## 7. After
            | K-01 | not a row |
        """.trimIndent()

        assertEquals(listOf("T-01", "SH-14"), ParityRows.rows(charter))
    }

    @Test
    fun `a row with a test is fine`() {
        val named = ParityRows.named("/** The header (T-01), its strip (T-02, T-03) and SH-14. */")

        assertEquals(emptyList(), ParityRows.problems(rows, named, emptyMap()))
    }

    @Test
    fun `a range names every row in it, however it is written`() {
        val all = setOf("T-01", "T-02", "T-03", "T-04")

        for (range in listOf("T-01 to T-04", "T-01..T-04", "T-01–T-04", "T-01-04", "T-01 to 04")) {
            assertEquals(all, ParityRows.named("(stage-b.md, $range)"), range)
        }
        assertEquals(setOf("T-01"), ParityRows.named("T-01 to J-04"))
        assertEquals(setOf("T-01", "T-02"), ParityRows.named("T-01, T-02"))
    }

    @Test
    fun `a row without a test is a problem`() {
        val problem = ParityRows.problems(rows, ParityRows.named("T-01 to T-03"), emptyMap()).single()

        assertTrue(problem.startsWith("SH-14: no test names it"), problem)
    }

    @Test
    fun `a row in the list needs no test`() {
        val exceptions = ParityRows.exceptions("# why\n\nSH-14=only the phone can show it; stage-f-walk.md\n")

        assertEquals(mapOf("SH-14" to "only the phone can show it; stage-f-walk.md"), exceptions)
        assertEquals(emptyList(), ParityRows.problems(rows, ParityRows.named("T-01 to T-03"), exceptions))
    }

    @Test
    fun `a row in the list that has a test by now is a problem`() {
        val problem = ParityRows.problems(rows, rows.toSet(), mapOf("SH-14" to "only the phone")).single()

        assertTrue(problem.startsWith("SH-14: has a test by now"), problem)
    }

    @Test
    fun `a row that no list has is a problem, other short names are not`() {
        val named = rows.toSet() + ParityRows.named("T-09, and for the screen reader AB-12")

        val problem = ParityRows.problems(rows, named, emptyMap()).single()

        assertTrue(problem.startsWith("T-09: a test names it"), problem)
    }

    @Test
    fun `a line without a reason, and one for a row that doesn't exist, are problems`() {
        val exceptions = ParityRows.exceptions("SH-14=\nT-99=gone")

        assertEquals(2, ParityRows.problems(rows, ParityRows.named("T-01 to T-03"), exceptions).size)
    }

    @Test
    fun `an empty parity list is a problem, not a success`() {
        assertEquals(1, ParityRows.problems(emptyList(), emptySet(), emptyMap()).size)
    }
}
