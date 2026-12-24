import 'dart:math' as math;

import 'package:flutter/foundation.dart' show ValueListenable;
import 'package:flutter/gestures.dart';
import 'package:flutter/material.dart'; // ignore: deprecated_member_use
import 'package:flutter/physics.dart';

import '../app_controller.dart';
import '../core/dates.dart';
import '../data/device_feedback.dart';
import '../data/reminders.dart';
import 'habit_detail_screen.dart';
import 'habits_screen.dart';
import 'hp_icons.dart';
import 'hp_slide_pager.dart' show hpSlideFlingVelocity, hpSlideSpring;
import 'hp_theme.dart';
import 'journal_screen.dart';
import 'settings_screen.dart';
import 'stats_screen.dart';
import 'today_screen.dart';
import 'today_week_header.dart' show hpRunAmbientLoops;

/// The signed-in / guest app: five tabs with the Habits Pen floating frosted
/// bottom bar and fade blur strip.
class HomeShell extends StatefulWidget {
  const HomeShell({super.key});

  @override
  State<HomeShell> createState() => _HomeShellState();
}

/// Tab switch: the outgoing and incoming tabs slide side-by-side over 240 ms
/// using GPU layer translation (zero blank cover flash, zero tab rebuilds).
const _tabSwitchDuration = Duration(milliseconds: 240);

class _HomeShellState extends State<HomeShell> with TickerProviderStateMixin {
  int _tab = 0;

  /// Drives the tap tab switch. At rest it sits at 1.0: no cover, no offset.
  late final AnimationController _switch = AnimationController(
    vsync: this,
    duration: _tabSwitchDuration,
    value: 1.0,
  );

  /// Drives finger-following horizontal tab swipes (`-1..1` in page widths).
  late final AnimationController _drag = AnimationController.unbounded(
    vsync: this,
    value: 0.0,
  )..addListener(_syncBarDrag);

  /// Continuous tab index (`0..4`) while swiping so the bottom bar pill
  /// glides with the finger; null at rest or on taps.
  final ValueNotifier<double?> _barDragIndex = ValueNotifier<double?>(null);

  int? _dragIncoming;
  int _dragDir = 0;
  int? _swipeCommitTab;
  int _swipeSeq = 0;
  bool _dragging = false;
  bool _fingerSwipe = false;
  bool _childEdgeDriving = false;
  double _reducedDragDx = 0.0;
  double _viewportWidth = 1.0;
  bool _editingToday = false;

  int get _activeTab => _swipeCommitTab ?? _tab;

  /// Opacity of the cover (the page canvas drawn over the new tab, used only
  /// for Reduce motion's fade-only switch).
  late final _CoverOpacity _cover = _CoverOpacity(_switch);

  /// Whether the cover is mounted: only while a Reduce motion fade plays.
  final _coverShown = ValueNotifier<bool>(false);

  // The tab screens are made once and reused, so switching tabs doesn't
  // rebuild all five screens (it cost one 40-60 ms frame per switch on the
  // Pixel 7). Today is remade only when its day changes, when "Today" is
  // tapped while on it, or when the app comes back to the front.
  late final Widget _habitsTab = HabitsScreen(onOpenDay: _openDay);
  late final Widget _journalTab = const JournalScreen();
  late final Widget _statsTab = StatsScreen(
    onOpenDay: _openDay,
    onOpenHabits: _openHabits,
  );
  late final Widget _settingsTab = SettingsScreen(onOpenHabits: _openHabits);
  Widget? _todayTab;
  ({String? day, int refresh, int jump})? _todayTabFor;
  int _todayRefresh = 0;
  int _todayJumpSeq = 0;

  Widget _today() {
    final key = (day: _day, refresh: _todayRefresh, jump: _todayJumpSeq);
    if (_todayTab == null || _todayTabFor != key) {
      _todayTabFor = key;
      _todayTab = TodayScreen(
        day: _day,
        jumpTodaySeq: _todayJumpSeq,
        onDayChanged: _onDayChanged,
        onEditingChanged: (editing) => _editingToday = editing,
      );
    }
    return _todayTab!;
  }

  void _onDayChanged(String? day) => setState(() => _day = day);

  void _openHabits() => _selectTab(1);

  /// The day shown on the first tab; null means today.
  String? _day;

  AppController? _app;
  late final AppLifecycleListener _lifecycle;

