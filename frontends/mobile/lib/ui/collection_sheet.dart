import 'dart:async';

import 'package:flutter/material.dart';

import '../app_controller.dart';
import '../core/models.dart';
import '../data/device_feedback.dart';
import '../data/repository.dart';
import '../data/routine.dart';
import 'hp_controls.dart';
import 'hp_icons.dart';
import 'hp_theme.dart';
import 'today_view.dart';

/// Opens the Habits Pen Routine editor as a themed rounded bottom sheet.
/// Returns `'saved'`, `'deleted'`, or `null` if cancelled.
Future<String?> editCollection(
  BuildContext context, {
  HabitCategory? category,
}) {
  return showHpBottomSheet<String>(
    context: context,
    tall: true,
    guardedDrag: true,
    builder: (sheetContext) =>
        RoutineEditorSheetBody(category: category, outerContext: context),
  );
}

/// Habits Pen Routine editor sheet body: live Snap Card preview, Name,
/// Start time + optional End time, Routine icon picker, Card colour, Rings on,
/// Habits in this routine, Sound & Vibration previews, and Delete confirm.
class RoutineEditorSheetBody extends StatefulWidget {
  const RoutineEditorSheetBody({super.key, this.category, this.outerContext});

  final HabitCategory? category;
  final BuildContext? outerContext;

  @override
  State<RoutineEditorSheetBody> createState() => _RoutineEditorSheetBodyState();
}

class _RoutineEditorSheetBodyState extends State<RoutineEditorSheetBody> {
  late final TextEditingController _name;
  late String _origName;
  late bool _hasTime;
  late bool _origHasTime;
  late int _mins;
  late int _origMins;
  late bool _hasEndTime;
  late bool _origHasEndTime;
  late int _endMins;
  late int _origEndMins;
  late String _icon;
  late String _origIcon;
  late String _color;
  late String _origColor;
  late int _weekdays;
  late int _origWeekdays;
  late String _sound;
  late String _origSound;
  late String _vibe;
  late String _origVibe;
  late List<String> _habitIds;
  late List<String> _origHabitIds;

  bool _seededHabits = false;
  bool _confirmDelete = false;
  bool _askDiscard = false;
  String? _playingSound;
  Timer? _playTimer;
  String? _error;

  bool get _isNew => widget.category == null;

  @override
  void initState() {
    super.initState();
    final c = widget.category;
    if (c == null) {
      _origName = '';
      _name = TextEditingController();
      _hasTime = _origHasTime = true;
      _mins = _origMins = 19 * 60; // 7:00 PM
      _hasEndTime = _origHasEndTime = false;
      _endMins = _origEndMins = (_mins + 60) % 1440;
      _icon = _origIcon = defaultRoutineIcon;
      _color = _origColor = 'yellow';
      _weekdays = _origWeekdays = defaultRoutineWeekdays;
      _sound = _origSound = defaultRoutineSound;
      _vibe = _origVibe = defaultRoutineVibration;
      _habitIds = [];
      _origHabitIds = const [];
    } else {
      _origName = c.name;
      _name = TextEditingController(text: c.name);
      final parsed = hpClockToMins(c.startTime);
      _hasTime = _origHasTime = parsed != null;
      _mins = _origMins = parsed ?? 12 * 60;
      final parsedEnd = _hasTime ? hpClockToMins(c.endTime) : null;
      _hasEndTime = _origHasEndTime = parsedEnd != null;
      _endMins = _origEndMins = parsedEnd ?? (_mins + 60) % 1440;
      _icon = _origIcon = normalizeRoutineIcon(c.icon);
      _color = _origColor = hpNormalizeColor(c.color, fallback: 'gray');
      _weekdays = _origWeekdays = normalizeRoutineWeekdays(c.weekdays);
      _sound = _origSound = normalizeRoutineSound(c.sound);
      _vibe = _origVibe = normalizeRoutineVibration(c.vibration);
      _habitIds = [];
      _origHabitIds = const [];
    }
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (!_seededHabits) {
      _seededHabits = true;
      final c = widget.category;
      if (c != null) {
        final repo = AppScope.read(context).repository;
        final members = [
          for (final h in repo.habits)
            if (h.effectiveCategoryIds.contains(c.id)) h.id,
        ];
        _habitIds = [...members];
        _origHabitIds = [...members];
      }
    }
  }

  @override
  void dispose() {
    _playTimer?.cancel();
    DeviceFeedback.stopSoundPreview();
    _name.dispose();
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
        _icon != _origIcon ||
        _color != _origColor ||
        _hasTime != _origHasTime ||
        (_hasTime &&
            (_mins != _origMins ||
                _hasEndTime != _origHasEndTime ||
                (_hasEndTime && _endMins != _origEndMins) ||
                (_weekdays & 127) != (_origWeekdays & 127) ||
                _sound != _origSound ||
                _vibe != _origVibe)) ||
        !_sameSet(_habitIds, _origHabitIds);
  }

