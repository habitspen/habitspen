import 'package:flutter/material.dart'; // ignore: deprecated_member_use

import '../core/models.dart';
import 'hp_controls.dart';
import 'hp_form_parts.dart';
import 'hp_icons.dart';
import 'hp_theme.dart';

/// A part's heading on Today and Tiles (a group, or Today's Completed): the
/// title in muted 14 px bold and, at the right end, the fold arrow of Tiles'
/// Archived fold (down when open, right when folded). No count (G2, G15).
/// The row, [height] tall, folds or opens the part. [onEdit] adds a pencil
/// after the arrow (Tiles' Group mode, G22).
class HpFoldHeading extends StatelessWidget {
  const HpFoldHeading({
    super.key,
    required this.title,
    required this.open,
    this.onToggle,
    this.padding = EdgeInsets.zero,
    this.onEdit,
    this.editKey,
  });

  /// The row's height: also its tap target.
  static const height = 48.0;

  final String title;
  final bool open;
  final VoidCallback? onToggle;
  final EdgeInsetsGeometry padding;
  final VoidCallback? onEdit;
  final Key? editKey;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final fold = HpPress(
      pressedScale: 0.98,
      semanticLabel: title,
      toggled: open,
      onTap: onToggle,
      child: SizedBox(
        height: height,
        child: Row(
          children: [
            Expanded(
              child: Text(
                title,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: HpType.body(
                  14,
                  weight: FontWeight.w700,
                  color: tokens.mute,
                  letterSpacing: 0.2,
                ),
              ),
            ),
            const SizedBox(width: 8),
            AnimatedRotation(
              turns: open ? 0.25 : 0.0,
              duration: hpDuration(context, const Duration(milliseconds: 240)),
              curve: HpCurves.easeOut,
              child: HpIcon(
                HpIconName.cr,
                size: 16,
                strokeWidth: 2.2,
                color: tokens.mute,
              ),
            ),
          ],
        ),
      ),
    );
    return Padding(
      padding: padding,
      child: onEdit == null
          ? fold
          : Row(
              children: [
                Expanded(child: fold),
                const SizedBox(width: 4),
                HpPress(
                  key: editKey,
                  pressedScale: 0.92,
                  minTap: 48,
                  semanticLabel: 'Rename or delete the group $title',
                  onTap: onEdit,
                  child: Container(
                    width: 40,
                    height: 40,
                    decoration: tokens.raisedDecoration(shape: BoxShape.circle),
                    alignment: Alignment.center,
                    child: HpIcon(
                      HpIconName.pencil,
                      size: 17,
                      strokeWidth: 2.2,
                      color: tokens.on2,
                    ),
                  ),
                ),
              ],
            ),
    );
  }
}

/// Where the Group mode sheet sends the selected habits (G20).
class GroupMove {
  const GroupMove._(this.group, {this.create = false});

  /// Into [group].
  const GroupMove.into(HabitGroup this.group) : create = false;

  /// Out of every group.
  static const ungroup = GroupMove._(null);

  /// Into a new group, named next.
  static const newGroup = GroupMove._(null, create: true);

  final HabitGroup? group;
  final bool create;
}

/// The Group mode sheet: **New group…**, the groups, **No group** (G20).
Future<GroupMove?> showMoveToGroupSheet(
  BuildContext context, {
  required int count,
  required List<HabitGroup> groups,
}) => showHpBottomSheet<GroupMove>(
  context: context,
  tall: false,
  builder: (_) => _MoveToGroupSheet(count: count, groups: groups),
);

class _MoveToGroupSheet extends StatelessWidget {
  const _MoveToGroupSheet({required this.count, required this.groups});

  final int count;
  final List<HabitGroup> groups;

