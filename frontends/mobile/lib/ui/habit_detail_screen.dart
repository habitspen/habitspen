import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/scheduler.dart';

import '../app_controller.dart';
import '../core/dates.dart';
import '../core/models.dart';
import '../data/repository.dart';
import '../data/routine.dart';
import 'habit_form_screen.dart';
import 'hp_controls.dart';
import 'hp_form_parts.dart' show HpRevealIn;
import 'hp_icons.dart';
import 'hp_slide_pager.dart';
import 'hp_theme.dart';
import 'journal_composer_sheet.dart';
import 'journal_markdown.dart';
import 'stats_view.dart';
import 'today_view.dart' show compareYearMonth, shiftYearMonth;

const _weightLabels = {1: 'Low', 2: 'Medium', 3: 'High'};

String _hpLogLabel(HabitKind kind) => switch (kind) {
  HabitKind.check => 'Check-off',
  HabitKind.percent => 'Percentage',
  HabitKind.avoid => 'Avoid',
};

class _DetailCalendarCellData {
  const _DetailCalendarCellData({
    required this.day,
    required this.dayOfMonth,
    required this.interactive,
    required this.isToday,
    required this.shade,
    required this.outlined,
    required this.semanticLabel,
  });

  final String day;
  final int dayOfMonth;
  final bool interactive;
  final bool isToday;
  final int shade;
  final bool outlined;
  final String semanticLabel;
}

/// One month of the habit-page calendar: its name, sub-line, blank days
/// before the 1st (Monday-first) and its days.
class _DetailCalendarMonth {
  const _DetailCalendarMonth({
    required this.name,
    required this.subtitle,
    required this.lead,
    required this.cells,
  });

  final String name;
  final String subtitle;
  final int lead;
  final List<_DetailCalendarCellData> cells;
}

/// A habit's own page in the 4-theme Habits Pen design:
/// contextual Back pill, reversed Edit pill, tinted icon badge + Outfit title
/// with orange stop, metadata & routine chips, Archived banner + Restore,
/// 2×2 count-up tiles, swipeable month calendar with inline `_DayNoteEditor`,
/// 7/30/90 completion bars, Notes list, and linked Journal entries.
class HabitDetailScreen extends StatefulWidget {
  const HabitDetailScreen({
    super.key,
    required this.habitId,
    this.fromLabel = 'Tiles',
  });

  /// Counts synchronous `buildHabitMonthGrid` computations for adjacent-month
  /// memoization and pre-warming tests.
  @visibleForTesting
  static int debugMonthGridComputes = 0;

  final String habitId;

  /// Label shown in the Back pill ("Stats", "Tiles", or "Today").
  final String fromLabel;

  @override
  State<HabitDetailScreen> createState() => _HabitDetailScreenState();
}

