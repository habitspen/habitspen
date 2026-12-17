import 'dart:async';
import 'dart:math' as math;

import 'package:flutter/material.dart';

import '../app_controller.dart';
import '../core/dates.dart';
import '../core/models.dart';
import '../data/device_feedback.dart';
import '../data/repository.dart';
import '../data/routine.dart';
import 'collection_sheet.dart';
import 'habit_detail_screen.dart';
import 'habit_form_screen.dart';
import 'hp_controls.dart';
import 'hp_icons.dart';
import 'hp_skeleton.dart';
import 'hp_slide_pager.dart';
import 'hp_theme.dart';
import 'today_timeline.dart';
import 'today_view.dart';

enum HabitsTab { habits, routines }

/// Formats the Routines subtitle ("3 routines · next Midday reset at 1:00 PM"),
/// filtering to timed routines that ring today (`weekdays` bit set, never muted)
/// and have at least one active habit when [habits] is provided.
String routinesSubtitle(
  List<HabitCategory> categories,
  int nowMins, {
  int? todayWeekday,
  List<Habit>? habits,
}) {
  final ordered = inDayOrder(categories);
  final count =
      '${ordered.length} ${ordered.length == 1 ? 'routine' : 'routines'}';
  Set<String>? activeRoutineIds;
  if (habits != null) {
    activeRoutineIds = <String>{};
    for (final h in habits) {
      if (h.archived) continue;
      activeRoutineIds.addAll(h.effectiveCategoryIds);
    }
  }
  HabitCategory? next;
  for (final c in ordered) {
    final m = minuteOf(c.startTime);
    if (m == null || m <= nowMins) continue;
    final mask = normalizeRoutineWeekdays(c.weekdays);
    if (mask == 0) continue;
    if (todayWeekday != null && ((mask >> todayWeekday) & 1) == 0) continue;
    if (activeRoutineIds != null && !activeRoutineIds.contains(c.id)) continue;
    next = c;
    break;
  }
  if (next == null) return count;
  final m = minuteOf(next.startTime)!;
  return '$count · next ${next.name} at ${hpTimeText(m)}';
}

String _ringDaysShort(int mask) {
  final m = mask & 127;
  if (m == 127) return 'every day';
  if (m == 0x1F) return 'Mon–Fri';
  if (m == 0x60) return 'Sat–Sun';
  return hpLowerDaysPhrase(hpDaysText(m));
}

String _formatRoutineRangeSummary(
  String? startTime,
  String? endTime, {
  bool use24Hour = false,
}) {
  final range = formatRoutineTimeRange(
    startTime,
    endTime,
    use24Hour: use24Hour,
  );
  if (range.isAny) return 'Any';
  final startPart = range.startAmpm.isEmpty
      ? range.start
      : '${range.start} ${range.startAmpm}';
  if (range.end == null) return startPart;
  final endPart = range.endAmpm.isEmpty
      ? range.end!
      : '${range.end!} ${range.endAmpm}';
  return '$startPart–$endPart';
}

/// Tiles tab (Habits | Routines + Today's timeline) matching Web Prompt 04 and
/// `tiles-*.png` across all 4 themes.
class HabitsScreen extends StatefulWidget {
  const HabitsScreen({
    super.key,
    this.onOpenDay,
    this.initialTab = HabitsTab.habits,
  });

  final ValueChanged<String>? onOpenDay;
  final HabitsTab initialTab;

  @override
  State<HabitsScreen> createState() => _HabitsScreenState();
}

class _HabitsScreenState extends State<HabitsScreen> {
  late HabitsTab _tab = widget.initialTab;
  late final HpSlideController<HabitsTab> _pagerCtrl =
      HpSlideController<HabitsTab>();
  late final ValueNotifier<double> _pillPos = ValueNotifier<double>(
    widget.initialTab.index.toDouble(),
  );
  bool _archivedOpen = false;
  bool _reordering = false;
  Timer? _minuteTimer;
  late final AppLifecycleListener _lifecycle;

  @override
  void initState() {
    super.initState();
    _pagerCtrl.addListener(_syncPillFromPager);
    _lifecycle = AppLifecycleListener(
      onPause: () => _minuteTimer?.cancel(),
      onHide: () => _minuteTimer?.cancel(),
      onResume: () {
        if (!mounted) return;
        setState(() {});
        _scheduleMinuteTick();
      },
    );
    _scheduleMinuteTick();
  }

  void _syncPillFromPager() {
    final s = _pagerCtrl.state;
    if (s == null) return;
    final next = (s.shown.index + s.t).clamp(0.0, 1.0);
    if ((_pillPos.value - next).abs() > 0.0001) {
      _pillPos.value = next;
    }
  }

