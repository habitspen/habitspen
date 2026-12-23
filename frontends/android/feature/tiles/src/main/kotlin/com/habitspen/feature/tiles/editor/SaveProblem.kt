package com.habitspen.feature.tiles.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import com.habitspen.core.data.WriteResult
import com.habitspen.core.domain.limits.WriteProblem
import com.habitspen.core.ui.refusalText
import com.habitspen.core.ui.saveFailedText

/** Why the last save did not happen. What was typed is kept. */
@Immutable
internal sealed interface SaveProblem {
    /** A rule or a limit refused it. */
    data class Refused(val problem: WriteProblem) : SaveProblem

    /** The database could not write it (choice C23). */
    data class Failed(val storageFull: Boolean) : SaveProblem
}

/** The problem a write answered, or null when it saved or the item is gone. */
internal fun WriteResult<*>.saveProblem(): SaveProblem? = when (this) {
    is WriteResult.Refused -> SaveProblem.Refused(problem)
    is WriteResult.Failed -> SaveProblem.Failed(storageFull = storageFull)
    is WriteResult.Saved, WriteResult.Gone -> null
}

@Composable
internal fun saveProblemText(problem: SaveProblem): String = when (problem) {
    is SaveProblem.Refused -> refusalText(problem.problem)
    is SaveProblem.Failed -> saveFailedText(problem.storageFull)
}
