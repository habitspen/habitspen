package com.habitspen.feature.settings.account

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.groupDigits
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.page.ConfirmAnswer
import com.habitspen.feature.settings.page.ConfirmCard

/**
 * **Sign out of this phone?** (ST-02), with what would be lost. While a guest's data is still on its
 * way into the account it asks once more (04c §2.3, choice C14).
 */
@Composable
internal fun SignOutCard(question: SignOutQuestion, onEvent: (AccountEvent) -> Unit) {
    val unfinished = question.unfinishedFor
    val answer = when {
        question.isSigningOut -> R.string.settings_signing_out
        unfinished != null -> R.string.settings_log_out_anyway
        else -> R.string.settings_sign_out
    }
    ConfirmCard(
        title = stringResource(R.string.settings_sign_out_title),
        body = when {
            unfinished != null -> AnnotatedString(stringResource(R.string.settings_unfinished_move, unfinished))
            question.waiting > 0 -> wouldBeLost(question.waiting)
            else -> AnnotatedString(stringResource(R.string.settings_sign_out_safe))
        },
        answer = ConfirmAnswer(label = stringResource(answer), isDestructive = true, isBusy = question.isSigningOut),
        cancel = stringResource(R.string.settings_stay_signed_in),
        onConfirm = { onEvent(AccountEvent.SignOut) },
        onCancel = { onEvent(AccountEvent.StaySignedIn) },
    )
}

/** The sentence about changes that haven't synced, with their number in red. */
@Composable
private fun wouldBeLost(waiting: Int): AnnotatedString {
    val number = groupDigits(waiting)
    val changes = pluralStringResource(id = R.plurals.settings_count_changes, count = waiting, number)
    val sentence = pluralStringResource(id = R.plurals.settings_sign_out_waiting, count = waiting, changes)
    val red = SpanStyle(fontWeight = FontWeight.Bold, color = HpTheme.colors.destructive)
    val at = sentence.indexOf(changes)
    return buildAnnotatedString {
        append(sentence.substring(startIndex = 0, endIndex = at))
        withStyle(red) { append(changes) }
        append(sentence.substring(at + changes.length))
    }
}
