import 'dart:math' as math;

import 'package:flutter/material.dart'; // ignore: deprecated_member_use
import 'package:flutter/rendering.dart';

import '../core/models.dart';
import '../data/device_feedback.dart';
import '../data/routine.dart';
import 'hp_controls.dart';
import 'hp_icons.dart';
import 'hp_theme.dart';
import 'today_view.dart';

/// Minimum resting height of a Today Routine Snap Card (`SPEC-components-and-motion.md` §3).
const hpRoutineCardHeight = 164.0;

/// Horizontal Routine Snap Cards carousel (`PageView.builder`, `viewportFraction: 0.82`,
/// `padEnds: true`) starting centred on the next routine and preserving page
/// index across ticks. Side cards smoothly dim to `scale(0.96)` and `opacity(0.72)`.
/// Tapping a card header opens/closes its due habit rows in place with live
/// ticking: the footer's arrow turns over and the rows fold open or closed.
/// On today, a "Current" button beside the dots slides to the routine whose
/// time it is ([currentIndex], from `currentRoutineIndex`).
class TodayRoutineCarousel extends StatefulWidget {
  const TodayRoutineCarousel({
    super.key,
    required this.routines,
    this.day,
    this.isFuture = false,
    this.currentIndex,
    required this.onTickHabit,
    this.onEditRoutine,
  });

  final List<TodayRoutineCard> routines;
  final String? day;
  final bool isFuture;

  /// The routine whose time it is (today only); null hides "Current".
  final int? currentIndex;
  final ValueChanged<Habit> onTickHabit;
  final ValueChanged<HabitCategory>? onEditRoutine;

  @override
  State<TodayRoutineCarousel> createState() => _TodayRoutineCarouselState();
}

