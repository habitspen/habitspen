package com.habitspen.feature.auth.reset

import androidx.compose.runtime.Immutable
import com.habitspen.core.data.ResetTicket

/** How many digits the emailed code has. */
internal const val CODE_LENGTH: Int = 6

/** Why something on the way to a new password didn't work. */
@Immutable
internal sealed interface ResetMistake {
    /** As the server or the data layer put it. */
    data class Said(val text: String) : ResetMistake

    data object NoEmail : ResetMistake

    /** Fewer than six digits and **Verify code**. */
    data object ShortCode : ResetMistake

    data object NoPassword : ResetMistake

    /** The two passwords differ. */
    data object Mismatch : ResetMistake
}

/** The page that asks where to send the code. */
internal data class ForgotUiState(
    val email: String = "",
    val isBusy: Boolean = false,
    val mistake: ResetMistake? = null,
    /** Seconds until another code may be asked for. */
    val wait: Int = 0,
    /** A code went to this address: the page for it opens. */
    val codeSentTo: String? = null,
)

internal sealed interface ForgotEvent {
    data class Typed(val email: String) : ForgotEvent

    /** **Send reset code**. */
    data object Send : ForgotEvent

    /** The page for the code is open. */
    data object Opened : ForgotEvent

    /** The app is in front again. */
    data object Resumed : ForgotEvent
}

/** What the six boxes are doing. */
internal enum class CodePhase { IDLE, VERIFYING, ACCEPTED, FAILED }

/** A note under the boxes that isn't a mistake. */
internal enum class CodeNote { SENT_AGAIN, TRY_NOW }

/** The page that takes the code. */
@Immutable
internal data class CodeUiState(
    /** The digits typed; never saved (C43). */
    val code: String = "",
    val phase: CodePhase = CodePhase.IDLE,
    val mistake: ResetMistake? = null,
    val note: CodeNote? = null,
    val isResending: Boolean = false,
    /** Seconds until **Resend code** may be pressed. */
    val resendWait: Int = 0,
    /** The code was right: the page for the new password takes this one's place. */
    val ticket: ResetTicket? = null,
)

internal sealed interface CodeEvent {
    data class Typed(val text: String) : CodeEvent

    /** **Verify code**. */
    data object Check : CodeEvent

    data object Resend : CodeEvent

    /** The app is in front again. */
    data object Resumed : CodeEvent
}

/** Where choosing the new password has got to. */
internal enum class NewPasswordStep { FORM, DONE, EXPIRED }

/** The page that takes the new password. */
internal data class NewPasswordUiState(
    /** Never saved (C43), and neither is [repeat]. */
    val password: String = "",
    val repeat: String = "",
    val isBusy: Boolean = false,
    val mistake: ResetMistake? = null,
    val step: NewPasswordStep = NewPasswordStep.FORM,
)

internal sealed interface NewPasswordEvent {
    data class Typed(val password: String) : NewPasswordEvent

    data class TypedRepeat(val password: String) : NewPasswordEvent

    /** **Set new password**. */
    data object Submit : NewPasswordEvent
}

/** Where the pages after the right code lead. */
internal class NewPasswordLinks(
    /** To the page under this one, to ask for another code. */
    val onBack: () -> Unit,
    /** To the page that logs in. */
    val onLogIn: () -> Unit,
)
