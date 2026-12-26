package com.habitspen.feature.settings.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.habitspen.core.data.HabitStore
import com.habitspen.core.reminders.Reminders
import com.habitspen.core.security.AppLock
import com.habitspen.core.ui.ToastWords
import com.habitspen.feature.settings.about.AboutScreen
import com.habitspen.feature.settings.about.LicenceText
import com.habitspen.feature.settings.about.LicenceTextPage
import com.habitspen.feature.settings.about.LicencesPage
import com.habitspen.feature.settings.account.AccountScreen
import com.habitspen.feature.settings.account.AccountSheetViewModel
import com.habitspen.feature.settings.account.AccountViewModel
import com.habitspen.feature.settings.ai.AiLinks
import com.habitspen.feature.settings.ai.AiScreen
import com.habitspen.feature.settings.ai.AiViewModel
import com.habitspen.feature.settings.ai.NewKeyViewModel
import com.habitspen.feature.settings.appearance.AppearanceScreen
import com.habitspen.feature.settings.appearance.AppearanceViewModel
import com.habitspen.feature.settings.data.DataScreen
import com.habitspen.feature.settings.data.DataViewModel
import com.habitspen.feature.settings.data.Documents
import com.habitspen.feature.settings.data.SyncViewModel
import com.habitspen.feature.settings.guest.GuestAccountPage
import com.habitspen.feature.settings.guest.GuestAiPage
import com.habitspen.feature.settings.guest.GuestPrivacyPage
import com.habitspen.feature.settings.index.IndexViewModel
import com.habitspen.feature.settings.index.SettingsIndex
import com.habitspen.feature.settings.lock.LockSectionScreen
import com.habitspen.feature.settings.lock.LockViewModel
import com.habitspen.feature.settings.notifications.NotificationsScreen
import com.habitspen.feature.settings.notifications.NotificationsViewModel
import com.habitspen.feature.settings.privacy.ActivityViewModel
import com.habitspen.feature.settings.privacy.PrivacyScreen
import com.habitspen.feature.settings.privacy.SecurityViewModel
import kotlinx.serialization.Serializable
import java.time.Clock

/** The screens Settings puts on the back stack (ADR 0005). */
public sealed interface SettingsKey : NavKey

/** The pages the Settings tab opens. */
public enum class SettingsPage {
    /** Who uses the phone. */
    ACCOUNT,

    /** Theme, accent colour, motion and feel. */
    APPEARANCE,

    /** Whether reminders come through, and what rings. */
    NOTIFICATIONS,

    /** App Lock; devices and activity from Stage E. */
    PRIVACY,

    /** The backup file and what goes with it. */
    DATA,

    /** AI assistants. */
    AI,

    /** Policy, terms, help, licences and the version. */
    ABOUT,
}

/** One page of Settings. */
@Serializable
public data class SettingsPageKey(
    /** Which. */
    val page: SettingsPage,
) : SettingsKey

/** **Open-source licences**. */
@Serializable
public data object LicencesKey : SettingsKey

/** The words of one licence. */
@Serializable
public data class LicenceKey(
    /** Its name in the app's list. */
    val licence: String,
) : SettingsKey

/** Where Settings leads, and where its messages go. */
public data class SettingsLinks(
    /** Opens a page over the tabs. */
    val onOpen: (SettingsKey) -> Unit,
    /** Opens logging in, or with `signUp` creating an account. */
    val onAccount: (signUp: Boolean) -> Unit,
    /** Shows a toast. */
    val onToast: (ToastWords) -> Unit,
    /** Where the page **Notifications** leads. */
    val notifications: NotificationsLinks,
    /** True while a new access key is on the screen, which stays out of the recent apps (C45). */
    val onSecretShown: (Boolean) -> Unit = {},
)

/** Where **What rings** leads. */
public data class NotificationsLinks(
    /** Opens the editor of the habit with this ID over the page. */
    val onEditHabit: (String) -> Unit,
    /** Opens the editor of the Routine with this ID over the page. */
    val onEditRoutine: (String) -> Unit,
    /** Closes the page and shows the Tiles tab. */
    val onOpenTiles: () -> Unit,
)

/** Makes the Settings tab's state holder. */
public fun settingsViewModelFactory(store: HabitStore, lock: AppLock): ViewModelProvider.Factory = viewModelFactory {
    initializer { LockViewModel(store, lock) }
    initializer { IndexViewModel(store) }
}

/** The Settings tab, with the factory of [settingsViewModelFactory]. */
@Composable
public fun SettingsTab(
    factory: ViewModelProvider.Factory,
    links: SettingsLinks,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
) {
    val model: LockViewModel = viewModel(factory = factory)
    val state by model.state.collectAsStateWithLifecycle()
    val indexModel: IndexViewModel = viewModel(factory = factory)
    val index by indexModel.state.collectAsStateWithLifecycle()
    SettingsIndex(
        version = appVersion(),
        onOpen = { links.onOpen(SettingsPageKey(it)) },
        onAccount = links.onAccount,
        bottomInset = bottomInset,
        modifier = modifier,
        isLocked = state.isOn,
        index = index,
    )
}