class _TodayRoutineCarouselState extends State<TodayRoutineCarousel>
    with AutomaticKeepAliveClientMixin {
  static const _viewportFraction = 0.82;

  @override
  bool get wantKeepAlive => true;

  static const _storageId = 'hp-routine-carousel';

  late PageController _pageCtrl;
  final ScrollController _dotsCtrl = ScrollController();
  late int _activeIdx;
  bool _initialized = false;
  bool _hadDueRoutines = false;
  bool _userPicked = false;
  bool _restoredStorage = false;
  final Set<String> _openIds = <String>{};
  final Map<int, double> _measuredHeights = <int, double>{};

  /// A card is folding open or closed: the carousel's height then follows
  /// the card frame by frame instead of easing after it.
  int _folding = 0;

  /// True while an edge overscroll drag on the last routine card is being
  /// forwarded to [HomeShell] to swipe smoothly from Today to Tiles.
  bool _forwardingTabDrag = false;

  static int _featuredOrFirst(List<TodayRoutineCard> routines) {
    final i = routines.indexWhere((r) => r.isFeatured);
    return i >= 0 ? i : 0;
  }

  int _defaultIndex(List<TodayRoutineCard> routines) {
    if (routines.isEmpty) return 0;
    final current = widget.currentIndex;
    if (current != null && current >= 0 && current < routines.length) {
      return current;
    }
    return _featuredOrFirst(routines);
  }

  @override
  void initState() {
    super.initState();
    _activeIdx = _defaultIndex(widget.routines);
    _initialized = widget.routines.isNotEmpty;
    _hadDueRoutines = widget.routines.any((r) => r.total > 0);
    _pageCtrl = PageController(
      initialPage: _activeIdx,
      viewportFraction: _viewportFraction,
      keepPage: false,
    );
    _scrollActiveDotIntoView(animate: false);
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_restoredStorage) return;
    _restoredStorage = true;
    final stored = PageStorage.maybeOf(context)
        ?.readState(context, identifier: _storageId);
    if (stored is Map &&
        stored['day'] == widget.day &&
        stored['index'] is int &&
        widget.routines.isNotEmpty) {
      final savedIdx = stored['index'] as int;
      final savedPicked = stored['userPicked'] == true;
      if (savedIdx >= 0 && savedIdx < widget.routines.length) {
        _userPicked = savedPicked;
        if (savedIdx != _activeIdx) {
          _activeIdx = savedIdx;
          _jumpToPage(_activeIdx);
          _scrollActiveDotIntoView(animate: false);
        }
      }
    }
    _saveStorage();
  }

  void _saveStorage() {
    if (!mounted) return;
    PageStorage.maybeOf(context)?.writeState(context, <String, Object?>{
      'day': widget.day,
      'index': _activeIdx,
      'userPicked': _userPicked,
    }, identifier: _storageId);
  }

  void _scrollActiveDotIntoView({bool animate = true}) {
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted || !_dotsCtrl.hasClients) return;
      final pos = _dotsCtrl.position;
      if (!pos.hasContentDimensions || pos.maxScrollExtent <= 0) return;
      // Each inactive dot takes 7 + 6 = 13 dp; the active dot is 18 + 6 = 24 dp.
      final activeCenter = _activeIdx * 13.0 + 12.0;
      final target = (activeCenter - pos.viewportDimension / 2).clamp(
        0.0,
        pos.maxScrollExtent,
      );
      if ((target - pos.pixels).abs() < 1.0) return;
      if (!animate || hpNoMotion(context)) {
        _dotsCtrl.jumpTo(target);
      } else {
        _dotsCtrl.animateTo(
          target,
          duration: const Duration(milliseconds: 240),
          curve: HpCurves.easeSlide,
        );
      }
    });
  }

  @override
  void didUpdateWidget(covariant TodayRoutineCarousel old) {
    super.didUpdateWidget(old);
    if (widget.routines.isEmpty) {
      _initialized = false;
      _hadDueRoutines = false;
      _userPicked = false;
      _activeIdx = 0;
      _measuredHeights.clear();
      _saveStorage();
      return;
    }
    final hasDue = widget.routines.any((r) => r.total > 0);
    if (!_initialized) {
      _initialized = true;
      _hadDueRoutines = hasDue;
      _activeIdx = _defaultIndex(widget.routines);
      _saveStorage();
      _jumpToPage(_activeIdx);
      _scrollActiveDotIntoView(animate: false);
      return;
    }
    if (widget.day != old.day) {
      // Switching to another day centres on that day's default routine again.
      _userPicked = false;
      _hadDueRoutines = hasDue;
      _openIds.clear();
      _measuredHeights.clear();
      _activeIdx = _defaultIndex(widget.routines);
      _saveStorage();
      _jumpToPage(_activeIdx);
      _scrollActiveDotIntoView(animate: false);
      return;
    }
    // During initial sync, routines can arrive before their due habits. Once
    // due habits land (and before the user picks a tab), centre on current.
    if (!_userPicked && !_hadDueRoutines && hasDue) {
      _hadDueRoutines = true;
      final next = _defaultIndex(widget.routines);
      if (next != _activeIdx) {
        _activeIdx = next;
        _saveStorage();
        _jumpToPage(_activeIdx);
        _scrollActiveDotIntoView(animate: false);
      }
      return;
    }
    if (hasDue) _hadDueRoutines = true;
    if (_activeIdx >= widget.routines.length) {
      _activeIdx = widget.routines.length - 1;
      _saveStorage();
      _jumpToPage(_activeIdx);
      _scrollActiveDotIntoView(animate: false);
    }
    // Preserve current page index across habit ticks, minute ticks, and scroll.
  }

  void _jumpToPage(int page) {
    if (_pageCtrl.hasClients) {
      _pageCtrl.jumpToPage(page);
    } else {
      _pageCtrl.dispose();
      _pageCtrl = PageController(
        initialPage: page,
        viewportFraction: _viewportFraction,
        keepPage: false,
      );
    }
  }

  void _animateToPage(int page) {
    final clamped = page.clamp(0, widget.routines.length - 1);
    if (clamped == _activeIdx) return;
    _userPicked = true;
    DeviceFeedback.tick(enabled: hpHapticsOn(context));
    if (!_pageCtrl.hasClients || hpNoMotion(context)) {
      setState(() => _activeIdx = clamped);
      _saveStorage();
      if (_pageCtrl.hasClients) _pageCtrl.jumpToPage(clamped);
      return;
    }
    final from = _pageCtrl.page ?? _activeIdx.toDouble();
    final distance = (clamped - from).abs();
    _pageCtrl.animateToPage(
      clamped,
      duration: currentSlideDuration(distance),
      // Several cards away: ease in and out so the pass reads as one glide.
      curve: distance > 1.5 ? Curves.easeInOutCubic : HpCurves.easeSlide,
    );
  }

  void _goCurrent() {
    final target = widget.currentIndex;
    if (target == null || target == _activeIdx) return;
    _animateToPage(target);
  }

  // No setState: a fold starts while the carousel itself rebuilds, and the
  // card's height reports (which rebuild the carousel) read the flag.
  void _onFold(bool running) {
    _folding = math.max(0, _folding + (running ? 1 : -1));
  }

  void _toggleOpen(TodayRoutineCard card, int index) {
    if (index != _activeIdx) {
      _animateToPage(index);
      return;
    }
    if (card.items.isEmpty) return;
    DeviceFeedback.tick(enabled: hpHapticsOn(context));
    setState(() {
      if (!_openIds.remove(card.id)) {
        _openIds.add(card.id);
      }
    });
  }

  void _recordHeight(int index, double height) {
    final prev = _measuredHeights[index];
    if (prev != null && (prev - height).abs() < 0.5) return;
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted) return;
      final existing = _measuredHeights[index];
      if (existing != null && (existing - height).abs() < 0.5) return;
      setState(() => _measuredHeights[index] = height);
    });
  }

  @override
  void dispose() {
    _pageCtrl.dispose();
    _dotsCtrl.dispose();
    super.dispose();
  }

  double _estimatedHeight(BuildContext context) {
    final scaler = MediaQuery.textScalerOf(context);
    final scale = scaler.scale(14) / 14.0;
    final active = _activeIdx.clamp(0, widget.routines.length - 1);
    final open = _openIds.contains(widget.routines[active].id);
    final rows = open ? widget.routines[active].items.length : 0;
    final base = math.max(hpRoutineCardHeight + 10, 174 * scale);
    return base + rows * math.max(49.0, 40 * scale);
  }

  @override
  Widget build(BuildContext context) {
    super.build(context);
    final routines = widget.routines;
    if (routines.isEmpty) return const SizedBox.shrink();

    final tokens = context.hp;
    final noMotion = hpNoMotion(context);
    final active = _activeIdx.clamp(0, routines.length - 1);
    final currentHeight = _measuredHeights[active] ?? _estimatedHeight(context);

    return Column(
      key: const ValueKey('hp-routine-carousel'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        AnimatedContainer(
          duration: noMotion || _folding > 0
              ? Duration.zero
              : const Duration(milliseconds: 300),
          curve: HpCurves.easeSlide,
          height: math.max(hpRoutineCardHeight + 8, currentHeight),
          child: NotificationListener<ScrollNotification>(
            onNotification: (notification) {
              final tabScope = HpTabSwipeScope.maybeOf(context);
              if (tabScope == null) return false;
              if (notification is ScrollStartNotification) {
                _forwardingTabDrag = false;
                return false;
              }
              if (notification is OverscrollNotification &&
                  notification.overscroll > 0 &&
                  _activeIdx >= routines.length - 1 &&
                  notification.dragDetails != null) {
                _forwardingTabDrag = true;
                tabScope.driveEdgeDrag(notification.dragDetails!);
                return true;
              }
              if (_forwardingTabDrag &&
                  notification is ScrollUpdateNotification &&
                  notification.dragDetails != null) {
                tabScope.driveEdgeDrag(notification.dragDetails!);
                return true;
              }
              if (_forwardingTabDrag && notification is ScrollEndNotification) {
                _forwardingTabDrag = false;
                tabScope.endEdgeDrag(
                  notification.dragDetails?.primaryVelocity ?? 0.0,
                );
                return true;
              }
              return false;
            },
            child: PageView.builder(
              controller: _pageCtrl,
              physics: routines.length <= 1
                  ? const NeverScrollableScrollPhysics()
                  : null,
              padEnds: true,
              itemCount: routines.length,
              onPageChanged: (index) {
                if (index != _activeIdx) {
                  _userPicked = true;
                  setState(() => _activeIdx = index);
                  _saveStorage();
                  _scrollActiveDotIntoView();
                }
              },
              itemBuilder: (context, i) {
                final card = routines[i];
                final isOpen =
                    _openIds.contains(card.id) && card.items.isNotEmpty;
                return AnimatedBuilder(
                  animation: _pageCtrl,
                  builder: (context, child) {
                    final page =
                        _pageCtrl.hasClients &&
                            _pageCtrl.position.haveDimensions
                        ? (_pageCtrl.page ?? _activeIdx.toDouble())
                        : _activeIdx.toDouble();
                    final dist = (i - page).abs().clamp(0.0, 1.0);
                    final scale = noMotion
                        ? (dist > 0.5 ? 0.96 : 1.0)
                        : 1.0 - 0.04 * dist;
                    final opacity = noMotion
                        ? (dist > 0.5 ? 0.72 : 1.0)
                        : 1.0 - 0.28 * dist;
                    return Opacity(
                      opacity: opacity,
                      child: Transform.scale(
                        scale: scale,
                        alignment: Alignment.topCenter,
                        child: child,
                      ),
                    );
                  },
                  // Cached pixels: swiping only fades and scales this layer.
                  child: RepaintBoundary(
                    child: SingleChildScrollView(
                      physics: const NeverScrollableScrollPhysics(),
                      child: _MeasureHeight(
                        onHeight: (h) => _recordHeight(i, h),
                        child: Padding(
                          padding: const EdgeInsets.symmetric(
                            horizontal: 5,
                            vertical: 4,
                          ),
                          child: ExcludeSemantics(
                            excluding: i != active,
                            child: _RoutineSnapCard(
                              card: card,
                              isActive: i == active,
                              isOpen: isOpen,
                              isFuture: widget.isFuture,
                              onToggleOpen: () => _toggleOpen(card, i),
                              onFold: _onFold,
                              onTickHabit: widget.onTickHabit,
                              onEditRoutine: widget.onEditRoutine,
                            ),
                          ),
                        ),
                      ),
                    ),
                  ),
                );
              },
            ),
          ),
        ),
        if (routines.length > 1) ...[
          SizedBox(height: widget.currentIndex == null ? 6 : 4),
          _RoutineControlsBar(
            key: const ValueKey('hp-routine-controls-bar'),
            hasCurrent: widget.currentIndex != null,
            dots: Semantics(
              container: true,
              label:
                  'Routine ${active + 1} of ${routines.length}, ${routines[active].name}',
              onIncrease: active < routines.length - 1
                  ? () => _animateToPage(active + 1)
                  : null,
              onDecrease: active > 0 ? () => _animateToPage(active - 1) : null,
              child: SingleChildScrollView(
                key: const ValueKey('hp-routine-dots-scroll'),
                controller: _dotsCtrl,
                scrollDirection: Axis.horizontal,
                child: Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    for (var i = 0; i < routines.length; i++)
                      GestureDetector(
                        key: ValueKey('hp-routine-dot-$i'),
                        excludeFromSemantics: true,
                        behavior: HitTestBehavior.opaque,
                        onTap: () => _animateToPage(i),
                        child: Padding(
                          padding: const EdgeInsets.symmetric(
                            horizontal: 3,
                            vertical: 6,
                          ),
                          child: AnimatedContainer(
                            duration: hpDuration(
                              context,
                              const Duration(milliseconds: 380),
                            ),
                            curve: HpCurves.easeSlide,
                            width: i == active ? 18 : 7,
                            height: 7,
                            decoration: BoxDecoration(
                              color: i == active ? tokens.acc : tokens.line2,
                              borderRadius: BorderRadius.circular(999),
                            ),
                          ),
                        ),
                      ),
                  ],
                ),
              ),
            ),
            current: widget.currentIndex == null
                ? null
                : _CurrentButton(
                    onCurrent: widget.currentIndex == active,
                    onTap: _goCurrent,
                  ),
          ),
        ],
      ],
    );
  }
}

