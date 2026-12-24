import 'dart:async';
import 'dart:math' as math;

import 'package:flutter/material.dart'; // ignore: deprecated_member_use

import '../core/dates.dart';
import '../core/models.dart';
import '../core/scoring.dart';
import '../data/device_feedback.dart';
import '../data/repository.dart';
import 'hp_controls.dart';
import 'hp_icons.dart';
import 'hp_theme.dart';
import 'today_habit_grid.dart';
import 'today_view.dart';
import 'today_week_header.dart';

/// Interactive, purely in-memory preview of the Today page shown on
/// [WelcomeScreen].
///
/// Uses the real Today widgets ([HpPageTitle], [HpScoreRing],
/// [TodayWeekStripRow], [TodayHabitTileCard], [HpCrownIcon]) and the real
/// scoring engine ([dayScore], [isPerfectDay], [streaks]) on two local sample
/// habits ("Drink water" and "Read 10 pages"). Never reads from or writes to
/// SQLite, [Repository], or sync.
class WelcomeTodayPreview extends StatefulWidget {
  const WelcomeTodayPreview({
    super.key,
    this.autoplayOverride,
    this.compact = false,
    this.paused = false,
  });

  /// Test hook: forces the 6-second demo loop on (`true`) or off (`false`)
  /// regardless of `FLUTTER_TEST` (still respects [hpNoMotion]).
  @visibleForTesting
  final bool? autoplayOverride;

  /// Slightly tighter vertical spacing for short phone screens.
  final bool compact;

  /// Freezes the autoplay demo (e.g. while Welcome is fading out into Today)
  /// so the outgoing layer stays a static GPU texture with zero repaints.
  final bool paused;

  @override
  State<WelcomeTodayPreview> createState() => _WelcomeTodayPreviewState();
}

