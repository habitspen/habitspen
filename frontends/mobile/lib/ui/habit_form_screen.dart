import 'package:flutter/material.dart'; // ignore: deprecated_member_use

import '../app_controller.dart';
import '../core/dates.dart';
import '../core/models.dart';
import '../core/scoring.dart' show changeWeekdays;
import '../data/repository.dart';
import '../data/routine.dart';
import 'group_ui.dart';
import 'habit_detail_screen.dart';
import 'hp_controls.dart';
import 'hp_form_parts.dart';
import 'hp_icons.dart';
import 'hp_theme.dart';

/// Opens the Habits Pen Habit editor as a white rounded bottom sheet.
/// Returns `'saved'`, `'archived'`, `'deleted'`, or `null` if cancelled.
Future<String?> editHabitSheet(
  BuildContext context, {
  Habit? habit,
  bool showHistoryLink = false,
  ValueChanged<String>? onOpenDay,
}) {
  return showHpBottomSheet<String>(
    context: context,
    tall: true,
    guardedDrag: true,
    freezeBackground: true,
    builder: (sheetContext) => HabitEditorSheetBody(
      habit: habit,
      showHistoryLink: showHistoryLink,
      onOpenDay: onOpenDay,
      outerContext: context,
    ),
  );
}

/// Kept as a light full-screen wrapper for any route that navigates directly.
class HabitFormScreen extends StatelessWidget {
  const HabitFormScreen({super.key, this.habit});

  final Habit? habit;

  @override
  Widget build(BuildContext context) {
    return HpSurface(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        body: SafeArea(
          child: HabitEditorSheetBody(habit: habit, outerContext: context),
        ),
      ),
    );
  }
}

/// Habits Pen Habit editor sheet body (matches `HabitEdit.dc.html` & web `editors.tsx`).
///
/// With unsaved changes, Cancel, Android Back, a tap on the backdrop and a
/// swipe down ask "Discard unsaved changes?" first; Back while a confirmation
/// card is showing closes only that card.
class HabitEditorSheetBody extends StatefulWidget {
  const HabitEditorSheetBody({
    super.key,
    this.habit,
    this.showHistoryLink = false,
    this.onOpenDay,
    this.outerContext,
  });

  final Habit? habit;
  final bool showHistoryLink;
  final ValueChanged<String>? onOpenDay;
  final BuildContext? outerContext;

  @override
  State<HabitEditorSheetBody> createState() => _HabitEditorSheetBodyState();
}