  @override
  void dispose() {
    _pagerCtrl.removeListener(_syncPillFromPager);
    _pagerCtrl.dispose();
    _pillPos.dispose();
    _minuteTimer?.cancel();
    _lifecycle.dispose();
    super.dispose();
  }

  Future<void> _openHabitPage(Habit habit) async {
    final picked = await Navigator.of(context).push<String>(
      MaterialPageRoute(
        builder: (_) =>
            HabitDetailScreen(habitId: habit.id, fromLabel: 'Tiles'),
      ),
    );
    if (picked != null) widget.onOpenDay?.call(picked);
  }

  void _openNewHabit(Repository repo, int activeCount) {
    if (activeCount >= maxActiveHabits) {
      showHpToast(
        context,
        'You can have up to $maxActiveHabits active habits. Archive or delete one to add a new one.',
      );
      return;
    }
    editHabitSheet(context, onOpenDay: widget.onOpenDay);
  }

  void _openNewRoutine(Repository repo, int routineCount) {
    if (routineCount >= maxCategories) {
      showHpToast(
        context,
        'You can have up to $maxCategories routines. Delete a routine to add a new one.',
      );
      return;
    }
    editCollection(context);
  }

  void _scheduleMinuteTick() {
    _minuteTimer?.cancel();
    final now = clock();
    final remainingMs = (60 - now.second) * 1000 - now.millisecond;
    final delay = Duration(milliseconds: remainingMs > 0 ? remainingMs : 60000);
    _minuteTimer = Timer(delay, () {
      if (!mounted) return;
      setState(() {});
      _scheduleMinuteTick();
    });
  }

