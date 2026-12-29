package com.habitspen.app.scroll

private const val VALID_DAYS = 14L
private const val PARTS = 3

/**
 * The speed this phone was found to keep up with, as it is stored. It counts for one version of the
 * app and for two weeks: after that the phone gets another try, because Android makes a new app
 * faster in its first days.
 */
internal data class ScrollLimit(val hz: Int, val version: String, val epochDay: Long) {

    fun toText(): String = "$hz|$epochDay|$version"

    companion object {
        /** The limit in [text] if it still counts, else null. */
        fun hzOf(text: String?, version: String, today: Long): Int? {
            val parts = text?.split('|', limit = PARTS).orEmpty()
            if (parts.size != PARTS || parts[2] != version) return null
            val day = parts[1].toLongOrNull() ?: return null
            return parts[0].toIntOrNull()?.takeIf { today - day in 0 until VALID_DAYS }
        }
    }
}