class _WelcomeTodayPreviewState extends State<WelcomeTodayPreview>
    with TickerProviderStateMixin {
  static const _cycleDuration = Duration(milliseconds: 6000);
  static const _cycleMs = 6000.0;

  // Demo timeline milestones (milliseconds within the 6 s loop).
  static const _glideStartMs = 900.0;
  static const _glideEndMs = 1850.0;
  static const _pressStartMs = 1900.0;
  static const _releaseMs = 2080.0;
  static const _celebrateMs = 2950.0;
  static const _driftStartMs = 3400.0;
  static const _driftEndMs = 4000.0;

  final _stageKey = GlobalKey();
  final _readTickKey = GlobalKey();

  bool _waterDone = true;
  bool _readDone = false;
  bool _userTookOver = false;
  bool _demoPressing = false;
  bool _celebrateVisible = false;
  bool _appForeground = true;
  bool _routeVisible = true;
  double _lastDemoMs = -1.0;

  Timer? _userCelebrateTimer;
  late final AppLifecycleListener _lifecycle;

  late final AnimationController _demoCtrl = AnimationController(
    vsync: this,
    duration: _cycleDuration,
  )..addListener(_onDemoTick);

  late final AnimationController _pillCtrl = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 520),
    reverseDuration: const Duration(milliseconds: 250),
    value: 0.0,
  );

  late final AnimationController _pulseCtrl = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 680),
    value: 1.0,
  );

  @override
  void initState() {
    super.initState();
    _lifecycle = AppLifecycleListener(
      onPause: _onAppPaused,
      onHide: _onAppPaused,
      onInactive: _onAppPaused,
      onResume: _onAppResumed,
    );
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    _routeVisible =
        (ModalRoute.of(context)?.isCurrent ?? true) &&
        TickerMode.valuesOf(context).enabled;
    _syncDemoLoop();
  }

  @override
  void didUpdateWidget(covariant WelcomeTodayPreview old) {
    super.didUpdateWidget(old);
    if (widget.autoplayOverride != old.autoplayOverride ||
        widget.paused != old.paused) {
      _syncDemoLoop();
    }
  }

  @override
  void dispose() {
    _userCelebrateTimer?.cancel();
    _lifecycle.dispose();
    _demoCtrl.removeListener(_onDemoTick);
    _demoCtrl.dispose();
    _pillCtrl.dispose();
    _pulseCtrl.dispose();
    super.dispose();
  }

  bool _wantsAutoplay(BuildContext context) {
    if (widget.paused || _userTookOver || !_appForeground || !_routeVisible) {
      return false;
    }
    if (hpNoMotion(context)) return false;
    final override = widget.autoplayOverride;
    if (override != null) return override;
    return hpRunAmbientLoops(context);
  }

  void _onAppPaused() {
    _appForeground = false;
    if (_demoCtrl.isAnimating) {
      _demoCtrl.stop(canceled: false);
    }
  }

  void _onAppResumed() {
    _appForeground = true;
    if (mounted) _syncDemoLoop();
  }

  void _syncDemoLoop() {
    final shouldRun = _wantsAutoplay(context);
    if (shouldRun) {
      if (!_demoCtrl.isAnimating) {
        _demoCtrl.repeat();
      }
    } else {
      if (_demoCtrl.isAnimating) {
        _demoCtrl.stop(canceled: false);
      }
      if (hpNoMotion(context) && !_userTookOver) {
        _demoCtrl.value = 0.0;
        _lastDemoMs = -1.0;
        if (_demoPressing) {
          _demoPressing = false;
        }
      }
    }
  }

  void _onDemoTick() {
    if (!mounted || _userTookOver) return;
    final ms = _demoCtrl.value * _cycleMs;

    // Loop wrapped from the end back to 0.0 s: reset to 50% state.
    if (ms < _lastDemoMs) {
      _lastDemoMs = ms;
      if (_readDone || _demoPressing || _celebrateVisible) {
        setState(() {
          _readDone = false;
          _demoPressing = false;
          _celebrateVisible = false;
        });
        _pillCtrl.reverse();
      }
      return;
    }

    var changed = false;
    var nextPressing = _demoPressing;
    var nextReadDone = _readDone;
    var nextCelebrate = _celebrateVisible;
    var triggerCelebrate = false;

    if (!nextPressing && ms >= _pressStartMs && ms < _releaseMs) {
      nextPressing = true;
      changed = true;
    }

    if (!nextReadDone && ms >= _releaseMs) {
      nextPressing = false;
      nextReadDone = true;
      changed = true;
    }

    if (!nextCelebrate && nextReadDone && ms >= _celebrateMs) {
      nextCelebrate = true;
      triggerCelebrate = true;
      changed = true;
    }

    _lastDemoMs = ms;
    if (changed) {
      setState(() {
        _demoPressing = nextPressing;
        _readDone = nextReadDone;
        _celebrateVisible = nextCelebrate;
      });
      if (triggerCelebrate) {
        _pillCtrl.forward();
        _pulseCtrl.forward(from: 0.0);
      }
    }
  }

  void _onUserToggleHabit(bool isWater) {
    final noMotion = hpNoMotion(context);
    DeviceFeedback.tick(enabled: hpHapticsOn(context));

    // Stop the demo immediately and hand over control to the user.
    _userCelebrateTimer?.cancel();
    if (_demoCtrl.isAnimating) {
      _demoCtrl.stop();
    }
    _demoCtrl.value = 0.0;

    final nextWater = isWater ? !_waterDone : _waterDone;
    final nextRead = isWater ? _readDone : !_readDone;
    final nextPerfect = isPerfectDay([
      (2, nextWater ? 100 : null),
      (2, nextRead ? 100 : null),
    ]);

    setState(() {
      _userTookOver = true;
      _demoPressing = false;
      _waterDone = nextWater;
      _readDone = nextRead;
      if (!nextPerfect) {
        _celebrateVisible = false;
      } else if (noMotion) {
        _celebrateVisible = true;
      }
    });

    if (nextPerfect) {
      if (noMotion) {
        _pillCtrl.value = 1.0;
        _pulseCtrl.value = 1.0;
      } else {
        // Trigger the pulse, crown, and "Perfect day" pill as the score ring
        // finishes counting to 100.
        _userCelebrateTimer = Timer(const Duration(milliseconds: 680), () {
          if (!mounted) return;
          setState(() => _celebrateVisible = true);
          _pillCtrl.forward();
          _pulseCtrl.forward(from: 0.0);
        });
      }
    } else {
      if (noMotion) {
        _pillCtrl.value = 0.0;
        _pulseCtrl.value = 1.0;
      } else {
        _pillCtrl.reverse();
      }
    }
  }

  Offset? _measureReadTickCenter() {
    final stageObj = _stageKey.currentContext?.findRenderObject();
    final tickObj = _readTickKey.currentContext?.findRenderObject();
    if (stageObj is! RenderBox || !stageObj.hasSize) return null;
    if (tickObj is! RenderBox || !tickObj.hasSize) return null;
    return tickObj.localToGlobal(
      tickObj.size.center(Offset.zero),
      ancestor: stageObj,
    );
  }

  static double _seg(double ms, double from, double to, Curve curve) {
    if (ms <= from) return 0.0;
    if (ms >= to) return 1.0;
    return curve.transform((ms - from) / (to - from));
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final noMotion = hpNoMotion(context);
    final today = todayString();

    final water = Habit(
      id: 'welcome-demo-water',
      name: 'Drink water',
      kind: HabitKind.check,
      weight: 2,
      schedule: [Segment(today, everyDay)],
      startDate: today,
      icon: 'water',
      color: 'aqua',
      tileSize: 'compact',
      position: 0,
      updatedAt: 0,
    );
    final read = Habit(
      id: 'welcome-demo-read',
      name: 'Read 10 pages',
      kind: HabitKind.check,
      weight: 2,
      schedule: [Segment(today, everyDay)],
      startDate: today,
      icon: 'book',
      color: 'blue',
      tileSize: 'compact',
      position: 1,
      updatedAt: 0,
    );

    final waterEntry = _waterDone
        ? Entry(habitId: water.id, day: today, value: 100, updatedAt: 0)
        : null;
    final readEntry = _readDone
        ? Entry(habitId: read.id, day: today, value: 100, updatedAt: 0)
        : null;

    final scoredItems = <(int, int?)>[
      (water.weight, waterEntry?.value),
      (read.weight, readEntry?.value),
    ];
    final score = dayScore(scoredItems) ?? 0.0;
    final perfectNow = isPerfectDay(scoredItems);
    final showPerfectDecor = perfectNow && _celebrateVisible;

    final waterStreak = streaks(
      Plan(water),
      waterEntry != null ? {today: 100} : const {},
      today,
    );
    final readStreak = streaks(
      Plan(read),
      readEntry != null ? {today: 100} : const {},
      today,
    );

    final dayView = DayView(
      day: today,
      items: [DayItem(water, waterEntry), DayItem(read, readEntry)],
      score: score,
      done: (_waterDone ? 1 : 0) + (_readDone ? 1 : 0),
      logged: (_waterDone ? 1 : 0) + (_readDone ? 1 : 0),
      note: '',
    );

    final statsByHabit = <String, HabitStats>{
      water.id: HabitStats(
        currentStreak: waterStreak.current,
        bestStreak: waterStreak.best,
        rate7: null,
        rate30: null,
        rate90: null,
        totalDone: _waterDone ? 1 : 0,
      ),
      read.id: HabitStats(
        currentStreak: readStreak.current,
        bestStreak: readStreak.best,
        rate7: null,
        rate30: null,
        rate90: null,
        totalDone: _readDone ? 1 : 0,
      ),
    };

    final tiles = buildTodayHabitTiles(
      dayView,
      statsByHabit,
      [dayView],
      today: today,
      isDark: tokens.isDark,
    );

    // Build week bars through the real Today helper, gating today's crown on
    // showPerfectDecor so the crown pops cleanly as the ring reaches 100.
    final days = weekDates(today, 0);
    final todayIndex = weekdayIndex(today);
    final rawBars = buildWeekBars(
      days,
      today,
      const {},
      showPerfectDecor ? dayView : null,
      [water, read],
    );
    final bars = [
      for (final b in rawBars)
        WeekBarData(
          day: b.day,
          initial: b.initial,
          dateNum: b.dateNum,
          isFuture: b.isFuture,
          isToday: b.isToday,
          exactScore: b.isToday ? score : null,
          displayScore: b.isToday ? score.round() : 0,
          perfect: b.isToday && showPerfectDecor,
          due: b.due,
          complete: b.complete,
          semanticLabel: b.semanticLabel,
        ),
    ];

    final cardFill = tokens.isGlass
        ? tokens.card
        : (tokens.isDark ? tokens.card : tokens.panel);
    final cardBorder = tokens.isDark ? tokens.hairBorder : tokens.line;
    final mainRadius = BorderRadius.circular(30);
    final mainShadows = _mainCardShadows(tokens);

    final readColor = tiles[1].palette.color;
    final demoRipple = ExcludeSemantics(
      child: IgnorePointer(
        child: RepaintBoundary(
          child: AnimatedBuilder(
            animation: _demoCtrl,
            builder: (context, _) {
              if (_userTookOver || noMotion || !_demoCtrl.isAnimating) {
                return const SizedBox.shrink();
              }
              final ms = _demoCtrl.value * _cycleMs;
              if (ms < _pressStartMs || ms > _pressStartMs + 560.0) {
                return const SizedBox.shrink();
              }
              final t = _seg(
                ms,
                _pressStartMs,
                _pressStartMs + 560.0,
                Curves.easeOutCubic,
              );
              return CustomPaint(
                size: const Size.square(40),
                painter: _TickRipplePainter(progress: t, color: readColor),
              );
            },
          ),
        ),
      ),
    );

    return MediaQuery.withClampedTextScaling(
      maxScaleFactor: 1.25,
      child: Stack(
        key: _stageKey,
        clipBehavior: Clip.none,
        children: [
          // Reserve top room for the floating "Perfect day" pill (centred on the
          // card's top edge) and bottom room for the two depth cards peeking out.
          Padding(
            padding: EdgeInsets.only(
              top: widget.compact ? 14 : 18,
              bottom: widget.compact ? 14 : 20,
            ),
            child: Stack(
              clipBehavior: Clip.none,
              children: [
                // Furthest back stacked card (~50% opacity, peeks out ~20 dp)
                Positioned(
                  left: 28,
                  right: 28,
                  top: widget.compact ? 18 : 24,
                  bottom: widget.compact ? -14 : -20,
                  child: ExcludeSemantics(
                    child: IgnorePointer(
                      child: _DepthCard(
                        radius: 26,
                        fill: _depthCardFill(tokens, 0.50),
                        border: _depthCardBorder(tokens, 0.50),
                      ),
                    ),
                  ),
                ),

                // Middle stacked card (~80% opacity, peeks out ~10 dp)
                Positioned(
                  left: 14,
                  right: 14,
                  top: widget.compact ? 9 : 12,
                  bottom: widget.compact ? -7 : -10,
                  child: ExcludeSemantics(
                    child: IgnorePointer(
                      child: _DepthCard(
                        radius: 28,
                        fill: _depthCardFill(tokens, 0.80),
                        border: _depthCardBorder(tokens, 0.80),
                        shadows: tokens.isDark || tokens.isGlass
                            ? const []
                            : const [
                                BoxShadow(
                                  color: Color(0x0D0A0A0A),
                                  blurRadius: 16,
                                  spreadRadius: -4,
                                  offset: Offset(0, 8),
                                ),
                              ],
                      ),
                    ),
                  ),
                ),

                // Main interactive Today preview card
                HpFrost(
                  borderRadius: mainRadius,
                  sigma: tokens.surfaceBlurSigma,
                  topHighlight: tokens.hairTopHighlight,
                  shadows: mainShadows,
                  child: Container(
                    key: const ValueKey('hp-welcome-preview-card'),
                    decoration: BoxDecoration(
                      color: cardFill,
                      borderRadius: mainRadius,
                      border: Border.all(color: cardBorder, width: 1),
                    ),
                    padding: widget.compact
                        ? const EdgeInsets.fromLTRB(16, 16, 16, 14)
                        : const EdgeInsets.fromLTRB(18, 22, 18, 18),
                    child: Column(
                      mainAxisSize: MainAxisSize.min,
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        // Header: "Today" / "Dec." + 60 dp Score ring with pulse
                        Row(
                          crossAxisAlignment: CrossAxisAlignment.center,
                          children: [
                            Expanded(
                              child: Column(
                                crossAxisAlignment: CrossAxisAlignment.start,
                                mainAxisSize: MainAxisSize.min,
                                children: [
                                  Text(
                                    'Today',
                                    maxLines: 1,
                                    overflow: TextOverflow.ellipsis,
                                    style: HpType.body(
                                      14,
                                      weight: FontWeight.w500,
                                      color: tokens.mute,
                                      height: 1.15,
                                    ),
                                  ),
                                  const SizedBox(height: 1),
                                  FittedBox(
                                    fit: BoxFit.scaleDown,
                                    alignment: Alignment.centerLeft,
                                    child: HpPageTitle(
                                      shortMonthName(today),
                                      fontSize: widget.compact ? 30 : 34,
                                      letterSpacing: -0.7,
                                      maxLines: 1,
                                    ),
                                  ),
                                ],
                              ),
                            ),
                            const SizedBox(width: 8),
                            Stack(
                              clipBehavior: Clip.none,
                              alignment: Alignment.center,
                              children: [
                                if (!noMotion)
                                  Positioned.fill(
                                    child: ExcludeSemantics(
                                      child: IgnorePointer(
                                        child: RepaintBoundary(
                                          child: AnimatedBuilder(
                                            animation: _pulseCtrl,
                                            builder: (context, _) {
                                              if (_pulseCtrl.value >= 0.999) {
                                                return const SizedBox.shrink();
                                              }
                                              return CustomPaint(
                                                painter: _ScorePulsePainter(
                                                  progress: _pulseCtrl.value,
                                                  color: tokens.acc,
                                                ),
                                              );
                                            },
                                          ),
                                        ),
                                      ),
                                    ),
                                  ),
                                HpScoreRing(
                                  key: const ValueKey('hp-welcome-score-ring'),
                                  score: score,
                                  size: widget.compact ? 54 : 60,
                                  strokeWidth: 5,
                                  duration: _userTookOver
                                      ? const Duration(milliseconds: 700)
                                      : const Duration(milliseconds: 900),
                                  semanticLabel: 'Daily score ${score.round()}',
                                ),
                              ],
                            ),
                          ],
                        ),

                        SizedBox(height: widget.compact ? 8 : 12),

                        // Real Today week strip (Mon–Sun, today selected, gold crown)
                        TodayWeekStripRow(
                          key: const ValueKey('hp-welcome-week-strip'),
                          bars: bars,
                          selectedIndex: todayIndex,
                        ),

                        SizedBox(height: widget.compact ? 10 : 14),

                        // Two real Today habit tiles side by side
                        IntrinsicHeight(
                          child: Row(
                            crossAxisAlignment: CrossAxisAlignment.stretch,
                            children: [
                              Expanded(
                                child: TodayHabitTileCard(
                                  key: const ValueKey('hp-welcome-tile-water'),
                                  tile: tiles[0],
                                  tickPressedScale: 0.90,
                                  tickSemanticLabel: 'Tick Drink water',
                                  onTick: () => _onUserToggleHabit(true),
                                ),
                              ),
                              const SizedBox(width: 10),
                              Expanded(
                                child: TodayHabitTileCard(
                                  key: const ValueKey('hp-welcome-tile-read'),
                                  tile: tiles[1],
                                  tickButtonKey: _readTickKey,
                                  tickPressedScale: 0.90,
                                  tickForcedPressed: _demoPressing,
                                  tickUnderlay: demoRipple,
                                  tickSemanticLabel: 'Tick Read 10 pages',
                                  onTick: () => _onUserToggleHabit(false),
                                ),
                              ),
                            ],
                          ),
                        ),
                      ],
                    ),
                  ),
                ),
              ],
            ),
          ),

          // Floating "Perfect day" pill centred on the main card's top edge.
          Positioned(
            top: 0,
            left: 0,
            right: 0,
            child: Center(
              child: IgnorePointer(
                child: ExcludeSemantics(
                  excluding: !showPerfectDecor,
                  child: AnimatedBuilder(
                    animation: _pillCtrl,
                    builder: (context, child) {
                      final v = _pillCtrl.value;
                      if (v <= 0.001) return const SizedBox.shrink();
                      final forward =
                          _pillCtrl.status != AnimationStatus.reverse;
                      final curved = noMotion
                          ? v
                          : (forward
                                ? HpCurves.springSoft.transform(v)
                                : Curves.easeInCubic.transform(v));
                      final scale = (0.78 + 0.22 * curved).clamp(0.0, 1.15);
                      final dy = 10.0 * (1.0 - curved.clamp(0.0, 1.15));
                      final opacity = (v * 1.4).clamp(0.0, 1.0);
                      return Opacity(
                        opacity: opacity,
                        child: Transform.translate(
                          offset: Offset(0, dy),
                          child: Transform.scale(scale: scale, child: child),
                        ),
                      );
                    },
                    child: _PerfectDayPill(tokens: tokens),
                  ),
                ),
              ),
            ),
          ),

          // Demo touch indicator overlay (purely decorative, excluded from semantics).
          if (!noMotion)
            Positioned.fill(
              child: ExcludeSemantics(
                child: IgnorePointer(
                  child: RepaintBoundary(
                    child: AnimatedBuilder(
                      animation: _demoCtrl,
                      builder: (context, _) {
                        if (_userTookOver || !_demoCtrl.isAnimating) {
                          return const SizedBox.shrink();
                        }
                        final ms = _demoCtrl.value * _cycleMs;
                        if (ms < _glideStartMs || ms > _driftEndMs) {
                          return const SizedBox.shrink();
                        }
                        return LayoutBuilder(
                          builder: (context, constraints) {
                            final target =
                                _measureReadTickCenter() ??
                                Offset(
                                  constraints.maxWidth * 0.78,
                                  constraints.maxHeight * 0.72,
                                );
                            final start = target + const Offset(72, 92);
                            final end = target + const Offset(48, 62);

                            late Offset pos;
                            var scale = 1.0;
                            var opacity = 1.0;
                            var pressStrength = 0.0;

                            if (ms < _glideEndMs) {
                              final t = _seg(
                                ms,
                                _glideStartMs,
                                _glideEndMs,
                                Curves.easeOutCubic,
                              );
                              pos = Offset.lerp(start, target, t)!;
                              opacity = _seg(
                                ms,
                                _glideStartMs,
                                _glideStartMs + 220.0,
                                Curves.easeOut,
                              );
                            } else if (ms < _pressStartMs) {
                              pos = target;
                            } else if (ms < _releaseMs) {
                              pos = target;
                              final t = _seg(
                                ms,
                                _pressStartMs,
                                _pressStartMs + 110.0,
                                Curves.easeOut,
                              );
                              scale = 1.0 - 0.22 * t; // shrinks to 0.78
                              pressStrength = t;
                            } else if (ms < _driftStartMs) {
                              pos = target;
                              final t = _seg(
                                ms,
                                _releaseMs,
                                _releaseMs + 150.0,
                                Curves.easeOut,
                              );
                              scale = 0.78 + 0.22 * t;
                              pressStrength = 1.0 - t;
                            } else {
                              final t = _seg(
                                ms,
                                _driftStartMs,
                                _driftEndMs,
                                Curves.easeInCubic,
                              );
                              pos = Offset.lerp(target, end, t)!;
                              opacity = 1.0 - t;
                            }

                            return CustomPaint(
                              painter: _TouchIndicatorPainter(
                                center: pos,
                                scale: scale,
                                opacity: opacity,
                                pressStrength: pressStrength,
                                isDark: tokens.isDark,
                              ),
                            );
                          },
                        );
                      },
                    ),
                  ),
                ),
              ),
            ),
        ],
      ),
    );
  }

  static Color _depthCardFill(HpTokens tokens, double strength) {
    if (tokens.isGlass) {
      return Colors.white.withValues(alpha: 0.05 * strength);
    }
    if (tokens.isDark) {
      return tokens.card.withValues(alpha: strength);
    }
    return tokens.panel.withValues(alpha: strength);
  }

  static Color _depthCardBorder(HpTokens tokens, double strength) {
    final base = tokens.isDark ? tokens.hairBorder : tokens.line;
    return base.withValues(alpha: (base.a * strength * 0.7).clamp(0.0, 1.0));
  }

  static List<BoxShadow> _mainCardShadows(HpTokens tokens) {
    if (tokens.id == HpThemeId.black) return const [];
    if (tokens.isDark) {
      return const [
        BoxShadow(
          color: Color(0x38000000),
          blurRadius: 24,
          spreadRadius: -4,
          offset: Offset(0, 12),
        ),
        BoxShadow(
          color: Color(0x47000000),
          blurRadius: 48,
          spreadRadius: -10,
          offset: Offset(0, 24),
        ),
      ];
    }
    return const [
      BoxShadow(color: Color(0x080A0A0A), blurRadius: 3, offset: Offset(0, 1)),
      BoxShadow(
        color: Color(0x0C0A0A0A),
        blurRadius: 24,
        spreadRadius: -4,
        offset: Offset(0, 12),
      ),
      BoxShadow(
        color: Color(0x0E0A0A0A),
        blurRadius: 56,
        spreadRadius: -12,
        offset: Offset(0, 28),
      ),
    ];
  }
}

