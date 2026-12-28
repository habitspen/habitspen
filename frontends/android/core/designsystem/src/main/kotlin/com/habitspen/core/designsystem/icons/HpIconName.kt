// Taken over from the Flutter app (hp_icons.dart, 4.1.2). IconShapesTest compares it with flutter-answers/icons.json.
package com.habitspen.core.designsystem.icons

import com.habitspen.core.designsystem.icons.data.iconSpecsByName

/**
 * Wire identifier for a 24×24 vector icon drawn by [HpIcon], matching `HpIconName` in `hp_icons.dart`.
 */
@JvmInline
public value class HpIconName(
    /** Exact wire / Dart identifier (e.g. `"shieldAlert"`, `"heart"`). */
    public val wire: String,
) {
    /** Lookup helpers for [HpIconName]. */
    public companion object {
        /** Every built-in vector icon in Dart `HpIconName` order. */
        public val entries: List<HpIconName> by lazy { iconSpecsByName.keys.toList() }

        private val byWire: Map<String, HpIconName> by lazy { entries.associateBy { it.wire } }

        /** Returns the built-in [HpIconName] matching [wire], or `null` when absent or unknown. */
        public fun fromWire(wire: String?): HpIconName? = if (wire.isNullOrEmpty()) null else byWire[wire]
    }
}
