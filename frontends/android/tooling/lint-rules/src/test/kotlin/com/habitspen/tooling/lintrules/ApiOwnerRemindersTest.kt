package com.habitspen.tooling.lintrules

import com.android.tools.lint.checks.infrastructure.LintDetectorTest.kotlin
import com.android.tools.lint.checks.infrastructure.TestLintTask.lint
import com.android.tools.lint.checks.infrastructure.TestMode
import org.junit.Test

/** Verifies the rows HP10 got with the reminders: alarms, notifications and sounds. */
public class ApiOwnerRemindersTest {

    private val uses = """
        import android.app.AlarmManager
        import android.app.Notification
        import android.app.NotificationChannel
        import android.app.NotificationManager
        import android.media.MediaPlayer
        import android.os.Vibrator
    """

    @Test
    public fun `alarms, notifications and sounds belong to the reminders`() {
        lint()
            .allowMissingSdk()
            .allowCompilationErrors()
            .testModes(TestMode.DEFAULT)
            .files(
                kotlin("package com.habitspen.feature.settings\n$uses").indented(),
                kotlin("package com.habitspen.core.reminders\n$uses").indented(),
            )
            .issues(ApiOwnerDetector.ISSUE)
            .run()
            .expectErrorCount(6)
    }

    @Test
    public fun `a test may set what the phone allows`() {
        lint()
            .allowMissingSdk()
            .allowCompilationErrors()
            .testModes(TestMode.DEFAULT)
            .files(
                kotlin(
                    "src/test/kotlin/com/habitspen/feature/settings/PageTest.kt",
                    "package com.habitspen.feature.settings\nimport android.app.NotificationManager",
                ).indented(),
            )
            .issues(ApiOwnerDetector.ISSUE)
            .run()
            .expectClean()
    }
}