/** The feature's entries: the pages over the tabs. [onBack] closes the one on top. */
public fun EntryProviderScope<NavKey>.settingsEntries(
    store: HabitStore,
    clock: Clock,
    reminders: Reminders,
    lock: AppLock,
    links: SettingsLinks,
    onBack: () -> Unit,
) {
    entry<SettingsPageKey> { key ->
        // Who uses the phone decides what four of the pages show.
        val indexModel = viewModel { IndexViewModel(store) }
        val index by indexModel.state.collectAsStateWithLifecycle()
        val isAccount = index.account != null
        when (key.page) {
            SettingsPage.ACCOUNT -> if (isAccount) {
                AccountScreen(
                    viewModel = viewModel { AccountViewModel(store) },
                    sheets = viewModel { AccountSheetViewModel(store) },
                    onBack = onBack,
                    onToast = links.onToast,
                )
            } else {
                GuestAccountPage(onBack = onBack, onAccount = links.onAccount, pendingEmail = index.pendingEmail)
            }

            SettingsPage.APPEARANCE ->
                AppearanceScreen(viewModel { AppearanceViewModel(store) }, onBack = onBack, onToast = links.onToast)

            SettingsPage.NOTIFICATIONS -> {
                val model = viewModel { NotificationsViewModel(store, reminders) }
                NotificationsScreen(viewModel = model, links = links.notifications, onBack = onBack)
            }

            SettingsPage.PRIVACY -> PrivacyEntry(
                lock = viewModel { LockViewModel(store, lock) },
                security = accountViewModel(isAccount) { SecurityViewModel(store, clock) },
                activity = accountViewModel(isAccount) { ActivityViewModel(store, clock) },
                links = links,
                onBack = onBack,
            )

            SettingsPage.DATA -> {
                val documents = rememberDocuments()
                DataScreen(
                    viewModel = viewModel { DataViewModel(store, documents, clock) },
                    onBack = onBack,
                    onAccount = links.onAccount,
                    onToast = links.onToast,
                    pendingEmail = index.pendingEmail,
                    sync = accountViewModel(isAccount) { SyncViewModel(store, clock) },
                )
            }

            SettingsPage.AI -> AiEntry(
                pendingEmail = index.pendingEmail,
                ai = accountViewModel(isAccount) { AiViewModel(store, clock) },
                newKey = accountViewModel(isAccount) { NewKeyViewModel(store) },
                links = links,
                onBack = onBack,
            )

            SettingsPage.ABOUT -> AboutScreen(
                version = appVersion(),
                onBack = onBack,
                onLicences = { links.onOpen(LicencesKey) },
                onToast = links.onToast,
                server = index.server,
            )
        }
    }
    licenceEntries(links, onBack)
}

private fun EntryProviderScope<NavKey>.licenceEntries(links: SettingsLinks, onBack: () -> Unit) {
    entry<LicencesKey> {
        LicencesPage(onBack = onBack, onOpen = { licence -> links.onOpen(LicenceKey(licence.name)) })
    }
    entry<LicenceKey> { key -> LicenceTextPage(licence = LicenceText.valueOf(key.licence), onBack = onBack) }
}

/** A state holder that only an account has; a guest gets none. */
@Composable
private inline fun <reified T : ViewModel> accountViewModel(isAccount: Boolean, crossinline make: () -> T): T? =
    if (isAccount) viewModel { make() } else null

/** **AI & MCP**: a guest's page only says that it needs an account. */
@Composable
private fun AiEntry(
    ai: AiViewModel?,
    newKey: NewKeyViewModel?,
    links: SettingsLinks,
    onBack: () -> Unit,
    pendingEmail: String?,
) {
    if (ai != null && newKey != null) {
        val own = AiLinks(onBack = onBack, onToast = links.onToast, onSecretShown = links.onSecretShown)
        AiScreen(ai = ai, newKey = newKey, links = own)
    } else {
        GuestAiPage(onBack = onBack, onAccount = links.onAccount, pendingEmail = pendingEmail)
    }
}

/** **Privacy & security**: an account's has devices and activity below the lock, a guest's a note. */
@Composable
private fun PrivacyEntry(
    lock: LockViewModel,
    security: SecurityViewModel?,
    activity: ActivityViewModel?,
    links: SettingsLinks,
    onBack: () -> Unit,
) {
    val section: @Composable () -> Unit = {
        LockSectionScreen(viewModel = lock, onToast = links.onToast, modifier = Modifier.padding(bottom = 26.dp))
    }
    if (security != null && activity != null) {
        PrivacyScreen(
            security = security,
            activity = activity,
            onBack = onBack,
            onToast = links.onToast,
            lock = section,
        )
    } else {
        GuestPrivacyPage(onBack = onBack, lock = section)
    }
}

/** The phone's files, as the backup buttons reach them. */
@Composable
private fun rememberDocuments(): Documents {
    val context = LocalContext.current.applicationContext
    return remember(context) { Documents.of(context.contentResolver) }
}

/** The version a person knows the app by, without a build number. */
@Composable
private fun appVersion(): String {
    val context = LocalContext.current
    return remember(context) {
        val name = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        name.substringBefore('+')
    }
}
