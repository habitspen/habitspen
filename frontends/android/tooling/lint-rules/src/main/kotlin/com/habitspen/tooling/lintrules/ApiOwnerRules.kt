package com.habitspen.tooling.lintrules

import com.android.tools.lint.detector.api.JavaContext
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtValueArgument
import org.jetbrains.uast.UCallExpression

internal data class ApiFileLocation(
    val fileName: String,
    val pkg: String,
    val normalizedPath: String,
    val isTest: Boolean,
) {
    val isDatabase: Boolean
        get() = isInModule(packagePrefix = DATABASE_PKG, pathSegment = "/core/database/")

    val isData: Boolean
        get() = isInModule(packagePrefix = DATA_PKG, pathSegment = "/core/data/")

    val isTesting: Boolean
        get() = isInModule(packagePrefix = TESTING_PKG, pathSegment = "/core/testing/")

    val isDesignSystem: Boolean
        get() = isInModule(packagePrefix = DESIGN_SYSTEM_PKG, pathSegment = "/core/designsystem/")

    val isReminders: Boolean
        get() = isInModule(packagePrefix = REMINDERS_PKG, pathSegment = "/core/reminders/")

    val isSecurity: Boolean
        get() = isInModule(packagePrefix = SECURITY_PKG, pathSegment = "/core/security/")

    val isApp: Boolean
        get() = pkg == APP_PKG || pkg.startsWith("$APP_PKG.") || (pkg.isEmpty() && normalizedPath.contains("/app/"))

    val isFeature: Boolean
        get() = pkg.startsWith("$FEATURE_PKG.") || normalizedPath.contains("/feature/")

    val isAppGraph: Boolean
        get() = fileName == "AppGraph.kt"

    val isAnyGraph: Boolean
        get() = fileName.endsWith("Graph.kt")

    val isNetwork: Boolean
        get() = isInModule(packagePrefix = NETWORK_PKG, pathSegment = "/core/network/")

    val isSyncProtocol: Boolean
        get() = isInModule(packagePrefix = SYNC_PROTOCOL_PKG, pathSegment = "/core/sync-protocol/")

    val allowsOkHttp: Boolean
        get() = isNetwork || isTesting || isAppGraph || isTest

    val allowsJson: Boolean
        get() = isSyncProtocol || isNetwork || isData || isDatabase || isTesting || isTest || isFeature

    val allowsAndroidxSqlite: Boolean
        get() = isDatabase || isAppGraph

    val allowsHabitsDb: Boolean
        get() = isDatabase || isData || isTesting || isAppGraph

    val allowsLocks: Boolean
        get() = (isDatabase && (fileName == "WriteGate.kt" || fileName == "HabitsDb.kt")) ||
            (isData && fileName == "Figures.kt")

    val allowsCoroutinePrimitives: Boolean
        get() = isData || isAnyGraph

    private fun isInModule(packagePrefix: String, pathSegment: String): Boolean =
        pkg == packagePrefix || pkg.startsWith("$packagePrefix.") || normalizedPath.contains(pathSegment)

    companion object {
        private const val DATABASE_PKG = "com.habitspen.core.database"
        private const val DATA_PKG = "com.habitspen.core.data"
        private const val TESTING_PKG = "com.habitspen.core.testing"
        private const val DESIGN_SYSTEM_PKG = "com.habitspen.core.designsystem"
        private const val REMINDERS_PKG = "com.habitspen.core.reminders"
        private const val SECURITY_PKG = "com.habitspen.core.security"
        private const val NETWORK_PKG = "com.habitspen.core.network"
        private const val SYNC_PROTOCOL_PKG = "com.habitspen.core.syncprotocol"
        private const val FEATURE_PKG = "com.habitspen.feature"
        private const val APP_PKG = "com.habitspen.app"

        fun from(context: JavaContext): ApiFileLocation {
            val path = context.file.path.replace(oldChar = '\\', newChar = '/')
            val ktFile = context.uastFile?.sourcePsi as? KtFile
            return ApiFileLocation(
                fileName = context.file.name,
                pkg = ktFile?.packageFqName?.asString().orEmpty(),
                normalizedPath = path,
                isTest = isTestSourcePath(path),
            )
        }
    }
}

internal object ApiOwnerMatchers {
    const val HABITS_DB_FQN: String = "com.habitspen.core.database.HabitsDb"
    const val ANDROID_SQLITE_DRIVER_FQN: String = "androidx.sqlite.driver.AndroidSQLiteDriver"
    const val JSON_FQN: String = "kotlinx.serialization.json.Json"
    const val COMPOSABLE_ANNOTATION_FQN: String = "androidx.compose.runtime.Composable"

    val FORBIDDEN_COMPOSABLE_TYPES: Set<String> = setOf(
        "com.habitspen.core.data.HabitStore",
        "com.habitspen.core.data.DeviceSettings",
        "com.habitspen.core.data.HabitWrites",
        "com.habitspen.core.data.RoutineWrites",
        "com.habitspen.core.data.GroupWrites",
        "com.habitspen.core.data.JournalWrites",
        "com.habitspen.core.data.StoreReads",
        "com.habitspen.core.data.Backups",
        "com.habitspen.core.data.AccountActions",
        "com.habitspen.core.data.AccountDoor",
        "com.habitspen.core.data.SyncDoor",
        "com.habitspen.core.security.AppLock",
        "com.habitspen.core.reminders.Reminders",
        "HabitStore",
        "DeviceSettings",
        "HabitWrites",
        "RoutineWrites",
        "GroupWrites",
        "JournalWrites",
        "StoreReads",
        "Backups",
        "AccountActions",
        "AccountDoor",
        "SyncDoor",
        "AppLock",
        "Reminders",
    )