  @override
  Widget build(BuildContext context) {
    final app = AppScope.stableOf(context);
    final repo = app.repository;
    final sync = app.sync;
    final tokens = context.hp;
    final bottomPad = MediaQuery.paddingOf(context).bottom;
    final use24 = MediaQuery.alwaysUse24HourFormatOf(context);

    return HpSurface(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        body: SafeArea(
          bottom: false,
          child: HpActiveListenableBuilder(
            listenable: Listenable.merge([repo, sync.initialSyncListenable]),
            builder: (context, _) {
              final initialSync = sync.isInitialSync;
              final allHabits = repo.habits;
              final active = [
                for (final h in allHabits)
                  if (!h.archived) h,
              ];
              final archived = [
                for (final h in allHabits)
                  if (h.archived) h,
              ];
              final categories = inDayOrder(repo.categories);
              final todayView = repo.dayView(todayString());
              final doneRoutineIds = <String>{
                for (final stop in routine(todayView.items, categories))
                  if (stop.category != null && stop.total > 0 && stop.complete)
                    stop.category!.id,
              };

              final subLine =
                  '${active.length} active ${active.length == 1 ? 'habit' : 'habits'}';

              return ListView(
                padding: EdgeInsets.fromLTRB(
                  0,
                  hpTabTopPadding,
                  0,
                  124 + bottomPad,
                ),
                children: [
                  // Header: "Tiles." + raised "+" button, active habit count
                  Padding(
                    padding: const EdgeInsets.symmetric(horizontal: 18),
                    child: HpTabHeader(
                      title: const HpPageTitle('Tiles.'),
                      subtitle: Text(
                        subLine,
                        style: HpType.body(
                          14,
                          weight: FontWeight.w500,
                          color: tokens.mute,
                        ),
                      ),
                      trailing: [
                        const SizedBox(width: 12),
                        HpCircleButton(
                          key: const ValueKey('hp-tiles-add'),
                          icon: HpIconName.plus,
                          size: 44,
                          iconSize: 22,
                          raised: true,
                          semanticLabel: _tab == HabitsTab.habits
                              ? 'New habit'
                              : 'New routine',
                          onTap: () => _tab == HabitsTab.habits
                              ? _openNewHabit(repo, active.length)
                              : _openNewRoutine(repo, categories.length),
                        ),
                      ],
                    ),
                  ),

                  const SizedBox(height: HpSpace.l),

                  // Sliding 2-way Habits | Routines segmented control (U1)
                  Padding(
                    padding: const EdgeInsets.symmetric(horizontal: 18),
                    child: HpSegmented<HabitsTab>(
                      key: const ValueKey('hp-tiles-segmented'),
                      value: _tab,
                      slide: true,
                      height: 52,
                      fontSize: 16.5,
                      position: _pillPos,
                      onChanged: (next) {
                        if (next == _tab) return;
                        DeviceFeedback.tick(enabled: hpHapticsOn(context));
                        setState(() {
                          _tab = next;
                          if (next != HabitsTab.habits) _reordering = false;
                        });
                      },
                      options: [
                        HpSegmentOption(
                          value: HabitsTab.habits,
                          semanticLabel: 'Habits, ${active.length}',
                          child: const Text('Habits'),
                        ),
                        HpSegmentOption(
                          value: HabitsTab.routines,
                          semanticLabel: 'Routines, ${categories.length}',
                          child: const Text('Routines'),
                        ),
                      ],
                    ),
                  ),

                  const SizedBox(height: HpSpace.l),

                  if (initialSync)
                    const HpSyncingBanner(
                      margin: EdgeInsets.fromLTRB(18, 0, 18, HpSpace.l),
                    ),

                  // Side-by-side finger-following pane pager (Habits ↔ Routines).
                  // Yields at its outer edges so swiping right on Habits goes to
                  // Today and swiping left on Routines goes to Journal.
                  HpSlidePager<HabitsTab>(
                    key: const ValueKey('hp-tiles-pager'),
                    current: _tab,
                    controller: _pagerCtrl,
                    yieldAtEdges: true,
                    interruptible: true,
                    swipeEnabled: !_reordering,
                    prev: (t) =>
                        t == HabitsTab.routines ? HabitsTab.habits : null,
                    next: (t) =>
                        t == HabitsTab.habits ? HabitsTab.routines : null,
                    compare: (a, b) => a.index.compareTo(b.index),
                    onSettled: (next) {
                      if (next == _tab) return;
                      DeviceFeedback.tick(enabled: hpHapticsOn(context));
                      setState(() {
                        _tab = next;
                        if (next != HabitsTab.habits) _reordering = false;
                      });
                    },
                    pageBuilder: (context, pane) => Padding(
                      padding: const EdgeInsets.symmetric(horizontal: 18),
                      child: pane == HabitsTab.habits
                          ? _HabitsPane(
                              key: const ValueKey('hp-tiles-pane-habits'),
                              active: active,
                              archived: archived,
                              categories: categories,
                              loading: initialSync,
                              reordering: _reordering,
                              archivedOpen: _archivedOpen,
                              use24: use24,
                              onToggleReorder: () =>
                                  setState(() => _reordering = !_reordering),
                              onToggleArchived: () => setState(
                                () => _archivedOpen = !_archivedOpen,
                              ),
                              onReorder: (order) =>
                                  repo.reorderHabits([...order, ...archived]),
                              onNewHabit: () =>
                                  _openNewHabit(repo, active.length),
                              onEditHabit: (h) => editHabitSheet(
                                context,
                                habit: h,
                                showHistoryLink: true,
                                onOpenDay: widget.onOpenDay,
                              ),
                              onOpenArchived: _openHabitPage,
                              onRestoreArchived: (h) {
                                try {
                                  repo.restoreHabit(h);
                                  showHpToast(context, '${h.name} restored');
                                } on QuotaReached catch (e) {
                                  showHpToast(context, e.message);
                                }
                              },
                            )
                          : _RoutinesPane(
                              key: const ValueKey('hp-tiles-pane-routines'),
                              categories: categories,
                              activeHabits: active,
                              doneRoutineIds: doneRoutineIds,
                              loading: initialSync,
                              use24: use24,
                              onEditRoutine: (c) =>
                                  editCollection(context, category: c),
                              onNewRoutine: () =>
                                  _openNewRoutine(repo, categories.length),
                            ),
                    ),
                  ),

                  const SizedBox(height: HpSpace.xl),

                  // Today's timeline under both segments
                  Padding(
                    padding: const EdgeInsets.symmetric(horizontal: 18),
                    child: TodayTimeline(
                      onOpenDay: widget.onOpenDay,
                      loading: initialSync,
                    ),
                  ),
                ],
              );
            },
          ),
        ),
      ),
    );
  }
}

class _HabitsPane extends StatelessWidget {
  const _HabitsPane({
    super.key,
    required this.active,
    required this.archived,
    required this.categories,
    required this.loading,
    required this.reordering,
    required this.archivedOpen,
    required this.use24,
    required this.onToggleReorder,
    required this.onToggleArchived,
    required this.onReorder,
    required this.onNewHabit,
    required this.onEditHabit,
    required this.onOpenArchived,
    required this.onRestoreArchived,
  });

