import 'dart:async';
import 'dart:math' as math;

import 'package:flutter/material.dart';

import '../app_controller.dart';
import '../core/models.dart';
import '../data/device_feedback.dart';
import '../data/repository.dart';
import '../data/routine.dart';
import 'hp_controls.dart';
import 'hp_form_parts.dart';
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
    freezeBackground: true,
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

class _RoutineEditorSheetBodyState extends State<RoutineEditorSheetBody>
    with SingleTickerProviderStateMixin {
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

  /// "More options" (end time, ring days, sound, vibration) unfolded.
  bool _moreOpen = false;
  String? _playingSound;
  Timer? _playTimer;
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

  /// End time, ring days, sound and vibration, under "More options".
  Widget _ringOptions(
    HpTokens tokens,
    Color color,
    bool use24,
    String endSubtitle,
    int mask,
    bool ringing,
  ) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        HpFormSection(
          label: 'End time',
          child: _SwitchCard(
            icon: HpIconName.clock,
            title: 'End time',
            subtitle: endSubtitle,
            switchKey: const ValueKey('hp-routine-end-switch'),
            value: _hasEndTime,
            onChanged: (v) => setState(() {
              _hasEndTime = v;
              if (v && _endMins == _mins) _endMins = (_mins + 60) % 1440;
            }),
            expanded: _hasEndTime
                ? HpTimeStepper(
                    key: const ValueKey('hp-routine-end-time'),
                    mins: _endMins,
                    large: false,
                    onChanged: (m) => setState(() => _endMins = m),
                  )
                : null,
          ),
        ),
        const SizedBox(height: HpSpace.xl),
        HpDaysPicker(
          label: 'Rings on',
          mask: _weekdays,
          onChanged: (m) => setState(() {
            _weekdays = m;
            if ((m & 127) == 0) _stopPreview();
          }),
          color: color,
        ),
        if (mask == 0) ...[
          const SizedBox(height: HpSpace.s),
          Text(
            'No days picked · it won’t ring.',
            style: HpType.body(14, weight: FontWeight.w500, color: tokens.mute),
          ),
        ],
        if (ringing) ...[
          const SizedBox(height: HpSpace.xl),
          HpFormSection(
            label: 'Sound',
            child: Container(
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
          ),
          const SizedBox(height: HpSpace.xl),
          HpFormSection(
            label: 'Vibration',
            trailing: const HpFieldValue('Buzzes when picked', muted: true),
            child: _VibrationGrid(
              selectedId: _vibe,
              onSelect: (v) {
                setState(() => _vibe = v.id);
                if (v.hasVibration) DeviceFeedback.vibratePattern(v.pattern);
              },
            ),
          ),
        ],
      ],
    );
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final use24 = MediaQuery.alwaysUse24HourFormatOf(context);
    final repo = AppScope.stableOf(context).repository;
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
        : 'Off';

    // With large text the days badge goes under the name, so neither is
    // squeezed into a few letters.
    final badgeBelow = MediaQuery.textScalerOf(context).scale(14) > 21;
    Widget daysBadge() => Container(
      padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 5),
      decoration: BoxDecoration(
        color: tokens.raise,
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: tokens.hairBorder),
      ),
      child: Text(
        hpDaysText(mask),
        textAlign: TextAlign.center,
        style: HpType.body(14, weight: FontWeight.w700, color: tokens.on2),
      ),
    );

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
                child: () {
                  final sections = <WidgetBuilder>[
                    // Live Snap Card preview
                    // A plain card: a blur here repainted on every scroll
                    // frame and was most of this sheet's frame drops.
                    (_) => RepaintBoundary(
                      child: Container(
                        padding: const EdgeInsets.all(HpSpace.l),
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
                                // With large text the name keeps most of the
                                // row; the days badge wraps instead.
                                Expanded(
                                  flex: 3,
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
                                if (_hasTime && !badgeBelow) ...[
                                  const SizedBox(width: 8),
                                  Flexible(flex: 2, child: daysBadge()),
                                ],
                              ],
                            ),
                            if (_hasTime && badgeBelow) ...[
                              const SizedBox(height: HpSpace.s),
                              Align(
                                alignment: Alignment.centerLeft,
                                child: daysBadge(),
                              ),
                            ],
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
                                for (final h in selectedActive.take(
                                  _previewIconMax,
                                ))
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
                                  ),
                                if (selectedActive.length > _previewIconMax)
                                  Text(
                                    '+${selectedActive.length - _previewIconMax}',
                                    key: const ValueKey(
                                      'hp-routine-more-icons',
                                    ),
                                    style: HpType.body(
                                      14,
                                      weight: FontWeight.w700,
                                      color: tokens.mute,
                                    ),
                                  ),
                                if (selectedActive.isEmpty)
                                  SizedBox(
                                    key: const ValueKey('hp-routine-no-habits'),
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
                      (_) => const SizedBox(height: 14),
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
                        '${hpTextLength(_name.text)}/$hpRoutineNameSoftMax',
                        muted: true,
                      ),
                      hint: longCaption,
                      child: HpNameInput(
                        key: const ValueKey('hp-routine-name'),
                        controller: _name,
                        hint: 'e.g. Evening reset',
                        softMax: hpRoutineNameSoftMax,
                        hardMax: hpRoutineNameHardMax,
                        onChanged: () => setState(() => _error = null),
                      ),
                    ),
                    (_) => const SizedBox(height: HpSpace.xl),
                  ];
                  final deferredStart = sections.length;
                  if (!_bodyReady) {
                    sections.addAll([
                      (_) => const HpDeferredFormPlaceholder(
                        key: ValueKey('hp-routine-editor-deferred'),
                        height: 120,
                        radius: 24,
                      ),
                      (_) => const SizedBox(height: HpSpace.xl),
                      (_) => const HpDeferredFormPlaceholder(
                        height: 150,
                        radius: 22,
                      ),
                      (_) => const SizedBox(height: HpSpace.xl),
                      (_) => const HpDeferredFormPlaceholder(
                        height: 128,
                        radius: 22,
                      ),
                    ]);
                  } else {
                    sections.addAll([
                      (_) => HpFormSection(
                        label: 'Time',
                        child: _SwitchCard(
                          icon: HpIconName.clock,
                          title: 'Start time',
                          subtitle: _hasTime
                              ? hpTimeText(_mins, use24Hour: use24)
                              : 'Off · no reminder',
                          value: _hasTime,
                          onChanged: (v) => setState(() {
                            _hasTime = v;
                            if (!v) {
                              _hasEndTime = false;
                              _stopPreview();
                            }
                          }),
                          expanded: _hasTime
                              ? HpTimeStepper(
                                  key: const ValueKey('hp-routine-time'),
                                  mins: _mins,
                                  large: false,
                                  onChanged: (m) => setState(() => _mins = m),
                                )
                              : null,
                        ),
                      ),
                      (_) => const SizedBox(height: HpSpace.xl),
                      (_) => HpFieldHeader(
                        label: 'Habits',
                        trailing: HpFieldValue(
                          '${selectedActive.length} picked',
                          muted: selectedActive.isEmpty,
                        ),
                      ),
                      if (activeHabits.isNotEmpty) ...[
                        (_) => const SizedBox(height: HpSpace.m),
                        ...() {
                          final rowHeight = _HabitPickTile.heightFor(context);
                          final singleCol =
                              MediaQuery.textScalerOf(context).scale(15) > 22.5;
                          final rowBuilders = <WidgetBuilder>[];
                          if (singleCol) {
                            for (var i = 0; i < activeHabits.length; i++) {
                              final h = activeHabits[i];
                              if (i > 0) {
                                rowBuilders.add(
                                  (_) => const SizedBox(height: HpSpace.s + 2),
                                );
                              }
                              rowBuilders.add(
                                (_) => SizedBox(
                                  height: rowHeight,
                                  child: _HabitPickTile(
                                    habit: h,
                                    selected: _habitIds.contains(h.id),
                                    onTap: () => setState(() {
                                      if (!_habitIds.remove(h.id)) {
                                        _habitIds.add(h.id);
                                      }
                                    }),
                                  ),
                                ),
                              );
                            }
                          } else {
                            for (var i = 0; i < activeHabits.length; i += 2) {
                              final left = activeHabits[i];
                              final right = i + 1 < activeHabits.length
                                  ? activeHabits[i + 1]
                                  : null;
                              if (i > 0) {
                                rowBuilders.add(
                                  (_) => const SizedBox(height: HpSpace.s + 2),
                                );
                              }
                              rowBuilders.add(
                                (_) => SizedBox(
                                  height: rowHeight,
                                  child: Row(
                                    crossAxisAlignment:
                                        CrossAxisAlignment.stretch,
                                    children: [
                                      Expanded(
                                        child: _HabitPickTile(
                                          habit: left,
                                          selected: _habitIds.contains(left.id),
                                          onTap: () => setState(() {
                                            if (!_habitIds.remove(left.id)) {
                                              _habitIds.add(left.id);
                                            }
                                          }),
                                        ),
                                      ),
                                      const SizedBox(width: 10),
                                      Expanded(
                                        child: right == null
                                            ? const SizedBox.shrink()
                                            : _HabitPickTile(
                                                habit: right,
                                                selected: _habitIds.contains(
                                                  right.id,
                                                ),
                                                onTap: () => setState(() {
                                                  if (!_habitIds.remove(
                                                    right.id,
                                                  )) {
                                                    _habitIds.add(right.id);
                                                  }
                                                }),
                                              ),
                                      ),
                                    ],
                                  ),
                                ),
                              );
                            }
                          }
                          return rowBuilders;
                        }(),
                      ],
                      if (activeHabits.isEmpty) ...[
                        (_) => const SizedBox(height: HpSpace.s),
                        (_) => Padding(
                          padding: const EdgeInsets.symmetric(
                            horizontal: HpSpace.xs,
                          ),
                          child: Text(
                            'No habits yet. Add some first.',
                            style: HpType.body(
                              14,
                              weight: FontWeight.w500,
                              color: tokens.mute,
                              height: 1.4,
                            ),
                          ),
                        ),
                      ] else if (ringing && selectedActive.isEmpty) ...[
                        (_) => const SizedBox(height: HpSpace.s),
                        (_) => Padding(
                          padding: const EdgeInsets.symmetric(
                            horizontal: HpSpace.xs,
                          ),
                          child: Text(
                            'Pick a habit for this routine to ring.',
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
                      (_) => const SizedBox(height: HpSpace.xl),
                      (_) => HpIconPicker(
                        key: const ValueKey('hp-routine-icon-picker'),
                        groups: [
                          (name: 'Routine', icons: hpRoutineIconChoices),
                        ],
                        lead: (key: '', icon: autoIcon, label: 'Auto'),
                        value: _icon,
                        color: palette.color,
                        keyPrefix: 'hp-routine-icon',
                        onChanged: (key) => setState(() => _icon = key),
                      ),
                      (_) => const SizedBox(height: HpSpace.xl),
                      (_) => HpColorSwatches(
                        label: 'Colour',
                        value: _color,
                        onChanged: (c) => setState(() => _color = c),
                      ),
                      if (_hasTime) ...[
                        (_) => const SizedBox(height: HpSpace.xl),
                        (_) => HpMoreOptions(
                          open: _moreOpen,
                          summary: [
                            if (_hasEndTime)
                              'until ${hpTimeText(_endMins, use24Hour: use24)}',
                            mask == 0 ? 'won’t ring' : hpDaysText(mask),
                            if (ringing) hpRoutineAlertText(_sound, _vibe),
                          ].join(' · '),
                          onToggle: () =>
                              setState(() => _moreOpen = !_moreOpen),
                          builder: (_) => _ringOptions(
                            tokens,
                            palette.color,
                            use24,
                            endSubtitle,
                            mask,
                            ringing,
                          ),
                        ),
                      ],
                      if (!_isNew) ...[
                        (_) => const SizedBox(height: HpSpace.xl),
                        (_) => Divider(height: 1, color: tokens.line),
                        (_) => const SizedBox(height: HpSpace.s),
                        (_) => HpPress(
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
                    ]);
                  }
                  return ListView.builder(
                    padding: EdgeInsets.fromLTRB(
                      HpSpace.page,
                      HpSpace.l,
                      HpSpace.page,
                      HpSpace.xxl + MediaQuery.paddingOf(context).bottom,
                    ),
                    itemCount: sections.length,
                    itemBuilder: (context, index) {
                      final child = sections[index](context);
                      if (_bodyReady &&
                          index >= deferredStart &&
                          !_revealCtrl.isCompleted) {
                        return HpRevealIn(animation: _revealAnim, child: child);
                      }
                      return child;
                    },
                  );
                }(),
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

class _HabitPickTile extends StatelessWidget {
  const _HabitPickTile({
    required this.habit,
    required this.selected,
    required this.onTap,
  });

  final Habit habit;
  final bool selected;
  final VoidCallback onTap;

  static const double _minHeight = 64;
  static const double _nameSize = 15;
  static const double _nameLineHeight = 1.15;

  /// Room for two lines of the name at the person's text size (64 dp at
  /// the usual size), so large text isn't cut off.
  static double heightFor(BuildContext context) {
    final line =
        MediaQuery.textScalerOf(context).scale(_nameSize) * _nameLineHeight;
    return math.max(_minHeight, 2 * line + 16 + 4);
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final hc = hpHabitColor(habit.color, tokens.isDark);
    return HpPress(
      pressedScale: 0.96,
      semanticLabel: habit.name,
      toggled: selected,
      onTap: onTap,
      child: Container(
        padding: const EdgeInsets.fromLTRB(10, 8, 12, 8),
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
                color: selected ? tokens.sxk.withValues(alpha: 0.22) : hc.tint,
                borderRadius: BorderRadius.circular(14),
              ),
              alignment: Alignment.center,
              child: HpIcon(
                hpHabitIcon(habit),
                size: 20,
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
                  _nameSize,
                  weight: FontWeight.w700,
                  height: _nameLineHeight,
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
                  border: playing ? null : Border.all(color: tokens.hairBorder),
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
            // Shrinks with very large text rather than breaking a word
            // ("Heartbe / at").
            FittedBox(
              fit: BoxFit.scaleDown,
              alignment: Alignment.centerLeft,
              child: Text(
                v.name,
                maxLines: 1,
                style: HpType.body(
                  15,
                  weight: FontWeight.w700,
                  color: on ? tokens.revi : tokens.ink,
                ),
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

/// How many habit icons the routine preview shows before "+N".
const _previewIconMax = 8;

/// A card with an icon, a title, a switch and, when on, a control below.
class _SwitchCard extends StatelessWidget {
  const _SwitchCard({
    required this.icon,
    required this.title,
    required this.subtitle,
    required this.value,
    required this.onChanged,
    this.expanded,
    this.switchKey,
  });

  final HpIconName icon;
  final String title;
  final String subtitle;
  final bool value;
  final ValueChanged<bool> onChanged;
  final Widget? expanded;
  final Key? switchKey;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return Container(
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
              HpIcon(icon, size: 20, color: tokens.ink),
              const SizedBox(width: HpSpace.m),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      title,
                      style: HpType.body(
                        16,
                        weight: FontWeight.w700,
                        color: tokens.ink,
                      ),
                    ),
                    Text(
                      subtitle,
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
                key: switchKey,
                value: value,
                semanticLabel: title,
                onChanged: onChanged,
              ),
            ],
          ),
          if (expanded != null) ...[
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
              child: expanded,
            ),
          ],
        ],
      ),
    );
  }
}
