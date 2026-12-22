package com.habitspen.core.database

private const val COL_KEY = 0
private const val COL_VALUE = 1

private const val PARAM_KEY = 1
private const val PARAM_VALUE = 2

/**
 * SQL constants for the `meta` key-value table (04 §3.1, §4, HP14).
 */
public object MetaSql {
    /** Reads the value for a single `meta` key. */
    public const val SELECT_VALUE: String = "SELECT value FROM meta WHERE key = ?"

    /** Reads every key-value pair from `meta`. */
    public const val SELECT_ALL: String = "SELECT key, value FROM meta"

    /** Inserts or replaces a single `meta` entry. */
    public const val UPSERT: String = "INSERT OR REPLACE INTO meta (key, value) VALUES (?, ?)"

    /** Deletes a single `meta` entry by key. */
    public const val DELETE_KEY: String = "DELETE FROM meta WHERE key = ?"

    /** Removes every row from `meta` during a wipe. */
    public const val DELETE_ALL: String = "DELETE FROM meta"
}

/**
 * Write and read operations for `meta`, reachable only through [WriteTx].
 *
 * Only observable [MetaKey]s whose stored value actually changed enter [ChangeSet.metaChanges]
 * (04c §5).
 */
public class MetaWriter internal constructor(
    private val cache: StatementCache,
    private val changes: ChangeSetBuilder,
    private val onStatement: () -> Unit,
) {
    /** Reads the current value of [key], or null if absent. */
    public fun get(key: MetaKey): String? = readMetaValue(cache, key.wire)

    /**
     * Sets [key] to [value] (or removes it when [value] is null).
     *
     * Returns true if the stored value actually changed.
     */
    public fun set(key: MetaKey, value: String?): Boolean {
        val current = readMetaValue(cache, key.wire)
        if (current == value) return false
        onStatement()
        if (value == null) {
            cache.use(key = MetaSql.DELETE_KEY, prepare = { it.prepare(MetaSql.DELETE_KEY) }) { stmt ->
                stmt.bindText(PARAM_KEY, key.wire)
                stmt.step()
            }
        } else {
            cache.use(key = MetaSql.UPSERT, prepare = { it.prepare(MetaSql.UPSERT) }) { stmt ->
                stmt.bindText(PARAM_KEY, key.wire)
                stmt.bindText(PARAM_VALUE, value)
                stmt.step()
            }
        }
        changes.recordMetaChange(key)
        return true
    }

    /** Removes [key], returning true if it was previously stored. */
    public fun remove(key: MetaKey): Boolean = set(key = key, value = null)
}

internal fun readMetaValue(cache: StatementCache, wireKey: String): String? =
    cache.use(key = MetaSql.SELECT_VALUE, prepare = { it.prepare(MetaSql.SELECT_VALUE) }) { stmt ->
        stmt.bindText(PARAM_KEY, wireKey)
        if (stmt.step()) stmt.getText(0) else null
    }

internal fun readAllMeta(cache: StatementCache): Map<String, String> =
    cache.use(key = MetaSql.SELECT_ALL, prepare = { it.prepare(MetaSql.SELECT_ALL) }) { stmt ->
        val out = LinkedHashMap<String, String>()
        while (stmt.step()) {
            out[stmt.getText(COL_KEY)] = stmt.getText(COL_VALUE)
        }
        out.toMap()
    }
