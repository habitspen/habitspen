package com.habitspen.core.database

import com.habitspen.core.model.RecordKind
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File

internal fun HabitsDb.attachOnWriter(file: File) {
    activeWriterCache.use(key = RestoreSql.ATTACH, prepare = { it.prepare(RestoreSql.ATTACH) }) { statement ->
        statement.bindText(1, file.path)
        statement.step()
    }
}

internal fun HabitsDb.detachOnWriter() {
    activeWriterCache.execOneShot { it.prepare(RestoreSql.DETACH) }
}

/**
 * Runs [block] with the stage [file] attached to the writer connection as `stage`; attaching and
 * letting go happen outside any transaction (04b §3.3).
 */
public suspend fun <T> ExclusiveTurn.withStage(file: File, block: suspend ExclusiveTurn.() -> T): T {
    attach(file)
    return try {
        block()
    } finally {
        withContext(NonCancellable) { detach() }
    }
}

/**
 * Deletes every record (`meta` stays) and copies the attached stage's in. False when a table
 * doesn't then hold what the stage holds; throw, so the transaction rolls back.
 */
public fun WriteTx.replaceAllFromStage(): Boolean {
    for (kind in RecordKind.entries) execute(StageSql.deleteAll(kind))
    for (copy in RestoreSql.COPY_ALL) execute(copy)
    markReload()
    return isTrue(RestoreSql.SAME)
}
