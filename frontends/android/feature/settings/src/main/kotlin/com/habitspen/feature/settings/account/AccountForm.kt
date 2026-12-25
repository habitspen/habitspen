package com.habitspen.feature.settings.account

import androidx.compose.runtime.Immutable
import com.habitspen.core.model.trimWhiteSpace

private const val MIN_PASSWORD = 8
private const val EMAIL_LABELS = 2

/** The three sheets of the Account page. */
internal enum class AccountSheet { CHANGE_EMAIL, CHANGE_PASSWORD, DELETE_ACCOUNT }

/** A field of those sheets. */
internal enum class AccountField { EMAIL, PASSWORD, NEW_PASSWORD, REPEATED_PASSWORD }

/** What is wrong with a new password, as typed. */
internal enum class PasswordProblem { TOO_SHORT, MISMATCH }

/** A sheet's form. What was typed lives here and never in Android's saved state (C43). */
@Immutable
internal sealed interface AccountForm {
    val isBusy: Boolean

    /** What the server said no with. */
    val problem: String?

    /** Whether the sheet's button can be tapped. */
    val canSubmit: Boolean

    data class Email(
        /** The address the account has now. */
        val current: String,
        val email: String = "",
        val password: String = "",
        val wasLeft: Boolean = false,
        val wasSubmitted: Boolean = false,
        override val isBusy: Boolean = false,
        override val problem: String? = null,
        /** The address the link went to; then the sheet says so. */
        val sentTo: String? = null,
    ) : AccountForm {
        override val canSubmit: Boolean
            get() = !isBusy && isEmailValid(email) && password.isNotEmpty()

        /** Whether to say that the address is wrong: at once when it can only be, else once it was left. */
        val isEmailWrong: Boolean
            get() {
                val typed = email.trimWhiteSpace()
                val isLate = (wasLeft || wasSubmitted) && typed.isNotEmpty()
                return looksWrong(email) || (!isEmailValid(typed) && (isLate || wasSubmitted))
            }
    }

    data class Password(
        val current: String = "",
        val new: String = "",
        val repeated: String = "",
        val wasLeft: Boolean = false,
        val wasSubmitted: Boolean = false,
        override val isBusy: Boolean = false,
        override val problem: String? = null,
    ) : AccountForm {
        override val canSubmit: Boolean
            get() = !isBusy && current.isNotEmpty() && new.length >= MIN_PASSWORD && new == repeated

        val typedProblem: PasswordProblem?
            get() = when {
                !wasLeft && !wasSubmitted -> null
                new.isNotEmpty() && new.length < MIN_PASSWORD -> PasswordProblem.TOO_SHORT
                repeated.isNotEmpty() && new != repeated -> PasswordProblem.MISMATCH
                else -> null
            }
    }

    data class Delete(
        val password: String = "",
        override val isBusy: Boolean = false,
        override val problem: String? = null,
    ) : AccountForm {
        override val canSubmit: Boolean
            get() = !isBusy && password.isNotEmpty()
    }
}

/** Today's check of an address: one `@`, no space, and a domain of two parts or more. */
internal fun isEmailValid(typed: String): Boolean {
    val email = typed.trimWhiteSpace()
    val at = email.indexOf('@')
    if (email.any { it.isWhitespace() } || at <= 0 || at != email.lastIndexOf('@')) return false
    val labels = email.substring(at + 1).split('.')
    return labels.size >= EMAIL_LABELS && labels.all { it.isNotEmpty() }
}

/** True when no further typing can make [typed] an address. */
private fun looksWrong(typed: String): Boolean {
    val email = typed.trimWhiteSpace()
    return email.any { it.isWhitespace() } || email.count { it == '@' } > 1
}