    fun isPlatformSqliteReference(imported: String): Boolean = imported == ANDROID_SQLITE_DRIVER_FQN ||
        imported == "android.database.sqlite" ||
        imported.startsWith("android.database.sqlite.")

    fun isAndroidxSqliteReference(imported: String): Boolean =
        imported == "androidx.sqlite" || imported.startsWith("androidx.sqlite.")

    fun isOkHttpReference(imported: String): Boolean = imported == "okhttp3" || imported.startsWith("okhttp3.")

    fun isPlatformSqliteCall(methodName: String, resolvedFqn: String?): Boolean = methodName == "AndroidSQLiteDriver" ||
        resolvedFqn?.startsWith("android.database.sqlite.") == true ||
        resolvedFqn?.startsWith(ANDROID_SQLITE_DRIVER_FQN) == true

    fun isLockCall(methodName: String, resolvedFqn: String?): Boolean = when (methodName) {
        "Mutex" -> resolvedFqn == null || resolvedFqn.startsWith("kotlinx.coroutines.sync.")
        "synchronized" -> resolvedFqn == null || resolvedFqn.startsWith("kotlin.")
        else -> false
    }

    fun isCoroutinePrimitiveCall(methodName: String, resolvedFqn: String?): Boolean = when (methodName) {
        "CoroutineScope" -> resolvedFqn == null || resolvedFqn.startsWith("kotlinx.coroutines.")
        "Channel" -> resolvedFqn == null || resolvedFqn.startsWith("kotlinx.coroutines.channels.")
        "MutableSharedFlow" -> resolvedFqn == null || resolvedFqn.startsWith("kotlinx.coroutines.flow.")
        else -> false
    }

    fun isForbiddenStoreType(typeText: String?): Boolean {
        if (typeText == null) return false
        val stripped = typeText.substringBefore('<').substringBefore('?')
        val simple = stripped.substringAfterLast('.')
        return stripped in FORBIDDEN_COMPOSABLE_TYPES || simple in FORBIDDEN_COMPOSABLE_TYPES
    }
}

internal object UiApiMatchers {
    private val WINDOW_DISPLAY_PROPS: Set<String> = setOf(
        "FLAG_SECURE",
        "preferredDisplayModeId",
        "preferredRefreshRate",
    )

    private val WINDOW_DISPLAY_CALLS: Set<String> = setOf(
        "setFrameRate",
        "setFlags",
        "addFlags",
        "clearFlags",
    )

    private val ANIMATION_SPEC_CALLS: Set<String> = setOf(
        "tween",
        "spring",
        "keyframes",
        "snap",
        "infiniteRepeatable",
    )

    private val HAPTIC_IMPORTS: Set<String> = setOf(
        "androidx.compose.ui.platform.LocalHapticFeedback",
        "androidx.compose.ui.hapticfeedback.HapticFeedback",
        "androidx.compose.ui.hapticfeedback.HapticFeedbackType",
        "android.view.HapticFeedbackConstants",
    )

    private val VIBRATOR_IMPORTS: Set<String> = setOf(
        "android.os.Vibrator",
        "android.os.VibratorManager",
    )

    private val REMINDER_IMPORTS: Set<String> = setOf(
        "android.app.AlarmManager",
        "android.app.Notification",
        "android.app.NotificationChannel",
        "android.app.NotificationManager",
        "androidx.core.app.NotificationManagerCompat",
        "android.media.MediaPlayer",
    )

    fun isReminderImport(imported: String): Boolean = imported in REMINDER_IMPORTS

    fun isLockImport(imported: String): Boolean = imported.startsWith("androidx.biometric.")

    fun isAnimationSpecCall(methodName: String, resolvedFqn: String?): Boolean = methodName in ANIMATION_SPEC_CALLS &&
        (resolvedFqn == null || resolvedFqn.startsWith("androidx.compose.animation.core."))

    fun isAnimationWithoutSpec(node: UCallExpression, methodName: String): Boolean = when {
        methodName.startsWith("animate") && methodName.endsWith("AsState") ->
            !hasArgumentNamed(node, "animationSpec")

        methodName == "AnimatedVisibility" ->
            !hasArgumentNamed(node, "enter") || !hasArgumentNamed(node, "exit")

        methodName == "AnimatedContent" ->
            !hasArgumentNamed(node, "transitionSpec")

        else -> false
    }

    fun isHapticImport(imported: String): Boolean = imported in HAPTIC_IMPORTS

    fun isVibratorImport(imported: String): Boolean = imported in VIBRATOR_IMPORTS

    fun isHapticCall(methodName: String): Boolean = methodName == "performHapticFeedback"

    fun isWindowDisplayMember(name: String): Boolean = name in WINDOW_DISPLAY_PROPS

    fun isWindowDisplayCall(methodName: String, resolvedFqn: String?): Boolean = methodName in WINDOW_DISPLAY_CALLS &&
        (
            resolvedFqn == null ||
                resolvedFqn.startsWith("android.view.Window.") ||
                resolvedFqn.startsWith("android.view.Surface.")
        )

    private fun hasArgumentNamed(call: UCallExpression, name: String): Boolean {
        val params = call.resolve()?.parameterList?.parameters
        return call.valueArguments.withIndex().any { (index, arg) ->
            val ktArg = arg.sourcePsi?.parent as? KtValueArgument
            val explicit = ktArg?.getArgumentName()?.asName?.asString()
            explicit == name || (explicit == null && params?.getOrNull(index)?.name == name)
        }
    }
}

internal fun resolveApiCallFqn(node: UCallExpression): String? {
    val method = node.resolve() ?: return null
    val owner = method.containingClass?.qualifiedName
    return if (owner != null) "$owner.${method.name}" else method.name
}