class _HabitDetailScreenState extends State<HabitDetailScreen>
    with SingleTickerProviderStateMixin {
  late ({int year, int month}) _viewedMonth;
  bool _followingCurrentMonth = true;
  late String _lastToday;
  String? _pickedDay;
  final _calendarKey = GlobalKey();
  late final AppLifecycleListener _lifecycle;

  Animation<double>? _routeAnim;
  bool _entered = false;
  late final AnimationController _revealCtrl = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 220),
    value: 1.0,
  );
  late final CurvedAnimation _revealAnim = CurvedAnimation(
    parent: _revealCtrl,
    curve: Curves.easeOutCubic,
  );

  // Memoized per (repo.revision, habitId, today)
  (int, String, String)? _dataKey;
  Map<String, Entry> _entries = const {};
  List<Entry> _notes = const [];
  List<JournalEntry> _linkedJournal = const [];
  String _earliestDay = '';

  // Memoized month grids & calendar view-models per (repo.revision, habitId, today)
  final Map<HpYearMonth, HabitMonthGrid> _monthGridCache = {};
  final Map<HpYearMonth, _DetailCalendarMonth> _calendarMonthCache = {};
  Timer? _monthWarmTimer;
  (int, String, String, int, int)? _warmedAdjacentMonth;

  @override
  void initState() {
    super.initState();
    _lastToday = todayString();
    final p = splitDay(_lastToday);
    _viewedMonth = (year: p.year, month: p.month);
    _lifecycle = AppLifecycleListener(
      onResume: () {
        if (!mounted) return;
        setState(() {
          _reconcileToday(todayString());
        });
      },
    );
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
      // On Flutter 3.47+, a newly pushed MaterialPageRoute's ProxyAnimation
      // still wraps kAlwaysCompleteAnimation during buildPage until
      // buildTransitions attaches the transition controller later in the same
      // frame. Defer pushed routes unconditionally on Frame 0 and confirm via
      // a post-frame check so zero-duration routes never stall.
      final immediate =
          route == null || route.isFirst || anim == null || hpNoMotion(context);
      if (immediate) {
        _entered = true;
        _revealCtrl.value = 1.0;
      } else {
        _entered = false;
        _revealCtrl.value = 0.0;
        anim.addListener(_onRouteTick);
        anim.addStatusListener(_onRouteStatus);
        WidgetsBinding.instance.addPostFrameCallback((_) {
          if (!mounted || _entered) return;
          final current = _routeAnim;
          if (current == null || current.isCompleted || current.value >= 0.72) {
            _markEntered();
          }
        });
      }
    } else if (!_entered && hpNoMotion(context)) {
      _entered = true;
      _revealCtrl.value = 1.0;
    }
  }

  void _onRouteTick() {
    if (!_entered && mounted && (_routeAnim?.value ?? 1.0) >= 0.72) {
      _markEntered();
    }
  }

  void _onRouteStatus(AnimationStatus status) {
    if (status == AnimationStatus.completed && !_entered && mounted) {
      _markEntered();
    }
  }

  void _markEntered() {
    if (_entered || !mounted) return;
    _routeAnim?.removeListener(_onRouteTick);
    _routeAnim?.removeStatusListener(_onRouteStatus);
    setState(() => _entered = true);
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
    _monthWarmTimer?.cancel();
    _routeAnim?.removeListener(_onRouteTick);
    _routeAnim?.removeStatusListener(_onRouteStatus);
    _revealAnim.dispose();
    _revealCtrl.dispose();
    _lifecycle.dispose();
    super.dispose();
  }

  HabitMonthGrid _monthGridFor(
    Habit habit,
    Map<String, Entry> entries,
    String today,
    String earliestDay,
    HpYearMonth month,
  ) {
    final cached = _monthGridCache[month];
    if (cached != null) return cached;
    if (_monthGridCache.length >= 16) {
      _monthGridCache.clear();
      _calendarMonthCache.clear();
    }
    HabitDetailScreen.debugMonthGridComputes++;
    final built = buildHabitMonthGrid(
      habit,
      entries,
      month.year,
      month.month,
      today,
      earliestDay,
    );
    _monthGridCache[month] = built;
    return built;
  }

  _DetailCalendarMonth _calendarMonthFor(
    Habit habit,
    Map<String, Entry> entries,
    String today,
    String earliestDay,
    HpYearMonth month,
  ) {
    final cached = _calendarMonthCache[month];
    if (cached != null) return cached;
    final grid = _monthGridFor(habit, entries, today, earliestDay, month);
    final isPercent = habit.kind == HabitKind.percent;
    final built = _DetailCalendarMonth(
      name: grid.name,
      subtitle: grid.dueDays == 0
          ? 'No due days yet'
          : '${grid.doneDays} of ${grid.dueDays} due day${grid.dueDays == 1 ? '' : 's'} ${isPercent ? 'with progress' : 'done'}',
      lead: grid.lead,
      cells: [
        for (final cell in grid.cells)
          _DetailCalendarCellData(
            day: cell.day,
            dayOfMonth: cell.dayOfMonth,
            interactive:
                cell.status != HabitDayStatus.before &&
                cell.status != HabitDayStatus.future,
            isToday: cell.isToday,
            shade: cell.shade,
            outlined: cell.shade < 0,
            semanticLabel:
                '${longDateLabel(cell.day, today)}'
                '${cell.isToday ? ' (today)' : ''}: '
                '${habitDayStatusText(cell).toLowerCase()}'
                '${cell.note.isNotEmpty ? ', note: ${cell.note}' : ''}',
          ),
      ],
    );
    _calendarMonthCache[month] = built;
    return built;
  }

  /// Pre-warms previous and next month calendar data when idle so Drag Frame 1
  /// of swiping the habit calendar hits memory cache.
  void _warmAdjacentMonths(
    Repository repo,
    Habit habit,
    Map<String, Entry> entries,
    String today,
    String earliestDay,
    HpYearMonth shownMonth,
    HpYearMonth firstMonth,
    HpYearMonth lastMonth,
  ) {
    final key = (
      repo.revision,
      habit.id,
      today,
      shownMonth.year,
      shownMonth.month,
    );
    if (_warmedAdjacentMonth == key) return;
    _warmedAdjacentMonth = key;
    _monthWarmTimer?.cancel();
    void warm(int attempts) {
      _monthWarmTimer = Timer(
        Duration(milliseconds: attempts == 0 ? 48 : 64),
        () {
          _monthWarmTimer = null;
          if (!mounted || repo.revision != key.$1) return;
          if (SchedulerBinding.instance.transientCallbackCount != 0) {
            if (attempts < 16) warm(attempts + 1);
            return;
          }
          final prev = shiftYearMonth(shownMonth.year, shownMonth.month, -1);
          if (compareYearMonth(prev, firstMonth) >= 0) {
            _calendarMonthFor(habit, entries, today, earliestDay, prev);
          }
          final next = shiftYearMonth(shownMonth.year, shownMonth.month, 1);
          if (compareYearMonth(next, lastMonth) <= 0) {
            _calendarMonthFor(habit, entries, today, earliestDay, next);
          }
        },
      );
    }

    warm(0);
  }

  /// Picks [day] on this page's calendar (its month) and brings the calendar
  /// into view: a note opens its day here, not on Today.
  void _showDay(String day) {
    final parts = splitDay(day);
    final todayParts = splitDay(todayString());
    setState(() {
      _viewedMonth = (year: parts.year, month: parts.month);
      _followingCurrentMonth =
          parts.year == todayParts.year && parts.month == todayParts.month;
      _pickedDay = day;
    });
    WidgetsBinding.instance.addPostFrameCallback((_) {
      final target = _calendarKey.currentContext;
      if (target == null || !mounted) return;
      Scrollable.ensureVisible(
        target,
        duration: hpDuration(context, const Duration(milliseconds: 360)),
        curve: HpCurves.easeOut,
      );
    });
  }

  void _reconcileToday(String today) {
    if (today == _lastToday) return;
    _lastToday = today;
    if (_followingCurrentMonth) {
      final tp = splitDay(today);
      if (_viewedMonth.year != tp.year || _viewedMonth.month != tp.month) {
        _viewedMonth = (year: tp.year, month: tp.month);
        _pickedDay = null;
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final repo = AppScope.stableOf(context).repository;
    final bottomPad = MediaQuery.paddingOf(context).bottom;

    return HpSurface(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        body: SafeArea(
          bottom: false,
          child: ListenableBuilder(
            listenable: repo,
            builder: (context, _) {
              final habit = repo.habits
                  .where((h) => h.id == widget.habitId)
                  .firstOrNull;

              final backButton = Tooltip(
                message: 'Back',
                child: HpSurfaceButton(
                  icon: HpIconName.cl,
                  label: widget.fromLabel,
                  minHeight: 44,
                  semanticLabel: 'Back to ${widget.fromLabel.toLowerCase()}',
                  onTap: () => Navigator.of(context).maybePop(),
                ),
              );

              if (habit == null) {
                return ListView(
                  padding: EdgeInsets.fromLTRB(18, 16, 18, 32 + bottomPad),
                  children: [
                    Align(alignment: Alignment.centerLeft, child: backButton),
                    const SizedBox(height: 24),
                    HpFrost(
                      borderRadius: BorderRadius.circular(28),
                      sigma: tokens.surfaceBlurSigma,
                      topHighlight: tokens.hairTopHighlight,
                      child: Container(
                        padding: const EdgeInsets.symmetric(
                          horizontal: 24,
                          vertical: 32,
                        ),
                        decoration: BoxDecoration(
                          color: tokens.card,
                          borderRadius: BorderRadius.circular(28),
                          border: Border.all(color: tokens.hairBorder),
                        ),
                        child: Column(
                          children: [
                            Text(
                              'This habit was deleted',
                              textAlign: TextAlign.center,
                              style: HpType.display(
                                22,
                                weight: FontWeight.w600,
                                color: tokens.ink,
                              ),
                            ),
                            const SizedBox(height: 16),
                            HpPillButton(
                              label: 'Back',
                              variant: HpPillVariant.reversed,
                              minHeight: 44,
                              padding: const EdgeInsets.symmetric(
                                horizontal: 20,
                                vertical: 10,
                              ),
                              semanticLabel: 'Go back',
                              onTap: () => Navigator.of(context).maybePop(),
                            ),
                          ],
                        ),
                      ),
                    ),
                  ],
                );
              }

              final today = todayString();
              final palette = hpHabitColor(habit.color, tokens.isDark);
              final stats = repo.habitStats(today)[habit.id];
              final isPercent = habit.kind == HabitKind.percent;

              _reconcileToday(today);
              final todayParts = splitDay(today);

              final categories = inDayOrder(repo.categories);
              final routineIds = habit.effectiveCategoryIds;
              final routines = [
                for (final c in categories)
                  if (routineIds.contains(c.id)) c,
              ];

              final use24 = MediaQuery.alwaysUse24HourFormatOf(context);
              final remMins = hpClockToMins(habit.reminderTime);
              final metaParts = <String>[
                hpDaysText(habit.currentWeekdays),
                _hpLogLabel(habit.kind),
                '${_weightLabels[habit.weight] ?? 'Medium'} importance',
                if (remMins != null)
                  'Reminder ${hpTimeText(remMins, use24Hour: use24)}',
                'Since ${throughDate(habit.startDate)}',
              ];

              // Defer heavy history scans, 6-row calendar grid builds, and
              // below-the-fold cards until the route slide-in finishes so
              // Frame 1 stays limited to the header + 2×2 stat tiles.
              final showBelowFold = _entered;
              Map<String, Entry> entries = const {};
              List<Entry> notes = const [];
              List<JournalEntry> linkedJournal = const [];
              HpYearMonth? shownMonth;
              HpYearMonth? firstMonth;
              HpYearMonth? lastMonth;
              HabitMonthCell? pickedCell;
              String? effectivePickedDay;
              _DetailCalendarMonth Function(HpYearMonth)? monthData;

              if (showBelowFold) {
                final dataKey = (repo.revision, habit.id, today);
                if (_dataKey != dataKey) {
                  _dataKey = dataKey;
                  _entries = repo.entriesFor(habit.id);
                  _notes =
                      _entries.values
                          .where((e) => e.note.trim().isNotEmpty)
                          .toList()
                        ..sort((a, b) => b.day.compareTo(a.day));
                  _linkedJournal = repo.journalEntriesForHabit(habit.id);
                  _earliestDay = earliestHabitDay(habit, _entries, today);
                  _monthGridCache.clear();
                  _calendarMonthCache.clear();
                  _warmedAdjacentMonth = null;
                }
                entries = _entries;
                notes = _notes;
                linkedJournal = _linkedJournal;

                final earliestDay = _earliestDay;
                final earliestParts = splitDay(earliestDay);
                final activeMonth = _followingCurrentMonth
                    ? (year: todayParts.year, month: todayParts.month)
                    : _viewedMonth;
                if (monthsBetween(
                      earliestParts.year,
                      earliestParts.month,
                      activeMonth.year,
                      activeMonth.month,
                    ) <
                    0) {
                  shownMonth = (
                    year: earliestParts.year,
                    month: earliestParts.month,
                  );
                } else if (monthsBetween(
                      activeMonth.year,
                      activeMonth.month,
                      todayParts.year,
                      todayParts.month,
                    ) <
                    0) {
                  shownMonth = (year: todayParts.year, month: todayParts.month);
                } else {
                  shownMonth = activeMonth;
                }
                final monthGrid = _monthGridFor(
                  habit,
                  entries,
                  today,
                  earliestDay,
                  shownMonth,
                );
                firstMonth = (
                  year: earliestParts.year,
                  month: earliestParts.month,
                );
                lastMonth = (year: todayParts.year, month: todayParts.month);
                _warmAdjacentMonths(
                  repo,
                  habit,
                  entries,
                  today,
                  earliestDay,
                  shownMonth,
                  firstMonth,
                  lastMonth,
                );

                if (_pickedDay != null) {
                  for (final c in monthGrid.cells) {
                    if (c.day == _pickedDay &&
                        c.status != HabitDayStatus.before &&
                        c.status != HabitDayStatus.future) {
                      pickedCell = c;
                      break;
                    }
                  }
                }
                effectivePickedDay = pickedCell?.day;

                // Any month the calendar can slide to (memoized per revision,
                // habit, today, year, month; neighbours pre-warmed when idle).
                monthData = (HpYearMonth m) =>
                    _calendarMonthFor(habit, entries, today, earliestDay, m);
              }

              final currentStreak = stats?.currentStreak ?? 0;
              final bestStreak = stats?.bestStreak ?? 0;
              final metric30 = (isPercent ? stats?.average30 : stats?.rate30)
                  ?.round();
              final totalDone = stats?.totalDone ?? 0;
              final textScale = MediaQuery.textScalerOf(context).scale(14) / 14;
              final minStatTileHeight = (144.0 * textScale).ceilToDouble();

              final sections = <WidgetBuilder>[
                // Top bar: Back pill + Edit pill
                (_) => Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    Flexible(child: backButton),
                    const SizedBox(width: 12),
                    HpPillButton(
                      label: 'Edit',
                      icon: HpIconName.pen,
                      variant: HpPillVariant.reversed,
                      minHeight: 44,
                      padding: const EdgeInsets.symmetric(
                        horizontal: 18,
                        vertical: 10,
                      ),
                      semanticLabel: 'Edit',
                      onTap: () async {
                        final result = await editHabitSheet(
                          context,
                          habit: habit,
                        );
                        if (result == 'deleted' && context.mounted) {
                          Navigator.of(context).pop();
                        }
                      },
                    ),
                  ],
                ),
                (_) => const SizedBox(height: 18),
                // Icon badge + Habit title with orange full stop
                (_) => Row(
                  crossAxisAlignment: CrossAxisAlignment.center,
                  children: [
                    Container(
                      width: 56,
                      height: 56,
                      decoration: BoxDecoration(
                        color: palette.tint,
                        borderRadius: BorderRadius.circular(18),
                      ),
                      alignment: Alignment.center,
                      child: HpIcon(
                        hpHabitIcon(habit),
                        size: 28,
                        color: palette.color,
                        active: true,
                        fillColor: palette.color.withValues(alpha: 0.24),
                        accentColor: palette.color,
                      ),
                    ),
                    const SizedBox(width: 14),
                    Expanded(
                      child: HpPageTitle(
                        habit.name,
                        fontSize: 36,
                        letterSpacing: -1.1,
                      ),
                    ),
                  ],
                ),
                if (habit.description.isNotEmpty) ...[
                  (_) => const SizedBox(height: 10),
                  (_) => Text(
                    habit.description,
                    style: HpType.body(
                      16,
                      weight: FontWeight.w500,
                      color: tokens.mute,
                      height: 1.45,
                    ),
                  ),
                ],
                (_) => const SizedBox(height: 10),
                (_) => Text(
                  metaParts.join(' · '),
                  style: HpType.body(
                    15,
                    weight: FontWeight.w600,
                    color: tokens.mute,
                    height: 1.4,
                  ),
                ),
                if (routines.isNotEmpty) ...[
                  (_) => const SizedBox(height: 10),
                  (_) => Wrap(
                    spacing: 8,
                    runSpacing: 8,
                    children: [
                      for (final r in routines)
                        Container(
                          constraints: const BoxConstraints(minHeight: 32),
                          padding: const EdgeInsets.symmetric(
                            horizontal: 12,
                            vertical: 6,
                          ),
                          decoration: BoxDecoration(
                            color: tokens.card,
                            borderRadius: BorderRadius.circular(16),
                            border: Border.all(color: tokens.hairBorder),
                          ),
                          child: Row(
                            mainAxisSize: MainAxisSize.min,
                            children: [
                              Container(
                                width: 7,
                                height: 7,
                                decoration: BoxDecoration(
                                  color: hpRoutineColor(
                                    r.color,
                                    tokens.isDark,
                                  ).color,
                                  shape: BoxShape.circle,
                                ),
                              ),
                              const SizedBox(width: 7),
                              Flexible(
                                child: Text(
                                  r.name,
                                  maxLines: 1,
                                  overflow: TextOverflow.ellipsis,
                                  style: HpType.body(
                                    14,
                                    weight: FontWeight.w600,
                                    color: tokens.ink,
                                  ),
                                ),
                              ),
                            ],
                          ),
                        ),
                    ],
                  ),
                ],
                if (habit.archived) ...[
                  (_) => const SizedBox(height: 14),
                  (_) => HpFrost(
                    borderRadius: BorderRadius.circular(22),
                    sigma: tokens.surfaceBlurSigma,
                    topHighlight: tokens.hairTopHighlight,
                    child: Container(
                      padding: const EdgeInsets.fromLTRB(16, 12, 12, 12),
                      decoration: BoxDecoration(
                        color: tokens.card,
                        borderRadius: BorderRadius.circular(22),
                        border: Border.all(color: tokens.hairBorder),
                      ),
                      child: Row(
                        children: [
                          HpIcon(
                            HpIconName.archive,
                            size: 20,
                            color: tokens.mute,
                          ),
                          const SizedBox(width: 12),
                          Expanded(
                            child: Text(
                              'Archived on ${throughDate(habit.archivedOn!)}. Its history still counts.',
                              style: HpType.body(
                                14,
                                weight: FontWeight.w600,
                                color: tokens.ink,
                                height: 1.35,
                              ),
                            ),
                          ),
                          const SizedBox(width: 10),
                          HpRaisedButton(
                            label: 'Restore',
                            minHeight: 40,
                            minTap: 48,
                            semanticLabel: 'Restore ${habit.name}',
                            onTap: () {
                              try {
                                repo.restoreHabit(habit);
                                showHpToast(context, '${habit.name} restored');
                              } on QuotaReached catch (e) {
                                showHpToast(context, e.message);
                              }
                            },
                          ),
                        ],
                      ),
                    ),
                  ),
                ],
                (_) => const SizedBox(height: HpSpace.xl),
                // 2×2 Count-up summary tiles (single-pass equal minHeight rows,
                // no two-pass IntrinsicHeight).
                (_) => Row(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Expanded(
                      child: _DetailStatTile(
                        label: 'Current streak',
                        value: currentStreak > 0 ? currentStreak : null,
                        unit: currentStreak > 0
                            ? (currentStreak == 1 ? ' day' : ' days')
                            : '',
                        subtitle: currentStreak > 0
                            ? 'Running now'
                            : 'No streak running',
                        semanticLabel:
                            'Current streak: ${currentStreak > 0 ? '$currentStreak days' : 'none'}',
                        reversed: true,
                        showFlame: true,
                        flameLit: currentStreak > 0,
                        animate: _entered,
                        minHeight: minStatTileHeight,
                      ),
                    ),
                    const SizedBox(width: HpSpace.m),
                    Expanded(
                      child: _DetailStatTile(
                        label: 'Best streak',
                        value: bestStreak > 0 ? bestStreak : null,
                        unit: bestStreak > 0
                            ? (bestStreak == 1 ? ' day' : ' days')
                            : '',
                        subtitle: 'All-time best',
                        semanticLabel:
                            'Best streak: ${bestStreak > 0 ? '$bestStreak days' : 'none'}',
                        showFlame: true,
                        flameLit: bestStreak > 0,
                        animate: _entered,
                        minHeight: minStatTileHeight,
                      ),
                    ),
                  ],
                ),
                (_) => const SizedBox(height: HpSpace.m),
                (_) => Row(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Expanded(
                      child: _DetailStatTile(
                        label: isPercent
                            ? '30-day average'
                            : '30-day completion',
                        value: metric30,
                        unit: metric30 == null ? '' : '%',
                        subtitle: metric30 == null
                            ? 'Not due in 30 days'
                            : isPercent
                            ? 'Average on due days'
                            : 'Share of due days',
                        semanticLabel:
                            '${isPercent ? '30-day average' : '30-day completion'}: ${metric30 == null ? 'not due' : '$metric30%'}',
                        animate: _entered,
                        minHeight: minStatTileHeight,
                      ),
                    ),
                    const SizedBox(width: HpSpace.m),
                    Expanded(
                      child: _DetailStatTile(
                        label: isPercent
                            ? 'Days with progress'
                            : 'Days completed',
                        value: totalDone,
                        unit: totalDone == 1 ? ' day' : ' days',
                        subtitle: 'Logged all time',
                        semanticLabel:
                            '${isPercent ? 'Days with progress' : 'Days completed'}: $totalDone',
                        animate: _entered,
                        minHeight: minStatTileHeight,
                      ),
                    ),
                  ],
                ),
                (_) => const SizedBox(height: HpSpace.xl),
              ];
              final deferredStart = sections.length;
              if (!showBelowFold) {
                sections.addAll([
                  // Transparent spacers during the push slide; real cards
                  // glide in with HpRevealIn once the slide settles.
                  (_) => const _DeferredDetailPlaceholder(
                    key: ValueKey('hp-habit-detail-deferred'),
                    height: 360,
                    radius: 28,
                  ),
                  (_) => const SizedBox(height: HpSpace.l),
                  (_) =>
                      const _DeferredDetailPlaceholder(height: 170, radius: 24),
                ]);
              } else {
                sections.addAll([
                  // Month calendar
                  (_) => _DetailMonthCalendarCard(
                    key: _calendarKey,
                    month: shownMonth!,
                    first: firstMonth!,
                    last: lastMonth!,
                    monthData: monthData!,
                    onMonthChanged: (next) => setState(() {
                      _viewedMonth = next;
                      _followingCurrentMonth =
                          next.year == todayParts.year &&
                          next.month == todayParts.month;
                      _pickedDay = null;
                    }),
                    pickedDay: effectivePickedDay,
                    onPick: (day) => setState(
                      () => _pickedDay = _pickedDay == day ? null : day,
                    ),
                    binaryLegend: !isPercent,
                    pickedFooter: pickedCell == null
                        ? null
                        : _HabitPickedFooter(
                            cell: pickedCell,
                            today: today,
                            entry: entries[pickedCell.day],
                            onOpenDay: () =>
                                Navigator.of(context).pop(pickedCell!.day),
                            onSaveNote: (note) {
                              final entry = entries[pickedCell!.day];
                              if (entry == null) return;
                              repo.logEntry(
                                habit,
                                pickedCell.day,
                                entry.value,
                                note: note,
                              );
                              showHpToast(
                                context,
                                note.isEmpty ? 'Note removed' : 'Note saved',
                              );
                            },
                          ),
                  ),
                  (_) => const SizedBox(height: HpSpace.l),
                  // Completion / average progress 7 / 30 / 90 bars
                  (_) => _HabitCompletionCard(
                    isPercent: isPercent,
                    stats: stats,
                    color: palette.color,
                  ),
                  (_) => const SizedBox(height: HpSpace.l),
                  // Notes: a tap picks that day on the calendar above
                  (_) => _HabitNotesCard(
                    notes: notes,
                    today: today,
                    accent: palette.color,
                    pickedDay: effectivePickedDay,
                    onPick: _showDay,
                  ),
                  (_) => const SizedBox(height: HpSpace.l),
                  // Dedicated Journal entries card (separate from check-in Notes)
                  (_) => _HabitJournalCard(
                    habit: habit,
                    entries: linkedJournal,
                    today: today,
                    accent: palette.color,
                  ),
                ]);
              }

              return ListView.builder(
                padding: EdgeInsets.fromLTRB(18, 16, 18, 40 + bottomPad),
                itemCount: sections.length,
                itemBuilder: (context, index) {
                  final child = sections[index](context);
                  if (showBelowFold &&
                      index >= deferredStart &&
                      !_revealCtrl.isCompleted) {
                    return HpRevealIn(animation: _revealAnim, child: child);
                  }
                  return child;
                },
              );
            },
          ),
        ),
      ),
    );
  }
}

