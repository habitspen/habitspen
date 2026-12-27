package com.habitspen.feature.settings.account

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.controls.rememberEchoedTextState
import com.habitspen.core.designsystem.icons.HpHabitIcons
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.model.trimWhiteSpace
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.page.AvatarCircle
import com.habitspen.feature.settings.page.Initial
import com.habitspen.feature.settings.page.OutlinePill
import com.habitspen.feature.settings.page.SettingsPageFrame
import com.habitspen.feature.settings.page.SettingsSection
import com.habitspen.feature.settings.page.nameLimit
import com.habitspen.feature.settings.page.settingsCard

private const val NAME_MAX = 100
private val FIELD_HEIGHT = 52.dp
private val FIELD_RADIUS = 16.dp

/** The Account page of an account: profile, password, sign out and deletion (ST-02). */
@Composable
internal fun AccountContent(
    state: AccountUiState,
    onEvent: (AccountEvent) -> Unit,
    onSheet: (AccountSheet) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsPageFrame(title = stringResource(R.string.settings_account), onBack = onBack, modifier = modifier) {
        SettingsSection(
            title = stringResource(R.string.settings_profile_heading),
            description = stringResource(R.string.settings_profile_line),
        ) {
            ProfileCard(state = state, onEvent = onEvent, onSheet = onSheet)
        }
        Spacer(Modifier.height(HpSpace.XL))
        SettingsSection(
            title = stringResource(R.string.settings_password_heading),
            description = stringResource(R.string.settings_password_line),
        ) {
            OutlinePill(
                label = stringResource(R.string.settings_change_password),
                icon = HpUiIcons.KEY,
                onClick = { onSheet(AccountSheet.CHANGE_PASSWORD) },
            )
        }
        Spacer(Modifier.height(HpSpace.XL))
        SettingsSection(
            title = stringResource(R.string.settings_session_heading),
            description = stringResource(R.string.settings_session_line),
        ) {
            OutlinePill(
                label = stringResource(R.string.settings_sign_out),
                icon = null,
                destructive = true,
                onClick = { onEvent(AccountEvent.AskSignOut) },
            )
        }
        Spacer(Modifier.height(HpSpace.XL))
        SettingsSection(
            title = stringResource(R.string.settings_danger_heading),
            description = stringResource(R.string.settings_danger_line),
        ) {
            DeleteCard(onDelete = { onSheet(AccountSheet.DELETE_ACCOUNT) })
        }
    }
}

@Composable
private fun ProfileCard(state: AccountUiState, onEvent: (AccountEvent) -> Unit, onSheet: (AccountSheet) -> Unit) {
    val colors = HpTheme.colors
    Column(modifier = Modifier.fillMaxWidth().settingsCard(colors).padding(HpSpace.L)) {
        Identity(name = state.name, email = state.email)
        BasicText(
            text = stringResource(R.string.settings_name_label),
            style = HpType.body(sizeSp = 14f, weight = FontWeight.Bold, color = colors.muted),
            modifier = Modifier.padding(top = 14.dp, bottom = 6.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
        ) {
            NameField(state = state, onEvent = onEvent, modifier = Modifier.weight(1f).fillMaxHeight())
            SaveButton(state = state, onClick = { onEvent(AccountEvent.SaveName) })
        }
        val problem = state.problem
        if (problem != null) {
            BasicText(
                text = problem,
                style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = colors.destructive),
                modifier = Modifier.padding(top = HpSpace.S),
            )
        }
        OutlinePill(
            label = stringResource(R.string.settings_change_email),
            icon = HpHabitIcons.MAIL,
            onClick = { onSheet(AccountSheet.CHANGE_EMAIL) },
            modifier = Modifier.padding(top = 14.dp),
        )
    }
}

@Composable
private fun Identity(name: String, email: String) {
    val colors = HpTheme.colors
    val shown = name.trimWhiteSpace().ifEmpty { email }
    Row(verticalAlignment = Alignment.CenterVertically) {
        AvatarCircle { Initial(shown) }
        Column(modifier = Modifier.weight(1f).padding(start = 14.dp)) {
            BasicText(
                text = shown,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = HpType.display(sizeSp = 21f, color = colors.ink, letterSpacingSp = -0.3f).forName(shown),
            )
            if (name.trimWhiteSpace().isNotEmpty()) {
                BasicText(
                    text = email,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = HpType.body(sizeSp = 14f, color = colors.muted),
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun NameField(state: AccountUiState, onEvent: (AccountEvent) -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val value = state.typed ?: state.name
    val field = rememberEchoedTextState(value = value, onValueChange = { onEvent(AccountEvent.NameTyped(it)) })
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(FIELD_RADIUS)
    val label = stringResource(R.string.settings_name_label)
    val hint = stringResource(R.string.settings_name_hint)
    val style = HpType.body(
        sizeSp = 17f,
        weight = FontWeight.SemiBold,
        color = colors.ink,
        letterSpacingSp = HpType.FIELD_SPACING,
        lineHeightMultiple = HpType.FIELD_LINE,
    ).forName(value)
    BasicTextField(
        state = field,
        inputTransformation = nameLimit(NAME_MAX),
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = style,
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
        onKeyboardAction = { onEvent(AccountEvent.SaveName) },
        modifier = modifier
            .onFocusChanged { isFocused = it.isFocused }
            .semantics { contentDescription = label },
        decorator = TextFieldDecorator { inner ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = FIELD_HEIGHT)
                    .background(if (colors.isDark) colors.surface else colors.background, shape)
                    .border(
                        width = if (isFocused) 2.dp else 1.dp,
                        color = if (isFocused) colors.accent else colors.hairBorder,
                        shape = shape,
                    )
                    .hpInsideEdge()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (field.text.isEmpty()) {
                    BasicText(
                        text = hint,
                        style = style.copy(color = colors.placeholder, fontWeight = FontWeight.Medium),
                    )
                }
                inner()
            }
        },
    )
}

@Composable
private fun SaveButton(state: AccountUiState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(FIELD_RADIUS)
    val canSave = state.canSave
    val isEdged = canSave && colors.isGlass
    Box(
        modifier = modifier
            .fillMaxHeight()
            .hpPress(onClick = onClick, enabled = canSave)
            .background(if (canSave) colors.reverse else colors.line, shape)
            .then(if (isEdged) Modifier.border(1.dp, colors.raisedBorder, shape) else Modifier)
            .heightIn(min = FIELD_HEIGHT)
            .hpInsideEdge()
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = stringResource(if (state.isSaving) R.string.settings_saving else R.string.settings_save),
            style = HpType.body(
                sizeSp = 16f,
                weight = FontWeight.Bold,
                color = if (canSave) colors.reverseInk else colors.muted,
                textAlign = TextAlign.Center,
            ),
        )
    }
}

@Composable
private fun DeleteCard(onDelete: () -> Unit) {
    val colors = HpTheme.colors
    Column(modifier = Modifier.fillMaxWidth().settingsCard(colors).padding(HpSpace.L)) {
        BasicText(
            text = stringResource(R.string.settings_delete_account_line),
            style = HpType.body(color = colors.ink, lineHeightMultiple = 1.45f),
        )
        OutlinePill(
            label = stringResource(R.string.settings_delete_account),
            icon = HpHabitIcons.TRASH,
            destructive = true,
            onClick = onDelete,
            modifier = Modifier.padding(top = 14.dp),
        )
    }
}