class _RoutineSnapCard extends StatefulWidget {
  const _RoutineSnapCard({
    required this.card,
    required this.isActive,
    required this.isOpen,
    required this.isFuture,
    required this.onToggleOpen,
    required this.onFold,
    required this.onTickHabit,
    this.onEditRoutine,
  });

  final TodayRoutineCard card;
  final bool isActive;
  final bool isOpen;
  final bool isFuture;
  final VoidCallback onToggleOpen;

  /// Told when a fold (open or close) starts (true) and ends (false).
  final ValueChanged<bool> onFold;
  final ValueChanged<Habit> onTickHabit;
  final ValueChanged<HabitCategory>? onEditRoutine;

  @override
  State<_RoutineSnapCard> createState() => _RoutineSnapCardState();
}

class _RoutineSnapCardState extends State<_RoutineSnapCard>
    with SingleTickerProviderStateMixin {
  late final AnimationController _rowsCtrl = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 600),
    value: widget.isOpen ? 1.0 : 0.0,
  )..addStatusListener(_onRowsStatus);

  /// Rows still showing while they fold away.
  bool _closing = false;
  bool _folding = false;

  void _setFolding(bool value) {
    if (_folding == value) return;
    _folding = value;
    widget.onFold(value);
  }

  void _onRowsStatus(AnimationStatus status) {
    if (status == AnimationStatus.completed ||
        status == AnimationStatus.dismissed) {
      _setFolding(false);
      if (status == AnimationStatus.dismissed && _closing && mounted) {
        setState(() => _closing = false);
      }
    }
  }

  @override
  void didUpdateWidget(covariant _RoutineSnapCard old) {
    super.didUpdateWidget(old);
    if (!old.isOpen && widget.isOpen) {
      _closing = false;
      final count = widget.card.items.length;
      final totalMs = 320 + math.max(0, count - 1) * 40;
      _rowsCtrl.duration = Duration(milliseconds: totalMs);
      if (hpNoMotion(context)) {
        _rowsCtrl.value = 1.0;
      } else {
        _setFolding(true);
        _rowsCtrl.forward(from: 0.0);
      }
    } else if (old.isOpen && !widget.isOpen) {
      if (hpNoMotion(context)) {
        _closing = false;
        _rowsCtrl.value = 0.0;
      } else {
        _closing = true;
        _rowsCtrl.duration = const Duration(milliseconds: 220);
        _setFolding(true);
        _rowsCtrl.reverse(from: 1.0);
      }
    }
  }

  @override
  void dispose() {
    _setFolding(false);
    _rowsCtrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final r = widget.card;
    final routineColor = r.palette.color;
    final radius = BorderRadius.circular(24);
    final fill = r.allDone
        ? switch (tokens.id) {
            HpThemeId.light => Color.lerp(
              Color.lerp(tokens.hsrf, routineColor, 0.19)!,
              const Color(0xFF18181B),
              0.06,
            )!,
            HpThemeId.dark => Color.lerp(
              const Color(0xFF121215),
              routineColor,
              0.22,
            )!,
            HpThemeId.black => Color.lerp(
              const Color(0xFF0A0A0D),
              routineColor,
              0.20,
            )!,
            HpThemeId.glass => Color.lerp(
              const Color(0x3608080E),
              routineColor,
              0.22,
            )!,
          }
        : Color.lerp(tokens.hsrf, routineColor, 0.13)!;
    // #52525B (#3F3F46 when shaded done) on Light tinted surfaces guarantees >= 4.5:1 AA contrast.
    final mutedOnCard = tokens.isDark
        ? tokens.mute
        : r.allDone
        ? const Color(0xFF3F3F46)
        : const Color(0xFF52525B);
    final textScale = MediaQuery.textScalerOf(context).scale(14) / 14.0;
    final noMotion = hpNoMotion(context);

    final tintedPill =
        r.statusKind == RoutineStatusKind.countdown ||
        (r.statusKind == RoutineStatusKind.left && r.isFeatured);
    final isDonePill = r.statusKind == RoutineStatusKind.done;
    final pillBg = tintedPill
        ? routineColor.withValues(alpha: tokens.isDark ? 0.20 : 0.14)
        : isDonePill
        ? routineColor.withValues(alpha: tokens.isDark ? 0.20 : 0.15)
        : tokens.tint;
    final pillFg = tintedPill
        ? routineColor
        : isDonePill
        ? (tokens.isDark ? routineColor : const Color(0xFF27272A))
        : mutedOnCard;

    final statusPill = Container(
      key: ValueKey('hp-routine-status-${r.id}'),
      padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 5),
      decoration: BoxDecoration(
        color: pillBg,
        borderRadius: BorderRadius.circular(999),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          if (r.statusKind == RoutineStatusKind.done) ...[
            HpIcon(HpIconName.check, size: 14, strokeWidth: 2.2, color: pillFg),
            const SizedBox(width: 4),
          ],
          Flexible(
            child: Text(
              r.status,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: HpType.body(
                14,
                weight: FontWeight.w700,
                color: pillFg,
                height: 1.15,
              ),
            ),
          ),
        ],
      ),
    );

    final Widget iconTile = Container(
      width: 44,
      height: 44,
      decoration: BoxDecoration(
        color: routineColor.withValues(alpha: tokens.isDark ? 0.22 : 0.16),
        borderRadius: BorderRadius.circular(13),
      ),
      alignment: Alignment.center,
      child: HpIcon(
        r.icon,
        key: ValueKey('hp-routine-tile-icon-${r.id}'),
        size: 24,
        strokeWidth: 1.8,
        color: routineColor,
        active: r.allDone,
        fillColor: routineColor.withValues(alpha: 0.28),
        accentColor: routineColor,
      ),
    );

    final Widget interactiveIconTile =
        widget.isActive && widget.onEditRoutine != null
        ? HpPress(
            key: ValueKey('hp-routine-icon-btn-${r.id}'),
            pressedScale: 0.90,
            minTap: 48,
            semanticLabel: 'Edit ${r.name} routine',
            onTap: () => widget.onEditRoutine!(r.category),
            child: iconTile,
          )
        : iconTile;

    final timeText = FittedBox(
      fit: BoxFit.scaleDown,
      alignment: Alignment.centerLeft,
      child: Text.rich(
        TextSpan(
          children: r.timeRange.isAny
              ? [
                  TextSpan(
                    text: 'Any',
                    style: HpType.display(
                      24,
                      weight: FontWeight.w600,
                      color: tokens.ink,
                      letterSpacing: -0.4,
                      height: 1.1,
                    ),
                  ),
                ]
              : [
                  TextSpan(
                    text: r.timeRange.start,
                    style: HpType.display(
                      24,
                      weight: FontWeight.w600,
                      color: tokens.ink,
                      letterSpacing: -0.5,
                      height: 1.1,
                    ),
                  ),
                  if (r.timeRange.startAmpm.isNotEmpty)
                    TextSpan(
                      text: ' ${r.timeRange.startAmpm}',
                      style: HpType.body(
                        14,
                        weight: FontWeight.w600,
                        color: mutedOnCard,
                      ),
                    ),
                  if (r.timeRange.end != null) ...[
                    TextSpan(
                      text: ' – ',
                      style: HpType.display(
                        22,
                        weight: FontWeight.w400,
                        color: mutedOnCard,
                      ),
                    ),
                    TextSpan(
                      text: r.timeRange.end!,
                      style: HpType.display(
                        24,
                        weight: FontWeight.w600,
                        color: tokens.ink,
                        letterSpacing: -0.5,
                        height: 1.1,
                      ),
                    ),
                    if (r.timeRange.endAmpm.isNotEmpty)
                      TextSpan(
                        text: ' ${r.timeRange.endAmpm}',
                        style: HpType.body(
                          14,
                          weight: FontWeight.w600,
                          color: mutedOnCard,
                        ),
                      ),
                  ],
                ],
        ),
        key: ValueKey('hp-routine-time-${r.id}'),
        maxLines: 1,
      ),
    );

    final durationText = r.duration == null
        ? null
        : Text(
            r.duration!,
            key: ValueKey('hp-routine-duration-${r.id}'),
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: HpType.body(
              14,
              weight: FontWeight.w500,
              color: mutedOnCard,
              tabular: true,
            ),
          );

    final Widget timeRow = textScale >= 1.5 && durationText != null
        ? Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                crossAxisAlignment: CrossAxisAlignment.center,
                children: [
                  HpIcon(HpIconName.clock, size: 18, color: mutedOnCard),
                  const SizedBox(width: 8),
                  Expanded(
                    child: Align(
                      alignment: Alignment.centerLeft,
                      child: timeText,
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 2),
              Padding(
                padding: const EdgeInsets.only(left: 26),
                child: durationText,
              ),
            ],
          )
        : Row(
            crossAxisAlignment: CrossAxisAlignment.center,
            children: [
              HpIcon(HpIconName.clock, size: 18, color: mutedOnCard),
              const SizedBox(width: 8),
              Expanded(
                child: Align(alignment: Alignment.centerLeft, child: timeText),
              ),
              if (durationText != null) ...[
                const SizedBox(width: 8),
                Flexible(
                  flex: 0,
                  child: ConstrainedBox(
                    constraints: const BoxConstraints(maxWidth: 96),
                    child: durationText,
                  ),
                ),
              ],
            ],
          );

    final headerAndTime = HpPress(
      key: ValueKey('hp-routine-header-${r.id}'),
      pressedScale: 0.985,
      semanticLabel:
          '${r.name}, ${r.status}, ${r.finished} of ${r.total} habits'
          '${r.items.isNotEmpty ? (widget.isOpen ? ', tap to close' : ', tap to open') : ''}',
      onTap: widget.onToggleOpen,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        mainAxisSize: MainAxisSize.min,
        children: [
          LayoutBuilder(
            builder: (context, box) {
              final stackPill =
                  box.maxWidth < 260 ||
                  textScale >= 1.35 ||
                  r.status.length > 10;
              if (stackPill) {
                return Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      crossAxisAlignment: CrossAxisAlignment.center,
                      children: [
                        interactiveIconTile,
                        const SizedBox(width: 12),
                        Expanded(
                          child: Text(
                            r.name,
                            maxLines: 2,
                            overflow: TextOverflow.ellipsis,
                            style: HpType.display(
                              21,
                              weight: FontWeight.w600,
                              color: tokens.ink,
                              letterSpacing: -0.3,
                              height: 1.18,
                            ),
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: 8),
                    ConstrainedBox(
                      constraints: BoxConstraints(maxWidth: box.maxWidth),
                      child: statusPill,
                    ),
                  ],
                );
              }
              return Row(
                crossAxisAlignment: CrossAxisAlignment.center,
                children: [
                  interactiveIconTile,
                  const SizedBox(width: 12),
                  Expanded(
                    child: Text(
                      r.name,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: HpType.display(
                        21,
                        weight: FontWeight.w600,
                        color: tokens.ink,
                        letterSpacing: -0.3,
                        height: 1.18,
                      ),
                    ),
                  ),
                  const SizedBox(width: 8),
                  ConstrainedBox(
                    constraints: BoxConstraints(maxWidth: box.maxWidth * 0.45),
                    child: statusPill,
                  ),
                ],
              );
            },
          ),
          const SizedBox(height: 14),
          timeRow,
          const SizedBox(height: 18),
          SizedBox(
            width: double.infinity,
            child: Wrap(
              alignment: WrapAlignment.spaceBetween,
              crossAxisAlignment: WrapCrossAlignment.center,
              spacing: 8,
              runSpacing: 4,
              children: [
                r.total == 0
                    ? Text(
                        'No habits due',
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: HpType.body(
                          14,
                          weight: FontWeight.w500,
                          color: mutedOnCard,
                        ),
                      )
                    : HpRollingNumber(
                        key: ValueKey('hp-routine-count-${r.id}'),
                        value: r.finished,
                        suffix:
                            ' of ${r.total} ${r.total == 1 ? 'habit' : 'habits'}',
                        style: HpType.body(
                          14,
                          weight: FontWeight.w500,
                          color: mutedOnCard,
                        ),
                      ),
                if (r.total > 0)
                  Row(
                    key: ValueKey('hp-routine-toggle-${r.id}'),
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Flexible(
                        child: AnimatedSwitcher(
                          duration: hpFadeDuration(
                            context,
                            const Duration(milliseconds: 180),
                          ),
                          child: Text(
                            widget.isOpen ? 'Close' : 'Tap to open',
                            key: ValueKey(widget.isOpen),
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: HpType.body(
                              14,
                              weight: FontWeight.w500,
                              color: mutedOnCard,
                            ),
                          ),
                        ),
                      ),
                      const SizedBox(width: 4),
                      AnimatedRotation(
                        key: ValueKey('hp-routine-arrow-${r.id}'),
                        turns: widget.isOpen ? 0.5 : 0.0,
                        duration: noMotion
                            ? Duration.zero
                            : const Duration(milliseconds: 320),
                        curve: HpCurves.easeSlide,
                        child: HpIcon(
                          HpIconName.down,
                          size: 18,
                          strokeWidth: 2.0,
                          color: mutedOnCard,
                        ),
                      ),
                    ],
                  ),
              ],
            ),
          ),
        ],
      ),
    );

    return HpFrost(
      borderRadius: radius,
      sigma: tokens.surfaceBlurSigma,
      topHighlight: tokens.hairTopHighlight,
      child: AnimatedContainer(
        key: ValueKey('hp-routine-card-${r.id}'),
        duration: hpFadeDuration(context, const Duration(milliseconds: 280)),
        curve: HpCurves.easeSlide,
        constraints: const BoxConstraints(minHeight: hpRoutineCardHeight),
        padding: const EdgeInsets.all(16),
        decoration: BoxDecoration(
          color: fill,
          borderRadius: radius,
          border: Border.all(
            color: r.isFeatured
                ? routineColor
                : r.allDone
                ? routineColor.withValues(alpha: tokens.isDark ? 0.34 : 0.28)
                : tokens.hairBorder,
            width: r.isFeatured ? 2 : 1,
          ),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          mainAxisSize: MainAxisSize.min,
          children: [
            headerAndTime,
            if (widget.isOpen || _closing)
              AnimatedBuilder(
                animation: _rowsCtrl,
                builder: (context, _) {
                  final totalMs = (_rowsCtrl.duration?.inMilliseconds ?? 320)
                      .toDouble();
                  final elapsedMs = _rowsCtrl.value * totalMs;
                  // Opening: the block grows over the first 320 ms while the
                  // rows rise in turn. Closing: it folds away in 220 ms.
                  final heightFactor = noMotion
                      ? (widget.isOpen ? 1.0 : 0.0)
                      : _closing
                      ? Curves.easeInOutCubic.transform(_rowsCtrl.value)
                      : HpCurves.easeSlide.transform(
                          (elapsedMs / 320.0).clamp(0.0, 1.0),
                        );
                  return ClipRect(
                    clipper: const _FoldClipper(),
                    child: Align(
                      alignment: Alignment.topCenter,
                      heightFactor: heightFactor,
                      child: Column(
                        key: ValueKey('hp-routine-open-${r.id}'),
                        crossAxisAlignment: CrossAxisAlignment.stretch,
                        children: [
                          const SizedBox(height: 12),
                          for (var idx = 0; idx < r.items.length; idx++)
                            () {
                              final item = r.items[idx];
                              final done =
                                  isFinished(item.habit.kind, item.entry) &&
                                  (item.habit.kind != HabitKind.avoid ||
                                      (item.entry?.value ?? 0) >= 100);
                              final hColor = hpHabitColor(
                                item.habit.color,
                                tokens.isDark,
                              ).color;
                              final startMs = idx * 40.0;
                              final raw = noMotion
                                  ? 1.0
                                  : _closing
                                  ? (_rowsCtrl.value * 1.4 - 0.4).clamp(
                                      0.0,
                                      1.0,
                                    )
                                  : ((elapsedMs - startMs) / 320.0).clamp(
                                      0.0,
                                      1.0,
                                    );
                              final t = HpCurves.easeTilt.transform(raw);
                              return Opacity(
                                opacity: t,
                                child: Transform.translate(
                                  offset: Offset(0, 6.0 * (1.0 - t)),
                                  child: Column(
                                    crossAxisAlignment:
                                        CrossAxisAlignment.stretch,
                                    children: [
                                      Container(
                                        height: 1,
                                        color: tokens.line2.withValues(
                                          alpha: 0.7,
                                        ),
                                      ),
                                      HpPress(
                                        key: ValueKey(
                                          'hp-routine-row-${r.id}-${item.habit.id}',
                                        ),
                                        pressedScale: 0.98,
                                        minTap: 48,
                                        enabled: !widget.isFuture,
                                        toggled: done,
                                        semanticLabel:
                                            '${item.habit.name}, ${done ? 'done' : 'not done'}',
                                        onTap: widget.isFuture
                                            ? null
                                            : () => widget.onTickHabit(
                                                item.habit,
                                              ),
                                        child: ConstrainedBox(
                                          constraints: const BoxConstraints(
                                            minHeight: 48,
                                          ),
                                          child: Padding(
                                            padding: const EdgeInsets.symmetric(
                                              vertical: 6,
                                            ),
                                            child: Row(
                                              children: [
                                                _RowHabitIcon(
                                                  key: ValueKey(
                                                    'hp-routine-row-icon-${r.id}-${item.habit.id}',
                                                  ),
                                                  icon: hpHabitIcon(item.habit),
                                                  color: hColor,
                                                  done: done,
                                                ),
                                                const SizedBox(width: 10),
                                                Expanded(
                                                  child: Text(
                                                    item.habit.name,
                                                    maxLines: 2,
                                                    overflow:
                                                        TextOverflow.ellipsis,
                                                    style: HpType.body(
                                                      15,
                                                      weight: FontWeight.w500,
                                                      color: tokens.ink,
                                                    ),
                                                  ),
                                                ),
                                                const SizedBox(width: 12),
                                                HpTickCircle(
                                                  checked: done,
                                                  color: hColor,
                                                  size: 32,
                                                  disabled: widget.isFuture,
                                                ),
                                              ],
                                            ),
                                          ),
                                        ),
                                      ),
                                    ],
                                  ),
                                ),
                              );
                            }(),
                        ],
                      ),
                    ),
                  );
                },
              ),
          ],
        ),
      ),
    );
  }
}