class _DeferredDetailPlaceholder extends StatelessWidget {
  const _DeferredDetailPlaceholder({
    super.key,
    required this.height,
    required this.radius,
  });

  final double height;
  final double radius;

  @override
  Widget build(BuildContext context) => SizedBox(height: height);
}

class _DetailStatTile extends StatelessWidget {
  const _DetailStatTile({
    required this.label,
    required this.value,
    required this.unit,
    required this.subtitle,
    required this.semanticLabel,
    this.reversed = false,
    this.showFlame = false,
    this.flameLit = false,
    this.animate = true,
    this.minHeight,
  });

  final String label;
  final int? value;
  final String unit;
  final String subtitle;
  final String semanticLabel;
  final bool reversed;
  final bool showFlame;
  final bool flameLit;
  final bool animate;
  final double? minHeight;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final radius = BorderRadius.circular(22);
    final bg = reversed ? tokens.rev : tokens.card;
    final fg = reversed ? tokens.revi : tokens.ink;
    final subColor = reversed
        ? tokens.revi.withValues(alpha: 0.72)
        : tokens.mute;
    final border = reversed
        ? (tokens.isGlass ? tokens.raiseBorder : Colors.transparent)
        : tokens.hairBorder;

    return Semantics(
      label: semanticLabel,
      excludeSemantics: true,
      child: HpFrost(
        borderRadius: radius,
        sigma: tokens.surfaceBlurSigma,
        topHighlight: reversed
            ? (tokens.isGlass ? tokens.raiseTopHighlight : null)
            : tokens.hairTopHighlight,
        child: ConstrainedBox(
          constraints: BoxConstraints(minHeight: minHeight ?? 0),
          child: Container(
            padding: const EdgeInsets.all(16),
            decoration: BoxDecoration(
              color: bg,
              borderRadius: radius,
              border: border == Colors.transparent
                  ? null
                  : Border.all(color: border),
            ),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Flexible(
                      child: Text(
                        label,
                        style: HpType.body(
                          14,
                          weight: FontWeight.w600,
                          color: subColor,
                          height: 1.25,
                        ),
                      ),
                    ),
                    if (showFlame) ...[
                      const SizedBox(width: 6),
                      HpIcon(
                        HpIconName.flame,
                        size: 18,
                        color: flameLit
                            ? tokens.acc
                            : subColor.withValues(alpha: subColor.a * 0.4),
                        active: flameLit,
                        fillColor: flameLit
                            ? tokens.acc.withValues(alpha: 0.28)
                            : null,
                        accentColor: flameLit ? tokens.acc : null,
                      ),
                    ],
                  ],
                ),
                const SizedBox(height: 10),
                if (value == null)
                  Text(
                    '—',
                    style: HpType.display(
                      34,
                      weight: FontWeight.w600,
                      color: fg,
                      letterSpacing: -0.8,
                      height: 1.05,
                    ),
                  )
                else
                  TweenAnimationBuilder<double>(
                    tween: Tween(
                      begin: 0,
                      end: animate ? value!.toDouble() : 0.0,
                    ),
                    duration: hpDuration(
                      context,
                      const Duration(milliseconds: 700),
                    ),
                    curve: Curves.easeOutCubic,
                    builder: (context, current, _) => Text.rich(
                      TextSpan(
                        text: '${current.round()}',
                        style: HpType.display(
                          34,
                          weight: FontWeight.w600,
                          color: fg,
                          letterSpacing: -0.8,
                          height: 1.05,
                        ),
                        children: [
                          if (unit.isNotEmpty)
                            TextSpan(
                              text: unit,
                              style: HpType.display(
                                18,
                                weight: FontWeight.w600,
                                color: tokens.acc,
                                letterSpacing: -0.2,
                              ),
                            ),
                        ],
                      ),
                    ),
                  ),
                const SizedBox(height: 6),
                Text(
                  subtitle,
                  style: HpType.body(
                    14,
                    weight: FontWeight.w500,
                    color: subColor,
                    height: 1.25,
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _DetailMonthCalendarCard extends StatefulWidget {
  const _DetailMonthCalendarCard({
    super.key,
    required this.month,
    required this.first,
    required this.last,
    required this.monthData,
    required this.onMonthChanged,
    required this.pickedDay,
    required this.onPick,
    required this.binaryLegend,
    this.pickedFooter,
  });

  /// The month shown, and the first and last months it can reach.
  final HpYearMonth month;
  final HpYearMonth first;
  final HpYearMonth last;
  final _DetailCalendarMonth Function(HpYearMonth month) monthData;

  /// An arrow was tapped, or a swipe came to rest on another month.
  final ValueChanged<HpYearMonth> onMonthChanged;
  final String? pickedDay;
  final ValueChanged<String> onPick;
  final bool binaryLegend;
  final Widget? pickedFooter;

  @override
  State<_DetailMonthCalendarCard> createState() =>
      _DetailMonthCalendarCardState();
}

class _DetailMonthCalendarCardState extends State<_DetailMonthCalendarCard> {
  final _slide = HpSlideController<HpYearMonth>();

  /// Months worked out for this build (the label and the days share them).
  final Map<HpYearMonth, _DetailCalendarMonth> _months = {};

  @override
  void didUpdateWidget(covariant _DetailMonthCalendarCard old) {
    super.didUpdateWidget(old);
    _months.clear();
  }

  @override
  void dispose() {
    _slide.dispose();
    super.dispose();
  }

  _DetailCalendarMonth _data(HpYearMonth m) =>
      _months.putIfAbsent(m, () => widget.monthData(m));

  HpYearMonth? _prev(HpYearMonth m) {
    final p = shiftYearMonth(m.year, m.month, -1);
    return compareYearMonth(p, widget.first) < 0 ? null : p;
  }

  HpYearMonth? _next(HpYearMonth m) {
    final n = shiftYearMonth(m.year, m.month, 1);
    return compareYearMonth(n, widget.last) > 0 ? null : n;
  }

  // Each day also takes taps in half the 6 dp gap around it, so a tap
  // between two days opens the nearer one (owner, 15 Dec 2026).
  Widget _buildGrid(BuildContext context, _DetailCalendarMonth data) {
    final tokens = context.hp;
    final slots = <Widget>[
      for (var i = 0; i < data.lead; i++) const SizedBox.shrink(),
      for (final cell in data.cells) _buildCell(context, tokens, cell),
    ];
    final rows = <Widget>[];
    for (var row = 0; row < 6; row++) {
      final i = row * 7;
      if (row > 0) rows.add(const SizedBox(height: 6));
      rows.add(
        HpHitSlop(
          slop: const EdgeInsets.symmetric(vertical: 3),
          child: Row(
            children: [
              for (var c = 0; c < 7; c++) ...[
                if (c > 0) const SizedBox(width: 6),
                Expanded(
                  child: HpHitSlop(
                    slop: const EdgeInsets.all(3),
                    child: AspectRatio(
                      aspectRatio: 1,
                      child: i + c < slots.length
                          ? slots[i + c]
                          : const SizedBox.shrink(),
                    ),
                  ),
                ),
              ],
            ],
          ),
        ),
      );
    }
    return Column(mainAxisSize: MainAxisSize.min, children: rows);
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final radius = BorderRadius.circular(28);
    final prev = _prev(widget.month);
    final next = _next(widget.month);

    return HpFrost(
      borderRadius: radius,
      sigma: tokens.surfaceBlurSigma,
      topHighlight: tokens.hairTopHighlight,
      child: Container(
        padding: const EdgeInsets.all(18),
        decoration: BoxDecoration(
          color: tokens.card,
          borderRadius: radius,
          border: Border.all(color: tokens.hairBorder),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Row(
              children: [
                Expanded(
                  child: HpSlideLabel<HpYearMonth>(
                    controller: _slide,
                    fallback: widget.month,
                    alignment: Alignment.centerLeft,
                    builder: (context, m) {
                      final data = _data(m);
                      return Column(
                        mainAxisSize: MainAxisSize.min,
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            data.name,
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: HpType.display(
                              20,
                              weight: FontWeight.w600,
                              color: tokens.ink,
                              letterSpacing: -0.3,
                            ),
                          ),
                          const SizedBox(height: 2),
                          Text(
                            data.subtitle,
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: HpType.body(
                              14,
                              weight: FontWeight.w500,
                              color: tokens.mute,
                            ),
                          ),
                        ],
                      );
                    },
                  ),
                ),
                const SizedBox(width: 8),
                HpCircleButton(
                  icon: HpIconName.cl,
                  size: 40,
                  raised: true,
                  nudge: HpCircleNudge.left,
                  enabled: prev != null,
                  semanticLabel: 'Previous month',
                  onTap: prev == null
                      ? null
                      : () => widget.onMonthChanged(prev),
                ),
                const SizedBox(width: 6),
                HpCircleButton(
                  icon: HpIconName.cr,
                  size: 40,
                  raised: true,
                  nudge: HpCircleNudge.right,
                  enabled: next != null,
                  semanticLabel: 'Next month',
                  onTap: next == null
                      ? null
                      : () => widget.onMonthChanged(next),
                ),
              ],
            ),
            const SizedBox(height: 14),
            Row(
              children: [
                for (final d in hpDayShort)
                  Expanded(
                    child: Center(
                      child: Text(
                        d,
                        style: HpType.body(
                          14,
                          weight: FontWeight.w700,
                          color: tokens.mute,
                        ),
                      ),
                    ),
                  ),
              ],
            ),
            const SizedBox(height: 8),
            // The days, sliding with the finger.
            HpSlidePager<HpYearMonth>(
              controller: _slide,
              current: widget.month,
              prev: _prev,
              next: _next,
              compare: compareYearMonth,
              onSettled: widget.onMonthChanged,
              pageGap: hpMonthPageGap,
              pageBuilder: (context, m) => _buildGrid(context, _data(m)),
            ),
            const SizedBox(height: 14),
            _buildLegend(tokens),
            if (widget.pickedFooter != null) ...[
              const SizedBox(height: 14),
              Divider(height: 1, color: tokens.line),
              const SizedBox(height: 14),
              widget.pickedFooter!,
            ],
          ],
        ),
      ),
    );
  }

  Widget _buildCell(
    BuildContext context,
    HpTokens tokens,
    _DetailCalendarCellData cell,
  ) {
    final picked = widget.pickedDay == cell.day;
    final alphaScale = cell.interactive ? 1.0 : 0.45;
    final fill = cell.outlined
        ? Colors.transparent
        : tokens
              .calShade(cell.shade)
              .withValues(alpha: tokens.calShade(cell.shade).a * alphaScale);
    final fgBase = cell.outlined
        ? tokens.mute
        : tokens.calShadeText(cell.shade);
    final fg = fgBase.withValues(alpha: fgBase.a * alphaScale);
    final borderColor = picked
        ? tokens.ink
        : cell.isToday
        ? tokens.acc
        : cell.outlined
        ? tokens.line2
        : null;
    final border = borderColor == null
        ? null
        : Border.all(
            color: borderColor.withValues(alpha: borderColor.a * alphaScale),
            width: picked
                ? 2.2
                : cell.isToday
                ? 1.8
                : 1.5,
          );

    return Semantics(
      button: cell.interactive,
      selected: picked,
      label: cell.semanticLabel,
      excludeSemantics: true,
      child: GestureDetector(
        key: ValueKey('hp-habit-day-${cell.day}'),
        behavior: HitTestBehavior.opaque,
        onTap: cell.interactive ? () => widget.onPick(cell.day) : null,
        child: Container(
          decoration: BoxDecoration(
            color: fill,
            borderRadius: BorderRadius.circular(11),
            border: border,
          ),
          alignment: Alignment.center,
          child: Text(
            '${cell.dayOfMonth}',
            style: HpType.body(
              14,
              weight: FontWeight.w700,
              color: fg,
              tabular: true,
            ),
          ),
        ),
      ),
    );
  }

  Widget _buildLegend(HpTokens tokens) {
    if (widget.binaryLegend) {
      return Wrap(
        key: const ValueKey('hp-calendar-legend-binary'),
        spacing: 14,
        runSpacing: 6,
        alignment: WrapAlignment.center,
        crossAxisAlignment: WrapCrossAlignment.center,
        children: [
          _legendSwatch(tokens, null, 'Not due', outlined: true),
          _legendSwatch(tokens, tokens.calShade(0), 'Missed'),
          _legendSwatch(tokens, tokens.calShade(5), 'Done'),
        ],
      );
    }
    return Wrap(
      key: const ValueKey('hp-calendar-legend-scale'),
      spacing: 6,
      runSpacing: 6,
      alignment: WrapAlignment.center,
      crossAxisAlignment: WrapCrossAlignment.center,
      children: [
        _legendSwatch(tokens, null, 'Not due', outlined: true),
        const SizedBox(width: 6),
        Text(
          'Less',
          style: HpType.body(14, weight: FontWeight.w500, color: tokens.mute),
        ),
        for (var i = 0; i <= 5; i++)
          Container(
            width: 14,
            height: 14,
            decoration: BoxDecoration(
              color: tokens.calShade(i),
              borderRadius: BorderRadius.circular(4),
            ),
          ),
        Text(
          'More',
          style: HpType.body(14, weight: FontWeight.w500, color: tokens.mute),
        ),
      ],
    );
  }

  Widget _legendSwatch(
    HpTokens tokens,
    Color? color,
    String label, {
    bool outlined = false,
  }) {
    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        Container(
          width: 14,
          height: 14,
          decoration: BoxDecoration(
            color: color ?? Colors.transparent,
            borderRadius: BorderRadius.circular(4),
            border: outlined
                ? Border.all(color: tokens.line2, width: 1.5)
                : null,
          ),
        ),
        const SizedBox(width: 6),
        Text(
          label,
          style: HpType.body(14, weight: FontWeight.w500, color: tokens.mute),
        ),
      ],
    );
  }
}

