package com.habitspen.core.data

import com.habitspen.core.database.GateResult
import com.habitspen.core.database.MetaKey
import com.habitspen.core.database.WriteGate
import com.habitspen.core.model.AccentId
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.ThemeId
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

/**
 * Which screen's folded-group list a [DeviceSetting.GroupFolded] write targets.
 */
public enum class FoldedGroupTab {
    /** Folded group headings on the Today tab (`today_folded_groups`). */
    TODAY,

    /** Folded group headings on the Tiles tab (`tiles_folded_groups`). */
    TILES,
}

/**
 * Device-local setting stored in SQLite `meta` (04 §3.1, stage-b.md §9.1).
 */
public sealed interface DeviceSetting {
    /** Active visual theme (`meta.theme`). */
    public data class Theme(
        /** Selected theme. */
        val theme: ThemeId,
    ) : DeviceSetting

    /** Active per-device accent colour (`meta.hp_accent`). */
    public data class Accent(
        /** Selected accent. */
        val accent: AccentId,
    ) : DeviceSetting

    /** Whether perfect-day celebrations play (`meta.celebrations`). */
    public data class Celebrations(
        /** True for celebrations enabled (default); false stores `off`. */
        val enabled: Boolean,
    ) : DeviceSetting

    /** Whether in-app reduced motion is enabled (`meta.reduce_motion`). */
    public data class ReduceMotion(
        /** True stores `on`; false removes the key. */
        val enabled: Boolean,
    ) : DeviceSetting

    /** Whether haptic ticks are enabled (`meta.haptics`). */
    public data class Haptics(
        /** True for haptics enabled (default); false stores `off`. */
        val enabled: Boolean,
    ) : DeviceSetting

    /** Whether Today's Completed section is folded (`meta.today_completed_folded`). */
    public data class TodayCompletedFolded(
        /** True stores `on`; false removes the key. */
        val folded: Boolean,
    ) : DeviceSetting

    /** Whether App Lock is on (`meta.app_lock`). `:core:security` asks the owner before writing it. */
    public data class AppLock(
        /** True stores `on`; false removes the key. */
        val enabled: Boolean,
    ) : DeviceSetting

    /** The journal last looked at (`meta.last_journal_id`); null is **All**. */
    public data class LastJournal(
        /** The journal, or null to forget it. */
        val journal: JournalId?,
    ) : DeviceSetting

    /** The speed this phone scrolls evenly at (`meta.scroll_limit`), in `:app`'s own words. */
    public data class ScrollLimit(
        /** The limit, or null to forget it. */
        val limit: String?,
    ) : DeviceSetting

    /** Whether a single Group heading is folded on [tab]. */
    public data class GroupFolded(
        /** Group whose folded state changes. */
        val groupId: GroupId,
        /** Tab whose folded list is updated. */
        val tab: FoldedGroupTab,
        /** True to fold the group, false to unfold it. */
        val folded: Boolean,
    ) : DeviceSetting
}

/**
 * Per-device settings writer exposed as [HabitStore.settings], sharing the store's [WriteGate]
 * (`stage-b.md §9.1`). Never accessed directly inside `@Composable`s (HP10).
 */
public class DeviceSettings internal constructor(private val gate: WriteGate) {
    /**
     * Persists [setting] in one transaction and publishes the updated [Snapshot] when the stored
     * value actually changed.
     */
    public suspend fun set(setting: DeviceSetting): WriteResult<Unit> = when (
        val outcome = gate.tryTurn {
            applySetting(setting)
            WriteResult.Saved(Unit)
        }
    ) {
        is GateResult.Ok -> outcome.value
        is GateResult.Failed -> WriteResult.Failed(outcome.problem)
    }

    /** A switch that is off unless turned on keeps a row only while it is on. */
    private fun onOrNothing(isOn: Boolean): String? = if (isOn) META_ON else null

    private fun com.habitspen.core.database.WriteTx.applySetting(setting: DeviceSetting) {
        when (setting) {
            is DeviceSetting.Theme -> meta.set(key = MetaKey.THEME, value = setting.theme.wire)

            is DeviceSetting.Accent -> meta.set(key = MetaKey.HP_ACCENT, value = setting.accent.wire)

            is DeviceSetting.Celebrations -> meta.set(
                key = MetaKey.CELEBRATIONS,
                value = if (setting.enabled) null else META_OFF,
            )

            is DeviceSetting.ReduceMotion -> meta.set(
                key = MetaKey.REDUCE_MOTION,
                value = onOrNothing(setting.enabled),
            )

            is DeviceSetting.Haptics -> meta.set(
                key = MetaKey.HAPTICS,
                value = if (setting.enabled) null else META_OFF,
            )

            is DeviceSetting.TodayCompletedFolded -> meta.set(
                key = MetaKey.TODAY_COMPLETED_FOLDED,
                value = onOrNothing(setting.folded),
            )

            is DeviceSetting.AppLock -> meta.set(
                key = MetaKey.APP_LOCK,
                value = onOrNothing(setting.enabled),
            )

            is DeviceSetting.LastJournal -> meta.set(key = MetaKey.LAST_JOURNAL_ID, value = setting.journal?.value)

            is DeviceSetting.ScrollLimit -> meta.set(key = MetaKey.SCROLL_LIMIT, value = setting.limit)

            is DeviceSetting.GroupFolded -> updateFoldedGroups(setting)
        }
    }

    private fun com.habitspen.core.database.WriteTx.updateFoldedGroups(setting: DeviceSetting.GroupFolded) {
        val key = when (setting.tab) {
            FoldedGroupTab.TODAY -> MetaKey.TODAY_FOLDED_GROUPS
            FoldedGroupTab.TILES -> MetaKey.TILES_FOLDED_GROUPS
        }
        val current = decodeIds(meta.get(key)).toMutableSet()
        if (setting.folded) {
            current.add(setting.groupId.value)
        } else {
            current.remove(setting.groupId.value)
        }
        val encoded = encodeSortedIds(current)
        meta.set(key = key, value = encoded)
    }
}

private fun decodeIds(raw: String?): Set<String> {
    if (raw.isNullOrEmpty()) return emptySet()
    val array = try {
        Json.parseToJsonElement(raw) as? JsonArray
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } ?: return emptySet()
    val out = LinkedHashSet<String>(array.size)
    for (element in array) {
        val primitive = element as? JsonPrimitive ?: continue
        if (primitive.isString && primitive.content.isNotEmpty()) out.add(primitive.content)
    }
    return out
}

private fun encodeSortedIds(ids: Set<String>): String? {
    if (ids.isEmpty()) return null
    val array = JsonArray(ids.sorted().map(::JsonPrimitive))
    return array.toString()
}