  bool get _canSave {
    final trimmed = _name.text.trim();
    if (trimmed.isEmpty || hpTextLength(trimmed) > hpRoutineNameHardMax) {
      return false;
    }
    return _dirty;
  }

  void _requestClose() {
    if (_dirty) {
      setState(() => _askDiscard = true);
    } else {
      Navigator.of(context).pop();
    }
  }

  void _stopPreview() {
    _playTimer?.cancel();
    DeviceFeedback.stopSoundPreview();
    _playingSound = null;
  }

  void _togglePlaySound(HpRoutineSound entry) {
    _playTimer?.cancel();
    if (_playingSound == entry.id || !entry.hasAudio) {
      DeviceFeedback.stopSoundPreview();
      setState(() => _playingSound = null);
      return;
    }
    setState(() => _playingSound = entry.id);
    DeviceFeedback.playSoundPreview(entry.id);
    _playTimer = Timer(Duration(milliseconds: entry.durationMs + 150), () {
      if (mounted && _playingSound == entry.id) {
        setState(() => _playingSound = null);
      }
    });
  }

  Future<void> _save() async {
    if (!_canSave) return;
    _playTimer?.cancel();
    DeviceFeedback.stopSoundPreview();
    final app = AppScope.read(context);
    final repo = app.repository;
    final name = _name.text.trim();
    final startTime = _hasTime ? hpMinsToClock(_mins) : null;
    final endTime = (_hasTime && _hasEndTime) ? hpMinsToClock(_endMins) : null;
    final toastContext = widget.outerContext ?? context;

    try {
      final activeIds = {
        for (final h in repo.habits)
          if (!h.archived && !h.deleted) h.id,
      };
      if (_isNew) {
        repo.addCategory(
          name,
          color: _color,
          startTime: startTime,
          endTime: endTime,
          icon: _icon,
          weekdays: _weekdays & 127,
          sound: _sound,
          vibration: _vibe,
          habitIds: _habitIds,
        );
        unawaited(app.reminders.update(repo.habits, repo.categories));
        if (startTime != null &&
            (_weekdays & 127) > 0 &&
            _habitIds.any(activeIds.contains)) {
          await app.reminders.ensurePermission();
        }
        if (mounted) Navigator.of(context).pop('saved');
        if (toastContext.mounted) showHpToast(toastContext, '$name added');
      } else {
        final existing = widget.category!;
        final hadRing =
            existing.startTime != null &&
            normalizeRoutineWeekdays(existing.weekdays) > 0 &&
            _origHabitIds.any(activeIds.contains);
        repo.updateCategory(
          existing,
          name: name,
          color: _color,
          startTime: startTime,
          endTime: endTime,
          clearEndTime: endTime == null,
          icon: _icon,
          weekdays: _hasTime ? (_weekdays & 127) : null,
          sound: _hasTime ? _sound : null,
          vibration: _hasTime ? _vibe : null,
          habitIds: _habitIds,
        );
        unawaited(app.reminders.update(repo.habits, repo.categories));
        final nowRings =
            startTime != null &&
            (_weekdays & 127) > 0 &&
            _habitIds.any(activeIds.contains);
        if (nowRings && !hadRing) {
          await app.reminders.ensurePermission();
        }
        if (mounted) Navigator.of(context).pop('saved');
        if (toastContext.mounted) showHpToast(toastContext, 'Routine saved');
      }
    } on QuotaReached catch (e) {
      setState(() => _error = e.message);
    }
  }

