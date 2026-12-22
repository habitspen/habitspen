package com.habitspen.core.database

import org.junit.jupiter.api.Assertions.assertEquals
import kotlin.test.Test

/**
 * Verifies every row of the 04 §5.1 open decision matrix. Parity: SY-01, H2.
 */
public class OpenDecisionTest {

    @Test
    public fun `missing file with no WAL creates fresh database`() {
        assertEquals(
            OpenDecision.CreateFresh,
            decideOpen(FileInspection(fileExists = false, fileLength = 0L, walHasContent = false)),
        )
    }

    @Test
    public fun `zero-byte file with no WAL creates fresh database`() {
        assertEquals(
            OpenDecision.CreateFresh,
            decideOpen(FileInspection(fileExists = true, fileLength = 0L, walHasContent = false)),
        )
    }

    @Test
    public fun `missing or empty file with non-empty WAL is refused as Corrupt`() {
        assertEquals(
            OpenDecision.Refuse(OpenProblem.Corrupt),
            decideOpen(FileInspection(fileExists = false, fileLength = 0L, walHasContent = true)),
        )
        assertEquals(
            OpenDecision.Refuse(OpenProblem.Corrupt),
            decideOpen(FileInspection(fileExists = true, fileLength = 0L, walHasContent = true)),
        )
    }

    @Test
    public fun `user_version 0 with no tables recovers as CreateFresh`() {
        assertEquals(
            OpenDecision.CreateFresh,
            decideOpen(
                FileInspection(
                    fileExists = true,
                    fileLength = 4096L,
                    walHasContent = false,
                    userVersion = 0,
                    hasTables = false,
                ),
            ),
        )
    }

    @Test
    public fun `user_version 0 with existing tables is refused as Corrupt`() {
        assertEquals(
            OpenDecision.Refuse(OpenProblem.Corrupt),
            decideOpen(
                FileInspection(
                    fileExists = true,
                    fileLength = 4096L,
                    walHasContent = false,
                    userVersion = 0,
                    hasTables = true,
                ),
            ),
        )
    }

    @Test
    public fun `user_version equal to LATEST opens existing database`() {
        assertEquals(
            OpenDecision.OpenExisting,
            decideOpen(
                FileInspection(
                    fileExists = true,
                    fileLength = 8192L,
                    walHasContent = false,
                    userVersion = Schema.LATEST_VERSION,
                    hasTables = true,
                ),
            ),
        )
    }

    @Test
    public fun `user_version between 1 and LATEST minus 1 chooses Migrate`() {
        assertEquals(
            OpenDecision.Migrate(fromVersion = 1, toVersion = 3),
            decideOpen(
                inspection = FileInspection(
                    fileExists = true,
                    fileLength = 8192L,
                    walHasContent = false,
                    userVersion = 1,
                    hasTables = true,
                ),
                latestVersion = 3,
            ),
        )
    }

    @Test
    public fun `user_version above LATEST is refused as NewerVersion`() {
        assertEquals(
            OpenDecision.Refuse(OpenProblem.NewerVersion(found = 9)),
            decideOpen(
                FileInspection(
                    fileExists = true,
                    fileLength = 8192L,
                    walHasContent = false,
                    userVersion = 9,
                    hasTables = true,
                ),
            ),
        )
    }
}