class _DepthCard extends StatelessWidget {
  const _DepthCard({
    required this.radius,
    required this.fill,
    required this.border,
    this.shadows = const [],
  });

  final double radius;
  final Color fill;
  final Color border;
  final List<BoxShadow> shadows;

  @override
  Widget build(BuildContext context) {
    return DecoratedBox(
      decoration: BoxDecoration(
        color: fill,
        borderRadius: BorderRadius.circular(radius),
        border: Border.all(color: border, width: 1),
        boxShadow: shadows,
      ),
    );
  }
}

class _PerfectDayPill extends StatelessWidget {
  const _PerfectDayPill({required this.tokens});

  final HpTokens tokens;

  @override
  Widget build(BuildContext context) {
    final fill = tokens.isGlass ? tokens.sheetBg : tokens.raise;
    final border = tokens.isDark ? tokens.raiseBorder : tokens.line;
    final shadows = tokens.id == HpThemeId.black
        ? const <BoxShadow>[]
        : [
            BoxShadow(
              color: Colors.black.withValues(
                alpha: tokens.isDark ? 0.45 : 0.10,
              ),
              blurRadius: 16,
              spreadRadius: -2,
              offset: const Offset(0, 6),
            ),
            BoxShadow(
              color: Colors.black.withValues(
                alpha: tokens.isDark ? 0.25 : 0.05,
              ),
              blurRadius: 4,
              offset: const Offset(0, 1),
            ),
          ];

    return Container(
      key: const ValueKey('hp-welcome-perfect-pill'),
      constraints: const BoxConstraints(minHeight: 36),
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 7),
      decoration: BoxDecoration(
        color: fill,
        borderRadius: BorderRadius.circular(999),
        border: Border.all(color: border, width: 1),
        boxShadow: shadows,
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          HpCrownIcon(size: 16, color: tokens.gold),
          const SizedBox(width: 7),
          Text(
            'Perfect day',
            maxLines: 1,
            style: HpType.body(
              14,
              weight: FontWeight.w700,
              color: tokens.ink,
              height: 1.1,
            ),
          ),
        ],
      ),
    );
  }
}