  void _delete() {
    final category = widget.category;
    if (category == null) return;
    _playTimer?.cancel();
    DeviceFeedback.stopSoundPreview();
    final app = AppScope.read(context);
    final repo = app.repository;
    final toastContext = widget.outerContext ?? context;
    repo.deleteCategory(category);
    unawaited(app.reminders.update(repo.habits, repo.categories));
    Navigator.of(context).pop('deleted');
    if (toastContext.mounted) {
      showHpToast(toastContext, '${category.name} deleted');
    }
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final use24 = MediaQuery.alwaysUse24HourFormatOf(context);
    final repo = AppScope.of(context).repository;
    final activeHabits = [
      for (final h in repo.habits)
        if (!h.archived) h,
    ];
    final selectedActive = [
      for (final h in activeHabits)
        if (_habitIds.contains(h.id)) h,
    ];
    final palette = hpRoutineColor(_color, tokens.isDark);
    final longCaption = hpLongNameCaption(_name.text, hpRoutineNameSoftMax);
    final mask = _weekdays & 127;
    // Sound and Vibration only matter while the routine rings.
    final ringing = _hasTime && mask > 0;
    final startClock = _hasTime ? hpMinsToClock(_mins) : null;
    final endClock = (_hasTime && _hasEndTime) ? hpMinsToClock(_endMins) : null;
    final timeRange = formatRoutineTimeRange(
      startClock,
      endClock,
      use24Hour: use24,
    );
    final duration = formatRoutineDuration(startClock, endClock);
    final resolvedIconName = resolveRoutineIcon(_icon, startClock);
    final resolvedIcon = hpIconByName(resolvedIconName) ?? HpIconName.clock;
    final autoIconName = autoRoutineIcon(startClock);
    final autoIcon = hpIconByName(autoIconName) ?? HpIconName.clock;

    final cardRadius = BorderRadius.circular(24);
    final previewBg = hpColorMix(palette.color, 13, tokens.hsrf);
    final endSubtitle = _hasEndTime
        ? duration != null
              ? '${hpTimeText(_endMins, use24Hour: use24)} · $duration'
              : hpTimeText(_endMins, use24Hour: use24)
        : 'Optional · shows a time window';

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
                title: _isNew ? 'New routine' : 'Edit routine',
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
                    // Live Snap Card preview
                    HpFrost(
                      borderRadius: cardRadius,
                      sigma: tokens.surfaceBlurSigma,
                      topHighlight: tokens.hairTopHighlight,
                      child: AnimatedContainer(
                        duration: hpDuration(
                          context,
                          const Duration(milliseconds: 240),
                        ),
                        padding: const EdgeInsets.all(16),
                        decoration: BoxDecoration(
                          color: previewBg,
                          borderRadius: cardRadius,
                          border: Border.all(color: tokens.hairBorder),
                        ),
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.stretch,
                          children: [
                            Row(
                              children: [
                                Container(
                                  width: 40,
                                  height: 40,
                                  decoration: BoxDecoration(
                                    color: palette.color.withValues(
                                      alpha: 0.16,
                                    ),
                                    borderRadius: BorderRadius.circular(13),
                                  ),
                                  alignment: Alignment.center,
                                  child: HpIcon(
                                    resolvedIcon,
                                    size: 20,
                                    color: palette.color,
                                    active: true,
                                    fillColor: palette.color.withValues(
                                      alpha: 0.25,
                                    ),
                                    accentColor: palette.color,
                                  ),
                                ),
                                const SizedBox(width: 10),
                                Expanded(
                                  child: Text(
                                    _name.text.trim().isEmpty
                                        ? 'New routine'
                                        : _name.text.trim(),
                                    maxLines: 1,
                                    overflow: TextOverflow.ellipsis,
                                    style: HpType.display(
                                      21,
                                      weight: FontWeight.w600,
                                      letterSpacing: -0.3,
                                      color: _name.text.trim().isEmpty
                                          ? tokens.mute
                                          : tokens.ink,
                                    ),
                                  ),
                                ),
                                if (_hasTime) ...[
                                  const SizedBox(width: 8),
                                  Flexible(
                                    child: Container(
                                      constraints: const BoxConstraints(
                                        minHeight: 28,
                                      ),
                                      padding: const EdgeInsets.symmetric(
                                        horizontal: 11,
                                        vertical: 3,
                                      ),
                                      decoration: BoxDecoration(
                                        color: tokens.raise,
                                        borderRadius: BorderRadius.circular(14),
                                        border: Border.all(
                                          color: tokens.hairBorder,
                                        ),
                                      ),
                                      alignment: Alignment.center,
                                      child: Text(
                                        hpDaysText(mask),
                                        textAlign: TextAlign.center,
                                        style: HpType.body(
                                          14,
                                          weight: FontWeight.w700,
                                          color: tokens.on2,
                                        ),
                                      ),
                                    ),
                                  ),
                                ],
                              ],
                            ),
                            const SizedBox(height: 12),
                            ConstrainedBox(
                              key: const ValueKey('hp-routine-preview-time'),
                              constraints: const BoxConstraints(minHeight: 34),
                              child: Row(
                                mainAxisAlignment:
                                    MainAxisAlignment.spaceBetween,
                                crossAxisAlignment: CrossAxisAlignment.center,
                                children: [
                                  Flexible(
                                    child: Row(
                                      mainAxisSize: MainAxisSize.min,
                                      children: [
                                        HpIcon(
                                          HpIconName.clock,
                                          size: 18,
                                          color: tokens.mute,
                                        ),
                                        const SizedBox(width: 8),
                                        Flexible(
                                          child: FittedBox(
                                            fit: BoxFit.scaleDown,
                                            alignment: Alignment.centerLeft,
                                            child: _PreviewTimeText(
                                              range: timeRange,
                                            ),
                                          ),
                                        ),
                                      ],
                                    ),
                                  ),
                                  if (duration != null) ...[
                                    const SizedBox(width: 10),
                                    Text(
                                      duration,
                                      style: HpType.body(
                                        14,
                                        weight: FontWeight.w600,
                                        color: tokens.mute,
                                      ),
                                    ),
                                  ] else if (!_hasTime) ...[
                                    const SizedBox(width: 10),
                                    Text(
                                      'No fixed time',
                                      style: HpType.body(
                                        14,
                                        weight: FontWeight.w600,
                                        color: tokens.mute,
                                      ),
                                    ),
                                  ],
                                ],
                              ),
                            ),
                            const SizedBox(height: 12),
                            Wrap(
                              spacing: 8,
                              runSpacing: 8,
                              crossAxisAlignment: WrapCrossAlignment.center,
                              children: [
                                if (selectedActive.isNotEmpty)
                                  for (final h in selectedActive)
                                    Container(
                                      width: 34,
                                      height: 34,
                                      decoration: BoxDecoration(
                                        color: tokens.raise,
                                        shape: BoxShape.circle,
                                        border: Border.all(
                                          color: tokens.hairBorder,
                                        ),
                                      ),
                                      alignment: Alignment.center,
                                      child: HpIcon(
                                        hpHabitIcon(h),
                                        size: 16,
                                        color: hpHabitColor(
                                          h.color,
                                          tokens.isDark,
                                        ).color,
                                      ),
                                    )
                                else
                                  SizedBox(
                                    height: 34,
                                    child: Align(
                                      alignment: Alignment.centerLeft,
                                      widthFactor: 1,
                                      child: Text(
                                        'No habits yet',
                                        style: HpType.body(
                                          14,
                                          weight: FontWeight.w600,
                                          color: tokens.mute,
                                        ),
                                      ),
                                    ),
                                  ),
                                if (_hasTime)
                                  Text(
                                    mask > 0
                                        ? hpRoutineAlertText(_sound, _vibe)
                                        : 'Muted',
                                    style: HpType.body(
                                      14,
                                      weight: FontWeight.w600,
                                      color: tokens.mute,
                                    ),
                                  ),
                              ],
                            ),
                          ],
                        ),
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
                        '${hpTextLength(_name.text)}/$hpRoutineNameSoftMax',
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
                      key: const ValueKey('hp-routine-name'),
                      controller: _name,
                      hint: 'e.g. Evening reset',
                      softMax: hpRoutineNameSoftMax,
                      hardMax: hpRoutineNameHardMax,
                      onChanged: () => setState(() => _error = null),
                    ),
                    if (longCaption != null) ...[
                      const SizedBox(height: 8),
                      Padding(
                        padding: const EdgeInsets.symmetric(horizontal: 4),
                        child: Text(
                          longCaption,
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

                    // Start time & optional End time switches + steppers
                    Container(
                      padding: const EdgeInsets.fromLTRB(16, 8, 6, 8),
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
                                HpIconName.clock,
                                size: 20,
                                color: tokens.ink,
                              ),
                              const SizedBox(width: 12),
                              Expanded(
                                child: Column(
                                  crossAxisAlignment: CrossAxisAlignment.start,
                                  children: [
                                    Text(
                                      'Start time',
                                      style: HpType.body(
                                        16,
                                        weight: FontWeight.w700,
                                        color: tokens.ink,
                                      ),
                                    ),
                                    Text(
                                      _hasTime
                                          ? hpTimeText(_mins, use24Hour: use24)
                                          : 'Off · shows as Any, won’t ring',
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
                                value: _hasTime,
                                semanticLabel: 'Start time',
                                onChanged: (v) => setState(() {
                                  _hasTime = v;
                                  if (!v) {
                                    _hasEndTime = false;
                                    _stopPreview();
                                  }
                                }),
                              ),
                            ],
                          ),
                          if (_hasTime) ...[
                            Padding(
                              padding: const EdgeInsets.only(right: 10),
                              child: Divider(height: 12, color: tokens.line),
                            ),
                            Padding(
                              key: const ValueKey('hp-routine-time'),
                              padding: const EdgeInsets.fromLTRB(0, 4, 10, 6),
                              child: HpTimeStepper(
                                mins: _mins,
                                large: false,
                                onChanged: (m) => setState(() => _mins = m),
                              ),
                            ),
                            Padding(
                              padding: const EdgeInsets.only(right: 10),
                              child: Divider(height: 12, color: tokens.line),
                            ),
                            Row(
                              children: [
                                HpIcon(
                                  HpIconName.clock,
                                  size: 20,
                                  color: tokens.mute,
                                ),
                                const SizedBox(width: 12),
                                Expanded(
                                  child: Column(
                                    crossAxisAlignment:
                                        CrossAxisAlignment.start,
                                    children: [
                                      Text(
                                        'End time',
                                        style: HpType.body(
                                          16,
                                          weight: FontWeight.w700,
                                          color: tokens.ink,
                                        ),
                                      ),
                                      Text(
                                        endSubtitle,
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
                                  key: const ValueKey('hp-routine-end-switch'),
                                  value: _hasEndTime,
                                  semanticLabel: 'End time',
                                  onChanged: (v) => setState(() {
                                    _hasEndTime = v;
                                    if (v && _endMins == _mins) {
                                      _endMins = (_mins + 60) % 1440;
                                    }
                                  }),
                                ),
                              ],
                            ),
                            if (_hasEndTime) ...[
                              Padding(
                                padding: const EdgeInsets.only(right: 10),
                                child: Divider(height: 12, color: tokens.line),
                              ),
                              Padding(
                                key: const ValueKey('hp-routine-end-time'),
                                padding: const EdgeInsets.fromLTRB(0, 4, 10, 6),
                                child: HpTimeStepper(
                                  mins: _endMins,
                                  large: false,
                                  onChanged: (m) =>
                                      setState(() => _endMins = m),
                                ),
                              ),
                            ],
                          ],
                        ],
                      ),
                    ),

                    const SizedBox(height: 22),

                    // Routine icon picker (Auto + 4 routine icons)
                    const HpFieldHeader(label: 'Icon'),
                    const SizedBox(height: 10),
                    Wrap(
                      spacing: 8,
                      runSpacing: 8,
                      children: [
                        for (final item in [
                          (key: '', icon: autoIcon, label: 'Auto'),
                          (
                            key: 'sunrise',
                            icon: HpIconName.sunrise,
                            label: 'Morning',
                          ),
                          (key: 'sun', icon: HpIconName.sun, label: 'Day'),
                          (
                            key: 'moon',
                            icon: HpIconName.moon,
                            label: 'Evening',
                          ),
                          (
                            key: 'clock',
                            icon: HpIconName.clock,
                            label: 'Any time',
                          ),
                        ])
                          () {
                            final on = _icon == item.key;
                            final chipKey = item.key.isEmpty
                                ? 'auto'
                                : item.key;
                            return HpPress(
                              key: ValueKey('hp-routine-icon-$chipKey'),
                              pressedScale: 0.96,
                              minTap: 48,
                              semanticLabel: '${item.label} icon',
                              selected: on,
                              onTap: () => setState(() => _icon = item.key),
                              child: AnimatedContainer(
                                duration: hpDuration(
                                  context,
                                  const Duration(milliseconds: 180),
                                ),
                                constraints: const BoxConstraints(
                                  minHeight: 44,
                                ),
                                padding: const EdgeInsets.symmetric(
                                  horizontal: 12,
                                  vertical: 8,
                                ),
                                decoration: BoxDecoration(
                                  color: on ? palette.color : tokens.card,
                                  borderRadius: BorderRadius.circular(16),
                                  border: on
                                      ? null
                                      : Border.all(color: tokens.hairBorder),
                                ),
                                child: Row(
                                  mainAxisSize: MainAxisSize.min,
                                  children: [
                                    HpIcon(
                                      item.icon,
                                      size: 18,
                                      color: on ? tokens.sxk : tokens.ink,
                                      active: on,
                                      fillColor: on
                                          ? tokens.sxk.withValues(alpha: 0.22)
                                          : null,
                                      accentColor: on ? tokens.sxk : null,
                                    ),
                                    const SizedBox(width: 7),
                                    Text(
                                      item.label,
                                      style: HpType.body(
                                        14,
                                        weight: FontWeight.w700,
                                        color: on ? tokens.sxk : tokens.ink,
                                      ),
                                    ),
                                  ],
                                ),
                              ),
                            );
                          }(),
                      ],
                    ),

                    const SizedBox(height: 22),

                    // Card colour
                    HpColorSwatches(
                      label: 'Card colour',
                      value: _color,
                      onChanged: (c) => setState(() => _color = c),
                    ),

                    if (_hasTime) ...[
                      const SizedBox(height: 22),
                      HpDaysPicker(
                        label: 'Rings on',
                        mask: _weekdays,
                        onChanged: (m) => setState(() {
                          _weekdays = m;
                          if ((m & 127) == 0) _stopPreview();
                        }),
                        color: palette.color,
                      ),
                      if (mask == 0) ...[
                        const SizedBox(height: 8),
                        Padding(
                          padding: const EdgeInsets.symmetric(horizontal: 4),
                          child: Text(
                            'No days picked · this routine won’t ring.',
                            style: HpType.body(
                              14,
                              weight: FontWeight.w500,
                              color: tokens.mute,
                            ),
                          ),
                        ),
                      ],
                    ],

                    const SizedBox(height: 22),

                    // Habits in this routine (2-column grid)
                    HpFieldHeader(
                      label: 'Habits in this routine',
                      trailing: Text(
                        '${selectedActive.length} ${selectedActive.length == 1 ? 'habit' : 'habits'}',
                        style: HpType.body(
                          14,
                          weight: FontWeight.w700,
                          color: tokens.ink,
                        ),
                      ),
                    ),
                    const SizedBox(height: 10),
                    if (activeHabits.isEmpty)
                      Padding(
                        padding: const EdgeInsets.symmetric(horizontal: 4),
                        child: Text(
                          'No active habits yet. Add habits first to include them in a routine.',
                          style: HpType.body(
                            14,
                            weight: FontWeight.w500,
                            color: tokens.mute,
                            height: 1.4,
                          ),
                        ),
                      )
                    else
                      _TwoColumnHabitGrid(
                        habits: activeHabits,
                        selectedIds: _habitIds,
                        onToggle: (id) {
                          setState(() {
                            if (_habitIds.contains(id)) {
                              _habitIds.remove(id);
                            } else {
                              _habitIds.add(id);
                            }
                          });
                        },
                      ),

                    if (ringing && selectedActive.isEmpty) ...[
                      const SizedBox(height: 8),
                      Padding(
                        padding: const EdgeInsets.symmetric(horizontal: 4),
                        child: Text(
                          'Add at least one habit for this routine to ring.',
                          key: const ValueKey('hp-ring-needs-habit'),
                          style: HpType.body(
                            14,
                            weight: FontWeight.w500,
                            color: tokens.mute,
                            height: 1.4,
                          ),
                        ),
                      ),
                    ],

                    if (ringing) ...[
                      const SizedBox(height: 22),

                      // Sound radio list with live audio preview
                      const HpFieldHeader(label: 'Sound'),
                      const SizedBox(height: 10),
                      Container(
                        padding: const EdgeInsets.all(6),
                        decoration: BoxDecoration(
                          color: tokens.card,
                          borderRadius: BorderRadius.circular(24),
                          border: Border.all(color: tokens.hairBorder),
                        ),
                        child: Column(
                          children: [
                            for (final s in hpRoutineSounds)
                              _SoundRow(
                                sound: s,
                                selected: _sound == s.id,
                                playing: _playingSound == s.id,
                                onSelect: () {
                                  setState(() => _sound = s.id);
                                  if (s.hasAudio) {
                                    _togglePlaySound(s);
                                  } else {
                                    _playTimer?.cancel();
                                    DeviceFeedback.stopSoundPreview();
                                    setState(() => _playingSound = null);
                                  }
                                },
                                onTogglePlay: () => _togglePlaySound(s),
                              ),
                          ],
                        ),
                      ),

                      const SizedBox(height: 22),

                      // Vibration 2×2 grid with live haptic waveform preview
                      HpFieldHeader(
                        label: 'Vibration',
                        trailing: Text(
                          'Buzzes when picked',
                          style: HpType.body(
                            14,
                            weight: FontWeight.w600,
                            color: tokens.mute,
                          ),
                        ),
                      ),
                      const SizedBox(height: 10),
                      _VibrationGrid(
                        selectedId: _vibe,
                        onSelect: (v) {
                          setState(() => _vibe = v.id);
                          if (v.hasVibration) {
                            DeviceFeedback.vibratePattern(v.pattern);
                          }
                        },
                      ),
                    ],

                    if (!_isNew) ...[
                      const SizedBox(height: 24),
                      Divider(height: 1, color: tokens.line),
                      const SizedBox(height: 8),
                      HpPress(
                        pressedScale: 0.97,
                        semanticLabel: 'Delete routine',
                        onTap: () => setState(() => _confirmDelete = true),
                        child: Container(
                          height: 48,
                          alignment: Alignment.center,
                          child: Text(
                            'Delete routine',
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
          if (_confirmDelete && widget.category != null)
            HpConfirmOverlay(
              title: 'Delete ${widget.category!.name}?',
              body:
                  'Its habits stay on Today; they just won’t ring together any more. '
                  'This can’t be undone.',
              ctaLabel: 'Delete routine',
              keepLabel: 'Keep it',
              onConfirm: _delete,
              onCancel: () => setState(() => _confirmDelete = false),
            )
          else if (_askDiscard)
            HpDiscardOverlay(
              kind: 'routine',
              onKeep: () => setState(() => _askDiscard = false),
              onDiscard: () => Navigator.of(context).pop(),
            ),
        ],
      ),
    );
  }
}

class _PreviewTimeText extends StatelessWidget {
  const _PreviewTimeText({required this.range});

  final RoutineTimeRange range;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final numStyle = HpType.display(
      24,
      weight: FontWeight.w600,
      color: tokens.ink,
      letterSpacing: -0.6,
      height: 1.0,
    );
    final ampmStyle = HpType.body(
      14,
      weight: FontWeight.w600,
      color: tokens.mute,
      height: 1.0,
    );

    if (range.isAny) {
      return Text('Any', style: numStyle);
    }
    return Text.rich(
      TextSpan(
        text: range.start,
        style: numStyle,
        children: [
          if (range.startAmpm.isNotEmpty)
            TextSpan(text: ' ${range.startAmpm}', style: ampmStyle),
          if (range.end != null) ...[
            TextSpan(text: '–${range.end!}', style: numStyle),
            if (range.endAmpm.isNotEmpty)
              TextSpan(text: ' ${range.endAmpm}', style: ampmStyle),
          ],
        ],
      ),
    );
  }
}

class _TwoColumnHabitGrid extends StatelessWidget {
  const _TwoColumnHabitGrid({
    required this.habits,
    required this.selectedIds,
    required this.onToggle,
  });

  final List<Habit> habits;
  final List<String> selectedIds;
  final ValueChanged<String> onToggle;

  @override
  Widget build(BuildContext context) {
    final rows = <Widget>[];
    for (var i = 0; i < habits.length; i += 2) {
      final left = habits[i];
      final right = i + 1 < habits.length ? habits[i + 1] : null;
      if (i > 0) rows.add(const SizedBox(height: 10));
      rows.add(
        IntrinsicHeight(
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Expanded(
                child: _HabitPickTile(
                  habit: left,
                  selected: selectedIds.contains(left.id),
                  onTap: () => onToggle(left.id),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: right == null
                    ? const SizedBox.shrink()
                    : _HabitPickTile(
                        habit: right,
                        selected: selectedIds.contains(right.id),
                        onTap: () => onToggle(right.id),
                      ),
              ),
            ],
          ),
        ),
      );
    }
    return Column(children: rows);
  }
}

class _HabitPickTile extends StatelessWidget {
  const _HabitPickTile({
    required this.habit,
    required this.selected,
    required this.onTap,
  });

  final Habit habit;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final hc = hpHabitColor(habit.color, tokens.isDark);
    return HpPress(
      pressedScale: 0.96,
      semanticLabel: habit.name,
      toggled: selected,
      onTap: onTap,
      child: AnimatedContainer(
        duration: hpDuration(context, const Duration(milliseconds: 180)),
        constraints: const BoxConstraints(minHeight: 60),
        padding: const EdgeInsets.fromLTRB(8, 8, 12, 8),
        decoration: BoxDecoration(
          color: selected ? hc.color : tokens.card,
          borderRadius: BorderRadius.circular(20),
          border: selected ? null : Border.all(color: tokens.hairBorder),
        ),
        child: Row(
          children: [
            Container(
              width: 40,
              height: 40,
              decoration: BoxDecoration(
                color: selected
                    ? tokens.sxk.withValues(alpha: 0.22)
                    : hc.tint,
                borderRadius: BorderRadius.circular(14),
              ),
              alignment: Alignment.center,
              child: HpIcon(
                hpHabitIcon(habit),
                size: 18,
                color: selected ? tokens.sxk : hc.color,
              ),
            ),
            const SizedBox(width: 10),
            Expanded(
              child: Text(
                habit.name,
                maxLines: 2,
                overflow: TextOverflow.ellipsis,
                style: HpType.body(
                  15,
                  weight: FontWeight.w700,
                  height: 1.15,
                  color: selected ? tokens.sxk : tokens.ink,
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _SoundRow extends StatelessWidget {
  const _SoundRow({
    required this.sound,
    required this.selected,
    required this.playing,
    required this.onSelect,
    required this.onTogglePlay,
  });

  final HpRoutineSound sound;
  final bool selected;
  final bool playing;
  final VoidCallback onSelect;
  final VoidCallback onTogglePlay;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return Container(
      margin: const EdgeInsets.symmetric(vertical: 2),
      padding: const EdgeInsets.only(right: 6),
      decoration: BoxDecoration(
        color: selected ? tokens.raise : Colors.transparent,
        borderRadius: BorderRadius.circular(18),
        border: selected ? Border.all(color: tokens.raiseBorder) : null,
        boxShadow: selected ? tokens.raiseShadows : null,
      ),
      child: Row(
        children: [
          Expanded(
            child: Semantics(
              selected: selected,
              button: true,
              label: '${sound.name}, ${sound.desc}',
              child: GestureDetector(
                behavior: HitTestBehavior.opaque,
                onTap: onSelect,
                child: ConstrainedBox(
                  constraints: const BoxConstraints(minHeight: 58),
                  child: Padding(
                    padding: const EdgeInsets.symmetric(
                      horizontal: 12,
                      vertical: 8,
                    ),
                    child: Row(
                      children: [
                        Container(
                          width: 22,
                          height: 22,
                          decoration: BoxDecoration(
                            color: selected ? tokens.rev : Colors.transparent,
                            shape: BoxShape.circle,
                            border: selected
                                ? null
                                : Border.all(color: tokens.line2, width: 2),
                          ),
                          alignment: Alignment.center,
                          child: selected
                              ? Container(
                                  width: 8,
                                  height: 8,
                                  decoration: BoxDecoration(
                                    color: tokens.revi,
                                    shape: BoxShape.circle,
                                  ),
                                )
                              : null,
                        ),
                        const SizedBox(width: 12),
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(
                                sound.name,
                                style: HpType.body(
                                  16,
                                  weight: FontWeight.w700,
                                  color: tokens.ink,
                                ),
                              ),
                              Text(
                                sound.desc,
                                style: HpType.body(
                                  14,
                                  weight: FontWeight.w500,
                                  color: tokens.mute,
                                ),
                              ),
                            ],
                          ),
                        ),
                      ],
                    ),
                  ),
                ),
              ),
            ),
          ),
          if (sound.hasAudio)
            HpPress(
              pressedScale: 0.93,
              semanticLabel: '${playing ? 'Stop' : 'Play'} ${sound.name}',
              onTap: onTogglePlay,
              child: AnimatedContainer(
                duration: hpDuration(
                  context,
                  const Duration(milliseconds: 180),
                ),
                width: 44,
                height: 44,
                decoration: BoxDecoration(
                  color: playing
                      ? tokens.acc
                      : selected
                      ? tokens.srf
                      : tokens.raise,
                  shape: BoxShape.circle,
                  border: playing
                      ? null
                      : Border.all(color: tokens.hairBorder),
                ),
                alignment: Alignment.center,
                child: playing
                    ? HpEqualizer(color: tokens.sxk)
                    : CustomPaint(
                        size: const Size(14, 14),
                        painter: _PlayTrianglePainter(color: tokens.on2),
                      ),
              ),
            ),
        ],
      ),
    );
  }
}

class _PlayTrianglePainter extends CustomPainter {
  const _PlayTrianglePainter({required this.color});

  final Color color;

  @override
  void paint(Canvas canvas, Size size) {
    final path = Path()
      ..moveTo(size.width * 0.25, size.height * 0.14)
      ..lineTo(size.width * 0.88, size.height * 0.5)
      ..lineTo(size.width * 0.25, size.height * 0.86)
      ..close();
    canvas.drawPath(path, Paint()..color = color);
  }

  @override
  bool shouldRepaint(_PlayTrianglePainter old) => old.color != color;
}

class _VibrationGrid extends StatelessWidget {
  const _VibrationGrid({required this.selectedId, required this.onSelect});

  final String selectedId;
  final ValueChanged<HpRoutineVibe> onSelect;

  Widget _tile(BuildContext context, HpRoutineVibe v) {
    final tokens = context.hp;
    final on = v.id == selectedId;
    if (!v.hasVibration) {
      // "None": a full-width row with its meaning beside the name.
      return HpPress(
        key: const ValueKey('hp-vibe-none'),
        pressedScale: 0.97,
        semanticLabel: '${v.name}, ${v.desc}',
        selected: on,
        onTap: () => onSelect(v),
        child: AnimatedContainer(
          duration: hpDuration(context, const Duration(milliseconds: 180)),
          constraints: const BoxConstraints(minHeight: 56),
          padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
          decoration: BoxDecoration(
            color: on ? tokens.rev : tokens.card,
            borderRadius: BorderRadius.circular(22),
            border: on ? null : Border.all(color: tokens.hairBorder),
          ),
          child: Row(
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            children: [
              Flexible(
                child: Text(
                  v.name,
                  style: HpType.body(
                    15,
                    weight: FontWeight.w700,
                    color: on ? tokens.revi : tokens.ink,
                  ),
                ),
              ),
              const SizedBox(width: 8),
              Flexible(
                child: Text(
                  v.desc,
                  textAlign: TextAlign.end,
                  style: HpType.body(
                    14,
                    weight: FontWeight.w600,
                    color: on
                        ? tokens.revi.withValues(alpha: 0.78)
                        : tokens.mute,
                  ),
                ),
              ),
            ],
          ),
        ),
      );
    }
    return HpPress(
      key: ValueKey('hp-vibe-${v.id}'),
      pressedScale: 0.96,
      semanticLabel: '${v.name}, ${v.desc}',
      selected: on,
      onTap: () => onSelect(v),
      child: AnimatedContainer(
        duration: hpDuration(context, const Duration(milliseconds: 180)),
        constraints: const BoxConstraints(minHeight: 80),
        padding: const EdgeInsets.all(14),
        decoration: BoxDecoration(
          color: on ? tokens.rev : tokens.card,
          borderRadius: BorderRadius.circular(22),
          border: on ? null : Border.all(color: tokens.hairBorder),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: [
            Text(
              v.name,
              style: HpType.body(
                15,
                weight: FontWeight.w700,
                color: on ? tokens.revi : tokens.ink,
              ),
            ),
            SizedBox(
              height: 14,
              child: Row(
                children: [
                  for (final seg in v.segs)
                    Container(
                      width: seg.$1,
                      height: seg.$2 ? 12 : 0,
                      decoration: BoxDecoration(
                        color: seg.$2
                            ? (on ? tokens.acc : tokens.off)
                            : Colors.transparent,
                        borderRadius: BorderRadius.circular(4),
                      ),
                    ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final rows = <Widget>[];
    final patterns = [
      for (final v in hpRoutineVibes)
        if (v.hasVibration) v,
    ];
    for (final v in hpRoutineVibes) {
      if (!v.hasVibration) rows.add(_tile(context, v));
    }
    for (var i = 0; i < patterns.length; i += 2) {
      if (rows.isNotEmpty) rows.add(const SizedBox(height: 10));
      final left = patterns[i];
      final right = i + 1 < patterns.length ? patterns[i + 1] : null;
      rows.add(
        Row(
          children: [
            Expanded(child: _tile(context, left)),
            if (right != null) ...[
              const SizedBox(width: 10),
              Expanded(child: _tile(context, right)),
            ],
          ],
        ),
      );
    }
    return Column(children: rows);
  }
}
