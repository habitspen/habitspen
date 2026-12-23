package com.habitspen.feature.tiles.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.habitspen.core.designsystem.controls.HpEditorHeader
import com.habitspen.core.designsystem.controls.HpFormSection
import com.habitspen.core.designsystem.controls.HpNameInput
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.domain.groups.MAX_GROUP_NAME
import com.habitspen.core.domain.groups.groupNameProblem
import com.habitspen.core.model.Group
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.codePointLength
import com.habitspen.core.model.trimWhiteSpace
import com.habitspen.core.ui.groupNameProblemText
import com.habitspen.feature.tiles.R

/**
 * A Group's name with Cancel and Save (`showGroupNameSheet`, G21). [onSave] gets the trimmed name
 * once the rules of a Group name pass; [below] adds what an existing Group can also do.
 */
@Composable
internal fun GroupForm(
    labels: GroupFormLabels,
    groups: List<Group>,
    onSave: (String) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    renaming: Group? = null,
    nameModifier: Modifier = Modifier,
    below: @Composable ColumnScope.() -> Unit = {},
) {
    var name by rememberSaveable { mutableStateOf(renaming?.name.orEmpty()) }
    var showProblem by rememberSaveable { mutableStateOf(false) }
    val id: GroupId? = renaming?.id
    val problem = if (showProblem) groupNameProblem(name = name, groups = groups, renaming = id) else null
    val save = {
        if (groupNameProblem(name = name, groups = groups, renaming = id) == null) {
            onSave(name.trimWhiteSpace())
        } else {
            showProblem = true
        }
    }
    Column(
        modifier = modifier.fillMaxWidth().padding(bottom = HpSpace.L),
        verticalArrangement = Arrangement.spacedBy(HpSpace.L),
    ) {
        HpEditorHeader(
            title = labels.title,
            saveLabel = labels.save,
            saveEnabled = name.trimWhiteSpace().isNotEmpty(),
            onSave = save,
            onCancel = onCancel,
        )
        HpFormSection(
            modifier = Modifier.padding(horizontal = HpSpace.PAGE_PADDING),
            title = stringResource(R.string.tiles_name),
            trailing = stringResource(R.string.tiles_count, name.codePointLength(), MAX_GROUP_NAME),
            trailingMuted = true,
            hint = problem?.let { groupNameProblemText(it) },
            hintIsError = true,
        ) {
            HpNameInput(
                value = name,
                onValueChange = {
                    name = it
                    showProblem = false
                },
                softMax = MAX_GROUP_NAME,
                hardMax = MAX_GROUP_NAME,
                placeholder = stringResource(R.string.tiles_group_placeholder),
                modifier = nameModifier,
                onImeAction = save,
                large = true,
            )
        }
        below()
    }
}