  final List<Habit> active;
  final List<Habit> archived;
  final List<HabitCategory> categories;
  final bool loading;
  final bool reordering;
  final bool archivedOpen;
  final bool use24;
  final VoidCallback onToggleReorder;
  final VoidCallback onToggleArchived;
  final ValueChanged<List<Habit>> onReorder;
  final VoidCallback onNewHabit;
  final ValueChanged<Habit> onEditHabit;
  final ValueChanged<Habit> onOpenArchived;
  final ValueChanged<Habit> onRestoreArchived;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final showArchived = archivedOpen || active.isEmpty;

    if (active.isEmpty && archived.isEmpty) {
      if (loading) return const TilesHabitsSyncSkeleton();
      return _EmptyHabitsCard(
        title: 'No habits yet',
        text: 'Add your first habit to start tracking your daily score and streaks.',
        onAdd: onNewHabit,
      );
    }

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        if (active.isEmpty) ...[
          _EmptyHabitsCard(
            key: const ValueKey('hp-all-archived'),
            title: 'All habits are archived',
            text: 'Restore one below, or start a new habit.',
            onAdd: onNewHabit,
          ),
          const SizedBox(height: 8),
        ],
        if (active.length >= 2)
          _ReorderBar(reordering: reordering, onToggle: onToggleReorder),
        if (reordering && active.length >= 2)
          HabitReorderList(habits: active, onReorder: onReorder)
        else
          for (var i = 0; i < active.length; i++) ...[
            if (i > 0) const SizedBox(height: HpSpace.m),
            _HabitRow(
              habit: active[i],
              use24: use24,
              routines: [
                for (final c in categories)
                  if (active[i].effectiveCategoryIds.contains(c.id)) c,
              ],
              onTap: () => onEditHabit(active[i]),
            ),
          ],
        if (archived.isNotEmpty) ...[
          const SizedBox(height: 10),
          HpPress(
            pressedScale: 0.98,
            minTap: 48,
            semanticLabel: 'Archived, ${archived.length}',
            toggled: showArchived,
            onTap: onToggleArchived,
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 10),
              child: Row(
                children: [
                  AnimatedRotation(
                    turns: showArchived ? 0.25 : 0.0,
                    duration: hpDuration(
                      context,
                      const Duration(milliseconds: 240),
                    ),
                    child: HpIcon(
                      HpIconName.cr,
                      size: 16,
                      strokeWidth: 2.2,
                      color: tokens.mute,
                    ),
                  ),
                  const SizedBox(width: 8),
                  Text(
                    'Archived · ${archived.length}',
                    style: HpType.body(
                      15,
                      weight: FontWeight.w700,
                      color: tokens.mute,
                    ),
                  ),
                ],
              ),
            ),
          ),
          if (showArchived) ...[
            for (var i = 0; i < archived.length; i++) ...[
              if (i > 0) const SizedBox(height: HpSpace.m),
              _ArchivedHabitRow(
                key: ValueKey('hp-archived-${archived[i].id}'),
                habit: archived[i],
                onOpen: () => onOpenArchived(archived[i]),
                onRestore: () => onRestoreArchived(archived[i]),
              ),
            ],
          ],
        ],
      ],
    );
  }
}

class _RoutinesPane extends StatelessWidget {
  const _RoutinesPane({
    super.key,
    required this.categories,
    required this.activeHabits,
    required this.doneRoutineIds,
    required this.loading,
    required this.use24,
    required this.onEditRoutine,
    required this.onNewRoutine,
  });

  final List<HabitCategory> categories;
  final List<Habit> activeHabits;
  final Set<String> doneRoutineIds;
  final bool loading;
  final bool use24;
  final ValueChanged<HabitCategory> onEditRoutine;
  final VoidCallback onNewRoutine;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    if (categories.isEmpty && loading) {
      return const TilesRoutinesSyncSkeleton();
    }
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        for (var i = 0; i < categories.length; i++) ...[
          if (i > 0) const SizedBox(height: HpSpace.m),
          _RoutineRow(
            key: ValueKey('hp-routine-row-${categories[i].id}'),
            category: categories[i],
            use24: use24,
            allDone: doneRoutineIds.contains(categories[i].id),
            habits: [
              for (final h in activeHabits)
                if (h.effectiveCategoryIds.contains(categories[i].id)) h,
            ],
            onTap: () => onEditRoutine(categories[i]),
          ),
        ],
        if (categories.isNotEmpty) const SizedBox(height: HpSpace.m),
        _DashedNewRoutineButton(onTap: onNewRoutine),
        const SizedBox(height: HpSpace.m),
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: 6),
          child: Text(
            'A routine rings once for all its habits, with its own sound '
            'and vibration. It shows on Today as a card in the carousel.',
            style: HpType.body(
              14,
              weight: FontWeight.w500,
              color: tokens.mute,
              height: 1.4,
            ),
          ),
        ),
      ],
    );
  }
}