class _HabitEditorSheetBodyState extends State<HabitEditorSheetBody>
    with SingleTickerProviderStateMixin {
  late final TextEditingController _name;
  late String _origName;
  late final TextEditingController _description;
  late String _origDescription;
  late String _icon;
  late String _origIcon;
  late String _color;
  late String _origColor;
  late HabitKind _kind;
  late int _weight;
  late int _origWeight;
  late int _weekdays;
  late int _origWeekdays;
  late bool _reminder;
  late bool _origReminder;
  late int _mins;
  late int _origMins;
  late String _tileSize;
  late String _origTileSize;
  late List<String> _routineIds;
  late List<String> _origRoutineIds;

  /// The habit's group (G21), or a new one named [_newGroupName] that is
  /// made when the habit is saved (a new group always has a habit).
  String? _groupId;
  String? _origGroupId;
  String? _newGroupName;

  bool _confirmDelete = false;

  /// "More options" (description, importance, routines, reminder) unfolded.
  bool _moreOpen = false;
  bool _askDiscard = false;
  bool _seededRoutines = false;
  String? _error;

  Animation<double>? _routeAnim;
  bool _bodyReady = false;
  late final AnimationController _revealCtrl = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 220),
    value: 1.0,
  );
  late final CurvedAnimation _revealAnim = CurvedAnimation(
    parent: _revealCtrl,
    curve: Curves.easeOutCubic,
  );

  bool get _isNew => widget.habit == null;

  @override
  void initState() {
    super.initState();
    final h = widget.habit;
    if (h == null) {
      _origName = '';
      _name = TextEditingController();
      _origDescription = '';
      _description = TextEditingController();
      _icon = _origIcon = 'sun';
      _color = _origColor = 'blue';
      _kind = HabitKind.check;
      _weight = _origWeight = 2;
      _weekdays = _origWeekdays = 127;
      _reminder = _origReminder = false;
      _mins = _origMins = 8 * 60;
      // New habits get a full-width tile on Today (owner, 16 Dec 2026); the
      // size can still be changed there with Edit layout.
      _tileSize = _origTileSize = 'wide';
      _routineIds = [];
      _origRoutineIds = const [];
      _groupId = _origGroupId = null;
    } else {
      _origName = h.name;
      _name = TextEditingController(text: h.name);
      _origDescription = h.description;
      _description = TextEditingController(text: h.description);
      _icon = _origIcon = hpHabitIconNames.contains(h.icon) ? h.icon : '';
      _color = _origColor = hpNormalizeColor(h.color, fallback: 'blue');
      _kind = h.kind;
      _weight = _origWeight = h.weight.clamp(1, 3);
      _weekdays = _origWeekdays = h.currentWeekdays;
      final parsed = hpClockToMins(h.reminderTime);
      _reminder = _origReminder = parsed != null;
      _mins = _origMins = parsed ?? 8 * 60;
      _tileSize = _origTileSize = normalizeTileSize(h.tileSize);
      _routineIds = [...h.effectiveCategoryIds];
      _origRoutineIds = [...h.effectiveCategoryIds];
      _groupId = _origGroupId = h.groupId;
    }
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    final route = ModalRoute.of(context);
    final anim = route?.animation;
    if (anim != _routeAnim) {
      _routeAnim?.removeListener(_onRouteTick);
      _routeAnim?.removeStatusListener(_onRouteStatus);
      _routeAnim = anim;
      final immediate =
          route == null || route.isFirst || anim == null || hpNoMotion(context);
      if (immediate) {
        _bodyReady = true;
        _revealCtrl.value = 1.0;
      } else {
        _bodyReady = false;
        _revealCtrl.value = 0.0;
        anim.addListener(_onRouteTick);
        anim.addStatusListener(_onRouteStatus);
        WidgetsBinding.instance.addPostFrameCallback((_) {
          if (!mounted || _bodyReady) return;
          final current = _routeAnim;
          if (current == null || current.isCompleted || current.value >= 0.55) {
            _markBodyReady();
          }
        });
      }
    } else if (!_bodyReady && hpNoMotion(context)) {
      _bodyReady = true;
      _revealCtrl.value = 1.0;
    }
    if (_seededRoutines) return;
    _seededRoutines = true;
    // A routine deleted (here or on another device) leaves its id on the
    // habit: drop it, so it neither shows nor makes the editor look edited.
    final repo = AppScope.read(context).repository;
    final live = {
      for (final r in repo.categories)
        if (!r.deleted) r.id,
    };
    _routineIds = [
      for (final id in _routineIds)
        if (live.contains(id)) id,
    ];
    _origRoutineIds = [..._routineIds];
    // Likewise a group that is gone: the habit shows as without a group.
    if (!repo.groups.any((g) => g.id == _groupId)) _groupId = null;
    _origGroupId = _groupId;
  }

  void _onRouteTick() {
    if (!_bodyReady && mounted && (_routeAnim?.value ?? 1.0) >= 0.55) {
      _markBodyReady();
    }
  }

  void _onRouteStatus(AnimationStatus status) {
    if (status == AnimationStatus.completed && !_bodyReady && mounted) {
      _markBodyReady();
    }
  }

  void _markBodyReady() {
    if (_bodyReady || !mounted) return;
    _routeAnim?.removeListener(_onRouteTick);
    _routeAnim?.removeStatusListener(_onRouteStatus);
    setState(() => _bodyReady = true);
    final dur = hpFadeDuration(context, const Duration(milliseconds: 220));
    if (dur == Duration.zero) {
      _revealCtrl.value = 1.0;
    } else {
      _revealCtrl
        ..duration = dur
        ..forward(from: 0.0);
    }
  }

  @override
  void dispose() {
    _routeAnim?.removeListener(_onRouteTick);
    _routeAnim?.removeStatusListener(_onRouteStatus);
    _revealAnim.dispose();
    _revealCtrl.dispose();
    _name.dispose();
    _description.dispose();
    super.dispose();
  }

  bool _sameSet(List<String> a, List<String> b) {
    if (a.length != b.length) return false;
    final set = a.toSet();
    return b.every(set.contains);
  }

  bool get _dirty {
    if (_isNew) return _name.text.trim().isNotEmpty;
    return _name.text.trim() != _origName.trim() ||
        _description.text.trim() != _origDescription.trim() ||
        _icon != _origIcon ||
        _color != _origColor ||
        _weight != _origWeight ||
        (_weekdays & 127) != (_origWeekdays & 127) ||
        _reminder != _origReminder ||
        (_reminder && _mins != _origMins) ||
        _tileSize != _origTileSize ||
        !_sameSet(_routineIds, _origRoutineIds) ||
        _groupId != _origGroupId ||
        _newGroupName != null;
  }

  bool get _canSave {
    final trimmed = _name.text.trim();
    // Counted like the server (code points): 65 emoji are 65, not 130.
    if (trimmed.isEmpty || hpTextLength(trimmed) > hpHabitNameHardMax) {
      return false;
    }
    if (hpTextLength(_description.text.trim()) > hpHabitDescriptionHardMax) {
      return false;
    }
    if ((_weekdays & 127) == 0) return false;
    return _dirty;
  }

  /// Cancel, Back, the backdrop, a swipe down: closes, or asks first when
  /// there are unsaved changes.
  void _requestClose() {
    if (_dirty) {
      setState(() => _askDiscard = true);
    } else {
      Navigator.of(context).pop();
    }
  }

  HpIconName _previewIcon() {
    if (_icon.isNotEmpty) {
      final parsed = hpIconByName(_icon);
      if (parsed != null) return parsed;
    }
    return hpHabitIcon(
      Habit(
        id: '',
        name: _name.text,
        kind: _kind,
        color: _color,
        icon: _icon,
        schedule: const [],
        startDate: '',
      ),
    );
  }

  Future<void> _save() async {
    if (!_canSave) return;
    final app = AppScope.read(context);
    final repo = app.repository;
    final name = _name.text.trim();
    final description = _description.text.trim();
    final reminderTime = _reminder ? hpMinsToClock(_mins) : null;
    final today = todayString();
    final toastContext = widget.outerContext ?? context;
    final newGroup = _newGroupName;
    if (newGroup != null && repo.groups.length >= maxGroups) {
      setState(
        () => _error =
            'You can have up to $maxGroups groups. '
            'Delete a group to add a new one.',
      );
      return;
    }

    try {
      final ringingRoutineIds = {
        for (final r in repo.categories)
          if (!r.deleted &&
              r.startTime != null &&
              normalizeRoutineWeekdays(r.weekdays) > 0)
            r.id,
      };
      if (_isNew) {
        final added = repo.addHabit(
          name: name,
          description: description,
          kind: _kind,
          weight: _weight,
          weekdays: _weekdays & 127,
          startDate: today,
          reminderTime: reminderTime,
          color: _color,
          icon: _icon,
          tileSize: _tileSize,
          categoryIds: _routineIds,
          groupId: newGroup == null ? _groupId : null,
        );
        if (newGroup != null) repo.addGroup(newGroup, habitIds: [added.id]);
        if (reminderTime != null ||
            _routineIds.any(ringingRoutineIds.contains)) {
          await app.reminders.ensurePermission();
        }
        if (mounted) Navigator.of(context).pop('saved');
        if (toastContext.mounted) showHpToast(toastContext, '$name added');
      } else {
        final existing = widget.habit!;
        var schedule = existing.schedule;
        if ((_weekdays & 127) != existing.currentWeekdays) {
          // The shared rule (scoring.dart, like the server's): changing the
          // days back the same day leaves no duplicate segment behind.
          schedule = changeWeekdays(existing.schedule, _weekdays & 127, today);
        }
        repo.saveHabit(
          existing.copyWith(
            name: name,
            description: description,
            icon: _icon,
            color: _color,
            weight: _weight,
            schedule: schedule,
            reminderTime: reminderTime,
            clearReminder: reminderTime == null,
            tileSize: _tileSize,
            categoryIds: _routineIds,
            groupId: _groupId,
            clearGroup: _groupId == null,
          ),
        );
        if (newGroup != null) {
          repo.addGroup(newGroup, habitIds: [existing.id]);
        }
        final addedToRinging = _routineIds.any(
          (id) =>
              ringingRoutineIds.contains(id) &&
              !existing.effectiveCategoryIds.contains(id),
        );
        if ((reminderTime != null && existing.reminderTime == null) ||
            addedToRinging) {
          await app.reminders.ensurePermission();
        }
        if (mounted) Navigator.of(context).pop('saved');
        if (toastContext.mounted) showHpToast(toastContext, 'Habit saved');
      }
    } on QuotaReached catch (e) {
      setState(() => _error = e.message);
    } on ArgumentError catch (e) {
      setState(() => _error = '${e.message}');
    }
  }

  /// "+ New group" (G21): asks for the name; the group is made on Save.
  Future<void> _pickNewGroup(Repository repo) async {
    final result = await showGroupNameSheet(
      context,
      problem: repo.groupNameProblem,
    );
    final name = result?.name;
    if (name == null || !mounted) return;
    setState(() {
      _newGroupName = name;
      _groupId = null;
    });
  }

  void _archive() {
    final habit = widget.habit;
    if (habit == null) return;
    final repo = AppScope.read(context).repository;
    final toastContext = widget.outerContext ?? context;
    repo.archiveHabit(habit, todayString());
    Navigator.of(context).pop('archived');
    if (toastContext.mounted) {
      showHpToast(
        toastContext,
        '${habit.name} archived',
        actionLabel: 'Undo',
        onAction: () {
          final current = repo.habits
              .where((h) => h.id == habit.id)
              .firstOrNull;
          if (current != null) {
            try {
              repo.restoreHabit(current);
            } on QuotaReached catch (e) {
              if (toastContext.mounted) showHpToast(toastContext, e.message);
            }
          }
        },
      );
    }
  }

  void _delete() {
    final habit = widget.habit;
    if (habit == null) return;
    final repo = AppScope.read(context).repository;
    final toastContext = widget.outerContext ?? context;
    repo.deleteHabit(habit);
    Navigator.of(context).pop('deleted');
    if (toastContext.mounted) {
      showHpToast(toastContext, '${habit.name} deleted');
    }
  }

  Future<void> _openHistory() async {
    final habit = widget.habit;
    if (habit == null) return;
    final outer = widget.outerContext ?? context;
    final onOpenDay = widget.onOpenDay;
    Navigator.of(context).pop();
    if (!outer.mounted) return;
    final picked = await Navigator.of(outer).push<String>(
      MaterialPageRoute(
        builder: (_) =>
            HabitDetailScreen(habitId: habit.id, fromLabel: 'Tiles'),
      ),
    );
    if (picked != null && onOpenDay != null) {
      onOpenDay(picked);
    }
  }

  String _routineHintPart(HabitCategory r) {
    final mins = hpClockToMins(r.startTime);
    return mins != null ? '${r.name} at ${hpTimeText(mins)}' : r.name;
  }

  /// Description, importance, group, routines and reminder, under "More
  /// options".
  Widget _moreOptions(
    HpTokens tokens,
    Repository repo,
    List<HabitCategory> orderedRoutines,
    List<HabitCategory> selectedRoutines,
    List<HabitCategory> ringingSelected,
  ) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        HpFormSection(
          label: 'Description',
          trailing: HpFieldValue(
            '${hpTextLength(_description.text)}/$hpHabitDescriptionSoftMax',
            muted: true,
          ),
          child: HpNameInput(
            key: const ValueKey('hp-habit-description'),
            controller: _description,
            hint: 'A short cue or goal (optional)',
            softMax: hpHabitDescriptionSoftMax,
            hardMax: hpHabitDescriptionHardMax,
            small: true,
            onChanged: () => setState(() {}),
          ),
        ),
        const SizedBox(height: HpSpace.xl),

        HpFormSection(
          label: 'Importance',
          hint: hpWeightHint(_weight),
          child: HpSegmented<int>(
            value: _weight,
            onChanged: (w) => setState(() => _weight = w),
            options: [
              for (final w in const [1, 2, 3])
                HpSegmentOption(
                  value: w,
                  semanticLabel: '${hpWeightLabel(w)} importance',
                  child: Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      HpWeightBars(
                        weight: w,
                        barWidth: 3.5,
                        onColor: w == _weight ? tokens.on2 : tokens.off,
                        offColor: w == _weight ? tokens.line2 : tokens.line,
                      ),
                      const SizedBox(width: 7),
                      Text(hpWeightLabel(w)),
                    ],
                  ),
                ),
            ],
          ),
        ),
        const SizedBox(height: HpSpace.xl),

        HpFormSection(
          label: 'Group',
          child: Wrap(
            spacing: HpSpace.s,
            runSpacing: HpSpace.s,
            children: [
              _GroupChip(
                key: const ValueKey('hp-habit-group-none'),
                label: 'No group',
                on: _groupId == null && _newGroupName == null,
                onTap: () => setState(() {
                  _groupId = null;
                  _newGroupName = null;
                }),
              ),
              for (final g in repo.groups)
                _GroupChip(
                  key: ValueKey('hp-habit-group-${g.id}'),
                  label: g.name,
                  on: _groupId == g.id,
                  onTap: () => setState(() {
                    _groupId = g.id;
                    _newGroupName = null;
                  }),
                ),
              if (_newGroupName != null)
                _GroupChip(
                  key: const ValueKey('hp-habit-group-new-name'),
                  label: _newGroupName!,
                  on: true,
                  onTap: () {},
                ),
              _GroupChip(
                key: const ValueKey('hp-habit-group-new'),
                label: 'New group',
                add: true,
                on: false,
                onTap: () => _pickNewGroup(repo),
              ),
            ],
          ),
        ),
        const SizedBox(height: HpSpace.xl),

        HpFormSection(
          label: 'Routines',
          hint: orderedRoutines.isEmpty
              ? 'No routines yet.'
              : ringingSelected.isNotEmpty
              ? 'Reminded with ${ringingSelected.map(_routineHintPart).join(' and ')}.'
              : null,
          child: orderedRoutines.isEmpty
              ? const SizedBox.shrink()
              : Wrap(
                  spacing: HpSpace.s,
                  runSpacing: HpSpace.s,
                  children: [
                    for (final r in orderedRoutines)
                      _RoutineChip(
                        routine: r,
                        on: _routineIds.contains(r.id),
                        onTap: () => setState(() {
                          if (!_routineIds.remove(r.id)) _routineIds.add(r.id);
                        }),
                      ),
                  ],
                ),
        ),
        const SizedBox(height: HpSpace.xl),

        HpFormSection(
          label: 'Reminder',
          child: Container(
            padding: const EdgeInsets.fromLTRB(
              HpSpace.l,
              HpSpace.s,
              HpSpace.s,
              HpSpace.s,
            ),
            decoration: BoxDecoration(
              color: tokens.card,
              borderRadius: BorderRadius.circular(24),
              border: Border.all(color: tokens.hairBorder),
            ),
            child: Column(
              children: [
                Row(
                  children: [
                    HpIcon(HpIconName.bell, size: 20, color: tokens.ink),
                    const SizedBox(width: HpSpace.m),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            'Its own reminder',
                            style: HpType.body(
                              16,
                              weight: FontWeight.w700,
                              color: tokens.ink,
                            ),
                          ),
                          Text(
                            _reminder
                                ? 'At ${hpTimeText(_mins)} on its days'
                                : ringingSelected.isNotEmpty
                                ? 'Off · its routine reminds you'
                                : 'Off',
                            style: HpType.body(
                              14,
                              weight: FontWeight.w500,
                              color: tokens.mute,
                            ),
                          ),
                        ],
                      ),
                    ),
                    HpSwitch(
                      value: _reminder,
                      semanticLabel: 'Its own reminder',
                      onChanged: (v) => setState(() => _reminder = v),
                    ),
                  ],
                ),
                if (_reminder) ...[
                  Padding(
                    padding: const EdgeInsets.only(right: HpSpace.s),
                    child: Divider(height: HpSpace.l, color: tokens.line),
                  ),
                  Padding(
                    padding: const EdgeInsets.fromLTRB(
                      0,
                      HpSpace.xs,
                      HpSpace.s,
                      HpSpace.s,
                    ),
                    child: HpTimeStepper(
                      mins: _mins,
                      large: false,
                      onChanged: (m) => setState(() => _mins = m),
                    ),
                  ),
                ],
              ],
            ),
          ),
        ),
      ],
    );
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final repo = AppScope.stableOf(context).repository;
    final orderedRoutines = inDayOrder(repo.categories);
    final selectedRoutines = [
      for (final r in orderedRoutines)
        if (_routineIds.contains(r.id)) r,
    ];
    final ringingSelected = [
      for (final r in selectedRoutines)
        if (r.startTime != null && normalizeRoutineWeekdays(r.weekdays) > 0) r,
    ];

    final palette = hpHabitColor(_color, tokens.isDark);
    final previewIcon = _previewIcon();
    final nameLength = hpTextLength(_name.text);
    final longCaption = hpLongNameCaption(_name.text, hpHabitNameSoftMax);
    final anyDay = (_weekdays & 127) != 0;
    final previewBg = tokens.isDark
        ? hpColorMix(palette.color, 16, tokens.card)
        : palette.tint;

    final groupName =
        _newGroupName ??
        repo.groups.where((g) => g.id == _groupId).firstOrNull?.name;
    final moreSummary = [
      '${hpWeightLabel(_weight)} importance',
      ?groupName,
      if (selectedRoutines.isEmpty)
        'no routine'
      else
        selectedRoutines.map((r) => r.name).join(', '),
      _reminder ? 'reminder ${hpTimeText(_mins)}' : 'no reminder',
      if (_description.text.trim().isNotEmpty) 'note',
    ].join(' · ');

    return PopScope(
      // Back with a confirmation card showing closes only that card.
      canPop: !_confirmDelete && !_askDiscard && !_dirty,
      onPopInvokedWithResult: (didPop, _) {
        if (didPop) return;
        setState(() {
          if (_confirmDelete) {
            _confirmDelete = false;
          } else if (_askDiscard) {
            _askDiscard = false;
          } else {
            _askDiscard = true;
          }
        });
      },
      child: Stack(
        children: [
          Column(
            children: [
              HpEditorHeader(
                title: _isNew ? 'New habit' : 'Edit habit',
                saveLabel: _isNew ? 'Add' : 'Save',
                canSave: _canSave,
                onSave: _save,
                onCancel: _requestClose,
              ),
              Expanded(
                child: () {
                  final sections = <WidgetBuilder>[
                    (_) => _HabitPreview(
                      name: _name.text.trim(),
                      subtitle:
                          '${hpDaysText(_weekdays)} · ${hpWeightLabel(_weight)} importance',
                      icon: previewIcon,
                      kind: _kind,
                      color: palette.color,
                      background: previewBg,
                    ),
                    if (_error != null) ...[
                      (_) => const SizedBox(height: HpSpace.m),
                      (_) => Text(
                        _error!,
                        style: HpType.body(
                          14,
                          weight: FontWeight.w600,
                          color: tokens.del,
                        ),
                      ),
                    ],
                    (_) => const SizedBox(height: HpSpace.xl),
                    (_) => HpFormSection(
                      label: 'Name',
                      trailing: HpFieldValue(
                        '$nameLength/$hpHabitNameSoftMax',
                        valueKey: const ValueKey('hp-name-count'),
                        muted: true,
                      ),
                      hint: longCaption,
                      hintKey: const ValueKey('hp-long-name'),
                      child: HpNameInput(
                        key: const ValueKey('hp-habit-name'),
                        controller: _name,
                        hint: 'e.g. Stretch for 10 minutes',
                        softMax: hpHabitNameSoftMax,
                        hardMax: hpHabitNameHardMax,
                        onChanged: () => setState(() => _error = null),
                      ),
                    ),
                    (_) => const SizedBox(height: HpSpace.xl),
                  ];
                  final deferredStart = sections.length;
                  if (!_bodyReady) {
                    sections.addAll([
                      (_) => const HpDeferredFormPlaceholder(
                        key: ValueKey('hp-habit-editor-deferred'),
                        height: 84,
                        radius: 20,
                      ),
                      (_) => const SizedBox(height: HpSpace.xl),
                      (_) => const HpDeferredFormPlaceholder(
                        height: 184,
                        radius: 22,
                      ),
                      (_) => const SizedBox(height: HpSpace.xl),
                      (_) => const HpDeferredFormPlaceholder(
                        height: 112,
                        radius: 22,
                      ),
                    ]);
                  } else {
                    sections.addAll([
                      // How it's logged: locked once the habit exists.
                      (_) => HpFormSection(
                        label: 'Type',
                        hint: _isNew
                            ? hpLogHint(_kind)
                            : 'Can’t be changed. Make a new habit instead.',
                        child: HpSegmented<HabitKind>(
                          value: _kind,
                          disabled: !_isNew,
                          onChanged: (k) => setState(() => _kind = k),
                          options: [
                            for (final k in HabitKind.values)
                              HpSegmentOption(
                                value: k,
                                semanticLabel: hpLogLabel(k),
                                child: Text(hpLogLabel(k)),
                              ),
                          ],
                        ),
                      ),
                      (_) => const SizedBox(height: HpSpace.xl),
                      (_) => HpIconPicker(
                        key: const ValueKey('hp-icon-picker'),
                        groups: hpHabitIconGroups,
                        // A habit's automatic icon shows as picked, so picking
                        // it again is no change.
                        value: _icon.isNotEmpty ? _icon : previewIcon.name,
                        color: palette.color,
                        horizontalPadding: HpSpace.page,
                        onChanged: (key) => setState(() => _icon = key),
                      ),
                      (_) => const SizedBox(height: HpSpace.xl),
                      (_) => HpColorSwatches(
                        label: 'Colour',
                        value: _color,
                        onChanged: (c) => setState(() => _color = c),
                      ),
                      (_) => const SizedBox(height: HpSpace.xl),
                      (_) => HpDaysPicker(
                        label: 'Days',
                        mask: _weekdays,
                        onChanged: (m) => setState(() => _weekdays = m),
                        color: palette.color,
                      ),
                      if (!anyDay) ...[
                        (_) => const SizedBox(height: HpSpace.s),
                        (_) => Text(
                          'Pick at least one day.',
                          style: HpType.body(
                            14,
                            weight: FontWeight.w600,
                            color: tokens.del,
                          ),
                        ),
                      ],
                      (_) => const SizedBox(height: HpSpace.xl),
                      (_) => HpMoreOptions(
                        open: _moreOpen,
                        summary: moreSummary,
                        onToggle: () => setState(() => _moreOpen = !_moreOpen),
                        builder: (_) => _moreOptions(
                          tokens,
                          repo,
                          orderedRoutines,
                          selectedRoutines,
                          ringingSelected,
                        ),
                      ),
                      if (!_isNew) ...[
                        (_) => const SizedBox(height: HpSpace.xl),
                        (_) => Divider(height: 1, color: tokens.line),
                        (_) => const SizedBox(height: HpSpace.l),
                        if (widget.showHistoryLink) ...[
                          (_) => _WideButton(
                            label: 'View history & stats',
                            icon: HpIconName.stats,
                            color: tokens.on2,
                            decoration: tokens.surfaceDecoration(
                              borderRadius: BorderRadius.circular(24),
                            ),
                            onTap: _openHistory,
                          ),
                          (_) => const SizedBox(height: HpSpace.m),
                        ],
                        if (!widget.habit!.archived) ...[
                          (_) => _WideButton(
                            label: 'Archive habit',
                            icon: HpIconName.archive,
                            color: tokens.ink,
                            decoration: BoxDecoration(
                              color: tokens.card,
                              borderRadius: BorderRadius.circular(24),
                              border: Border.all(
                                color: tokens.line,
                                width: 1.5,
                              ),
                            ),
                            onTap: _archive,
                          ),
                          (_) => const SizedBox(height: HpSpace.s),
                          (_) => Text(
                            'Hides it from Today. History is kept.',
                            textAlign: TextAlign.center,
                            style: HpType.body(
                              14,
                              weight: FontWeight.w500,
                              color: tokens.mute,
                            ),
                          ),
                          (_) => const SizedBox(height: HpSpace.m),
                        ],
                        (_) => HpPress(
                          pressedScale: 0.97,
                          semanticLabel: 'Delete habit',
                          onTap: () => setState(() => _confirmDelete = true),
                          child: Container(
                            height: 48,
                            alignment: Alignment.center,
                            child: Text(
                              'Delete habit',
                              style: HpType.body(
                                16,
                                weight: FontWeight.w700,
                                color: tokens.del,
                              ),
                            ),
                          ),
                        ),
                      ],
                    ]);
                  }
                  return ListView.builder(
                    padding: EdgeInsets.fromLTRB(
                      0,
                      HpSpace.l,
                      0,
                      HpSpace.xxl + MediaQuery.paddingOf(context).bottom,
                    ),
                    itemCount: sections.length,
                    itemBuilder: (context, index) {
                      final raw = sections[index](context);
                      // HpIconPicker pads its own header/grid while letting
                      // its group chip row scroll full-bleed across the sheet
                      // without margin clipping during fade-in reveals.
                      final child = raw is HpIconPicker
                          ? raw
                          : Padding(
                              padding: const EdgeInsets.symmetric(
                                horizontal: HpSpace.page,
                              ),
                              child: raw,
                            );
                      if (_bodyReady && index >= deferredStart) {
                        return HpRevealIn(animation: _revealAnim, child: child);
                      }
                      return child;
                    },
                  );
                }(),
              ),
            ],
          ),
          if (_confirmDelete && widget.habit != null)
            HpConfirmOverlay(
              title: 'Delete ${widget.habit!.name}?',
              body:
                  'Its logs, notes and streaks are removed from Habits Pen. '
                  'This can’t be undone. Archive it instead to keep its history.',
              ctaLabel: 'Delete habit',
              keepLabel: 'Keep it',
              onConfirm: _delete,
              onCancel: () => setState(() => _confirmDelete = false),
            )
          else if (_askDiscard)
            HpDiscardOverlay(
              kind: 'habit',
              onKeep: () => setState(() => _askDiscard = false),
              onDiscard: () => Navigator.of(context).pop(),
            ),
        ],
      ),
    );
  }
}