  @override
  void initState() {
    super.initState();
    _switch.addStatusListener((_) => _coverShown.value = _switch.isAnimating);
    // Coming back to the app: fetch what changed elsewhere, pick up any
    // notification permission the user just changed in Android's settings,
    // and roll over to the new day if midnight passed meanwhile.
    _lifecycle = AppLifecycleListener(
      onResume: () {
        final app = AppScope.read(context);
        app.sync.sync();
        app.refreshReminders();
        setState(() => _todayRefresh++);
      },
    );
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    final app = AppScope.read(context);
    if (_app != app) {
      _app?.removeListener(_checkNotificationDeepLink);
      _app = app;
      app.addListener(_checkNotificationDeepLink);
    }
    if (app.hasPendingNotificationTarget) {
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted) _checkNotificationDeepLink();
      });
    }
  }

  @override
  void dispose() {
    _app?.removeListener(_checkNotificationDeepLink);
    _lifecycle.dispose();
    _switch.dispose();
    _drag.dispose();
    _barDragIndex.dispose();
    _coverShown.dispose();
    super.dispose();
  }

  void _syncBarDrag() {
    if (!_fingerSwipe || (_dragIncoming == null && _drag.value == 0.0)) {
      if (_barDragIndex.value != null) _barDragIndex.value = null;
      return;
    }
    final maxIdx = (HpBottomBar.destinations.length - 1).toDouble();
    final t = _drag.value.clamp(-1.0, 1.0);
    _barDragIndex.value = (_tab + t).clamp(0.0, maxIdx);
  }

  void _cancelTabSwipe() {
    if (!_dragging &&
        !_drag.isAnimating &&
        _dragIncoming == null &&
        _swipeCommitTab == null) {
      return;
    }
    _swipeSeq++;
    _dragging = false;
    _fingerSwipe = false;
    _childEdgeDriving = false;
    _drag.stop();
    _dragIncoming = null;
    _dragDir = 0;
    _swipeCommitTab = null;
    _drag.value = 0.0;
    _barDragIndex.value = null;
  }

  void _onTabDragStart(DragStartDetails _) {
    if (_activeTab == 0 && _editingToday) return;
    FocusManager.instance.primaryFocus?.unfocus();
    _switch.value = 1.0;
    _swipeSeq++;
    _drag.stop();
    if (_swipeCommitTab != null) {
      final prevTab = _tab;
      final committed = _swipeCommitTab!;
      final prevDir = _dragDir;
      final newDrag = (_drag.value.clamp(-1.0, 1.0) - prevDir).clamp(-1.0, 1.0);
      setState(() {
        _tab = committed;
        _swipeCommitTab = null;
        if (newDrag.abs() > 0.0001 && prevDir != 0) {
          _dragIncoming = prevTab;
          _dragDir = -prevDir;
        } else {
          _dragIncoming = null;
          _dragDir = 0;
        }
      });
      _drag.value = newDrag;
    }
    _dragging = true;
    _fingerSwipe = true;
    _reducedDragDx = 0.0;
  }

  void _driveEdgeDrag(DragUpdateDetails d) {
    if (_activeTab == 0 && _editingToday) return;
    if (!_dragging) {
      _childEdgeDriving = true;
      _onTabDragStart(
        DragStartDetails(
          globalPosition: d.globalPosition,
          localPosition: d.localPosition,
        ),
      );
    }
    _onTabDragUpdate(d);
  }

  void _endEdgeDrag(double primaryVelocity) {
    if (!_childEdgeDriving) return;
    _childEdgeDriving = false;
    if (_dragging) {
      _onTabDragEnd(DragEndDetails(primaryVelocity: primaryVelocity));
    }
  }

  void _onTabDragUpdate(DragUpdateDetails d) {
    if (!_dragging) return;
    if (hpNoMotion(context)) {
      _reducedDragDx += d.delta.dx;
      return;
    }
    final count = HpBottomBar.destinations.length;
    var tab = _tab;
    var t = _drag.value;
    final dt = -d.delta.dx / _viewportWidth;
    final atOuterEdge =
        (tab == 0 && t + dt < 0) || (tab == count - 1 && t + dt > 0);
    if (atOuterEdge) {
      t = (t + dt * 0.25).clamp(-0.08, 0.08);
    } else {
      t += dt;
      while (t >= 1.0 && tab < count - 1) {
        tab++;
        t -= 1.0;
      }
      while (t <= -1.0 && tab > 0) {
        tab--;
        t += 1.0;
      }
      if (tab == 0 && t < 0) {
        t = (t * 0.25).clamp(-0.08, 0.0);
      } else if (tab == count - 1 && t > 0) {
        t = (t * 0.25).clamp(0.0, 0.08);
      }
    }
    final dir = t > 0 ? 1 : (t < 0 ? -1 : 0);
    final candidate = dir == 0 ? null : tab + dir;
    final incoming = candidate != null && candidate >= 0 && candidate < count
        ? candidate
        : null;
    final nextDir = incoming == null ? 0 : dir;
    final crossed = tab != _tab;
    if (crossed) {
      DeviceFeedback.tick(enabled: hpHapticsOn(context));
      FocusManager.instance.primaryFocus?.unfocus();
    }
    if (crossed || incoming != _dragIncoming || nextDir != _dragDir) {
      setState(() {
        _tab = tab;
        _dragIncoming = incoming;
        _dragDir = nextDir;
      });
    }
    _drag.value = t;
    if (crossed) _syncBarDrag();
  }

  void _onTabDragEnd(DragEndDetails d) {
    if (!_dragging) return;
    _dragging = false;
    _childEdgeDriving = false;
    final count = HpBottomBar.destinations.length;
    final velocityPx = d.primaryVelocity ?? 0.0;

    if (hpNoMotion(context)) {
      int dir = 0;
      if (velocityPx.abs() > hpSlideFlingVelocity) {
        dir = velocityPx < 0 ? 1 : -1;
      } else if (_reducedDragDx.abs() > _viewportWidth * 0.25) {
        dir = _reducedDragDx < 0 ? 1 : -1;
      }
      final target = _tab + dir;
      if (dir != 0 && target >= 0 && target < count) {
        _selectTab(target);
      }
      return;
    }

    final t = _drag.value;
    final v = -velocityPx / _viewportWidth;
    final flingDir = velocityPx.abs() > hpSlideFlingVelocity
        ? v.sign.toInt()
        : 0;
    var end = 0;
    if (flingDir != 0) {
      end = (t == 0 || t.sign.toInt() == flingDir) ? flingDir : 0;
    } else if (t.abs() > 0.30) {
      end = t.sign.toInt();
    }
    final targetIdx = _tab + end;
    if (end != 0 && (targetIdx < 0 || targetIdx >= count)) end = 0;
    if (end != 0) {
      DeviceFeedback.tick(enabled: hpHapticsOn(context));
      FocusManager.instance.primaryFocus?.unfocus();
      setState(() {
        _dragIncoming = targetIdx;
        _dragDir = end;
        _swipeCommitTab = targetIdx;
      });
    }
    final seq = ++_swipeSeq;
    final sim = SpringSimulation(
      hpSlideSpring,
      _drag.value,
      end.toDouble(),
      v,
      tolerance: const Tolerance(distance: 0.001, velocity: 0.01),
    );
    _drag.animateWith(sim).then((_) {
      if (!mounted || _dragging || _swipeSeq != seq) return;
      final arrived = end != 0 && _dragIncoming != null ? _dragIncoming! : _tab;
      setState(() {
        _tab = arrived;
        _swipeCommitTab = null;
        _dragIncoming = null;
        _dragDir = 0;
      });
      _fingerSwipe = false;
      _drag.value = 0.0;
      _barDragIndex.value = null;
    });
  }

  void _checkNotificationDeepLink() {
    if (!mounted) return;
    final app = _app ?? AppScope.read(context);
    final target = app.takePendingNotificationTarget();
    if (target == null) return;
    _openFromNotification(target);
  }

  void _openFromNotification(ReminderTarget target) {
    Navigator.of(context).popUntil((route) => route.isFirst);
    _cancelTabSwipe();
    _switch.value = 1.0; // opened from a notification: no tab animation
    setState(() {
      _tab = 0;
      _day = null;
    });
    if (target.isHabit) {
      final app = _app ?? AppScope.read(context);
      final exists = app.repository.habits.any(
        (h) => h.id == target.id && !h.deleted,
      );
      if (exists) {
        WidgetsBinding.instance.addPostFrameCallback((_) {
          if (!mounted) return;
          Navigator.of(context).push<String>(
            MaterialPageRoute(
              builder: (_) =>
                  HabitDetailScreen(habitId: target.id, fromLabel: 'Today'),
            ),
          );
        });
      }
    }
  }

  /// Shows [day] on the Today tab (or follows today if [day] is today).
  void _openDay(String day) {
    _selectTab(
      0,
      dayOverride: day == todayString() ? null : day,
      forceSetDay: true,
    );
  }

  /// Plays the switch from tab [from] to tab [to]:
  /// - Normal motion: directional GPU-layer slide via [_TabSwipeStage] (zero
  ///   blank cover flash, zero tab rebuilds).
  /// - Reduce motion: 120 ms fade-only cover (no sliding).
  /// - OS Remove animations: instant switch.
  void _selectTab(int index, {String? dayOverride, bool forceSetDay = false}) {
    final from = _activeTab;
    final changed = index != from;
    if (!changed) {
      _cancelTabSwipe();
      setState(() {
        if (forceSetDay) {
          _day = dayOverride;
        } else if (index == 0) {
          // Tapping "Today" while on it returns to the current day.
          _day = null;
          _todayRefresh++;
          _todayJumpSeq++;
        }
        _tab = index;
      });
      return;
    }

    DeviceFeedback.tick(enabled: hpHapticsOn(context));
    FocusManager.instance.primaryFocus?.unfocus();

    if (MediaQuery.disableAnimationsOf(context)) {
      _cancelTabSwipe();
      _switch.value = 1.0;
      setState(() {
        if (forceSetDay) _day = dayOverride;
        _tab = index;
      });
      return;
    }

    if (hpNoMotion(context)) {
      _cancelTabSwipe();
      _cover.from = _switch.isAnimating ? _cover.value : 1.0;
      _switch.duration = hpFadeDuration(context, _tabSwitchDuration);
      _switch.forward(from: 0.0);
      setState(() {
        if (forceSetDay) _day = dayOverride;
        _tab = index;
      });
      return;
    }

    // Commit any in-flight swipe/tap cleanly before starting the new slide.
    if (_swipeCommitTab != null) {
      _tab = _swipeCommitTab!;
    }
    _swipeSeq++;
    _dragging = false;
    _fingerSwipe = false;
    _childEdgeDriving = false;
    _drag.stop();
    _drag.value = 0.0;
    _barDragIndex.value = null;

    final dir = index > from ? 1 : -1;
    final seq = _swipeSeq;
    setState(() {
      if (forceSetDay) _day = dayOverride;
      _dragIncoming = index;
      _dragDir = dir;
      _swipeCommitTab = index;
    });
    _drag
        .animateTo(
          dir.toDouble(),
          duration: _tabSwitchDuration,
          curve: Curves.easeOutCubic,
        )
        .then((_) {
          if (!mounted || _dragging || _swipeSeq != seq) return;
          setState(() {
            _tab = index;
            _swipeCommitTab = null;
            _dragIncoming = null;
            _dragDir = 0;
          });
          _drag.value = 0.0;
        });
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final tabs = [_today(), _habitsTab, _journalTab, _statsTab, _settingsTab];
    return PopScope(
      canPop: _activeTab == 0,
      onPopInvokedWithResult: (didPop, _) {
        if (didPop) return;
        if (_activeTab != 0) _selectTab(0);
      },
      child: Scaffold(
        resizeToAvoidBottomInset: false,
        backgroundColor: tokens.isGlass ? Colors.transparent : tokens.bg,
        body: Stack(
          fit: StackFit.expand,
          children: [
            // Tells the tabs (and their toasts) that the bar is on screen.
            RepaintBoundary(
              child: HpBottomBarScope(
                child: LayoutBuilder(
                  builder: (context, constraints) {
                    _viewportWidth = math.max(1.0, constraints.maxWidth);
                    return HpTabSwipeScope(
                      isTabSwiping: () => _dragging,
                      driveEdgeDrag: _driveEdgeDrag,
                      endEdgeDrag: _endEdgeDrag,
                      child: RawGestureDetector(
                        behavior: HitTestBehavior.translucent,
                        gestures: <Type, GestureRecognizerFactory>{
                          _TabSwipeHorizontalDragRecognizer:
                              GestureRecognizerFactoryWithHandlers<
                                _TabSwipeHorizontalDragRecognizer
                              >(
                                () => _TabSwipeHorizontalDragRecognizer(
                                  isActiveSwipe: () => _dragging,
                                  isBlocked: () =>
                                      _activeTab == 0 && _editingToday,
                                ),
                                (instance) {
                                  instance.isActiveSwipe = () => _dragging;
                                  instance.isBlocked = () =>
                                      _activeTab == 0 && _editingToday;
                                  instance.onStart = _onTabDragStart;
                                  instance.onUpdate = _onTabDragUpdate;
                                  instance.onEnd = _onTabDragEnd;
                                  instance.onCancel = () {
                                    if (_dragging) {
                                      _onTabDragEnd(
                                        DragEndDetails(primaryVelocity: 0),
                                      );
                                    }
                                  };
                                },
                              ),
                        },
                        child: _TabSwipeStage(
                          active: _tab,
                          incoming: _dragIncoming,
                          dir: _dragDir,
                          drag: _drag,
                          dragging: _dragging,
                          width: _viewportWidth,
                          children: tabs,
                        ),
                      ),
                    );
                  },
                ),
              ),
            ),
            // The page canvas over the new tab, fading out. Mounted only while
            // a switch plays.
            ValueListenableBuilder<bool>(
              valueListenable: _coverShown,
              builder: (context, shown, _) => shown
                  ? IgnorePointer(
                      key: const ValueKey('hp-tab-cover'),
                      child: FadeTransition(
                        opacity: _cover,
                        child: const HpBackdropFill(),
                      ),
                    )
                  : const SizedBox.shrink(),
            ),
            const Positioned(
              left: 0,
              right: 0,
              bottom: 0,
              child: IgnorePointer(child: HpBottomBarBlurStrip()),
            ),
            Positioned(
              left: 0,
              right: 0,
              bottom: 0,
              // Its own layer: the pill slide and icon pops repaint the bar
              // only, not the page behind it.
              child: RepaintBoundary(
                child: HpBottomBar(
                  selected: _activeTab,
                  dragIndex: _barDragIndex,
                  onSelect: _selectTab,
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// Multi-touch-safe horizontal drag recognizer for [HomeShell].
///
/// Uses [MultitouchDragStrategy.latestPointer] for jump-free finger handoff
/// and immediately claims additional pointers arriving while a tab swipe is
/// already active so finger 2 relays smoothly across nested pagers (such as
/// `Tiles` or `TodayRoutineCarousel`) without cancelling when finger 1 lifts.
class _TabSwipeHorizontalDragRecognizer
    extends HorizontalDragGestureRecognizer {
  _TabSwipeHorizontalDragRecognizer({
    required this.isActiveSwipe,
    required this.isBlocked,
  }) {
    multitouchDragStrategy = MultitouchDragStrategy.latestPointer;
  }

  bool Function() isActiveSwipe;
  bool Function() isBlocked;

  @override
  void addAllowedPointer(PointerDownEvent event) {
    super.addAllowedPointer(event);
    if (isBlocked()) {
      resolvePointer(event.pointer, GestureDisposition.rejected);
      return;
    }
    if (isActiveSwipe()) {
      resolvePointer(event.pointer, GestureDisposition.accepted);
    }
  }
}

/// Keeps all five tabs mounted (preserving scroll positions and state) while
/// rendering only [active] at rest, and [active] + [incoming] side-by-side in
/// separate compositor layers during a horizontal swipe.
class _TabSwipeStage extends StatelessWidget {
  const _TabSwipeStage({
    required this.active,
    required this.incoming,
    required this.dir,
    required this.drag,
    required this.dragging,
    required this.width,
    required this.children,
  });

  final int active;
  final int? incoming;
  final int dir;
  final Animation<double> drag;
  final bool dragging;
  final double width;
  final List<Widget> children;

  @override
  Widget build(BuildContext context) {
    return ClipRect(
      child: Stack(
        fit: StackFit.expand,
        children: [
          for (var i = 0; i < children.length; i++)
            _TabSwipeSlot(
              index: i,
              active: active,
              incoming: incoming,
              dir: dir,
              drag: drag,
              dragging: dragging,
              width: width,
              child: children[i],
            ),
        ],
      ),
    );
  }
}

class _TabSwipeSlot extends StatelessWidget {
  const _TabSwipeSlot({
    required this.index,
    required this.active,
    required this.incoming,
    required this.dir,
    required this.drag,
    required this.dragging,
    required this.width,
    required this.child,
  });

  static const _staticDrag = AlwaysStoppedAnimation<double>(0.0);

  final int index;
  final int active;
  final int? incoming;
  final int dir;
  final Animation<double> drag;
  final bool dragging;
  final double width;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    final isActive = index == active;
    final isIncoming = index == incoming;
    final visible = isActive || isIncoming;

    return Offstage(
      offstage: !visible,
      child: AnimatedBuilder(
        animation: visible ? drag : _staticDrag,
        builder: (context, inner) {
          final t = visible ? drag.value.clamp(-1.0, 1.0) : 0.0;
          final dx = isActive
              ? -t * width
              : isIncoming
              ? (dir - t) * width
              : 0.0;
          return Transform.translate(offset: Offset(dx, 0), child: inner);
        },
        child: RepaintBoundary(
          child: _TabSlot(
            active: visible,
            tickerEnabled: visible && !dragging,
            child: child,
          ),
        ),
      ),
    );
  }
}

/// The tab-switch cover's opacity: starts at [from] and fades to 0 as
/// [parent] runs from 0 to 1.
class _CoverOpacity extends Animation<double>
    with AnimationWithParentMixin<double> {
  _CoverOpacity(this.parent);

  @override
  final Animation<double> parent;

  double from = 1.0;

  @override
  double get value => from * (1 - Curves.easeOut.transform(parent.value));
}

/// One of the five tabs. Hidden tabs stay alive (they keep their scroll
/// position and state) but stop their animations and wait to redo work
/// until they are shown again ([HpTabActive]).
class _TabSlot extends StatelessWidget {
  const _TabSlot({
    required this.active,
    required this.tickerEnabled,
    required this.child,
  });

  final bool active;
  final bool tickerEnabled;
  final Widget child;

  @override
  Widget build(BuildContext context) => TickerMode(
    enabled: tickerEnabled,
    child: HpTabActive(active: active, child: child),
  );
}

/// 120 dp bottom fade & frosted blur strip sitting behind [HpBottomBar]
/// (`SPEC-components-and-motion.md` §2).
///
/// One blur band (15 Dec 2026). It reaches [hpStripBlurHeight] dp above the
/// bottom inset, so its top edge stays behind the bar (which starts 12 dp up
/// and is [hpBottomBarHeight] tall); above it the colour wash alone fades
/// the page out. Measured on a Galaxy A15 (Mali-G57, 90 Hz): Today took
/// 42 ms a frame with the 4 stepped bands used before, 26 ms with 2, and
/// 9.5 ms with 1 (no blur: 8.8 ms). Each band after the first cost the A15
/// 8-16 ms, with or without a shared `BackdropGroup`. On a Pixel 7 one band
/// and four cost the same (~7 ms). The only visible change is that the page
/// in the ~28 dp just above the bar is no longer faintly softened.
class HpBottomBarBlurStrip extends StatelessWidget {
  const HpBottomBarBlurStrip({super.key});

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final bottomInset = MediaQuery.paddingOf(context).bottom;
    final totalHeight = 120.0 + bottomInset;
    final wash = tokens.navBlurWash;
    return SizedBox(
      key: const ValueKey('hp-nav-blur-strip'),
      height: totalHeight,
      child: DecoratedBox(
        decoration: BoxDecoration(
          gradient: LinearGradient(
            begin: Alignment.bottomCenter,
            end: Alignment.topCenter,
            stops: const [0.0, 0.30, 0.72, 1.0],
            colors: [
              wash,
              wash,
              wash.withValues(alpha: wash.a * 0.45),
              wash.withValues(alpha: 0.0),
            ],
          ),
        ),
      ),
    );
  }
}

/// How far the strip's blur reaches above the bottom inset, in dp: below the
/// top of the bar (12 dp up, [hpBottomBarHeight] tall), so no blur edge shows.
const hpStripBlurHeight = 54.0;

/// The strip's blur, in Light, Dark and Liquid Glass (Black has none).
const hpStripBlurSigma = 4.5;

/// How long the bar's pill takes to slide to a newly chosen tab.
const hpNavPillDuration = Duration(milliseconds: 280);

/// How long the tab labels and icons take to change colour (in step with
/// the pill).
const hpNavColourDuration = Duration(milliseconds: 250);

/// Floating frosted bottom navigation bar across all 4 themes
/// (`SPEC-components-and-motion.md` §2 & `nav-lab.html`):
/// Today · Tiles · Journal · Stats · Settings, with a 52×30 sliding indicator
/// pill behind the active icon only and per-tab micro-animations on tab change.
class HpBottomBar extends StatelessWidget {
  const HpBottomBar({
    super.key,
    required this.selected,
    required this.onSelect,
    this.dragIndex,
  });

  final int selected;
  final ValueChanged<int> onSelect;

  /// Optional continuous tab index (`0..4`) while the user swipes between tabs.
  final ValueListenable<double?>? dragIndex;

  static const destinations = [
    (label: 'Today', icon: HpIconName.today),
    (label: 'Tiles', icon: HpIconName.tiles),
    (label: 'Journal', icon: HpIconName.journal),
    (label: 'Stats', icon: HpIconName.stats),
    (label: 'Settings', icon: HpIconName.settings),
  ];

  static const _barRadius = BorderRadius.all(Radius.circular(26));
  static const _pillRadius = BorderRadius.all(Radius.circular(15));
  static const _pillWidth = 52.0;
  static const _pillHeight = 30.0;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final bottomInset = MediaQuery.paddingOf(context).bottom;
    final screenWidth = MediaQuery.sizeOf(context).width;
    final barWidth = math.min(440.0, math.max(240.0, screenWidth - 24.0));
    final activeIndex = selected.clamp(0, destinations.length - 1);
    const barFloatBottom = 12.0;
    const innerEdge = 5.0; // 1 dp border + 4 dp horizontal bar padding

    // Clamp bar labels at 1.3× so all five 14 px labels stay crisp and never
    // overflow even at 2.0× system text scale on 360×640 screens.
    // The outer opaque Listener shields the entire bottom dock zone so no tap,
    // press, or drag anywhere on or around the bar can bleed through to tiles
    // underneath, while each _NavButton owns its full column (top border to
    // bottom skirt below the label) so tapping labels always switches tabs.
    return MediaQuery.withClampedTextScaling(
      maxScaleFactor: 1.3,
      child: Listener(
        key: const ValueKey('hp-bottom-bar-hit-shield'),
        behavior: HitTestBehavior.opaque,
        child: Padding(
          padding: EdgeInsets.fromLTRB(12, 0, 12, bottomInset),
          child: Center(
            heightFactor: 1,
            child: SizedBox(
              width: barWidth,
              child: Stack(
                clipBehavior: Clip.none,
                children: [
                  Positioned.fill(
                    bottom: barFloatBottom,
                    child: HpFrost(
                      borderRadius: _barRadius,
                      sigma: 0,
                      topHighlight: tokens.hairTopHighlight,
                      shadows: tokens.barShadows,
                      child: Container(
                        key: const ValueKey('hp-bottom-bar-surface'),
                        constraints: const BoxConstraints(
                          minHeight: hpBottomBarHeight,
                        ),
                        decoration: BoxDecoration(
                          color: tokens.isGlass ? tokens.sheetBg : tokens.srf,
                          borderRadius: _barRadius,
                          border: Border.all(
                            color: tokens.hairBorder,
                            width: 1,
                          ),
                        ),
                      ),
                    ),
                  ),
                  LayoutBuilder(
                    builder: (context, constraints) {
                      final count = destinations.length;
                      final innerWidth = math.max(
                        0.0,
                        constraints.maxWidth - innerEdge * 2,
                      );
                      final slot = innerWidth / count;
                      Widget pillFor(double pos, Duration dur) {
                        final indLeft =
                            innerEdge + slot * (pos + 0.5) - _pillWidth / 2;
                        return AnimatedPositioned(
                          duration: dur,
                          curve: HpCurves.navGlide,
                          left: indLeft,
                          top: 10.0, // 1 dp border + 9 dp top bar padding
                          width: _pillWidth,
                          height: _pillHeight,
                          child: IgnorePointer(
                            child: HpFrost(
                              borderRadius: _pillRadius,
                              topHighlight: tokens.raiseTopHighlight,
                              child: DecoratedBox(
                                key: const ValueKey('hp-nav-active-box'),
                                decoration: BoxDecoration(
                                  color: tokens.raise,
                                  borderRadius: _pillRadius,
                                  border: Border.all(
                                    color: tokens.raiseBorder,
                                    width: 1,
                                  ),
                                  boxShadow: tokens.raiseShadows,
                                ),
                              ),
                            ),
                          ),
                        );
                      }

                      final pill = dragIndex == null
                          ? pillFor(
                              activeIndex.toDouble(),
                              hpDuration(context, hpNavPillDuration),
                            )
                          : ValueListenableBuilder<double?>(
                              valueListenable: dragIndex!,
                              builder: (context, livePos, _) => pillFor(
                                livePos ?? activeIndex.toDouble(),
                                livePos != null
                                    ? Duration.zero
                                    : hpDuration(context, hpNavPillDuration),
                              ),
                            );

                      return Stack(
                        clipBehavior: Clip.none,
                        children: [
                          // 52×30 sliding indicator pill behind the active icon only.
                          pill,
                          Row(
                            children: [
                              for (var i = 0; i < count; i++)
                                SizedBox(
                                  width:
                                      slot +
                                      (i == 0 ? innerEdge : 0.0) +
                                      (i == count - 1 ? innerEdge : 0.0),
                                  child: _NavButton(
                                    key: ValueKey(
                                      'hp-nav-${destinations[i].label.toLowerCase()}',
                                    ),
                                    label: destinations[i].label,
                                    position: i + 1,
                                    total: count,
                                    icon: destinations[i].icon,
                                    active: i == activeIndex,
                                    padding: EdgeInsets.fromLTRB(
                                      i == 0 ? innerEdge : 0.0,
                                      10.0,
                                      i == count - 1 ? innerEdge : 0.0,
                                      9.0 + barFloatBottom,
                                    ),
                                    onTap: () => onSelect(i),
                                  ),
                                ),
                            ],
                          ),
                        ],
                      );
                    },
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

class _NavButton extends StatefulWidget {
  const _NavButton({
    super.key,
    required this.label,
    required this.position,
    required this.total,
    required this.icon,
    required this.active,
    required this.onTap,
    this.padding = EdgeInsets.zero,
  });

  final String label;
  final int position;
  final int total;
  final HpIconName icon;
  final bool active;
  final VoidCallback onTap;
  final EdgeInsets padding;

  @override
  State<_NavButton> createState() => _NavButtonState();
}

/// How long a tab's icon animation plays when the tab is chosen: 620 ms for
/// Today and Settings, 880 ms for Tiles, Journal and Stats (about 40% slower
/// than before; the owner, 12 Dec 2026: theirs felt too quick next to
/// Today's and Settings', which stay as they were).
Duration navIconMotionDuration(HpIconName icon) => switch (icon) {
  HpIconName.tiles ||
  HpIconName.journal ||
  HpIconName.stats => const Duration(milliseconds: 880),
  _ => const Duration(milliseconds: 620),
};

class _NavButtonState extends State<_NavButton>
    with SingleTickerProviderStateMixin {
  static bool _isSlow(HpIconName icon) =>
      navIconMotionDuration(icon) > navIconMotionDuration(HpIconName.today);

  Duration get _popDuration => navIconMotionDuration(widget.icon);

  late final AnimationController _pop = AnimationController(
    vsync: this,
    duration: _popDuration,
    value: 1.0,
  );
  bool _pressed = false;

  @override
  void didUpdateWidget(_NavButton oldWidget) {
    super.didUpdateWidget(oldWidget);
    _pop.duration = _popDuration;
    if (!oldWidget.active && widget.active) {
      if (!hpNoMotion(context) && hpRunAmbientLoops(context)) {
        _pop.forward(from: 0.0);
      } else {
        _pop.value = 1.0;
      }
    } else if (oldWidget.active && !widget.active) {
      _pop.value = 1.0;
    }
  }

  @override
  void dispose() {
    _pop.dispose();
    super.dispose();
  }

  void _setPressed(bool value) {
    if (_pressed == value) return;
    setState(() => _pressed = value);
  }

  /// Evaluates normalized progress `[0..1]` for an animation window `[startMs, endMs]`.
  double _window(int startMs, int endMs, Curve curve) {
    final ms = _pop.value * _popDuration.inMilliseconds;
    if (ms <= startMs) return 0.0;
    if (ms >= endMs) return 1.0;
    return curve.transform((ms - startMs) / (endMs - startMs));
  }

  HpIconMotionState? _motionState() {
    if (!widget.active || _pop.value >= 0.999) return null;
    return switch (widget.icon) {
      HpIconName.today => HpIconMotionState(
        koDraw: _window(120, 520, Curves.easeOut),
      ),
      HpIconName.tiles => HpIconMotionState(
        dpScales: [
          0.48 + 0.52 * _window(0, 460, HpCurves.springPop),
          0.48 + 0.52 * _window(70, 530, HpCurves.springPop),
          0.48 + 0.52 * _window(140, 600, HpCurves.springPop),
          0.48 + 0.52 * _window(140, 600, HpCurves.springPop),
        ],
      ),
      HpIconName.journal => HpIconMotionState(
        ribbonClip: _window(180, 860, const Cubic(0.2, 0.8, 0.2, 1.0)),
      ),
      HpIconName.stats => HpIconMotionState(
        barScales: [
          0.55 + 0.45 * _window(0, 560, HpCurves.springPop),
          0.55 + 0.45 * _window(80, 640, HpCurves.springPop),
          0.55 + 0.45 * _window(160, 720, HpCurves.springPop),
        ],
      ),
      HpIconName.settings => HpIconMotionState(
        knob1Dx: -7.0 * (1.0 - _window(0, 500, HpCurves.springKnob)),
        knob2Dx: 7.0 * (1.0 - _window(60, 560, HpCurves.springKnob)),
      ),
      _ => null,
    };
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final noMotion = hpNoMotion(context);
    final fade = hpFadeDuration(context, hpNavColourDuration);
    final targetColor = widget.active ? tokens.on2 : tokens.off;

    return Semantics(
      container: true,
      button: true,
      selected: widget.active,
      label: '${widget.label}, tab ${widget.position} of ${widget.total}',
      excludeSemantics: true,
      child: GestureDetector(
        behavior: HitTestBehavior.opaque,
        onTapDown: (_) => _setPressed(true),
        onTapUp: (_) => _setPressed(false),
        onTapCancel: () => _setPressed(false),
        onTap: widget.onTap,
        child: Padding(
          padding: widget.padding,
          child: ConstrainedBox(
            constraints: const BoxConstraints(minHeight: 50),
            child: TweenAnimationBuilder<Color?>(
              tween: ColorTween(end: targetColor),
              duration: fade,
              curve: HpCurves.navGlide,
              builder: (context, color, _) {
                final c = color ?? targetColor;
                return Column(
                  mainAxisSize: MainAxisSize.min,
                  mainAxisAlignment: MainAxisAlignment.start,
                  children: [
                    AnimatedScale(
                      scale: _pressed && !noMotion ? 0.9 : 1.0,
                      duration: noMotion
                          ? Duration.zero
                          : const Duration(milliseconds: 150),
                      curve: HpCurves.easeOut,
                      child: SizedBox(
                        width: 52,
                        height: 30,
                        child: Center(
                          child: AnimatedBuilder(
                            animation: _pop,
                            builder: (context, _) {
                              final tiltT = widget.active && _pop.value < 0.999
                                  ? _window(
                                      0,
                                      _isSlow(widget.icon) ? 560 : 420,
                                      HpCurves.easeTilt,
                                    )
                                  : 1.0;
                              final angle =
                                  -3.0 * (math.pi / 180.0) * (1.0 - tiltT);
                              final iconScale = 0.96 + 0.04 * tiltT;
                              Widget icon = HpIcon(
                                widget.icon,
                                size: 23,
                                strokeWidth: 1.8,
                                color: c,
                                active: widget.active,
                                fillColor: tokens.navFill,
                                accentColor: tokens.acc,
                                motionState: _motionState(),
                              );
                              if (angle.abs() > 0.0001 ||
                                  (iconScale - 1.0).abs() > 0.0001) {
                                icon = Transform(
                                  alignment: Alignment.bottomCenter,
                                  transform: Matrix4.identity()
                                    ..rotateZ(angle)
                                    ..scaleByDouble(
                                      iconScale,
                                      iconScale,
                                      1.0,
                                      1.0,
                                    ),
                                  child: icon,
                                );
                              }
                              return icon;
                            },
                          ),
                        ),
                      ),
                    ),
                    const SizedBox(height: 4),
                    FittedBox(
                      fit: BoxFit.scaleDown,
                      child: Text(
                        widget.label,
                        maxLines: 1,
                        style: HpType.body(
                          14,
                          weight: FontWeight.w600,
                          color: c,
                          height: 1.15,
                        ),
                      ),
                    ),
                  ],
                );
              },
            ),
          ),
        ),
      ),
    );
  }
}
