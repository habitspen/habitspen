package com.habitspen.app

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The Samsung system reads seen on the test phones, and no other method with a similar name. */
public class SystemReadTest {
    @Test
    public fun `only the profile, package and task snapshot checks match`() {
        val profile = StackTraceElement("android.app.ActivityThread", "getProfileSizeOfApp", null, 8948)
        val packages =
            StackTraceElement("com.android.server.am.FreecessController", "getAllRunningPackagePids", null, 19)

        assertTrue(isSystemRead(profile))
        assertTrue(isSystemRead(packages))
        assertTrue(isSystemRead(StackTraceElement("com.android.server.wm.TaskSnapshotLoader", "loadTask", null, 147)))
        assertFalse(isSystemRead(StackTraceElement("com.habitspen.app.MainActivity", profile.methodName, null, 1)))
        assertFalse(isSystemRead(StackTraceElement(packages.className, "anotherRead", null, 1)))
    }
}
