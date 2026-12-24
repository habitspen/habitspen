package com.habitspen.core.database

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement

// A statement together with the one place it is prepared from, so a list of them or a choice
// between them still prepares each from its own constant (HP14).
internal class Prepared(val key: String, val make: (SQLiteConnection) -> SQLiteStatement)