class _EmptyHabitsCard extends StatelessWidget {
  const _EmptyHabitsCard({
    super.key,
    required this.title,
    required this.text,
    required this.onAdd,
  });

  final String title;
  final String text;
  final VoidCallback onAdd;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final radius = BorderRadius.circular(22);
    return HpFrost(
      borderRadius: radius,
      sigma: tokens.surfaceBlurSigma,
      topHighlight: tokens.hairTopHighlight,
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 26),
        decoration: BoxDecoration(
          color: tokens.card,
          borderRadius: radius,
          border: Border.all(color: tokens.hairBorder),
        ),
        child: Column(
          children: [
            Text(
              title,
              style: HpType.display(
                20,
                weight: FontWeight.w600,
                color: tokens.ink,
              ),
            ),
            const SizedBox(height: 8),
            Text(
              text,
              textAlign: TextAlign.center,
              style: HpType.body(
                14,
                weight: FontWeight.w500,
                color: tokens.mute,
                height: 1.4,
              ),
            ),
            const SizedBox(height: 16),
            HpPillButton(
              label: 'New habit',
              icon: HpIconName.plus,
              variant: HpPillVariant.reversed,
              minHeight: 44,
              padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 10),
              onTap: onAdd,
            ),
          ],
        ),
      ),
    );
  }
}

class _HabitRow extends StatelessWidget {
  const _HabitRow({
    required this.habit,
    required this.routines,
    required this.use24,
    required this.onTap,
  });

  final Habit habit;
  final List<HabitCategory> routines;
  final bool use24;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final col = hpHabitColor(habit.color, tokens.isDark);
    final remMins = hpClockToMins(habit.reminderTime);
    final metaParts = <String>[
      hpDaysText(habit.currentWeekdays),
      hpLogLabel(habit.kind),
      if (routines.isNotEmpty) routines.map((r) => r.name).join(', '),
      if (remMins != null)
        hpTimeText(remMins, use24Hour: use24).replaceAll(' ', '\u00A0'),
    ];
    final meta = metaParts.join(' · ');
    final weight = habit.weight.clamp(1, 3);
    final radius = BorderRadius.circular(20);