/// Single orange pulse ring expanding from the 60 dp score ring when reaching
/// 100, then fading out cleanly.
class _ScorePulsePainter extends CustomPainter {
  const _ScorePulsePainter({required this.progress, required this.color});

  final double progress;
  final Color color;

  @override
  void paint(Canvas canvas, Size size) {
    final t = Curves.easeOutCubic.transform(progress.clamp(0.0, 1.0));
    final center = size.center(Offset.zero);
    final baseR = math.min(size.width, size.height) / 2;
    final radius = baseR + 18.0 * t;
    final alpha = 0.65 * (1.0 - t);
    if (alpha <= 0.005) return;
    canvas.drawCircle(
      center,
      radius,
      Paint()
        ..color = color.withValues(alpha: alpha)
        ..style = PaintingStyle.stroke
        ..strokeWidth = 2.6 - 1.4 * t,
    );
  }

  @override
  bool shouldRepaint(_ScorePulsePainter old) =>
      old.progress != progress || old.color != color;
}

/// Habit-colour ripple expanding behind the demo tick button on press.
class _TickRipplePainter extends CustomPainter {
  const _TickRipplePainter({required this.progress, required this.color});

  final double progress;
  final Color color;

  @override
  void paint(Canvas canvas, Size size) {
    final center = size.center(Offset.zero);
    final baseR = size.shortestSide / 2;
    final radius = baseR * (0.9 + 0.95 * progress);
    final alpha = 0.34 * (1.0 - progress);
    if (alpha <= 0.005) return;
    canvas.drawCircle(
      center,
      radius,
      Paint()..color = color.withValues(alpha: alpha),
    );
  }

