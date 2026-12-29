package com.habitspen.core.database

/**
 * Every known key in the `meta` table (04 §3.1, 04c §5).
 *
 * Each key explicitly declares whether changing its value publishes a new snapshot ([observable])
 * and whether it survives a phone wipe ([keptAcrossWipe]). Unknown keys stored in `meta` are
 * preserved untouched.
 */
public enum class MetaKey(
    /** Exact key stored in `meta.key`. */
    public val wire: String,
    /** True when changing this key enters [ChangeSet.metaChanges] and triggers a snapshot publish. */
    public val observable: Boolean,
    /** True when [WriteTx.wipe] preserves this key's value across the wipe (04 §3.1). */
    public val keptAcrossWipe: Boolean,
) {
    /** Account mode (`guest` or absent). */
    MODE(wire = "mode", observable = true, keptAcrossWipe = false),

    /** Signed-in account ID. */
    USER_ID(wire = "user_id", observable = true, keptAcrossWipe = false),

    /** Signed-in account email. */
    USER_EMAIL(wire = "user_email", observable = true, keptAcrossWipe = false),

    /** Signed-in account display name. */
    USER_NAME(wire = "user_name", observable = true, keptAcrossWipe = false),

    /** Normalized server URL that this phone's account data belongs to. */
    SERVER_URL(wire = "server_url", observable = true, keptAcrossWipe = true),

    /** Sync cursor bookkeeping token. */
    CURSOR(wire = "cursor", observable = false, keptAcrossWipe = false),

    /** Server database identity bookkeeping token. */
    DATABASE_ID(wire = "database_id", observable = false, keptAcrossWipe = false),

    /** Fresh-start sync marker (`1`). */
    FRESH_START(wire = "fresh_start", observable = false, keptAcrossWipe = false),

    /** Initial sync in-progress marker (`1`). */
    INITIAL_SYNC(wire = "initial_sync", observable = false, keptAcrossWipe = false),

    /** Guest-to-account move in-progress marker (`1`). */
    GUEST_MOVE(wire = "guest_move", observable = false, keptAcrossWipe = false),

    /** Account email for an in-progress guest move. */
    GUEST_PENDING_EMAIL(wire = "guest_pending_email", observable = true, keptAcrossWipe = false),

    /** Whether new sign-in email alerts are enabled (`on` / `off`). */
    SIGN_IN_EMAILS(wire = "sign_in_emails", observable = true, keptAcrossWipe = false),

    /** Selected theme (`light`, `dark`, `black`, `glass`). */
    THEME(wire = "theme", observable = true, keptAcrossWipe = true),

    /** Selected per-device accent colour (`orange`, `blue`, `green`, `magenta`). */
    HP_ACCENT(wire = "hp_accent", observable = true, keptAcrossWipe = true),

    /** Whether perfect-day celebrations are enabled (`off` / absent). */
    CELEBRATIONS(wire = "celebrations", observable = true, keptAcrossWipe = true),

    /** Whether reduced motion is enabled (`on` / absent). */
    REDUCE_MOTION(wire = "reduce_motion", observable = true, keptAcrossWipe = true),

    /** Whether haptic feedback is enabled (`off` / absent). */
    HAPTICS(wire = "haptics", observable = true, keptAcrossWipe = true),

    /** Whether App Lock is enabled (`on` / absent). */
    APP_LOCK(wire = "app_lock", observable = true, keptAcrossWipe = false),

    /** Whether the Welcome screen has been seen (`1`). */
    WELCOME_SEEN(wire = "welcome_seen", observable = true, keptAcrossWipe = true),

    /** Whether Today's Completed section is folded (`on` / absent). */
    TODAY_COMPLETED_FOLDED(wire = "today_completed_folded", observable = true, keptAcrossWipe = true),

    /** Sorted JSON list of folded Group IDs on Today. */
    TODAY_FOLDED_GROUPS(wire = "today_folded_groups", observable = true, keptAcrossWipe = true),

    /** Sorted JSON list of folded Group IDs on Tiles. */
    TILES_FOLDED_GROUPS(wire = "tiles_folded_groups", observable = true, keptAcrossWipe = true),

    /** Last opened journal ID. */
    LAST_JOURNAL_ID(wire = "last_journal_id", observable = true, keptAcrossWipe = false),

    /** The speed this phone was found to scroll evenly at, or absent (K26). */
    SCROLL_LIMIT(wire = "scroll_limit", observable = true, keptAcrossWipe = true),

    /** Marker recording a wipe that must finish on next open (04 §7, 04c §3). */
    WIPE_PENDING(wire = "wipe_pending", observable = false, keptAcrossWipe = false),

    /** Marker recording a pending `VACUUM` + WAL truncate after a wipe (04 §7). */
    VACUUM_AFTER_WIPE(wire = "vacuum_after_wipe", observable = false, keptAcrossWipe = false),
    ;

    /** Lookup helpers for [MetaKey]. */
    public companion object {
        private val BY_WIRE: Map<String, MetaKey> = entries.associateBy { it.wire }

        /** All keys preserved across a phone wipe (04 §3.1). */
        public val KEPT_ACROSS_WIPE: List<MetaKey> = entries.filter { it.keptAcrossWipe }

        /** Returns the matching [MetaKey] for [wire], or null if the key is unknown. */
        public fun fromWire(wire: String): MetaKey? = BY_WIRE[wire]
    }
}
