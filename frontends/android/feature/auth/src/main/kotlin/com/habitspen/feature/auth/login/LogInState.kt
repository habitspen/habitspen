package com.habitspen.feature.auth.login

import androidx.compose.runtime.Immutable
import com.habitspen.core.data.SessionEnd
import com.habitspen.core.model.trimWhiteSpace

/** The server an account is on, unless another one is typed. */
internal const val DEFAULT_SERVER: String = "https://web.habitspen.com"

/** The fields of the page. */
internal enum class LogInField { NAME, EMAIL, PASSWORD, SERVER }

/** Which of the fields a mistake is about. */
internal enum class Blame { BOTH, PASSWORD, EMAIL, NEITHER }

/** The words of a mistake: the server's own, or one of the app's. */
@Immutable
internal sealed interface Words {
    /** As the server or the data layer put it. */
    data class Said(val text: String) : Words

    /** A field was left empty. */
    data object Empty : Words

    /** A new password of under eight characters. */
    data object ShortPassword : Words
}

/** What stands in red below the fields, or for an address not confirmed yet, as a note. */
internal data class Mistake(val words: Words, val blame: Blame = Blame.BOTH) {
    /** An address that has not been confirmed: a new link can be sent. */
    val isUnconfirmed: Boolean
        get() = blame == Blame.NEITHER
}

/** A note below the fields that isn't a mistake. */
@Immutable
internal sealed interface Note {
    /** What the server said to sending the link again. */
    data class Said(val text: String) : Note

    /** The account a guest made is confirmed now. */
    data object Confirmed : Note

    /** A wait ran out. */
    data object TryAgainNow : Note
}

/** The question a log-in can't go on without (GU-05, C14). */
@Immutable
internal sealed interface Question {
    val isBusy: Boolean

    /** A guest's phone holds data: does it go into the account? [isRemoving] asks a second time. */
    data class Bring(
        /** What the phone holds: "12 habits, 3 routines and 40 journal entries". */
        val summary: String,
        val email: String,
        /** What the backup file is offered as. */
        val fileName: String,
        val isRemoving: Boolean = false,
        override val isBusy: Boolean = false,
        /** Why the last answer didn't work. */
        val problem: String? = null,
    ) : Question

    /** The phone still holds data on its way into [email]'s account. */
    data class Unfinished(val email: String, override val isBusy: Boolean = false) : Question
}

/** A backup file was written from the question, or wasn't; [number] makes each one new. */
internal data class BackupNews(val number: Int, val isSaved: Boolean)

/** Everything the page of logging in and signing up shows. */
internal data class LogInUiState(
    val signUp: Boolean = false,
    val isGuest: Boolean = false,
    /** The address a guest made an account on, which now only has to be confirmed. */
    val waitingEmail: String? = null,
    val name: String = "",
    val email: String = "",
    /** Never saved (C43). */
    val password: String = "",
    val server: String = DEFAULT_SERVER,
    val showsServer: Boolean = false,
    val canSignUp: Boolean = true,
    val canReset: Boolean = true,
    /** Nobody's data is on the phone, so it can start without an account. */
    val hasNoData: Boolean = false,
    val isBusy: Boolean = false,
    /** Logged in: the page only waits to be taken away. */
    val isDone: Boolean = false,
    val mistake: Mistake? = null,
    val note: Note? = null,
    /** Why the phone isn't signed in any more. */
    val ended: SessionEnd? = null,
    /** Seconds until **Log in** or **Create account** may be pressed again. */
    val submitWait: Int = 0,
    /** Seconds until the confirmation link may be sent again. */
    val resendWait: Int = 0,
    /** The address a confirmation link went to; then the page says to check it. */
    val sentTo: String? = null,
    val question: Question? = null,
    val backup: BackupNews? = null,
) {
    /** A server of one's own is typed. */
    val hasOwnServer: Boolean
        get() = server.trimWhiteSpace().let { it.isNotEmpty() && it.removeSuffix("/") != DEFAULT_SERVER }
}

/** What the person does on the page. */
internal sealed interface LogInEvent {
    /** What is pressed on a card that asks. */
    sealed interface Answering : LogInEvent

    data class Typed(val field: LogInField, val text: String) : LogInEvent

    data class SwitchMode(val signUp: Boolean) : LogInEvent

    /** **Log in** or **Create account**. */
    data object Submit : LogInEvent

    /** **Send a new link**, under an unconfirmed address. */
    data object SendNewLink : LogInEvent

    /** **Send it again**, on the page that says to check the email. */
    data object SendAgain : LogInEvent

    data object BackToLogIn : LogInEvent

    data object ToggleServer : LogInEvent

    /** The server's address was typed: ask what it offers. */
    data object ServerTyped : LogInEvent

    /** The app is in front again. */
    data object Resumed : LogInEvent

    data object StartWithoutAccount : LogInEvent

    /** **Add them to my account**. */
    data object AddPhoneData : Answering

    /** **Use only my account's data**: asks once more. */
    data object AskToRemove : Answering

    /** **Back**, from asking to remove. */
    data object BackInQuestion : Answering

    /** **Remove and log in**. */
    data object RemoveAndLogIn : Answering

    /** **Cancel**, Back, or a tap beside the question. */
    data object CancelQuestion : Answering

    /** A file was picked for the backup of the phone's data. */
    data class SaveBackup(val target: BackupTarget) : Answering

    /** **Log in to <email>**, from a move that was never finished. */
    data object LogInToFinish : Answering

    /** **Delete from this phone**, what never reached that account. */
    data object DeleteUnfinished : Answering
}