  @override
  bool shouldRepaint(_TickRipplePainter old) =>
      old.progress != progress || old.color != color;
}

/// 38 px translucent screen-recording style touch indicator with a 2 px white
/// ring and soft drop shadow.
class _TouchIndicatorPainter extends CustomPainter {
  const _TouchIndicatorPainter({
    required this.center,
    required this.scale,
    required this.opacity,
    required this.pressStrength,
    required this.isDark,
  });

  final Offset center;
  final double scale;
  final double opacity;
  final double pressStrength;
  final bool isDark;

  @override
  void paint(Canvas canvas, Size size) {
    if (opacity <= 0.01) return;
    final r = 19.0 * scale;

    // Soft drop shadow
    canvas.drawCircle(
      center + const Offset(0, 4),
      r,
      Paint()
        ..color = Colors.black.withValues(alpha: 0.20 * opacity)
        ..maskFilter = const MaskFilter.blur(BlurStyle.normal, 7),
    );

    // Translucent fill (darkens on press)
    final fillBase = isDark ? Colors.white : const Color(0xFF0A0A0A);
    final fillAlpha =
        (isDark ? 0.28 + 0.22 * pressStrength : 0.32 + 0.24 * pressStrength) *
        opacity;
    canvas.drawCircle(
      center,
      r,
      Paint()..color = fillBase.withValues(alpha: fillAlpha.clamp(0.0, 1.0)),
    );

    // 2 px crisp white ring
    canvas.drawCircle(
      center,
      r - 1.0,
      Paint()
        ..color = Colors.white.withValues(alpha: 0.92 * opacity)
        ..style = PaintingStyle.stroke
        ..strokeWidth = 2.0,
    );
  }

  @override
  bool shouldRepaint(_TouchIndicatorPainter old) =>
      old.center != center ||
      old.scale != scale ||
      old.opacity != opacity ||
      old.pressStrength != pressStrength ||
      old.isDark != isDark;
}