class _HabitPickedFooter extends StatelessWidget {
  const _HabitPickedFooter({
    required this.cell,
    required this.today,
    required this.entry,
    required this.onOpenDay,
    required this.onSaveNote,
  });

  final HabitMonthCell cell;
  final String today;
  final Entry? entry;
  final VoidCallback onOpenDay;
  final ValueChanged<String> onSaveNote;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final row = Row(
      children: [
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                children: [
                  Container(
                    width: 14,
                    height: 14,
                    decoration: BoxDecoration(
                      color: cell.shade < 0
                          ? Colors.transparent
                          : tokens.calShade(cell.shade),
                      borderRadius: BorderRadius.circular(4),
                      border: cell.shade < 0
                          ? Border.all(color: tokens.line2, width: 1.5)
                          : null,
                    ),
                  ),
                  const SizedBox(width: 8),
                  Expanded(
                    child: Text(
                      '${habitDayStatusText(cell)} · ${dateWithMonthLabel(cell.day, today)}',
                      style: HpType.body(
                        14,
                        weight: FontWeight.w700,
                        color: tokens.ink,
                      ),
                    ),
                  ),
                ],
              ),
              if (cell.note.trim().isNotEmpty) ...[
                const SizedBox(height: 4),
                Padding(
                  padding: const EdgeInsets.only(left: 22),
                  child: Text(
                    '“${cell.note.trim()}”',
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: HpType.body(
                      14,
                      weight: FontWeight.w500,
                      color: tokens.mute,
                    ),
                  ),
                ),
              ],
            ],
          ),
        ),
        const SizedBox(width: 10),
        HpPillButton(
          label: 'Open day',
          variant: HpPillVariant.reversed,
          minHeight: 44,
          padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 10),
          semanticLabel: 'Open day',
          onTap: onOpenDay,
        ),
      ],
    );
    final logged = entry;
    if (logged == null) return row;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        row,
        const SizedBox(height: 12),
        _DayNoteEditor(
          key: ValueKey('hp-note-editor-${cell.day}'),
          note: logged.note,
          dateLabel: dateWithMonthLabel(cell.day, today),
          onSave: onSaveNote,
        ),
      ],
    );
  }
}

