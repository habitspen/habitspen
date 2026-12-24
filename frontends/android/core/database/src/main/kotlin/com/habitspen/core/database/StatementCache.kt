package com.habitspen.core.database

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteException
import androidx.sqlite.SQLiteStatement

internal class StatementCache(private val connection: SQLiteConnection) {
    private val prepared = HashMap<String, SQLiteStatement>()

    fun <T> use(key: String, prepare: (SQLiteConnection) -> SQLiteStatement, block: (SQLiteStatement) -> T): T {
        val statement = prepared.getOrPut(key) { prepare(connection) }
        try {
            return block(statement)
        } finally {
            statement.reset()
            statement.clearBindings()
        }
    }

    fun exec(key: String, prepare: (SQLiteConnection) -> SQLiteStatement) {
        use(key = key, prepare = prepare) { statement ->
            statement.step()
        }
    }

    // One answer from a statement made for this call and closed with it.
    fun <T> oneShot(prepare: (SQLiteConnection) -> SQLiteStatement, block: (SQLiteStatement) -> T): T {
        val statement = prepare(connection)
        try {
            return block(statement)
        } finally {
            statement.close()
        }
    }

    fun execOneShot(prepare: (SQLiteConnection) -> SQLiteStatement) {
        val statement = prepare(connection)
        try {
            statement.step()
        } finally {
            statement.close()
        }
    }

    fun changes(): Int = use(
        key = ConnectionSql.SELECT_CHANGES,
        prepare = { it.prepare(ConnectionSql.SELECT_CHANGES) },
    ) { statement ->
        if (statement.step()) statement.getInt(0) else 0
    }

    fun singleTextOrNull(key: String, prepare: (SQLiteConnection) -> SQLiteStatement): String? = use(
        key = key,
        prepare = prepare,
    ) { statement ->
        if (statement.step() && !statement.isNull(0)) statement.getText(0) else null
    }

    fun singleIntOrNull(key: String, prepare: (SQLiteConnection) -> SQLiteStatement): Int? = use(
        key = key,
        prepare = prepare,
    ) { statement ->
        if (statement.step() && !statement.isNull(0)) statement.getInt(0) else null
    }

    fun close() {
        var firstError: SQLiteException? = null
        for (statement in prepared.values) {
            try {
                statement.close()
            } catch (error: SQLiteException) {
                if (firstError == null) firstError = error
            }
        }
        prepared.clear()
        try {
            connection.close()
        } catch (error: SQLiteException) {
            if (firstError == null) firstError = error
        }
        if (firstError != null) {
            throw firstError
        }
    }
}

internal fun SQLiteStatement.bindBool(index: Int, flag: Boolean) {
    bindInt(index = index, value = if (flag) 1 else 0)
}

internal fun SQLiteStatement.bindNullableText(index: Int, value: String?) {
    if (value == null) bindNull(index) else bindText(index, value)
}

internal fun SQLiteStatement.getNullableText(index: Int): String? = if (isNull(index)) null else getText(index)
