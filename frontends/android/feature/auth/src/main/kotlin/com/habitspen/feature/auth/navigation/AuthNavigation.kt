package com.habitspen.feature.auth.navigation

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.habitspen.core.data.HabitStore
import com.habitspen.core.model.trimWhiteSpace
import com.habitspen.core.ui.ToastWords
import com.habitspen.feature.auth.R
import com.habitspen.feature.auth.login.DEFAULT_SERVER
import com.habitspen.feature.auth.login.LogInEvent
import com.habitspen.feature.auth.login.LogInPage
import com.habitspen.feature.auth.login.LogInViewModel
import com.habitspen.feature.auth.login.WebPages
import kotlinx.serialization.Serializable
import java.time.Clock

/** The account pages. */
@Serializable
public sealed interface AuthKey : NavKey

/**
 * Logging in and signing up. [signUp] opens it at creating an account; [isFirst] is the page with
 * nothing under it, which shows no Back.
 */
@Serializable
public data class LogInKey(val signUp: Boolean = false, val isFirst: Boolean = false) : AuthKey

/** Asking for the code that lets a new password be chosen. */
@Serializable
public data class ForgotPasswordKey(val server: String, val email: String = "") : AuthKey

/** Typing the code, and then the new password. */
@Serializable
public data class ResetCodeKey(val server: String, val email: String) : AuthKey

/** Where the account pages lead. */
public class AuthLinks(
    /** Closes the page on top. */
    public val onBack: () -> Unit,
    /** What the app has to hear, such as a log-in that went through. */
    public val onMoment: (AccountMoment) -> Unit,
    public val onToast: (ToastWords) -> Unit,
    /** Opens a page over the one that asks, if that one is still on top. */
    public val open: (from: NavKey, to: NavKey) -> Unit,
    /** Closes the pages over Log in. */
    public val onBackToLogIn: () -> Unit,
)

/** Adds the account pages to a back stack. */
public fun EntryProviderScope<NavKey>.authEntries(store: HabitStore, clock: Clock, links: AuthLinks) {
    entry<LogInKey> { key ->
        LogInEntry(factory = logInFactory(store, clock, key, links), key = key, links = links)
    }
    resetEntries(store = store, clock = clock, links = links)
}

private fun logInFactory(store: HabitStore, clock: Clock, key: LogInKey, links: AuthLinks): ViewModelProvider.Factory =
    viewModelFactory {
        initializer {
            LogInViewModel(
                store = store,
                clock = clock,
                saved = createSavedStateHandle(),
                moment = links.onMoment,
                startsAtSignUp = key.signUp,
            )
        }
    }

@Composable
private fun LogInEntry(factory: ViewModelProvider.Factory, key: LogInKey, links: AuthLinks) {
    val model: LogInViewModel = viewModel(factory = factory)
    val state by model.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(model) {
        model.onEvent(LogInEvent.Resumed)
        onPauseOrDispose {}
    }
    val web = rememberWebPages(server = state.server, onToast = links.onToast)
    LogInPage(
        state = state,
        onEvent = model::onEvent,
        onBack = links.onBack.takeUnless { key.isFirst },
        onForgotPassword = {
            links.open(key, ForgotPasswordKey(server = state.server, email = state.email.trimWhiteSpace()))
        },
        web = web,
    )
}

/** The terms and the privacy policy of the server that is typed, opened in the phone's browser. */
@Composable
private fun rememberWebPages(server: String, onToast: (ToastWords) -> Unit): WebPages {
    val context = LocalContext.current
    val base = server.trimWhiteSpace().removeSuffix("/").ifEmpty { DEFAULT_SERVER }
    val terms = "$base/terms"
    val privacy = "$base/privacy"
    val noTerms = stringResource(R.string.auth_terms_no_browser, terms)
    val noPrivacy = stringResource(R.string.auth_privacy_no_browser, privacy)
    return remember(context, base, noTerms, noPrivacy) {
        WebPages(
            openTerms = { if (!openPage(context, terms)) onToast(ToastWords(noTerms)) },
            openPrivacy = { if (!openPage(context, privacy)) onToast(ToastWords(noPrivacy)) },
        )
    }
}

private fun openPage(context: Context, address: String): Boolean = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, address.toUri()))
    true
} catch (_: ActivityNotFoundException) {
    false
}