/// "Add note" / "Edit note" for a picked day that was logged; the note is
/// saved on that day's entry (`Repository.logEntry(..., note:)`), so it shows
/// in Notes and syncs.
class _DayNoteEditor extends StatefulWidget {
  const _DayNoteEditor({
    super.key,
    required this.note,
    required this.dateLabel,
    required this.onSave,
  });

  final String note;
  final String dateLabel;
  final ValueChanged<String> onSave;

  @override
  State<_DayNoteEditor> createState() => _DayNoteEditorState();
}

class _DayNoteEditorState extends State<_DayNoteEditor> {
  bool _editing = false;
  late final TextEditingController _text = TextEditingController(
    text: widget.note,
  );

  @override
  void dispose() {
    _text.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    if (!_editing) {
      return Align(
        alignment: Alignment.centerLeft,
        child: HpSurfaceButton(
          key: const ValueKey('hp-note-edit'),
          icon: HpIconName.pencil,
          iconSize: 16,
          label: widget.note.trim().isEmpty ? 'Add note' : 'Edit note',
          minHeight: 44,
          onTap: () => setState(() {
            _text.text = widget.note;
            _editing = true;
          }),
        ),
      );
    }
    final changed = _text.text.trim() != widget.note.trim();
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Text(
          'Note for ${widget.dateLabel}',
          style: HpType.body(14, weight: FontWeight.w700, color: tokens.mute),
        ),
        const SizedBox(height: 8),
        TextField(
          key: const ValueKey('hp-note-field'),
          controller: _text,
          autofocus: true,
          minLines: 2,
          maxLines: 5,
          maxLength: 5000,
          buildCounter: (
            _, {
            required currentLength,
            required isFocused,
            maxLength,
          }) => null,
          textCapitalization: TextCapitalization.sentences,
          style: HpType.body(
            15,
            weight: FontWeight.w500,
            color: tokens.ink,
            height: 1.45,
          ),
          onChanged: (_) => setState(() {}),
          decoration: InputDecoration(
            hintText: 'How did it go?',
            hintStyle: HpType.body(15, color: tokens.placeholder),
            filled: true,
            fillColor: tokens.srf,
            contentPadding: const EdgeInsets.all(14),
            border: OutlineInputBorder(
              borderRadius: BorderRadius.circular(18),
              borderSide: BorderSide(color: tokens.hairBorder),
            ),
            enabledBorder: OutlineInputBorder(
              borderRadius: BorderRadius.circular(18),
              borderSide: BorderSide(color: tokens.hairBorder),
            ),
            focusedBorder: OutlineInputBorder(
              borderRadius: BorderRadius.circular(18),
              borderSide: BorderSide(color: tokens.acc, width: 2.0),
            ),
          ),
        ),
        const SizedBox(height: 10),
        Row(
          mainAxisAlignment: MainAxisAlignment.end,
          children: [
            HpSurfaceButton(
              label: 'Cancel',
              minHeight: 44,
              onTap: () => setState(() => _editing = false),
            ),
            const SizedBox(width: 8),
            HpPillButton(
              key: const ValueKey('hp-note-save'),
              label: 'Save note',
              variant: HpPillVariant.reversed,
              minHeight: 44,
              enabled: changed,
              onTap: changed
                  ? () {
                      widget.onSave(_text.text.trim());
                      setState(() => _editing = false);
                    }
                  : null,
            ),
          ],
        ),
      ],
    );
  }
}

