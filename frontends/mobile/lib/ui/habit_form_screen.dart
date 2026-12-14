import 'package:flutter/material.dart';

import '../app_controller.dart';
import '../core/dates.dart';
import '../core/models.dart';
import '../core/scoring.dart' show changeWeekdays;
import '../data/repository.dart';
import '../data/routine.dart';
import 'habit_detail_screen.dart';
import 'hp_controls.dart';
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

class _HabitEditorSheetBodyState extends State<HabitEditorSheetBody> {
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

  bool _confirmDelete = false;
  bool _askDiscard = false;
  bool _seededRoutines = false;
  String? _error;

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
      _tileSize = _origTileSize = 'compact';
      _routineIds = [];
      _origRoutineIds = const [];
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
    }
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_seededRoutines) return;
    _seededRoutines = true;
    // A routine deleted (here or on another device) leaves its id on the
    // habit: drop it, so it neither shows nor makes the editor look edited.
    final live = {
      for (final r in AppScope.read(context).repository.categories)
        if (!r.deleted) r.id,
    };
    _routineIds = [
      for (final id in _routineIds)
        if (live.contains(id)) id,
    ];
    _origRoutineIds = [..._routineIds];
  }

  @override
  void dispose() {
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
        !_sameSet(_routineIds, _origRoutineIds);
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

    try {
      final ringingRoutineIds = {
        for (final r in repo.categories)
          if (!r.deleted &&
              r.startTime != null &&
              normalizeRoutineWeekdays(r.weekdays) > 0)
            r.id,
      };
      if (_isNew) {
        repo.addHabit(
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
        );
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
          ),
        );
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
    }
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

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final repo = AppScope.of(context).repository;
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
                child: ListView(
                  padding: EdgeInsets.fromLTRB(
                    20,
                    18,
                    20,
                    28 + MediaQuery.paddingOf(context).bottom,
                  ),
                  children: [
                    // Live preview tile
                    AnimatedContainer(
                      duration: hpDuration(
                        context,
                        const Duration(milliseconds: 240),
                      ),
                      padding: const EdgeInsets.all(16),
                      decoration: BoxDecoration(
                        color: previewBg,
                        borderRadius: BorderRadius.circular(26),
                        border: Border.all(color: tokens.hairBorder),
                      ),
                      child: Row(
                        children: [
                          AnimatedContainer(
                            duration: hpDuration(
                              context,
                              const Duration(milliseconds: 240),
                            ),
                            width: 52,
                            height: 52,
                            decoration: BoxDecoration(
                              color: palette.color,
                              borderRadius: BorderRadius.circular(18),
                            ),
                            alignment: Alignment.center,
                            child: HpIcon(
                              previewIcon,
                              size: 24,
                              color: tokens.sxk,
                              active: true,
                              fillColor: tokens.sxk.withValues(alpha: 0.22),
                              accentColor: tokens.sxk,
                            ),
                          ),
                          const SizedBox(width: 14),
                          Expanded(
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Text(
                                  _name.text.trim().isEmpty
                                      ? 'New habit'
                                      : _name.text.trim(),
                                  maxLines: 2,
                                  overflow: TextOverflow.ellipsis,
                                  style: HpType.body(
                                    18,
                                    weight: FontWeight.w700,
                                    height: 1.2,
                                    color: _name.text.trim().isEmpty
                                        ? tokens.mute
                                        : tokens.ink,
                                  ),
                                ),
                                const SizedBox(height: 3),
                                Text(
                                  '${hpDaysText(_weekdays)} · ${hpWeightLabel(_weight)} importance',
                                  style: HpType.body(
                                    14,
                                    weight: FontWeight.w600,
                                    color: tokens.mute,
                                  ),
                                ),
                              ],
                            ),
                          ),
                          const SizedBox(width: 10),
                          if (_kind == HabitKind.check)
                            Container(
                              width: 40,
                              height: 40,
                              decoration: BoxDecoration(
                                color: tokens.raise,
                                shape: BoxShape.circle,
                                border: Border.all(
                                  color: palette.color,
                                  width: 2,
                                ),
                              ),
                            )
                          else if (_kind == HabitKind.percent)
                            Column(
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
                                        color: palette.color,
                                        borderRadius: BorderRadius.circular(4),
                                      ),
                                    ),
                                  ),
                                ),
                              ],
                            )
                          else
                            Container(
                              height: 32,
                              padding: const EdgeInsets.symmetric(
                                horizontal: 12,
                              ),
                              decoration: BoxDecoration(
                                color: palette.color,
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
                        ],
                      ),
                    ),

                    if (_error != null) ...[
                      const SizedBox(height: 14),
                      Text(
                        _error!,
                        style: HpType.body(
                          14,
                          weight: FontWeight.w600,
                          color: tokens.del,
                        ),
                      ),
                    ],

                    const SizedBox(height: 22),

                    // Name
                    HpFieldHeader(
                      label: 'Name',
                      trailing: Text(
                        '$nameLength/$hpHabitNameSoftMax',
                        key: const ValueKey('hp-name-count'),
                        style: HpType.body(
                          14,
                          weight: FontWeight.w600,
                          color: tokens.mute,
                          tabular: true,
                        ),
                      ),
                    ),
                    const SizedBox(height: 8),
                    HpNameInput(
                      key: const ValueKey('hp-habit-name'),
                      controller: _name,
                      hint: 'e.g. Stretch for 10 minutes',
                      softMax: hpHabitNameSoftMax,
                      hardMax: hpHabitNameHardMax,
                      onChanged: () => setState(() => _error = null),
                    ),
                    if (longCaption != null) ...[
                      const SizedBox(height: 8),
                      Padding(
                        padding: const EdgeInsets.symmetric(horizontal: 4),
                        child: Text(
                          longCaption,
                          key: const ValueKey('hp-long-name'),
                          style: HpType.body(
                            14,
                            weight: FontWeight.w500,
                            color: tokens.mute,
                            height: 1.4,
                          ),
                        ),
                      ),
                    ],

                    const SizedBox(height: 18),

                    // Description: an optional one-line cue or goal.
                    HpFieldHeader(
                      label: 'Description',
                      trailing: Text(
                        '${hpTextLength(_description.text)}/$hpHabitDescriptionSoftMax',
                        style: HpType.body(
                          14,
                          weight: FontWeight.w600,
                          color: tokens.mute,
                          tabular: true,
                        ),
                      ),
                    ),
                    const SizedBox(height: 8),
                    HpNameInput(
                      key: const ValueKey('hp-habit-description'),
                      controller: _description,
                      hint: 'Short cue or goal (optional)',
                      softMax: hpHabitDescriptionSoftMax,
                      hardMax: hpHabitDescriptionHardMax,
                      small: true,
                      onChanged: () => setState(() {}),
                    ),

                    const SizedBox(height: 22),

                    // Icon (24 choices, 6 per row: 4 full rows)
                    const HpFieldHeader(label: 'Icon'),
                    const SizedBox(height: 10),
                    GridView.builder(
                      key: const ValueKey('hp-icon-grid'),
                      shrinkWrap: true,
                      physics: const NeverScrollableScrollPhysics(),
                      itemCount: hpHabitIconChoices.length,
                      gridDelegate:
                          const SliverGridDelegateWithFixedCrossAxisCount(
                            crossAxisCount: 6,
                            mainAxisSpacing: 10,
                            // 6 dp apart keeps each icon at least 48 dp wide
                            // on a 360 dp phone.
                            crossAxisSpacing: 6,
                          ),
                      itemBuilder: (context, index) {
                        final choice = hpHabitIconChoices[index];
                        final on = choice.icon == previewIcon;
                        return HpPress(
                          key: ValueKey('hp-icon-${choice.key}'),
                          pressedScale: 0.93,
                          semanticLabel: choice.label,
                          selected: on,
                          // The icon already shown (also a habit's automatic
                          // one) is no change: no false "unsaved changes".
                          onTap: () {
                            if (on) return;
                            setState(() => _icon = choice.key);
                          },
                          child: AnimatedContainer(
                            duration: hpDuration(
                              context,
                              const Duration(milliseconds: 180),
                            ),
                            decoration: BoxDecoration(
                              color: on ? palette.color : tokens.card,
                              borderRadius: BorderRadius.circular(15),
                              border: on
                                  ? null
                                  : Border.all(color: tokens.hairBorder),
                            ),
                            alignment: Alignment.center,
                            child: HpIcon(
                              choice.icon,
                              size: 20,
                              color: on ? tokens.sxk : tokens.ink,
                              active: on,
                              fillColor: on
                                  ? tokens.sxk.withValues(alpha: 0.22)
                                  : null,
                              accentColor: on ? tokens.sxk : null,
                            ),
                          ),
                        );
                      },
                    ),

                    const SizedBox(height: 22),

                    // Colour
                    HpColorSwatches(
                      label: 'Colour',
                      value: _color,
                      onChanged: (c) => setState(() => _color = c),
                    ),

                    const SizedBox(height: 22),

                    // How you log it (locked when editing)
                    const HpFieldHeader(label: 'How you log it'),
                    const SizedBox(height: 10),
                    HpSegmented<HabitKind>(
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
                    const SizedBox(height: 8),
                    Padding(
                      padding: const EdgeInsets.symmetric(horizontal: 4),
                      child: Text(
                        _isNew
                            ? hpLogHint(_kind)
                            : 'To log it differently, make a new habit.',
                        style: HpType.body(
                          14,
                          weight: FontWeight.w500,
                          color: tokens.mute,
                          height: 1.4,
                        ),
                      ),
                    ),

                    const SizedBox(height: 22),

                    // Importance
                    const HpFieldHeader(label: 'Importance'),
                    const SizedBox(height: 10),
                    HpSegmented<int>(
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
                                  onColor: w == _weight
                                      ? tokens.on2
                                      : tokens.off,
                                  offColor: w == _weight
                                      ? tokens.line2
                                      : tokens.line,
                                ),
                                const SizedBox(width: 7),
                                Text(hpWeightLabel(w)),
                              ],
                            ),
                          ),
                      ],
                    ),
                    const SizedBox(height: 8),
                    Padding(
                      padding: const EdgeInsets.symmetric(horizontal: 4),
                      child: Text(
                        hpWeightHint(_weight),
                        style: HpType.body(
                          14,
                          weight: FontWeight.w500,
                          color: tokens.mute,
                          height: 1.4,
                        ),
                      ),
                    ),

                    const SizedBox(height: 22),

                    // Due on
                    HpDaysPicker(
                      label: 'Due on',
                      mask: _weekdays,
                      onChanged: (m) => setState(() => _weekdays = m),
                      color: palette.color,
                    ),
                    if (!anyDay) ...[
                      const SizedBox(height: 8),
                      Text(
                        'Pick at least one day.',
                        style: HpType.body(
                          14,
                          weight: FontWeight.w600,
                          color: tokens.del,
                        ),
                      ),
                    ],

                    const SizedBox(height: 22),

                    // Part of routines (multi-select)
                    const HpFieldHeader(label: 'Part of routines'),
                    if (orderedRoutines.isNotEmpty) ...[
                      const SizedBox(height: 10),
                      Wrap(
                        spacing: 8,
                        runSpacing: 8,
                        children: [
                          for (final r in orderedRoutines)
                            () {
                              final on = _routineIds.contains(r.id);
                              final rc = hpRoutineColor(
                                r.color,
                                tokens.isDark,
                              );
                              final rMins = hpClockToMins(r.startTime);
                              final timeLabel = rMins != null
                                  ? hpTimeText(rMins)
                                  : 'Any';
                              return HpPress(
                                pressedScale: 0.96,
                                minTap: 48,
                                semanticLabel: '${r.name}, $timeLabel',
                                toggled: on,
                                onTap: () {
                                  setState(() {
                                    if (on) {
                                      _routineIds.remove(r.id);
                                    } else {
                                      _routineIds.add(r.id);
                                    }
                                  });
                                },
                                child: AnimatedContainer(
                                  duration: hpDuration(
                                    context,
                                    const Duration(milliseconds: 180),
                                  ),
                                  constraints: const BoxConstraints(
                                    minHeight: 44,
                                  ),
                                  padding: const EdgeInsets.fromLTRB(
                                    10,
                                    4,
                                    14,
                                    4,
                                  ),
                                  decoration: BoxDecoration(
                                    color: on ? rc.color : tokens.card,
                                    borderRadius: BorderRadius.circular(22),
                                    border: on
                                        ? null
                                        : Border.all(color: tokens.hairBorder),
                                  ),
                                  child: Row(
                                    mainAxisSize: MainAxisSize.min,
                                    children: [
                                      Container(
                                        width: 24,
                                        height: 24,
                                        decoration: BoxDecoration(
                                          color: on
                                              ? tokens.sxk.withValues(
                                                  alpha: 0.22,
                                                )
                                              : rc.tint,
                                          shape: BoxShape.circle,
                                        ),
                                        alignment: Alignment.center,
                                        child: HpIcon(
                                          on
                                              ? HpIconName.check
                                              : HpIconName.plus,
                                          size: 12,
                                          strokeWidth: 3.4,
                                          color: on ? tokens.sxk : rc.color,
                                        ),
                                      ),
                                      const SizedBox(width: 8),
                                      Flexible(
                                        child: Text(
                                          r.name,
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
                            }(),
                        ],
                      ),
                    ],
                    const SizedBox(height: 8),
                    Padding(
                      padding: const EdgeInsets.symmetric(horizontal: 4),
                      child: Text(
                        orderedRoutines.isEmpty
                            ? 'No routines yet. Create a routine to group habits on Today.'
                            : ringingSelected.isNotEmpty
                            ? 'Reminded with ${ringingSelected.map(_routineHintPart).join(' and ')}.'
                            : selectedRoutines.isNotEmpty
                            ? 'Shown in ${selectedRoutines.map(_routineHintPart).join(' and ')} on Today.'
                            : 'Not in a routine. Add it to one to be reminded with it, or give it its own reminder.',
                        style: HpType.body(
                          14,
                          weight: FontWeight.w500,
                          color: tokens.mute,
                          height: 1.4,
                        ),
                      ),
                    ),

                    const SizedBox(height: 22),

                    // Reminder
                    const HpFieldHeader(label: 'Reminder'),
                    const SizedBox(height: 10),
                    Container(
                      padding: const EdgeInsets.fromLTRB(16, 6, 6, 6),
                      decoration: BoxDecoration(
                        color: tokens.card,
                        borderRadius: BorderRadius.circular(24),
                        border: Border.all(color: tokens.hairBorder),
                      ),
                      child: Column(
                        children: [
                          Row(
                            children: [
                              HpIcon(
                                HpIconName.bell,
                                size: 20,
                                color: tokens.ink,
                              ),
                              const SizedBox(width: 12),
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
                                          ? 'Rings at ${hpTimeText(_mins)}'
                                          : ringingSelected.isNotEmpty
                                          ? 'Off · the routine reminds you'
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
                              padding: const EdgeInsets.only(right: 10),
                              child: Divider(height: 12, color: tokens.line),
                            ),
                            Padding(
                              padding: const EdgeInsets.fromLTRB(0, 4, 10, 8),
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
                    const SizedBox(height: 8),
                    Padding(
                      padding: const EdgeInsets.symmetric(horizontal: 4),
                      child: Text(
                        'Reminders ring on this phone on the days the habit is due.',
                        style: HpType.body(
                          14,
                          weight: FontWeight.w500,
                          color: tokens.mute,
                          height: 1.4,
                        ),
                      ),
                    ),

                    const SizedBox(height: 22),

                    // Tile on Today (Half / Full)
                    const HpFieldHeader(label: 'Tile on Today'),
                    const SizedBox(height: 10),
                    HpSegmented<String>(
                      value: _tileSize,
                      height: 48,
                      onChanged: (z) => setState(() => _tileSize = z),
                      options: [
                        for (final z in const ['compact', 'wide'])
                          HpSegmentOption(
                            value: z,
                            semanticLabel: z == 'wide' ? 'Full' : 'Half',
                            child: Row(
                              mainAxisSize: MainAxisSize.min,
                              children: [
                                if (z == 'wide')
                                  Container(
                                    width: 30,
                                    height: 16,
                                    decoration: BoxDecoration(
                                      color: _tileSize == z
                                          ? palette.color
                                          : tokens.off,
                                      borderRadius: BorderRadius.circular(4),
                                    ),
                                  )
                                else
                                  Row(
                                    mainAxisSize: MainAxisSize.min,
                                    children: [
                                      Container(
                                        width: 13,
                                        height: 16,
                                        decoration: BoxDecoration(
                                          color: _tileSize == z
                                              ? palette.color
                                              : tokens.off,
                                          borderRadius: BorderRadius.circular(
                                            4,
                                          ),
                                        ),
                                      ),
                                      const SizedBox(width: 3),
                                      Container(
                                        width: 13,
                                        height: 16,
                                        decoration: BoxDecoration(
                                          color: _tileSize == z
                                              ? palette.tint
                                              : tokens.line2,
                                          borderRadius: BorderRadius.circular(
                                            4,
                                          ),
                                        ),
                                      ),
                                    ],
                                  ),
                                const SizedBox(width: 10),
                                Text(z == 'wide' ? 'Full' : 'Half'),
                              ],
                            ),
                          ),
                      ],
                    ),

                    if (!_isNew) ...[
                      const SizedBox(height: 24),
                      Divider(height: 1, color: tokens.line),
                      const SizedBox(height: 14),
                      if (widget.showHistoryLink) ...[
                        HpPress(
                          pressedScale: 0.97,
                          semanticLabel: 'View history & stats',
                          onTap: _openHistory,
                          child: Container(
                            height: 48,
                            decoration: tokens.surfaceDecoration(
                              borderRadius: BorderRadius.circular(24),
                            ),
                            child: Row(
                              mainAxisAlignment: MainAxisAlignment.center,
                              children: [
                                HpIcon(
                                  HpIconName.stats,
                                  size: 18,
                                  color: tokens.on2,
                                ),
                                const SizedBox(width: 8),
                                Text(
                                  'View history & stats',
                                  style: HpType.body(
                                    16,
                                    weight: FontWeight.w700,
                                    color: tokens.on2,
                                  ),
                                ),
                              ],
                            ),
                          ),
                        ),
                        const SizedBox(height: 10),
                      ],
                      if (!widget.habit!.archived) ...[
                        HpPress(
                          pressedScale: 0.97,
                          semanticLabel: 'Archive habit',
                          onTap: _archive,
                          child: Container(
                            height: 48,
                            decoration: BoxDecoration(
                              color: tokens.card,
                              borderRadius: BorderRadius.circular(24),
                              border: Border.all(
                                color: tokens.line,
                                width: 1.5,
                              ),
                            ),
                            child: Row(
                              mainAxisAlignment: MainAxisAlignment.center,
                              children: [
                                HpIcon(
                                  HpIconName.archive,
                                  size: 18,
                                  color: tokens.ink,
                                ),
                                const SizedBox(width: 8),
                                Text(
                                  'Archive habit',
                                  style: HpType.body(
                                    16,
                                    weight: FontWeight.w700,
                                    color: tokens.ink,
                                  ),
                                ),
                              ],
                            ),
                          ),
                        ),
                        const SizedBox(height: 8),
                        Text(
                          'Hides it from Today. Its history and streaks are kept.',
                          textAlign: TextAlign.center,
                          style: HpType.body(
                            14,
                            weight: FontWeight.w500,
                            color: tokens.mute,
                          ),
                        ),
                        const SizedBox(height: 10),
                      ],
                      HpPress(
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
                  ],
                ),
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