/// The live preview at the top: the tile as Today will show it.
class _HabitPreview extends StatelessWidget {
  const _HabitPreview({
    required this.name,
    required this.subtitle,
    required this.icon,
    required this.kind,
    required this.color,
    required this.background,
  });

  final String name;
  final String subtitle;
  final HpIconName icon;
  final HabitKind kind;
  final Color color;
  final Color background;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return Container(
      padding: const EdgeInsets.all(HpSpace.l),
      decoration: BoxDecoration(
        color: background,
        borderRadius: BorderRadius.circular(26),
        border: Border.all(color: tokens.hairBorder),
      ),
      child: Row(
        children: [
          Container(
            width: 52,
            height: 52,
            decoration: BoxDecoration(
              color: color,
              borderRadius: BorderRadius.circular(18),
            ),
            alignment: Alignment.center,
            child: HpIcon(
              icon,
              size: 26,
              color: tokens.sxk,
              active: true,
              fillColor: tokens.sxk.withValues(alpha: 0.22),
              accentColor: tokens.sxk,
            ),
          ),
          const SizedBox(width: HpSpace.m + 2),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  name.isEmpty ? 'New habit' : name,
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                  style: HpType.body(
                    18,
                    weight: FontWeight.w700,
                    height: 1.2,
                    color: name.isEmpty ? tokens.mute : tokens.ink,
                  ),
                ),
                const SizedBox(height: 3),
                Text(
                  subtitle,
                  style: HpType.body(
                    14,
                    weight: FontWeight.w600,
                    color: tokens.mute,
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(width: HpSpace.s + 2),
          switch (kind) {
            HabitKind.check => Container(
              width: 40,
              height: 40,
              decoration: BoxDecoration(
                color: tokens.raise,
                shape: BoxShape.circle,
                border: Border.all(color: color, width: 2),
              ),
            ),
            HabitKind.percent => Column(
              crossAxisAlignment: CrossAxisAlignment.end,
              children: [
                Text(
                  '60%',
                  style: HpType.display(
                    20,
                    weight: FontWeight.w600,
                    color: tokens.ink,
                  ),
                ),
                const SizedBox(height: 6),
                Container(
                  width: 64,
                  height: 8,
                  decoration: BoxDecoration(
                    color: tokens.tint,
                    borderRadius: BorderRadius.circular(4),
                  ),
                  alignment: Alignment.centerLeft,
                  child: FractionallySizedBox(
                    widthFactor: 0.6,
                    child: Container(
                      decoration: BoxDecoration(
                        color: color,
                        borderRadius: BorderRadius.circular(4),
                      ),
                    ),
                  ),
                ),
              ],
            ),
            HabitKind.avoid => Container(
              height: 32,
              padding: const EdgeInsets.symmetric(horizontal: HpSpace.m),
              decoration: BoxDecoration(
                color: color,
                borderRadius: BorderRadius.circular(16),
              ),
              alignment: Alignment.center,
              child: Text(
                'Clean',
                style: HpType.body(
                  14,
                  weight: FontWeight.w700,
                  color: tokens.sxk,
                ),
              ),
            ),
          },
        ],
      ),
    );
  }
}