class _HabitCompletionCard extends StatelessWidget {
  const _HabitCompletionCard({
    required this.isPercent,
    required this.stats,
    required this.color,
  });

  final bool isPercent;
  final HabitStats? stats;
  final Color color;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final radius = BorderRadius.circular(28);
    final rows = isPercent
        ? [
            ('Last 7 days', stats?.average7),
            ('Last 30 days', stats?.average30),
            ('Last 90 days', stats?.average90),
          ]
        : [
            ('Last 7 days', stats?.rate7),
            ('Last 30 days', stats?.rate30),
            ('Last 90 days', stats?.rate90),
          ];
    return HpFrost(
      borderRadius: radius,
      sigma: tokens.surfaceBlurSigma,
      topHighlight: tokens.hairTopHighlight,
      child: Container(
        padding: const EdgeInsets.all(18),
        decoration: BoxDecoration(
          color: tokens.card,
          borderRadius: radius,
          border: Border.all(color: tokens.hairBorder),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(
              isPercent ? 'Average progress' : 'Completion',
              style: HpType.display(
                20,
                weight: FontWeight.w600,
                color: tokens.ink,
                letterSpacing: -0.3,
              ),
            ),
            const SizedBox(height: 4),
            Text(
              isPercent
                  ? 'Mean percentage across due days.'
                  : 'Share of due days it was completed.',
              style: HpType.body(
                14,
                weight: FontWeight.w500,
                color: tokens.mute,
              ),
            ),
            const SizedBox(height: 16),
            for (var i = 0; i < rows.length; i++) ...[
              if (i > 0) const SizedBox(height: 14),
              _RateRow(label: rows[i].$1, rate: rows[i].$2, color: color),
            ],
          ],
        ),
      ),
    );
  }
}

