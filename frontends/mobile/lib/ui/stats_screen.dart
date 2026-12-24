import 'dart:async';

import 'package:flutter/material.dart'; // ignore: deprecated_member_use
import 'package:flutter/scheduler.dart';

import '../app_controller.dart';
import '../core/dates.dart';
import '../core/models.dart';
import '../data/repository.dart';
import 'habit_detail_screen.dart';
import 'hp_controls.dart';
import 'hp_skeleton.dart';
import 'hp_slide_pager.dart';
import 'hp_theme.dart';
import 'stats_charts.dart';
import 'stats_view.dart';
import 'today_view.dart' show compareYearMonth, shiftYearMonth;

String _moodLabel(JournalMood mood) => switch (mood) {
  JournalMood.great => 'Great',
  JournalMood.good => 'Good',
  JournalMood.okay => 'Okay',
  JournalMood.low => 'Low',
  JournalMood.rough => 'Rough',
};

/// Stats in the 4-theme Habits Pen design (matching `stats-{light,dark}.png`
/// and Web `stats-screen.tsx`), offline-first from the phone's SQLite database:
/// - Header ("Stats." + "`Through <date> · averages use completed days`")
/// - 2×2 count-up tiles (Today reversed, 7-day avg + delta, 30-day avg, Longest streak)
/// - Swipeable Monday-first heat calendar with raised Prev/Next & Open day
/// - 7 / 30 / 90 sliding pill switcher + adaptive touch-to-read trend chart
/// - Completion by habit rows (8 dp habit-colour bars) opening HabitDetailScreen
/// - Mood & Journal insights (`J5`)
class StatsScreen extends StatefulWidget {
  const StatsScreen({super.key, required this.onOpenDay, this.onOpenHabits});

  /// Opens a day on the Today tab when the user taps Open day.
  final ValueChanged<String> onOpenDay;

  /// Switches to the Tiles tab from "All habits are archived · Manage habits".
  final VoidCallback? onOpenHabits;

  @override
  State<StatsScreen> createState() => _StatsScreenState();
}

class _StatsScreenState extends State<StatsScreen> {
  int _range = 30;
  late ({int year, int month}) _viewedMonth;
  bool _followingCurrentMonth = true;
  late String _lastToday;
  String? _pickedDay;
  late final AppLifecycleListener _lifecycle;

  // Memoized calendar months per (repo.revision, today, earliestDay).
  (int, String, String)? _monthCacheKey;
  final Map<HpYearMonth, HpCalendarMonth> _monthCache = {};
  Timer? _monthWarmTimer;
  (int, String, int, int)? _warmedAdjacentMonth;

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
  void dispose() {
    _monthWarmTimer?.cancel();
    _lifecycle.dispose();
    super.dispose();
  }