  Widget _row(
    BuildContext context, {
    required Key key,
    required String label,
    required VoidCallback onTap,
    HpIconName? icon,
    bool quiet = false,
  }) {
    final tokens = context.hp;
    final radius = BorderRadius.circular(18);
    return Padding(
      padding: const EdgeInsets.only(bottom: HpSpace.s),
      child: HpPress(
        key: key,
        pressedScale: 0.98,
        semanticLabel: label,
        onTap: onTap,
        child: Container(
          constraints: const BoxConstraints(minHeight: 54),
          padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 10),
          decoration: BoxDecoration(
            color: tokens.card,
            borderRadius: radius,
            border: Border.all(color: tokens.hairBorder),
          ),
          child: Row(
            children: [
              if (icon != null) ...[
                HpIcon(icon, size: 18, strokeWidth: 2.2, color: tokens.on2),
                const SizedBox(width: 10),
              ],
              Expanded(
                child: Text(
                  label,
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                  style: HpType.body(
                    16,
                    weight: FontWeight.w700,
                    color: quiet ? tokens.mute : tokens.ink,
                  ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final nav = Navigator.of(context);
    return ListView(
      shrinkWrap: true,
      padding: EdgeInsets.fromLTRB(
        HpSpace.page,
        HpSpace.l,
        HpSpace.page,
        HpSpace.l + MediaQuery.paddingOf(context).bottom,
      ),
      children: [
        Text(
          'Move $count ${count == 1 ? 'habit' : 'habits'} to',
          style: HpType.display(22, weight: FontWeight.w600, color: tokens.ink),
        ),
        const SizedBox(height: HpSpace.l),
        _row(
          context,
          key: const ValueKey('hp-move-new-group'),
          label: 'New group…',
          icon: HpIconName.plus,
          onTap: () => nav.pop(GroupMove.newGroup),
        ),
        for (final group in groups)
          _row(
            context,
            key: ValueKey('hp-move-to-${group.id}'),
            label: group.name,
            onTap: () => nav.pop(GroupMove.into(group)),
          ),
        _row(
          context,
          key: const ValueKey('hp-move-no-group'),
          label: 'No group',
          quiet: true,
          onTap: () => nav.pop(GroupMove.ungroup),
        ),
      ],
    );
  }
}

/// How the name sheet ended: a [name] to save, or [delete].
typedef GroupNameResult = ({String? name, bool delete});

/// A group's name: new (from Group mode or the habit editor), or renaming
/// [group], which also offers **Delete group** after asking (G13, G22).
/// [problem] says why a name can't be used (`Repository.groupNameProblem`).
/// [habitCount]: the group's habits, archived ones included, for the
/// question before deleting.
Future<GroupNameResult?> showGroupNameSheet(
  BuildContext context, {
  required String? Function(String name) problem,
  HabitGroup? group,
  int habitCount = 0,
}) => showHpBottomSheet<GroupNameResult>(
  context: context,
  tall: false,
  builder: (_) =>
      _GroupNameSheet(problem: problem, group: group, habitCount: habitCount),
);

class _GroupNameSheet extends StatefulWidget {
  const _GroupNameSheet({
    required this.problem,
    required this.group,
    required this.habitCount,
  });

  final String? Function(String name) problem;
  final HabitGroup? group;
  final int habitCount;

  @override
  State<_GroupNameSheet> createState() => _GroupNameSheetState();
}

class _GroupNameSheetState extends State<_GroupNameSheet> {
  late final TextEditingController _name = TextEditingController(
    text: widget.group?.name ?? '',
  );
  String? _error;
  bool _confirmDelete = false;

  bool get _isNew => widget.group == null;

  @override
  void dispose() {
    _name.dispose();
    super.dispose();
  }

  void _save() {
    final problem = widget.problem(_name.text);
    if (problem != null) {
      setState(() => _error = problem);
      return;
    }
    Navigator.of(context).pop((name: _name.text.trim(), delete: false));
  }

  String get _deleteBody => switch (widget.habitCount) {
    0 => 'It has no habits.',
    1 => 'Its habit stays, without a group.',
    final n => 'Its $n habits stay, without a group.',
  };

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final nav = Navigator.of(context);
    final group = widget.group;
    return PopScope(
      canPop: !_confirmDelete,
      onPopInvokedWithResult: (didPop, _) {
        if (!didPop) setState(() => _confirmDelete = false);
      },
      child: Stack(
        children: [
          Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              HpEditorHeader(
                title: _isNew ? 'New group' : 'Edit group',
                saveLabel: _isNew ? 'Create' : 'Save',
                canSave: _name.text.trim().isNotEmpty,
                onSave: _save,
                onCancel: () => nav.pop(),
              ),
              Flexible(
                child: ListView(
                  shrinkWrap: true,
                  padding: EdgeInsets.fromLTRB(
                    HpSpace.page,
                    HpSpace.l,
                    HpSpace.page,
                    HpSpace.l + MediaQuery.paddingOf(context).bottom,
                  ),
                  children: [
                    HpFormSection(
                      label: 'Name',
                      trailing: HpFieldValue(
                        '${hpTextLength(_name.text)}/$maxGroupNameLength',
                        muted: true,
                      ),
                      hint: _error,
                      hintKey: const ValueKey('hp-group-name-error'),
                      hintIsError: true,
                      child: HpNameInput(
                        key: const ValueKey('hp-group-name'),
                        controller: _name,
                        hint: 'e.g. Health',
                        softMax: maxGroupNameLength,
                        hardMax: maxGroupNameLength,
                        onChanged: () => setState(() => _error = null),
                      ),
                    ),
                    if (group != null) ...[
                      const SizedBox(height: HpSpace.l),
                      HpPress(
                        key: const ValueKey('hp-group-delete'),
                        pressedScale: 0.97,
                        semanticLabel: 'Delete group',
                        onTap: () => setState(() => _confirmDelete = true),
                        child: Container(
                          height: 48,
                          alignment: Alignment.center,
                          child: Text(
                            'Delete group',
                            style: HpType.body(
                              16,
                              weight: FontWeight.w700,
                              color: tokens.del,
                            ),
                          ),
                        ),
                      ),
                    ],
                  ],
                ),
              ),
            ],
          ),
          if (_confirmDelete && group != null)
            HpConfirmOverlay(
              key: const ValueKey('hp-group-delete-confirm'),
              title: 'Delete the group ${group.name}?',
              body: _deleteBody,
              ctaLabel: 'Delete group',
              keepLabel: 'Keep it',
              onConfirm: () => nav.pop((name: null, delete: true)),
              onCancel: () => setState(() => _confirmDelete = false),
            ),
        ],
      ),
    );
  }
}