class _RateRow extends StatelessWidget {
  const _RateRow({
    required this.label,
    required this.rate,
    required this.color,
  });

  final String label;
  final double? rate;
  final Color color;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final pct = rate?.round();
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          crossAxisAlignment: CrossAxisAlignment.baseline,
          textBaseline: TextBaseline.alphabetic,
          children: [
            Expanded(
              child: Text(
                label,
                style: HpType.body(
                  15,
                  weight: FontWeight.w700,
                  color: tokens.ink,
                ),
              ),
            ),
            const SizedBox(width: 12),
            Text(
              pct == null ? 'Not due' : '$pct%',
              style: pct == null
                  ? HpType.body(14, weight: FontWeight.w600, color: tokens.mute)
                  : HpType.display(
                      18,
                      weight: FontWeight.w600,
                      color: tokens.ink,
                    ),
            ),
          ],
        ),
        const SizedBox(height: 8),
        Container(
          height: 8,
          decoration: BoxDecoration(
            color: tokens.tint,
            borderRadius: BorderRadius.circular(4),
          ),
          alignment: Alignment.centerLeft,
          child: TweenAnimationBuilder<double>(
            tween: Tween(begin: 0, end: ((pct ?? 0) / 100.0).clamp(0.0, 1.0)),
            duration: hpDuration(context, const Duration(milliseconds: 620)),
            curve: HpCurves.easeOut,
            builder: (context, frac, _) => FractionallySizedBox(
              widthFactor: frac,
              child: Container(
                height: 8,
                decoration: BoxDecoration(
                  color: color,
                  borderRadius: BorderRadius.circular(4),
                ),
              ),
            ),
          ),
        ),
      ],
    );
  }
}

class _HabitNotesCard extends StatelessWidget {
  const _HabitNotesCard({
    required this.notes,
    required this.today,
    required this.accent,
    required this.pickedDay,
    required this.onPick,
  });

