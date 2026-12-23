package com.habitspen.app.cannotopen

import com.habitspen.app.R
import com.habitspen.core.database.OpenProblem

/**
 * Display strings and diagnostic code for an [OpenProblem] shown on [CannotOpenScreen] (04 §5.3).
 */
internal data class OpenProblemText(val titleResId: Int, val bodyResId: Int, val tryAgainResId: Int, val code: String)

/**
 * Exhaustively maps each [OpenProblem] to its string resources and short problem code (04 §5.3).
 */
internal fun openProblemText(problem: OpenProblem): OpenProblemText = when (problem) {
    is OpenProblem.StorageFull -> OpenProblemText(
        titleResId = R.string.app_cannot_open_title,
        bodyResId = R.string.app_cannot_open_body_full,
        tryAgainResId = R.string.app_cannot_open_try_again,
        code = "DB-FULL",
    )

    is OpenProblem.NewerVersion -> OpenProblemText(
        titleResId = R.string.app_cannot_open_title,
        bodyResId = R.string.app_cannot_open_body_newer,
        tryAgainResId = R.string.app_cannot_open_try_again,
        code = "DB-NEWER-${problem.found}",
    )

    is OpenProblem.Corrupt -> OpenProblemText(
        titleResId = R.string.app_cannot_open_title,
        bodyResId = R.string.app_cannot_open_body_corrupt_or_io,
        tryAgainResId = R.string.app_cannot_open_try_again,
        code = "DB-CORRUPT",
    )

    is OpenProblem.Io -> OpenProblemText(
        titleResId = R.string.app_cannot_open_title,
        bodyResId = R.string.app_cannot_open_body_corrupt_or_io,
        tryAgainResId = R.string.app_cannot_open_try_again,
        code = "DB-IO",
    )
}
