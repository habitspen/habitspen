package com.habitspen.core.data

import com.habitspen.core.model.AccentId
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.ThemeId
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import kotlin.test.Test

/**
 * Verifies [DeviceSettings] (`store.settings.set(...)`) persistence, snapshot publication,
 * no-op skips, and sorted folded-group JSON encoding (`stage-b.md §9.1`).
 */
public class DeviceSettingsTest {

    @Test
    public fun `appearance and folded settings persist across reopen and update snapshot`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val gA = GroupId("group-a")
        val gB = GroupId("group-b")
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher)
            try {
                val initialRev = store.requireSnapshot().revision
                assertEquals(WriteResult.Saved(Unit), store.settings.set(DeviceSetting.Theme(ThemeId.GLASS)))
                assertEquals(WriteResult.Saved(Unit), store.settings.set(DeviceSetting.Accent(AccentId.BLUE)))
                assertEquals(WriteResult.Saved(Unit), store.settings.set(DeviceSetting.Celebrations(false)))
                assertEquals(WriteResult.Saved(Unit), store.settings.set(DeviceSetting.ReduceMotion(true)))
                assertEquals(WriteResult.Saved(Unit), store.settings.set(DeviceSetting.Haptics(false)))
                assertEquals(WriteResult.Saved(Unit), store.settings.set(DeviceSetting.ScrollLimit("90|1|5.0.1")))
                assertEquals(WriteResult.Saved(Unit), store.settings.set(DeviceSetting.TodayCompletedFolded(true)))
                assertEquals(
                    WriteResult.Saved(Unit),
                    store.settings.set(DeviceSetting.GroupFolded(gB, FoldedGroupTab.TODAY, folded = true)),
                )
                assertEquals(
                    WriteResult.Saved(Unit),
                    store.settings.set(DeviceSetting.GroupFolded(gA, FoldedGroupTab.TODAY, folded = true)),
                )
                assertEquals(
                    WriteResult.Saved(Unit),
                    store.settings.set(DeviceSetting.GroupFolded(gB, FoldedGroupTab.TILES, folded = true)),
                )

                val snap = store.requireSnapshot()
                assertTrue(snap.revision > initialRev)
                assertEquals(ThemeId.GLASS, snap.meta.appearance.theme)
                assertEquals(AccentId.BLUE, snap.meta.appearance.accent)
                assertFalse(snap.meta.appearance.celebrations)
                assertTrue(snap.meta.appearance.reduceMotion)
                assertFalse(snap.meta.appearance.haptics)
                assertTrue(snap.meta.todayCompletedFolded)
                assertEquals(setOf(gA, gB), snap.meta.todayFoldedGroups)
                assertEquals(setOf(gB), snap.meta.tilesFoldedGroups)
            } finally {
                store.close()
            }

            val reopenedDb = temp.reopen(ioDispatcher = dispatcher)
            val reopenedStore = openStore(db = reopenedDb, writer = dispatcher)
            try {
                val meta = reopenedStore.requireSnapshot().meta
                assertEquals(ThemeId.GLASS, meta.appearance.theme)
                assertEquals(AccentId.BLUE, meta.appearance.accent)
                assertFalse(meta.appearance.celebrations)
                assertTrue(meta.appearance.reduceMotion)
                assertFalse(meta.appearance.haptics)
                assertEquals("90|1|5.0.1", meta.scrollLimit)
                assertTrue(meta.todayCompletedFolded)
                assertEquals(setOf(gA, gB), meta.todayFoldedGroups)
                assertEquals(setOf(gB), meta.tilesFoldedGroups)
            } finally {
                reopenedStore.close()
                reopenedDb.close()
            }
        }
    }

    @Test
    public fun `the app lock is kept across a reopen, and turning it off removes it`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher)
            try {
                assertFalse(store.requireSnapshot().meta.appLockEnabled)
                assertEquals(WriteResult.Saved(Unit), store.settings.set(DeviceSetting.AppLock(true)))
                assertTrue(store.requireSnapshot().meta.appLockEnabled)
            } finally {
                store.close()
            }

            val reopenedDb = temp.reopen(ioDispatcher = dispatcher)
            val reopened = openStore(db = reopenedDb, writer = dispatcher)
            try {
                assertTrue(reopened.requireSnapshot().meta.appLockEnabled)
                assertEquals(WriteResult.Saved(Unit), reopened.settings.set(DeviceSetting.AppLock(false)))
                assertFalse(reopened.requireSnapshot().meta.appLockEnabled)
            } finally {
                reopened.close()
                reopenedDb.close()
            }
        }
    }

    @Test
    public fun `no-op writes skip revision bump and unfolding removes empty keys`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val gB = GroupId("group-b")
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher)
            try {
                assertEquals(WriteResult.Saved(Unit), store.settings.set(DeviceSetting.Theme(ThemeId.GLASS)))
                val revAfterWrite = store.requireSnapshot().revision
                assertEquals(WriteResult.Saved(Unit), store.settings.set(DeviceSetting.Theme(ThemeId.GLASS)))
                assertEquals(revAfterWrite, store.requireSnapshot().revision)

                assertEquals(
                    WriteResult.Saved(Unit),
                    store.settings.set(DeviceSetting.GroupFolded(gB, FoldedGroupTab.TILES, folded = true)),
                )
                assertEquals(
                    WriteResult.Saved(Unit),
                    store.settings.set(DeviceSetting.GroupFolded(gB, FoldedGroupTab.TILES, folded = false)),
                )
                assertTrue(store.requireSnapshot().meta.tilesFoldedGroups.isEmpty())

                assertEquals(WriteResult.Saved(Unit), store.settings.set(DeviceSetting.Celebrations(false)))
                assertEquals(WriteResult.Saved(Unit), store.settings.set(DeviceSetting.Celebrations(true)))
                assertEquals(WriteResult.Saved(Unit), store.settings.set(DeviceSetting.ReduceMotion(true)))
                assertEquals(WriteResult.Saved(Unit), store.settings.set(DeviceSetting.ReduceMotion(false)))
                assertEquals(WriteResult.Saved(Unit), store.settings.set(DeviceSetting.Haptics(false)))
                assertEquals(WriteResult.Saved(Unit), store.settings.set(DeviceSetting.Haptics(true)))
                assertEquals(WriteResult.Saved(Unit), store.settings.set(DeviceSetting.TodayCompletedFolded(true)))
                assertEquals(WriteResult.Saved(Unit), store.settings.set(DeviceSetting.TodayCompletedFolded(false)))
                val meta = store.requireSnapshot().meta
                assertTrue(meta.appearance.celebrations)
                assertFalse(meta.appearance.reduceMotion)
                assertTrue(meta.appearance.haptics)
                assertFalse(meta.todayCompletedFolded)
            } finally {
                store.close()
            }
        }
    }
}