/// One routine to join or leave, with its time.
/// One choice in the editor's Group section: "No group", a group, or
/// "+ New group" ([add]). One at a time.
class _GroupChip extends StatelessWidget {
  const _GroupChip({
    super.key,
    required this.label,
    required this.on,
    required this.onTap,
    this.add = false,
  });

  final String label;
  final bool on;
  final VoidCallback onTap;
  final bool add;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return HpPress(
      pressedScale: 0.96,
      minTap: 48,
      semanticLabel: add ? 'New group' : label,
      selected: add ? null : on,
      onTap: onTap,
      child: Container(
        constraints: const BoxConstraints(minHeight: 44),
        padding: EdgeInsets.fromLTRB(add || on ? 12 : 16, 4, 16, 4),
        decoration: BoxDecoration(
          color: on ? tokens.rev : tokens.card,
          borderRadius: BorderRadius.circular(22),
          border: on ? null : Border.all(color: tokens.hairBorder),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            if (add || on) ...[
              HpIcon(
                add ? HpIconName.plus : HpIconName.check,
                size: 14,
                strokeWidth: 2.8,
                color: on ? tokens.revi : tokens.mute,
              ),
              const SizedBox(width: 6),
            ],
            Flexible(
              child: Text(
                label,
                overflow: TextOverflow.ellipsis,
                style: HpType.body(
                  15,
                  weight: FontWeight.w700,
                  color: on
                      ? tokens.revi
                      : add
                      ? tokens.mute
                      : tokens.ink,
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _RoutineChip extends StatelessWidget {
  const _RoutineChip({
    required this.routine,
    required this.on,
    required this.onTap,
  });

  final HabitCategory routine;
  final bool on;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final rc = hpRoutineColor(routine.color, tokens.isDark);
    final mins = hpClockToMins(routine.startTime);
    final timeLabel = mins != null ? hpTimeText(mins) : 'Any';
    return HpPress(
      pressedScale: 0.96,
      minTap: 48,
      semanticLabel: '${routine.name}, $timeLabel',
      toggled: on,
      onTap: onTap,
      child: Container(
        constraints: const BoxConstraints(minHeight: 44),
        padding: const EdgeInsets.fromLTRB(10, 4, 14, 4),
        decoration: BoxDecoration(
          color: on ? rc.color : tokens.card,
          borderRadius: BorderRadius.circular(22),
          border: on ? null : Border.all(color: tokens.hairBorder),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Container(
              width: 24,
              height: 24,
              decoration: BoxDecoration(
                color: on ? tokens.sxk.withValues(alpha: 0.22) : rc.tint,
                shape: BoxShape.circle,
              ),
              alignment: Alignment.center,
              child: HpIcon(
                on ? HpIconName.check : HpIconName.plus,
                size: 12,
                strokeWidth: 3.4,
                color: on ? tokens.sxk : rc.color,
              ),
            ),
            const SizedBox(width: HpSpace.s),
            Flexible(
              child: Text(
                routine.name,
                overflow: TextOverflow.ellipsis,
                style: HpType.body(
                  15,
                  weight: FontWeight.w700,
                  color: on ? tokens.sxk : tokens.ink,
                ),
              ),
            ),
            const SizedBox(width: 6),
            Text(
              timeLabel,
              style: HpType.body(
                14,
                weight: FontWeight.w600,
                color: on ? tokens.sxk : tokens.mute,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// A full-width 48 dp button with an icon and a label.
class _WideButton extends StatelessWidget {
  const _WideButton({
    required this.label,
    required this.icon,
    required this.color,
    required this.decoration,
    required this.onTap,
  });

  final String label;
  final HpIconName icon;
  final Color color;
  final Decoration decoration;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return HpPress(
      pressedScale: 0.97,
      semanticLabel: label,
      onTap: onTap,
      // Grows to two lines with large text instead of running off the side.
      child: Container(
        constraints: const BoxConstraints(minHeight: 48),
        padding: const EdgeInsets.symmetric(
          horizontal: HpSpace.l,
          vertical: HpSpace.s,
        ),
        decoration: decoration,
        child: Row(
          mainAxisAlignment: MainAxisAlignment.center,
          children: [
            HpIcon(icon, size: 18, color: color),
            const SizedBox(width: HpSpace.s),
            Flexible(
              child: Text(
                label,
                textAlign: TextAlign.center,
                style: HpType.body(16, weight: FontWeight.w700, color: color),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