  final List<Entry> notes;
  final String today;
  final Color accent;
  final String? pickedDay;
  final ValueChanged<String> onPick;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final radius = BorderRadius.circular(28);
    return HpFrost(
      borderRadius: radius,
      sigma: tokens.surfaceBlurSigma,
      topHighlight: tokens.hairTopHighlight,
      child: Container(
        padding: const EdgeInsets.fromLTRB(12, 18, 12, 12),
        decoration: BoxDecoration(
          color: tokens.card,
          borderRadius: radius,
          border: Border.all(color: tokens.hairBorder),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 6),
              child: Text(
                'Notes',
                style: HpType.display(
                  20,
                  weight: FontWeight.w600,
                  color: tokens.ink,
                  letterSpacing: -0.3,
                ),
              ),
            ),
            const SizedBox(height: 4),
            Padding(
              padding: const EdgeInsets.fromLTRB(6, 0, 6, 10),
              child: Text(
                'Notes logged for this habit. Tap one to see that day.',
                style: HpType.body(
                  14,
                  weight: FontWeight.w500,
                  color: tokens.mute,
                ),
              ),
            ),
            if (notes.isEmpty)
              Padding(
                padding: const EdgeInsets.fromLTRB(6, 2, 6, 8),
                child: Text(
                  'No notes yet. Pick a logged day on the calendar to add one.',
                  style: HpType.body(
                    14,
                    weight: FontWeight.w500,
                    color: tokens.mute,
                  ),
                ),
              )
            else
              for (var i = 0; i < notes.length; i++) ...[
                if (i > 0) const SizedBox(height: 8),
                HpPress(
                  key: ValueKey('hp-note-${notes[i].day}'),
                  pressedScale: 0.97,
                  semanticLabel:
                      '${dateWithMonthLabel(notes[i].day, today)}: ${notes[i].note}. Show that day',
                  selected: pickedDay == notes[i].day,
                  onTap: () => onPick(notes[i].day),
                  child: Container(
                    padding: const EdgeInsets.fromLTRB(14, 12, 14, 12),
                    decoration: BoxDecoration(
                      color: tokens.srf,
                      borderRadius: BorderRadius.circular(20),
                      border: pickedDay == notes[i].day
                          ? Border.all(color: tokens.ink, width: 2)
                          : Border.all(color: tokens.hairBorder),
                    ),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          dateWithMonthLabel(notes[i].day, today),
                          style: HpType.body(
                            14,
                            weight: FontWeight.w700,
                            color: accent,
                          ),
                        ),
                        const SizedBox(height: 4),
                        Text(
                          notes[i].note,
                          style: HpType.body(
                            15,
                            weight: FontWeight.w500,
                            color: tokens.ink,
                            height: 1.45,
                          ),
                        ),
                      ],
                    ),
                  ),
                ),
              ],
          ],
        ),
      ),
    );
  }
}

class _HabitJournalCard extends StatelessWidget {
  const _HabitJournalCard({
    required this.habit,
    required this.entries,
    required this.today,
    required this.accent,
  });

  final Habit habit;
  final List<JournalEntry> entries;
  final String today;
  final Color accent;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final radius = BorderRadius.circular(28);
    return HpFrost(
      borderRadius: radius,
      sigma: tokens.surfaceBlurSigma,
      topHighlight: tokens.hairTopHighlight,
      child: Container(
        key: const ValueKey('hp-habit-journal-card'),
        padding: const EdgeInsets.fromLTRB(12, 18, 12, 12),
        decoration: BoxDecoration(
          color: tokens.card,
          borderRadius: radius,
          border: Border.all(color: tokens.hairBorder),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 6),
              child: Wrap(
                spacing: 8,
                runSpacing: 8,
                alignment: WrapAlignment.spaceBetween,
                crossAxisAlignment: WrapCrossAlignment.center,
                children: [
                  Text(
                    'Journal entries',
                    style: HpType.display(
                      20,
                      weight: FontWeight.w600,
                      color: tokens.ink,
                      letterSpacing: -0.3,
                    ),
                  ),
                  HpPillButton(
                    key: const ValueKey('hp-habit-journal-add'),
                    label: 'Write entry',
                    variant: HpPillVariant.reversed,
                    minHeight: 40,
                    padding: const EdgeInsets.symmetric(
                      horizontal: 14,
                      vertical: 8,
                    ),
                    semanticLabel: 'Write entry for ${habit.name}',
                    onTap: () =>
                        openJournalComposer(context, initialHabitId: habit.id),
                  ),
                ],
              ),
            ),
            const SizedBox(height: 4),
            Padding(
              padding: const EdgeInsets.fromLTRB(6, 0, 6, 10),
              child: Text(
                'Reflections linked to this habit.',
                style: HpType.body(
                  14,
                  weight: FontWeight.w500,
                  color: tokens.mute,
                ),
              ),
            ),
            if (entries.isEmpty)
              Padding(
                padding: const EdgeInsets.fromLTRB(6, 2, 6, 8),
                child: Text(
                  'No journal entries linked to ${habit.name} yet.',
                  style: HpType.body(
                    14,
                    weight: FontWeight.w500,
                    color: tokens.mute,
                  ),
                ),
              )
            else
              for (var i = 0; i < entries.length; i++) ...[
                if (i > 0) const SizedBox(height: 8),
                HpPress(
                  key: ValueKey('hp-habit-journal-${entries[i].id}'),
                  minTap: 48,
                  semanticLabel:
                      '${dateWithMonthLabel(entries[i].day, today)} journal entry',
                  onTap: () => openJournalComposer(context, entry: entries[i]),
                  child: Container(
                    padding: const EdgeInsets.fromLTRB(14, 12, 14, 12),
                    decoration: BoxDecoration(
                      color: tokens.srf,
                      borderRadius: BorderRadius.circular(20),
                      border: Border.all(color: tokens.hairBorder),
                    ),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Wrap(
                          spacing: 8,
                          runSpacing: 6,
                          crossAxisAlignment: WrapCrossAlignment.center,
                          children: [
                            Text(
                              dateWithMonthLabel(entries[i].day, today),
                              style: HpType.body(
                                14,
                                weight: FontWeight.w700,
                                color: accent,
                              ),
                            ),
                            if (entries[i].mood != null)
                              Container(
                                padding: const EdgeInsets.symmetric(
                                  horizontal: 9,
                                  vertical: 2,
                                ),
                                decoration: BoxDecoration(
                                  color: hpMoodFillColor(entries[i].mood!),
                                  borderRadius: BorderRadius.circular(10),
                                ),
                                child: Text(
                                  entries[i].mood!.label,
                                  style: HpType.body(
                                    14,
                                    weight: FontWeight.w700,
                                    color: hpMoodTextColor(
                                      entries[i].mood!,
                                      tokens.isDark,
                                    ),
                                  ),
                                ),
                              ),
                          ],
                        ),
                        if (entries[i].title.trim().isNotEmpty) ...[
                          const SizedBox(height: 6),
                          Text(
                            entries[i].title.trim(),
                            style: HpType.display(
                              17,
                              weight: FontWeight.w600,
                              color: tokens.ink,
                              letterSpacing: -0.2,
                            ),
                          ),
                        ],
                        const SizedBox(height: 6),
                        DefaultTextStyle.merge(
                          style: HpType.body(
                            15,
                            weight: FontWeight.w500,
                            color: tokens.ink,
                            height: 1.45,
                          ),
                          child: JournalMarkdownBody(
                            entries[i].body,
                            fontSize: 15,
                          ),
                        ),
                        if (entries[i].sourceLabel.isNotEmpty) ...[
                          const SizedBox(height: 6),
                          Text(
                            'Added via ${entries[i].sourceLabel}',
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
                ),
              ],
          ],
        ),
      ),
    );
  }
}
