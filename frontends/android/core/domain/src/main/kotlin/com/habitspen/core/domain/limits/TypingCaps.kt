package com.habitspen.core.domain.limits

/** Soft typing cap for habit names in the editor (`hardMax` = [MAX_HABIT_NAME], 03 §7.4). */
public const val SOFT_MAX_HABIT_NAME: Int = 60

/** Soft typing cap for routine names in the editor (`hardMax` = [MAX_ROUTINE_NAME], 03 §7.4). */
public const val SOFT_MAX_ROUTINE_NAME: Int = 40

/** Soft typing cap for habit descriptions in the editor (`hardMax` = [MAX_DESCRIPTION], 03 §7.4). */
public const val SOFT_MAX_DESCRIPTION: Int = 100

/**
 * Delegates to [com.habitspen.core.model.clampTypedText] so both domain and UI modules share the
 * single soft-cap implementation (03 §7.4).
 */
public fun clampTypedText(next: String, previous: String, softMax: Int, hardMax: Int): String =
    com.habitspen.core.model.clampTypedText(
        next = next,
        previous = previous,
        softMax = softMax,
        hardMax = hardMax,
    )