  HpCalendarMonth _buildStatsCalendarMonth(
    HpYearMonth m,
    StatsMonthGrid grid,
    String today,
    HpYearMonth todayMonth,
  ) {
    final isCurrent = m.year == todayMonth.year && m.month == todayMonth.month;
    return HpCalendarMonth(
      name: grid.name,
      subtitle: isCurrent || grid.average == null
          ? 'Tap a day to open it'
          : 'avg ${grid.average}%',
      lead: grid.lead,
      cells: [
        for (final cell in grid.cells)
          HpCalendarCellData(
            day: cell.day,
            dayOfMonth: cell.dayOfMonth,
            interactive:
                cell.kind != StatsDayKind.before &&
                cell.kind != StatsDayKind.future,
            isToday: cell.isToday,
            shade: cell.shade,
            score: cell.kind == StatsDayKind.scored ? cell.score : null,
            isFuture: cell.kind == StatsDayKind.future,
            outlined: cell.kind == StatsDayKind.nothingDue,
            semanticLabel:
                '${longDateLabel(cell.day, today)}'
                '${cell.isToday ? ' (today, in progress)' : ''}: '
                '${cell.kind == StatsDayKind.before
                    ? 'before you started'
                    : cell.kind == StatsDayKind.future
                    ? 'still to come'
                    : cell.score == null
                    ? 'nothing due'
                    : '${cell.score}%, ${cell.complete} of ${cell.due} done'}',
          ),
      ],
    );
  }

  HpCalendarMonth _statsMonthFor(
    Repository repo,
    String today,
    HpYearMonth todayMonth,
    String earliestDay,
    HpYearMonth m, {
    StatsMonthGrid? prebuilt,
  }) {
    final cacheKey = (repo.revision, today, earliestDay);
    if (_monthCacheKey != cacheKey) {
      _monthCacheKey = cacheKey;
      _monthCache.clear();
    }
    final cached = _monthCache[m];
    if (cached != null) return cached;
    if (_monthCache.length >= 16) {
      _monthCache.clear();
    }
    final StatsMonthGrid grid;
    if (prebuilt != null) {
      grid = prebuilt;
    } else {
      final start = makeDay(m.year, m.month, 1);
      final after = shiftMonth(m.year, m.month, 1);
      final lastDay = addDays(makeDay(after.year, after.month, 1), -1);
      final end = lastDay.compareTo(today) < 0 ? lastDay : today;
      final monthScores = start.compareTo(end) > 0
          ? const <String, ScorePoint>{}
          : {for (final p in repo.scores(start, end)) p.day: p};
      grid = buildStatsMonthGrid(
        m.year,
        m.month,
        today,
        earliestDay,
        monthScores,
      );
    }
    final built = _buildStatsCalendarMonth(m, grid, today, todayMonth);
    _monthCache[m] = built;
    return built;
  }

  void _warmAdjacentMonths(
    Repository repo,
    String today,
    HpYearMonth todayMonth,
    String earliestDay,
    HpYearMonth shownMonth,
    HpYearMonth firstMonth,
    HpYearMonth lastMonth,
  ) {
    final key = (repo.revision, today, shownMonth.year, shownMonth.month);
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
            if (attempts < 12) warm(attempts + 1);
            return;
          }
          final prev = shiftYearMonth(shownMonth.year, shownMonth.month, -1);
          if (compareYearMonth(prev, firstMonth) >= 0) {
            _statsMonthFor(repo, today, todayMonth, earliestDay, prev);
          }
          final next = shiftYearMonth(shownMonth.year, shownMonth.month, 1);
          if (compareYearMonth(next, lastMonth) <= 0) {
            _statsMonthFor(repo, today, todayMonth, earliestDay, next);
          }
        },
      );
    }

    warm(0);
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

  Future<void> _openHabit(BuildContext context, Habit habit) async {
    final day = await Navigator.of(context).push<String>(
      MaterialPageRoute(
        builder: (_) =>
            HabitDetailScreen(habitId: habit.id, fromLabel: 'Stats'),
      ),
    );
    if (day != null && mounted) widget.onOpenDay(day);
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final app = AppScope.stableOf(context);
    final repo = app.repository;
    final sync = app.sync;
    final bottomPad = MediaQuery.paddingOf(context).bottom;

    return HpSurface(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        body: SafeArea(
          bottom: false,
          child: HpActiveListenableBuilder(
            listenable: Listenable.merge([repo, sync.initialSyncListenable]),
            builder: (context, _) {
              final today = todayString();
              final allHabits = repo.habits;
              final activeHabits = allHabits.where((h) => !h.archived).toList();
              final initialSync = sync.isInitialSync;

              final header = HpTabHeader(
                title: const HpPageTitle('Stats.', fontSize: 40),
                subtitle: Text(
                  'Through ${throughDate(today)} · averages use completed days',
                  style: HpType.body(
                    15,
                    weight: FontWeight.w500,
                    color: tokens.mute,
                    height: 1.35,
                  ),
                ),
              );

              if (allHabits.isEmpty) {
                if (initialSync) {
                  return ListView(
                    padding: EdgeInsets.fromLTRB(
                      18,
                      hpTabTopPadding,
                      18,
                      120 + bottomPad,
                    ),
                    children: [
                      header,
                      const SizedBox(height: HpSpace.l),
                      const HpSyncingBanner(
                        title: 'Downloading your stats…',
                        margin: EdgeInsets.only(bottom: HpSpace.l),
                      ),
                      const StatsSyncSkeleton(),
                    ],
                  );
                }
                final radius = BorderRadius.circular(24);
                return ListView(
                  padding: EdgeInsets.fromLTRB(
                    18,
                    hpTabTopPadding,
                    18,
                    120 + bottomPad,
                  ),
                  children: [
                    header,
                    const SizedBox(height: HpSpace.l),
                    HpFrost(
                      borderRadius: radius,
                      sigma: tokens.surfaceBlurSigma,
                      topHighlight: tokens.hairTopHighlight,
                      child: Container(
                        padding: const EdgeInsets.symmetric(
                          horizontal: 24,
                          vertical: 32,
                        ),
                        decoration: BoxDecoration(
                          color: tokens.card,
                          borderRadius: radius,
                          border: Border.all(color: tokens.hairBorder),
                        ),
                        child: Column(
                          children: [
                            Text(
                              'Nothing to show yet',
                              textAlign: TextAlign.center,
                              style: HpType.display(
                                22,
                                weight: FontWeight.w600,
                                color: tokens.ink,
                              ),
                            ),
                            const SizedBox(height: 8),
                            Text(
                              'Create a habit and log a few days to see your progress.',
                              textAlign: TextAlign.center,
                              style: HpType.body(
                                15,
                                weight: FontWeight.w500,
                                color: tokens.mute,
                              ),
                            ),
                          ],
                        ),
                      ),
                    ),
                  ],
                );
              }

              // Clamp earliest swipeable month to the account's actual earliest day.
              _reconcileToday(today);
              final todayParts = splitDay(today);
              final earliestStart = repo.earliestDataDay(today);
              final earliestParts = splitDay(earliestStart);
              final activeMonth = _followingCurrentMonth
                  ? (year: todayParts.year, month: todayParts.month)
                  : _viewedMonth;
              final ({int year, int month}) shownMonth;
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
              // Fetch scores covering the last 97 days (90d + 7d rolling window)
              // plus the currently shown calendar month (all fast local SQLite reads).
              final trendStart = addDays(today, -97);
              final monthStart = makeDay(shownMonth.year, shownMonth.month, 1);
              final fetchStart = monthStart.compareTo(trendStart) < 0
                  ? monthStart
                  : trendStart;
              final points = repo.scores(fetchStart, today);
              final scoresByDay = {for (final p in points) p.day: p};

              final statsById = repo.habitStats(today);
              final summary = computeStatsSummary(
                points,
                allHabits,
                statsById,
                today,
              );
              final earliestDay = earliestStatsDay(allHabits, points, today);
              final monthGrid = buildStatsMonthGrid(
                shownMonth.year,
                shownMonth.month,
                today,
                earliestDay,
                scoresByDay,
              );
              final trendSeries = buildTrendSeries(scoresByDay, today, _range);
              final effectivePickedDay =
                  _pickedDay != null &&
                      monthGrid.cells.any(
                        (c) =>
                            c.day == _pickedDay &&
                            c.kind != StatsDayKind.before &&
                            c.kind != StatsDayKind.future,
                      )
                  ? _pickedDay
                  : null;
              final pickedPoint = effectivePickedDay != null
                  ? scoresByDay[effectivePickedDay]
                  : null;

              final firstMonth = (
                year: earliestParts.year,
                month: earliestParts.month,
              );
              final lastMonth = (
                year: todayParts.year,
                month: todayParts.month,
              );
              _warmAdjacentMonths(
                repo,
                today,
                lastMonth,
                earliestDay,
                shownMonth,
                firstMonth,
                lastMonth,
              );

              // Any month the calendar can slide to (memoized per revision,
              // today, year, month; neighbours pre-warmed when idle).
              HpCalendarMonth monthData(HpYearMonth m) => _statsMonthFor(
                repo,
                today,
                lastMonth,
                earliestDay,
                m,
                prebuilt: m == shownMonth ? monthGrid : null,
              );

              void showMonth(HpYearMonth next) => setState(() {
                _viewedMonth = next;
                _followingCurrentMonth =
                    next.year == todayParts.year &&
                    next.month == todayParts.month;
                _pickedDay = null;
              });

              return ListView(
                padding: EdgeInsets.fromLTRB(
                  18,
                  hpTabTopPadding,
                  18,
                  120 + bottomPad,
                ),
                children: [
                  header,
                  if (initialSync)
                    const HpSyncingBanner(
                      title: 'Downloading your history…',
                      margin: EdgeInsets.only(top: HpSpace.l),
                    ),
                  const SizedBox(height: HpSpace.l),

                  // 2×2 Summary tiles
                  IntrinsicHeight(
                    child: Row(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        Expanded(
                          child: HpStatTile(
                            label: 'Today',
                            value: summary.todayScore,
                            unit: '',
                            subtitle: summary.todayScore == null
                                ? 'Nothing due'
                                : '${summary.todayComplete} of ${summary.todayDue} done',
                            semanticLabel:
                                'Today: ${summary.todayScore == null ? 'nothing due' : '${summary.todayScore}%, ${summary.todayComplete} of ${summary.todayDue} done'}',
                            dark: true,
                          ),
                        ),
                        const SizedBox(width: HpSpace.m),
                        Expanded(
                          child: HpStatTile(
                            label: '7-day average',
                            value: summary.avg7,
                            unit: summary.avg7 == null ? '' : '%',
                            subtitle: summary.delta7 == null
                                ? 'Last 7 full days'
                                : summary.delta7 == 0
                                ? '0 pts vs prior 7 days'
                                : '${summary.delta7! > 0 ? '+' : '−'}${summary.delta7!.abs()} pts vs prior 7 days',
                            semanticLabel:
                                '7-day average: ${summary.avg7 == null ? 'none' : '${summary.avg7}%'}',
                            arrowUp:
                                summary.delta7 == null || summary.delta7 == 0
                                ? null
                                : summary.delta7! > 0,
                          ),
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(height: HpSpace.m),
                  IntrinsicHeight(
                    child: Row(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        Expanded(
                          child: HpStatTile(
                            label: '30-day average',
                            value: summary.avg30,
                            unit: summary.avg30 == null ? '' : '%',
                            subtitle: 'Last 30 full days',
                            semanticLabel:
                                '30-day average: ${summary.avg30 == null ? 'none' : '${summary.avg30}%'}',
                          ),
                        ),
                        const SizedBox(width: HpSpace.m),
                        Expanded(
                          child: HpStatTile(
                            label: 'Longest streak',
                            value: summary.longestStreak?.streak,
                            unit: summary.longestStreak == null
                                ? ''
                                : (summary.longestStreak!.streak == 1
                                      ? ' day'
                                      : ' days'),
                            subtitle:
                                summary.longestStreak?.habitName ??
                                'No streak running',
                            semanticLabel:
                                'Longest streak: ${summary.longestStreak == null ? 'none' : '${summary.longestStreak!.streak} days, ${summary.longestStreak!.habitName}'}',
                          ),
                        ),
                      ],
                    ),
                  ),

                  const SizedBox(height: HpSpace.xl),

                  // Swipeable month calendar
                  HpMonthCalendarCard(
                    month: shownMonth,
                    first: (
                      year: earliestParts.year,
                      month: earliestParts.month,
                    ),
                    last: (year: todayParts.year, month: todayParts.month),
                    monthData: monthData,
                    onMonthChanged: showMonth,
                    pickedDay: effectivePickedDay,
                    onPick: (day) => setState(
                      () => _pickedDay = _pickedDay == day ? null : day,
                    ),
                    pickedFooter: effectivePickedDay == null
                        ? null
                        : _StatsPickedFooter(
                            day: effectivePickedDay,
                            today: today,
                            point: pickedPoint,
                            onOpenDay: () =>
                                widget.onOpenDay(effectivePickedDay),
                          ),
                  ),

                  const SizedBox(height: HpSpace.xl),

                  // Trends heading + 7 / 30 / 90 switcher
                  Text(
                    'Trends',
                    style: HpType.display(
                      22,
                      weight: FontWeight.w600,
                      color: tokens.ink,
                      letterSpacing: -0.3,
                    ),
                  ),
                  const SizedBox(height: HpSpace.m),
                  HpRangeSegmented(
                    value: _range,
                    onChanged: (r) => setState(() => _range = r),
                  ),

                  const SizedBox(height: HpSpace.l),

                  // Custom trend chart
                  HpTrendChartCard(
                    series: trendSeries,
                    today: today,
                    range: _range,
                  ),

                  const SizedBox(height: HpSpace.l),

                  // Completion by habit
                  _CompletionByHabitCard(
                    habits: activeHabits,
                    statsById: statsById,
                    range: _range,
                    onOpenHabit: (h) => _openHabit(context, h),
                    onOpenHabits: widget.onOpenHabits,
                  ),

                  const SizedBox(height: HpSpace.l),

                  // Mood & Journal insight (7 / 30 / 90 range)
                  _MoodJournalInsightCard(
                    stats: repo.moodStats(_range, today: today),
                    range: _range,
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

class _StatsPickedFooter extends StatelessWidget {
  const _StatsPickedFooter({
    required this.day,
    required this.today,
    required this.point,
    required this.onOpenDay,
  });

  final String day;
  final String today;
  final ScorePoint? point;
  final VoidCallback onOpenDay;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final score = point?.score?.round();
    final summary = score == null
        ? 'Nothing due'
        : '$score% · ${point!.complete} of ${point!.due} done';
    final swatchFill = score == null
        ? (tokens.isGlass ? Colors.transparent : tokens.bg)
        : hpStatsCellFill(tokens, score);
    final stacked = MediaQuery.textScalerOf(context).scale(14) >= 20;

    final info = Row(
      children: [
        Container(
          width: 14,
          height: 14,
          decoration: BoxDecoration(
            color: swatchFill,
            borderRadius: BorderRadius.circular(4),
            border: score == null
                ? Border.all(color: tokens.line2, width: 1.5)
                : null,
          ),
        ),
        const SizedBox(width: 8),
        Expanded(
          child: Text(
            '$summary · ${dateWithMonthLabel(day, today)}',
            style: HpType.body(14, weight: FontWeight.w700, color: tokens.ink),
          ),
        ),
      ],
    );

    final openBtn = HpPillButton(
      label: 'Open day',
      variant: HpPillVariant.reversed,
      minHeight: 44,
      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
      semanticLabel: 'Open day',
      onTap: onOpenDay,
    );

    if (stacked) {
      return Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          info,
          const SizedBox(height: 10),
          Align(alignment: Alignment.centerLeft, child: openBtn),
        ],
      );
    }

    return Row(
      children: [
        Expanded(child: info),
        const SizedBox(width: 10),
        openBtn,
      ],
    );
  }
}

class _CompletionByHabitCard extends StatelessWidget {
  const _CompletionByHabitCard({
    required this.habits,
    required this.statsById,
    required this.range,
    required this.onOpenHabit,
    this.onOpenHabits,
  });

  final List<Habit> habits;
  final Map<String, HabitStats> statsById;
  final int range;
  final ValueChanged<Habit> onOpenHabit;
  final VoidCallback? onOpenHabits;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final radius = BorderRadius.circular(24);
    return HpFrost(
      borderRadius: radius,
      sigma: tokens.surfaceBlurSigma,
      topHighlight: tokens.hairTopHighlight,
      child: Container(
        padding: const EdgeInsets.fromLTRB(16, 18, 16, 12),
        decoration: BoxDecoration(
          color: tokens.card,
          borderRadius: radius,
          border: Border.all(color: tokens.hairBorder, width: 1),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(
              'Completion by habit — last $range days',
              style: HpType.display(
                20,
                weight: FontWeight.w600,
                color: tokens.ink,
                letterSpacing: -0.3,
              ),
            ),
            const SizedBox(height: 4),
            Text(
              'Share of due days completed (30-day average for percentage habits), with streaks.',
              style: HpType.body(
                14,
                weight: FontWeight.w500,
                color: tokens.mute,
                height: 1.4,
              ),
            ),
            const SizedBox(height: 10),
            if (habits.isEmpty)
              Padding(
                padding: const EdgeInsets.only(bottom: 6),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      'All habits are archived.',
                      style: HpType.body(
                        14,
                        weight: FontWeight.w500,
                        color: tokens.mute,
                      ),
                    ),
                    if (onOpenHabits != null) ...[
                      const SizedBox(height: 10),
                      HpRaisedButton(
                        label: 'Manage habits',
                        minHeight: 44,
                        semanticLabel: 'Manage habits',
                        onTap: onOpenHabits,
                      ),
                    ],
                  ],
                ),
              )
            else
              for (var i = 0; i < habits.length; i++) ...[
                if (i > 0) Divider(height: 1, color: tokens.line),
                _HabitCompletionRow(
                  habit: habits[i],
                  stats: statsById[habits[i].id],
                  range: range,
                  onTap: () => onOpenHabit(habits[i]),
                ),
              ],
          ],
        ),
      ),
    );
  }
}

class _HabitCompletionRow extends StatelessWidget {
  const _HabitCompletionRow({
    required this.habit,
    required this.stats,
    required this.range,
    required this.onTap,
  });

  final Habit habit;
  final HabitStats? stats;
  final int range;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final palette = hpHabitColor(habit.color, tokens.isDark);
    final isPercent = habit.kind == HabitKind.percent;
    final rawValue = isPercent
        ? stats?.average30
        : switch (range) {
            7 => stats?.rate7,
            90 => stats?.rate90,
            _ => stats?.rate30,
          };
    final pct = rawValue?.round();
    final current = stats?.currentStreak ?? 0;
    final best = stats?.bestStreak ?? 0;
    final streakText = current > 0
        ? '$current-day streak · best $best'
        : best > 0
        ? 'No streak · best $best'
        : 'No streak yet';
    final subText = isPercent
        ? pct == null
              ? 'Not due in 30 days · $streakText'
              : '30-day average: $pct% · $streakText'
        : streakText;

    return HpPress(
      pressedScale: 0.98,
      semanticLabel:
          '${habit.name}, ${pct == null
              ? 'not due'
              : isPercent
              ? '30-day average $pct%'
              : '$pct%'}, $streakText. Open habit',
      onTap: onTap,
      child: Padding(
        padding: const EdgeInsets.symmetric(vertical: 12),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Row(
              children: [
                Container(
                  width: 10,
                  height: 10,
                  decoration: BoxDecoration(
                    color: palette.color,
                    shape: BoxShape.circle,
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
                      weight: FontWeight.w600,
                      color: tokens.ink,
                    ),
                  ),
                ),
                const SizedBox(width: 10),
                Flexible(
                  child: FittedBox(
                    fit: BoxFit.scaleDown,
                    alignment: Alignment.centerRight,
                    child: Text(
                      pct == null
                          ? 'Not due'
                          : isPercent
                          ? 'Avg $pct%'
                          : '$pct%',
                      style: pct == null
                          ? HpType.body(
                              14,
                              weight: FontWeight.w600,
                              color: tokens.mute,
                            )
                          : HpType.display(
                              17,
                              weight: FontWeight.w600,
                              color: tokens.ink,
                            ),
                    ),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 8),
            Container(
              height: 8,
              decoration: BoxDecoration(
                color: tokens.line,
                borderRadius: BorderRadius.circular(4),
              ),
              alignment: Alignment.centerLeft,
              child: TweenAnimationBuilder<double>(
                tween: Tween(
                  begin: 0,
                  end: ((pct ?? 0) / 100.0).clamp(0.0, 1.0),
                ),
                duration: hpDuration(
                  context,
                  const Duration(milliseconds: 560),
                ),
                curve: HpCurves.easeOut,
                builder: (context, frac, _) => FractionallySizedBox(
                  widthFactor: frac,
                  child: Container(
                    height: 8,
                    decoration: BoxDecoration(
                      color: palette.color,
                      borderRadius: BorderRadius.circular(4),
                    ),
                  ),
                ),
              ),
            ),
            const SizedBox(height: 8),
            Row(
              children: [
                HpFilledFlame(
                  size: 13,
                  color: current > 0 ? tokens.acc : tokens.mute,
                ),
                const SizedBox(width: 6),
                Expanded(
                  child: Text(
                    subText,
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
            ),
          ],
        ),
      ),
    );
  }
}

class _MoodJournalInsightCard extends StatelessWidget {
  const _MoodJournalInsightCard({required this.stats, required this.range});

  final MoodStats stats;
  final int range;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final radius = BorderRadius.circular(24);
    final totalMoodTagged = stats.byMood.fold<int>(
      0,
      (sum, b) => sum + b.entryCount,
    );
    final summaryText = totalMoodTagged == 0
        ? 'Mood and journal for last $range days: no mood-tagged entries yet.'
        : 'Mood and journal for last $range days: $totalMoodTagged mood-tagged entries across ${stats.totalEntries} journal entries.';

    return Semantics(
      container: true,
      label: summaryText,
      child: HpFrost(
        borderRadius: radius,
        sigma: tokens.surfaceBlurSigma,
        topHighlight: tokens.hairTopHighlight,
        child: Container(
          key: const ValueKey('hp-stats-mood-card'),
          padding: const EdgeInsets.fromLTRB(16, 18, 16, 16),
          decoration: BoxDecoration(
            color: tokens.card,
            borderRadius: radius,
            border: Border.all(color: tokens.hairBorder, width: 1),
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(
                'Mood & Journal — last $range days',
                style: HpType.display(
                  20,
                  weight: FontWeight.w600,
                  color: tokens.ink,
                  letterSpacing: -0.3,
                ),
              ),
              const SizedBox(height: 4),
              Text(
                'Entry mood distribution and average completed-day habit score.',
                style: HpType.body(
                  14,
                  weight: FontWeight.w500,
                  color: tokens.mute,
                  height: 1.4,
                ),
              ),
              const SizedBox(height: 12),
              if (totalMoodTagged == 0)
                Text(
                  'Tag journal entries with a mood to see how your days line up with your habit scores.',
                  style: HpType.body(
                    14,
                    weight: FontWeight.w500,
                    color: tokens.mute,
                    height: 1.4,
                  ),
                )
              else
                for (var i = 0; i < stats.byMood.length; i++) ...[
                  if (i > 0) Divider(height: 20, color: tokens.line),
                  _MoodBucketRow(
                    bucket: stats.byMood[i],
                    maxCount: stats.byMood
                        .map((b) => b.entryCount)
                        .reduce((a, b) => a > b ? a : b),
                  ),
                ],
            ],
          ),
        ),
      ),
    );
  }
}

class _MoodBucketRow extends StatelessWidget {
  const _MoodBucketRow({required this.bucket, required this.maxCount});

  final MoodBucket bucket;
  final int maxCount;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final fill = hpMoodFillColor(bucket.mood);
    final fg = hpMoodTextColor(bucket.mood, tokens.isDark);
    final bar = tokens.isDark ? fg : hpMoodColor(bucket.mood);
    final frac = maxCount == 0 ? 0.0 : bucket.entryCount / maxCount;
    final avg = bucket.averageScore?.round();

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Wrap(
          spacing: 8,
          runSpacing: 6,
          crossAxisAlignment: WrapCrossAlignment.center,
          alignment: WrapAlignment.spaceBetween,
          children: [
            Row(
              mainAxisSize: MainAxisSize.min,
              children: [
                Container(
                  padding: const EdgeInsets.symmetric(
                    horizontal: 10,
                    vertical: 3,
                  ),
                  decoration: BoxDecoration(
                    color: fill,
                    borderRadius: BorderRadius.circular(12),
                  ),
                  child: Text(
                    _moodLabel(bucket.mood),
                    style: HpType.body(14, weight: FontWeight.w700, color: fg),
                  ),
                ),
                const SizedBox(width: 8),
                Text(
                  '${bucket.entryCount} ${bucket.entryCount == 1 ? 'entry' : 'entries'}',
                  style: HpType.body(
                    14,
                    weight: FontWeight.w500,
                    color: tokens.mute,
                  ),
                ),
              ],
            ),
            Text(
              avg == null ? '—' : '$avg% avg',
              style: HpType.body(
                14,
                weight: FontWeight.w700,
                color: tokens.ink,
                tabular: true,
              ),
            ),
          ],
        ),
        const SizedBox(height: 8),
        Container(
          height: 8,
          decoration: BoxDecoration(
            color: tokens.line,
            borderRadius: BorderRadius.circular(4),
          ),
          alignment: Alignment.centerLeft,
          child: FractionallySizedBox(
            widthFactor: frac.clamp(0.0, 1.0),
            child: Container(
              height: 8,
              decoration: BoxDecoration(
                color: bar,
                borderRadius: BorderRadius.circular(4),
              ),
            ),
          ),
        ),
      ],
    );
  }
}
