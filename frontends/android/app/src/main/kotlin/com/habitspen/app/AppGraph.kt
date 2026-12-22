package com.habitspen.app

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Hand-written process-wide dependency graph (ADR 0004).
 *
 * Dispatchers are constructor defaults so detekt's InjectDispatcher rule stays happy
 * and tests can substitute test dispatchers directly.
 */
class AppGraph(
    val io: CoroutineDispatcher = Dispatchers.IO,
    val default: CoroutineDispatcher = Dispatchers.Default,
    val writer: CoroutineDispatcher = io.limitedParallelism(1),
)