/// Clips the folding rows at their bottom edge only, so a tick's halo can
/// still spread past the sides and top of its row.
class _FoldClipper extends CustomClipper<Rect> {
  const _FoldClipper();

  @override
  Rect getClip(Size size) =>
      Rect.fromLTRB(-40, -40, size.width + 40, size.height);

  @override
  bool shouldReclip(_FoldClipper oldClipper) => false;
}

/// A habit's own icon at the start of its row in an open routine card
/// (32 dp tinted circle, 18 dp icon; filled style once done), like the
/// Tiles timeline's chips.
class _RowHabitIcon extends StatelessWidget {
  const _RowHabitIcon({
    super.key,
    required this.icon,
    required this.color,
    required this.done,
  });

  final HpIconName icon;
  final Color color;
  final bool done;

  @override
  Widget build(BuildContext context) {
    return AnimatedContainer(
      duration: hpFadeDuration(context, const Duration(milliseconds: 200)),
      width: 32,
      height: 32,
      decoration: BoxDecoration(
        color: color.withValues(alpha: done ? 0.24 : 0.14),
        shape: BoxShape.circle,
      ),
      alignment: Alignment.center,
      child: HpIcon(
        icon,
        size: 18,
        color: color,
        active: done,
        fillColor: color.withValues(alpha: 0.25),
        accentColor: color,
      ),
    );
  }
}