    return HpPress(
      key: ValueKey('hp-habit-row-${habit.id}'),
      pressedScale: 0.98,
      minTap: 48,
      semanticLabel:
          'Edit ${habit.name}. $meta. ${hpWeightLabel(weight)} importance',
      onTap: onTap,
      child: HpFrost(
        borderRadius: radius,
        sigma: tokens.surfaceBlurSigma,
        topHighlight: tokens.hairTopHighlight,
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
          decoration: BoxDecoration(
            color: tokens.card,
            borderRadius: radius,
            border: Border.all(color: tokens.hairBorder),
          ),
          child: Row(
            children: [
              Container(
                width: 42,
                height: 42,
                decoration: BoxDecoration(
                  color: col.tint,
                  borderRadius: BorderRadius.circular(14),
                ),
                alignment: Alignment.center,
                child: HpIcon(
                  hpHabitIcon(habit),
                  size: 24,
                  color: col.color,
                  active: true,
                  fillColor: col.color.withValues(alpha: 0.24),
                  accentColor: col.color,
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      habit.name,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: HpType.body(
                        16.5,
                        weight: FontWeight.w700,
                        color: tokens.ink,
                        height: 1.2,
                      ),
                    ),
                    const SizedBox(height: 3),
                    Text(
                      meta,
                      style: HpType.body(
                        14,
                        weight: FontWeight.w500,
                        color: tokens.mute,
                        height: 1.3,
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(width: 10),
              _ImportanceDots(weight: weight),
              const SizedBox(width: 8),
              HpIcon(
                HpIconName.cr,
                size: 18,
                strokeWidth: 2.0,
                color: tokens.mute,
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _ImportanceDots extends StatelessWidget {
  const _ImportanceDots({required this.weight});

  final int weight;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final w = weight.clamp(1, 3);
    return Semantics(
      label: '${hpWeightLabel(w)} importance',
      child: Row(
        key: ValueKey('hp-importance-$w'),
        mainAxisSize: MainAxisSize.min,
        children: [
          for (var i = 1; i <= 3; i++) ...[
            if (i > 1) const SizedBox(width: 4),
            Container(
              width: 7,
              height: 7,
              decoration: BoxDecoration(
                color: i <= w ? tokens.ink : tokens.line,
                shape: BoxShape.circle,
              ),
            ),
          ],
        ],
      ),
    );
  }
}

class _ArchivedHabitRow extends StatelessWidget {
  const _ArchivedHabitRow({
    super.key,
    required this.habit,
    required this.onRestore,
    required this.onOpen,
  });

  final Habit habit;
  final VoidCallback onRestore;
  final VoidCallback onOpen;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final radius = BorderRadius.circular(20);
    return HpFrost(
      borderRadius: radius,
      sigma: tokens.surfaceBlurSigma,
      topHighlight: tokens.hairTopHighlight,
      child: Container(
        padding: const EdgeInsets.fromLTRB(12, 10, 10, 10),
        decoration: BoxDecoration(
          color: tokens.card,
          borderRadius: radius,
          border: Border.all(color: tokens.line),
        ),
        child: Row(
          children: [
            Expanded(
              child: HpPress(
                key: ValueKey('hp-archived-open-${habit.id}'),
                pressedScale: 0.98,
                minTap: 48,
                semanticLabel: '${habit.name}, archived. Open its history',
                onTap: onOpen,
                child: Row(
                  children: [
                    Container(
                      width: 42,
                      height: 42,
                      decoration: BoxDecoration(
                        color: tokens.tint,
                        borderRadius: BorderRadius.circular(14),
                      ),
                      alignment: Alignment.center,
                      child: HpIcon(
                        hpHabitIcon(habit),
                        size: 22,
                        color: tokens.off,
                      ),
                    ),
                    const SizedBox(width: 12),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            habit.name,
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: HpType.body(
                              16,
                              weight: FontWeight.w700,
                              color: tokens.mute,
                            ),
                          ),
                          Text(
                            'History and streaks kept',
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
            const SizedBox(width: 10),
            HpRaisedButton(
              label: 'Restore',
              minHeight: 40,
              minTap: 48,
              semanticLabel: 'Restore ${habit.name}',
              onTap: onRestore,
            ),
          ],
        ),
      ),
    );
  }
}

class _RoutineRow extends StatelessWidget {
  const _RoutineRow({
    super.key,
    required this.category,
    required this.habits,
    required this.use24,
    required this.allDone,
    required this.onTap,
  });

  final HabitCategory category;
  final List<Habit> habits;
  final bool use24;
  final bool allDone;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final col = hpRoutineColor(category.color, tokens.isDark);
    final hasTime = category.startTime != null;
    final mask = normalizeRoutineWeekdays(category.weekdays);
    final timeSummary = _formatRoutineRangeSummary(
      category.startTime,
      category.endTime,
      use24Hour: use24,
    );
    final countText =
        '${habits.length} ${habits.length == 1 ? 'habit' : 'habits'}';
    final ringPart = !hasTime
        ? null
        : mask == 0
        ? 'Muted'
        : habits.isEmpty
        ? 'Won’t ring without habits'
        : 'rings ${_ringDaysShort(mask)}';
    final meta = [timeSummary, countText, ?ringPart].join(' · ');
    final radius = BorderRadius.circular(20);
    // Subtle shaded tint across all 4 themes when every habit due today in
    // this routine is finished, keeping WCAG AA contrast on title and meta.
    final rowBg = allDone
        ? switch (tokens.id) {
            HpThemeId.light => Color.lerp(
              Color.lerp(tokens.card, col.color, 0.12)!,
              const Color(0xFF18181B),
              0.05,
            )!,
            HpThemeId.dark => Color.lerp(
              const Color(0xFF121215),
              col.color,
              0.18,
            )!,
            HpThemeId.black => Color.lerp(
              const Color(0xFF0A0A0D),
              col.color,
              0.17,
            )!,
            HpThemeId.glass => Color.lerp(
              const Color(0x3608080E),
              col.color,
              0.19,
            )!,
          }
        : tokens.card;
    final rowBorder = allDone
        ? col.color.withValues(alpha: tokens.isDark ? 0.34 : 0.28)
        : tokens.hairBorder;
    final metaColor = allDone && !tokens.isDark
        ? const Color(0xFF3F3F46)
        : tokens.mute;

    return HpPress(
      pressedScale: 0.98,
      minTap: 48,
      semanticLabel:
          'Edit ${category.name}, $meta${allDone ? ', done today' : ''}',
      onTap: onTap,
      child: HpFrost(
        borderRadius: radius,
        sigma: tokens.surfaceBlurSigma,
        topHighlight: tokens.hairTopHighlight,
        child: Container(
          key: ValueKey('hp-routine-row-card-${category.id}'),
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
          decoration: BoxDecoration(
            color: rowBg,
            borderRadius: radius,
            border: Border.all(color: rowBorder),
          ),
          child: Row(
            children: [
              Container(
                width: 42,
                height: 42,
                decoration: BoxDecoration(
                  color: col.color,
                  borderRadius: BorderRadius.circular(14),
                ),
                alignment: Alignment.center,
                child: HpIcon(
                  hpRoutineIcon(category),
                  size: 22,
                  color: tokens.sxk,
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      category.name,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: HpType.body(
                        16.5,
                        weight: FontWeight.w700,
                        color: tokens.ink,
                        height: 1.2,
                      ),
                    ),
                    const SizedBox(height: 3),
                    Text(
                      meta,
                      key: ValueKey('hp-ring-line-${category.id}'),
                      style: HpType.body(
                        14,
                        weight: FontWeight.w500,
                        color: metaColor,
                        height: 1.3,
                      ),
                    ),
                  ],
                ),
              ),
              if (allDone) ...[
                const SizedBox(width: 8),
                ExcludeSemantics(
                  child: Container(
                    key: ValueKey('hp-routine-row-done-${category.id}'),
                    width: 22,
                    height: 22,
                    decoration: BoxDecoration(
                      color: col.color.withValues(
                        alpha: tokens.isDark ? 0.22 : 0.16,
                      ),
                      shape: BoxShape.circle,
                    ),
                    alignment: Alignment.center,
                    child: HpIcon(
                      HpIconName.check,
                      size: 12,
                      strokeWidth: 2.4,
                      color: tokens.isDark
                          ? col.color
                          : const Color(0xFF27272A),
                    ),
                  ),
                ),
              ],
              const SizedBox(width: 8),
              HpIcon(
                HpIconName.cr,
                size: 18,
                strokeWidth: 2.0,
                color: metaColor,
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _DashedNewRoutineButton extends StatelessWidget {
  const _DashedNewRoutineButton({required this.onTap});

  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return HpPress(
      pressedScale: 0.98,
      minTap: 48,
      semanticLabel: 'New routine',
      onTap: onTap,
      child: CustomPaint(
        painter: _DashedRRectPainter(
          color: tokens.line2,
          radius: 20,
          strokeWidth: 1.8,
        ),
        child: ConstrainedBox(
          constraints: const BoxConstraints(minHeight: 56),
          child: Center(
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
              child: Row(
                mainAxisSize: MainAxisSize.min,
                children: [
                  HpIcon(
                    HpIconName.plus,
                    size: 18,
                    strokeWidth: 2.2,
                    color: tokens.mute,
                  ),
                  const SizedBox(width: 8),
                  Flexible(
                    child: Text(
                      'New routine',
                      style: HpType.body(
                        15,
                        weight: FontWeight.w700,
                        color: tokens.mute,
                      ),
                    ),
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}

class _DashedRRectPainter extends CustomPainter {
  const _DashedRRectPainter({
    required this.color,
    required this.radius,
    required this.strokeWidth,
  });

  final Color color;
  final double radius;
  final double strokeWidth;

  @override
  void paint(Canvas canvas, Size size) {
    final rect = Rect.fromLTWH(
      strokeWidth / 2,
      strokeWidth / 2,
      size.width - strokeWidth,
      size.height - strokeWidth,
    );
    final path = Path()
      ..addRRect(RRect.fromRectAndRadius(rect, Radius.circular(radius)));
    final paint = Paint()
      ..color = color
      ..style = PaintingStyle.stroke
      ..strokeWidth = strokeWidth
      ..strokeCap = StrokeCap.round;

    const dash = 8.0;
    const gap = 6.0;
    for (final metric in path.computeMetrics()) {
      var dist = 0.0;
      while (dist < metric.length) {
        final next = math.min(dist + dash, metric.length);
        canvas.drawPath(metric.extractPath(dist, next), paint);
        dist = next + gap;
      }
    }
  }

  @override
  bool shouldRepaint(_DashedRRectPainter old) =>
      old.color != color ||
      old.radius != radius ||
      old.strokeWidth != strokeWidth;
}

class _ReorderBar extends StatelessWidget {
  const _ReorderBar({required this.reordering, required this.onToggle});

  final bool reordering;
  final VoidCallback onToggle;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return Padding(
      padding: const EdgeInsets.only(bottom: HpSpace.m),
      child: Row(
        children: [
          Expanded(
            child: Text(
              reordering
                  ? 'Drag a habit, or use the arrows. Today follows this order.'
                  : '',
              style: HpType.body(
                14,
                weight: FontWeight.w600,
                color: tokens.mute,
              ),
            ),
          ),
          const SizedBox(width: 10),
          if (reordering)
            HpRaisedButton(
              key: const ValueKey('hp-reorder-toggle'),
              icon: HpIconName.check,
              iconActive: true,
              label: 'Done',
              semanticLabel: 'Done reordering',
              selected: true,
              onTap: onToggle,
            )
          else
            HpSurfaceButton(
              key: const ValueKey('hp-reorder-toggle'),
              icon: HpIconName.grip,
              label: 'Reorder',
              semanticLabel: 'Reorder habits',
              selected: false,
              onTap: onToggle,
            ),
        ],
      ),
    );
  }
}

/// The active habits in Reorder mode: drag a row by its handle, or use the
/// Move up / Move down buttons. Each finished move saves the whole order
/// (`Repository.reorderHabits`, which syncs the positions).
class HabitReorderList extends StatelessWidget {
  const HabitReorderList({
    super.key,
    required this.habits,
    required this.onReorder,
  });

  final List<Habit> habits;
  final ValueChanged<List<Habit>> onReorder;

  void _move(int from, int to) {
    if (to < 0 || to >= habits.length || to == from) return;
    final next = [...habits];
    final habit = next.removeAt(from);
    next.insert(to, habit);
    onReorder(next);
  }

  Widget _moveButton(
    BuildContext context,
    String label,
    HpIconName icon,
    bool enabled,
    VoidCallback onTap,
  ) {
    final tokens = context.hp;
    return HpPress(
      pressedScale: 0.93,
      minTap: 48,
      semanticLabel: label,
      enabled: enabled,
      onTap: enabled ? onTap : null,
      child: Opacity(
        opacity: enabled ? 1 : 0.35,
        child: Container(
          width: 44,
          height: 44,
          decoration: tokens.raisedDecoration(shape: BoxShape.circle),
          alignment: Alignment.center,
          child: HpIcon(icon, size: 18, strokeWidth: 2.2, color: tokens.on2),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return ReorderableListView.builder(
      key: const ValueKey('hp-reorder-list'),
      shrinkWrap: true,
      physics: const NeverScrollableScrollPhysics(),
      buildDefaultDragHandles: false,
      itemCount: habits.length,
      proxyDecorator: (child, index, animation) => Material(
        color: Colors.transparent,
        elevation: 6,
        borderRadius: BorderRadius.circular(20),
        child: child,
      ),
      onReorderItem: _move,
      itemBuilder: (context, i) {
        final habit = habits[i];
        final col = hpHabitColor(habit.color, tokens.isDark);
        return Padding(
          key: ValueKey('hp-reorder-${habit.id}'),
          padding: EdgeInsets.only(bottom: i == habits.length - 1 ? 0 : 8),
          child: Container(
            constraints: const BoxConstraints(minHeight: 64),
            padding: const EdgeInsets.fromLTRB(4, 8, 8, 8),
            decoration: BoxDecoration(
              color: tokens.card,
              borderRadius: BorderRadius.circular(20),
              border: Border.all(color: tokens.hairBorder),
            ),
            child: Row(
              children: [
                ReorderableDragStartListener(
                  key: ValueKey('hp-reorder-handle-${habit.id}'),
                  index: i,
                  child: Semantics(
                    label: 'Drag ${habit.name}',
                    child: SizedBox(
                      width: 48,
                      height: 48,
                      child: Center(
                        child: HpIcon(
                          HpIconName.grip,
                          size: 20,
                          strokeWidth: 2.6,
                          color: tokens.mute,
                        ),
                      ),
                    ),
                  ),
                ),
                Container(
                  width: 40,
                  height: 40,
                  decoration: BoxDecoration(
                    color: col.tint,
                    borderRadius: BorderRadius.circular(13),
                  ),
                  alignment: Alignment.center,
                  child: HpIcon(
                    hpHabitIcon(habit),
                    size: 21,
                    color: col.color,
                    active: true,
                    fillColor: col.color.withValues(alpha: 0.24),
                    accentColor: col.color,
                  ),
                ),
                const SizedBox(width: 10),
                Expanded(
                  child: Text(
                    habit.name,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: HpType.body(
                      16,
                      weight: FontWeight.w700,
                      color: tokens.ink,
                    ),
                  ),
                ),
                const SizedBox(width: 6),
                _moveButton(
                  context,
                  'Move ${habit.name} up',
                  HpIconName.up,
                  i > 0,
                  () => _move(i, i - 1),
                ),
                const SizedBox(width: 6),
                _moveButton(
                  context,
                  'Move ${habit.name} down',
                  HpIconName.down,
                  i < habits.length - 1,
                  () => _move(i, i + 1),
                ),
              ],
            ),
          ),
        );
      },
    );
  }
}