/// "Current": slides the carousel to the routine whose time it is. Tinted
/// while another card is centred, quiet once the current one is.
class _CurrentButton extends StatelessWidget {
  const _CurrentButton({required this.onCurrent, required this.onTap});

  final bool onCurrent;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final fg = onCurrent ? tokens.mute : tokens.acc;
    return HpPress(
      key: const ValueKey('hp-routine-current'),
      pressedScale: 0.94,
      minTap: 44,
      semanticLabel: onCurrent
          ? 'Current routine, shown'
          : 'Show the current routine',
      onTap: onCurrent ? null : onTap,
      child: AnimatedContainer(
        duration: hpFadeDuration(context, const Duration(milliseconds: 220)),
        padding: const EdgeInsets.fromLTRB(9, 5, 12, 5),
        decoration: BoxDecoration(
          color: onCurrent
              ? Colors.transparent
              : tokens.acc.withValues(alpha: tokens.isDark ? 0.18 : 0.12),
          borderRadius: BorderRadius.circular(999),
          border: Border.all(
            color: onCurrent ? tokens.hairBorder : Colors.transparent,
          ),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            HpIcon(HpIconName.clock, size: 16, strokeWidth: 2.0, color: fg),
            const SizedBox(width: 5),
            Flexible(
              child: Text(
                'Current',
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: HpType.body(14, weight: FontWeight.w700, color: fg),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// How long the carousel takes to slide [distance] cards: 380 ms for one,
/// growing to at most 650 ms for far ones.
Duration currentSlideDuration(double distance) => Duration(
  milliseconds: (380 + (math.max(1.0, distance) - 1) * 90)
      .clamp(380, 650)
      .round(),
);

/// Reports a child's laid-out height so [TodayRoutineCarousel]'s `PageView`
/// animates smoothly when a Snap Card expands or when system text scales up.
class _MeasureHeight extends SingleChildRenderObjectWidget {
  const _MeasureHeight({required this.onHeight, required super.child});

  final ValueChanged<double> onHeight;

  @override
  RenderObject createRenderObject(BuildContext context) =>
      _RenderMeasureHeight(onHeight);

  @override
  void updateRenderObject(
    BuildContext context,
    _RenderMeasureHeight renderObject,
  ) {
    renderObject.onHeight = onHeight;
  }
}

class _RenderMeasureHeight extends RenderProxyBox {
  _RenderMeasureHeight(this.onHeight);

  ValueChanged<double> onHeight;
  double? _lastHeight;

  @override
  void performLayout() {
    super.performLayout();
    final h = child?.size.height;
    if (h != null && (_lastHeight == null || (_lastHeight! - h).abs() >= 0.5)) {
      _lastHeight = h;
      onHeight(h);
    }
  }
}

/// Lays out the routine dots and optional "Current" button in one row with
/// guaranteed clearance between them:
/// - Keeps the dots dead-centre on screen whenever they fit with room to spare.
/// - When there are many routines (or large text scale), constrains and clips
///   the horizontally-scrollable dots strictly to the left of "Current" so
///   they never overlap the button.
class _RoutineControlsBar extends MultiChildRenderObjectWidget {
  _RoutineControlsBar({
    super.key,
    required this.hasCurrent,
    required Widget dots,
    Widget? current,
  }) : super(children: [dots, ?current]);

  final bool hasCurrent;

  @override
  RenderObject createRenderObject(BuildContext context) =>
      _RenderRoutineControlsBar(hasCurrent);

  @override
  void updateRenderObject(
    BuildContext context,
    _RenderRoutineControlsBar renderObject,
  ) {
    renderObject.hasCurrent = hasCurrent;
  }
}

class _RoutineControlsParentData extends ContainerBoxParentData<RenderBox> {}

class _RenderRoutineControlsBar extends RenderBox
    with
        ContainerRenderObjectMixin<RenderBox, _RoutineControlsParentData>,
        RenderBoxContainerDefaultsMixin<RenderBox, _RoutineControlsParentData> {
  _RenderRoutineControlsBar(this._hasCurrent);

  bool _hasCurrent;
  bool get hasCurrent => _hasCurrent;
  set hasCurrent(bool value) {
    if (_hasCurrent == value) return;
    _hasCurrent = value;
    markNeedsLayout();
  }

  @override
  void setupParentData(RenderBox child) {
    if (child.parentData is! _RoutineControlsParentData) {
      child.parentData = _RoutineControlsParentData();
    }
  }

  @override
  void performLayout() {
    final width = constraints.maxWidth;
    final dots = firstChild;
    final current = dots == null ? null : childAfter(dots);
    final showCurrent = _hasCurrent && current != null;
    final sidePad = showCurrent ? 14.0 : 18.0;
    const gap = 10.0;

    var currentX = width - sidePad;
    var currentHeight = 0.0;
    if (showCurrent) {
      current.layout(
        BoxConstraints(maxWidth: math.max(0.0, width - sidePad * 2)),
        parentUsesSize: true,
      );
      currentX = math.max(sidePad, width - sidePad - current.size.width);
      currentHeight = current.size.height;
    }

    final singleRowDotsAvail = showCurrent
        ? currentX - gap - sidePad
        : math.max(0.0, width - sidePad * 2);
    final stackRows = showCurrent && singleRowDotsAvail < 48.0;

    if (stackRows) {
      var dotsHeight = 0.0;
      var dotsX = sidePad;
      if (dots != null) {
        dots.layout(
          BoxConstraints(maxWidth: math.max(0.0, width - sidePad * 2)),
          parentUsesSize: true,
        );
        dotsHeight = dots.size.height;
        dotsX = math.max(sidePad, (width - dots.size.width) / 2);
      }
      const rowGap = 6.0;
      final height = dotsHeight + rowGap + currentHeight;
      size = constraints.constrain(Size(width, height));
      if (dots != null) {
        (dots.parentData as _RoutineControlsParentData).offset = Offset(
          dotsX,
          0,
        );
      }
      (current.parentData as _RoutineControlsParentData).offset = Offset(
        currentX,
        dotsHeight + rowGap,
      );
      return;
    }

    final dotsMaxRight = showCurrent
        ? math.max(sidePad, currentX - gap)
        : math.max(sidePad, width - sidePad);
    final dotsAvail = math.max(0.0, singleRowDotsAvail);

    var dotsHeight = 0.0;
    var dotsX = sidePad;
    if (dots != null) {
      dots.layout(BoxConstraints(maxWidth: dotsAvail), parentUsesSize: true);
      dotsHeight = dots.size.height;
      final centeredX = (width - dots.size.width) / 2;
      if (centeredX >= sidePad && centeredX + dots.size.width <= dotsMaxRight) {
        dotsX = centeredX;
      } else {
        dotsX = sidePad + (dotsAvail - dots.size.width) / 2;
      }
    }

    final minHeight = showCurrent ? 44.0 : 0.0;
    final height = math.max(minHeight, math.max(dotsHeight, currentHeight));
    size = constraints.constrain(Size(width, height));

    if (dots != null) {
      (dots.parentData as _RoutineControlsParentData).offset = Offset(
        dotsX,
        (size.height - dots.size.height) / 2,
      );
    }
    if (showCurrent) {
      (current.parentData as _RoutineControlsParentData).offset = Offset(
        currentX,
        (size.height - current.size.height) / 2,
      );
    }
  }

  @override
  void paint(PaintingContext context, Offset offset) {
    defaultPaint(context, offset);
  }

  @override
  bool hitTestChildren(BoxHitTestResult result, {required Offset position}) {
    return defaultHitTestChildren(result, position: position);
  }
}
