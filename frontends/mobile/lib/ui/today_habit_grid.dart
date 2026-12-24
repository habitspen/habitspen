import 'dart:async';
import 'dart:math' as math;

import 'package:flutter/gestures.dart';
import 'package:flutter/material.dart'; // ignore: deprecated_member_use
import 'package:flutter/rendering.dart';
import 'package:flutter/services.dart';

import '../core/groups.dart';
import '../core/models.dart';
import '../data/device_feedback.dart';
import 'group_ui.dart';
import 'hp_controls.dart';
import 'hp_icons.dart';
import 'hp_slide_pager.dart';
import 'hp_theme.dart';
import 'today_view.dart';
import 'today_week_header.dart';

/// 2-column pure-Flutter masonry Today habit grid with wide & compact tiles,
/// animated streaks (`🔥` + roll/ignite/extinguish), Check TickCircle, Avoid
/// sliding Clean/Slip pill with 135° Slip stripes, Percent interactive fill
/// bar, and Edit Layout mode (jiggle, top-right resize badge, immediate-move
/// drag-to-reorder with FLIP slot swap & auto-scroll, plus accessible move).
class TodayHabitGrid extends StatefulWidget {
  const TodayHabitGrid({
    super.key,
    required this.habits,
    required this.hasAnyHabits,
    this.selectedDay,
    this.isFuture = false,
    this.editing,
    this.journalEntryCount = 0,
    this.onWriteToday,
    this.scrollController,
    required this.onTick,
    required this.onSetValue,
    required this.onSetTileSize,
    required this.onOpenHabit,
    required this.onAddHabit,
    this.onReorder,
    this.onMove,
    this.onEditingChanged,
    this.onDraggingChanged,
    this.completedFolded = false,
    this.onCompletedFoldedChanged,
    this.groups = const [],
    this.foldedGroups = const {},
    this.onGroupFoldedChanged,
  });

  final List<TodayHabitTile> habits;
  final bool hasAnyHabits;
  final String? selectedDay;
  final bool isFuture;
  final bool? editing;
  final int journalEntryCount;
  final VoidCallback? onWriteToday;
  final ScrollController? scrollController;
  final ValueChanged<TodayHabitTile> onTick;
  final void Function(TodayHabitTile tile, int value) onSetValue;
  final void Function(TodayHabitTile tile, String tileSize) onSetTileSize;
  final ValueChanged<TodayHabitTile> onOpenHabit;
  final VoidCallback onAddHabit;

  /// Persists a completed drag-to-reorder (ordered list of visible tiles).
  final ValueChanged<List<TodayHabitTile>>? onReorder;

  /// Accessible move fallback (-1 earlier, +1 later).
  final void Function(TodayHabitTile tile, int delta)? onMove;

  /// Notifies the parent when Edit layout mode opens or closes.
  final ValueChanged<bool>? onEditingChanged;

  /// Notifies the parent while a tile is actively being dragged so the
  /// surrounding scroll view can pause vertical scrolling cleanly.
  final ValueChanged<bool>? onDraggingChanged;

  /// Whether the Completed section starts folded (read once, when the grid
  /// is first shown; kept on this phone by the parent).
  final bool completedFolded;

  /// Called when the Completed heading is tapped, with the new folded state.
  final ValueChanged<bool>? onCompletedFoldedChanged;

  /// The groups, in the person's order (G19): the not-done tiles show
  /// ungrouped ones first, then each group with something left under its
  /// heading (G24). Done tiles share one Completed section.
  final List<HabitGroup> groups;

  /// The groups whose heading starts folded (read once, like
  /// [completedFolded]; kept on this phone by the parent, G26).
  final Set<String> foldedGroups;

  /// Called when a group's heading is tapped, with its new folded state.
  final void Function(String groupId, bool folded)? onGroupFoldedChanged;

  @override
  State<TodayHabitGrid> createState() => _TodayHabitGridState();
}

class _TodayHabitGridState extends State<TodayHabitGrid>
    with TickerProviderStateMixin {
  static const _gridGap = 12.0;
  static const _horizPad = 18.0;
  static const _topPad = 14.0;

  /// Space between the not-done tiles and the Completed heading.
  static const _partGap = 10.0;

  /// The Completed heading's id among Edit layout's grid children.
  static const _completedHeadingId = '__hp-completed-heading__';

  bool _editing = false;

  /// Whether the Completed section is folded (owner, 19 Dec 2026, `G2`).
  bool _completedFolded = false;

  /// The groups folded on Today (G26).
  late final Set<String> _foldedGroups = {...widget.foldedGroups};

  /// Group headings fading in, or out where they stood ([_headingGhosts]),
  /// while tiles move between the parts (G24).
  Set<String> _enteringHeadings = const {};
  List<_HeadingGhost> _headingGhosts = const [];

  /// Whether tiles coming into the not-done part rise from below (from
  /// Completed) or drop from above (a group's heading opening).
  bool _incompleteEnterFromBelow = true;

  List<HabitGroup>? _groupIdsFor;
  Set<String> _groupIdsCache = const {};

  /// The live groups' ids.
  Set<String> get _groupIds {
    if (!identical(_groupIdsFor, widget.groups)) {
      _groupIdsFor = widget.groups;
      _groupIdsCache = {for (final g in widget.groups) g.id};
    }
    return _groupIdsCache;
  }

  /// The group [tile]'s habit is in, if that group still exists.
  String? _groupOf(TodayHabitTile tile) => liveGroupId(tile.habit, _groupIds);

  static String _headingId(String groupId) => '__hp-group-heading-$groupId';
  static const _headingPrefix = '__hp-group-heading-';

  /// [tiles] in their parts' order (G19): ungrouped first, then each group
  /// in the person's order, the Habit order kept inside each.
  List<TodayHabitTile> _inParts(List<TodayHabitTile> tiles) {
    if (widget.groups.isEmpty) return tiles;
    final rank = {
      for (var i = 0; i < widget.groups.length; i++) widget.groups[i].id: i + 1,
    };
    final indexed = [for (var i = 0; i < tiles.length; i++) (i, tiles[i])];
    indexed.sort((a, b) {
      final ra = rank[_groupOf(a.$2)] ?? 0;
      final rb = rank[_groupOf(b.$2)] ?? 0;
      return ra != rb ? ra - rb : a.$1 - b.$1;
    });
    return [for (final e in indexed) e.$2];
  }

  /// [tiles] (in parts order) with each group's heading before its tiles;
  /// a folded group shows its heading only.
  List<_GridItem> _withHeadings(List<TodayHabitTile> tiles) {
    final byId = {for (final g in widget.groups) g.id: g};
    final out = <_GridItem>[];
    String? current;
    for (final t in tiles) {
      final g = _groupOf(t);
      if (g != null && g != current) out.add(_GridItem.heading(byId[g]!));
      current = g;
      if (g != null && _foldedGroups.contains(g)) continue;
      out.add(_GridItem.tile(t));
    }
    return out;
  }

  /// The groups that have something left to do (their headings show).
  Set<String> _incompleteGroups() => {
    for (final t in widget.habits)
      if (!t.complete || _holdingInIncomplete.contains(t.id))
        ?_groupOf(t),
  };

  Widget _groupHeading(HabitGroup group, {bool fadeIn = false}) {
    Widget heading = HpFoldHeading(
      key: ValueKey('hp-today-group-${group.id}'),
      title: group.name,
      open: !_foldedGroups.contains(group.id),
      onToggle: () => _toggleGroupFold(group),
    );
    if (fadeIn) {
      heading = _SectionHeaderFade(
        animation: _sectionCtrl,
        fadeIn: true,
        child: heading,
      );
    }
    return heading;
  }

  /// A group heading that just went (its group has nothing left), fading
  /// out where it stood.
  Widget _headingGhost(_HeadingGhost g) => Positioned(
    left: g.rect.left,
    top: g.rect.top,
    width: g.rect.width,
    child: IgnorePointer(
      child: ExcludeSemantics(
        child: _SectionHeaderFade(
          animation: _sectionCtrl,
          fadeIn: false,
          child: HpFoldHeading(
            title: g.group.name,
            open: !_foldedGroups.contains(g.group.id),
          ),
        ),
      ),
    ),
  );

  /// Folds or opens a group's heading. Outside Edit layout its tiles fade
  /// out (or in) while the tiles below glide.
  void _toggleGroupFold(HabitGroup group) {
    final fold = !_foldedGroups.contains(group.id);
    final animate =
        !_editing &&
        !widget.isFuture &&
        !hpNoMotion(context) &&
        !MediaQuery.disableAnimationsOf(context);
    if (animate) {
      if (_sectionCtrl.isAnimating) {
        _sectionCtrl.stop();
        _sectionCtrl.value = 1.0;
        _clearSectionTransition();
      }
      final prevRects = Map<String, Rect>.of(_incompleteRects);
      final groupTiles = [
        for (final t in widget.habits)
          if ((!t.complete || _holdingInIncomplete.contains(t.id)) &&
              _groupOf(t) == group.id)
            t,
      ];
      if (fold) {
        _incompleteGhosts = [
          for (final t in groupTiles)
            if (prevRects[t.id] != null)
              _ExitingTileGhost(tile: t, rect: prevRects[t.id]!),
        ];
        _enteringIncomplete = const {};
      } else {
        _incompleteGhosts = const [];
        _enteringIncomplete = {for (final t in groupTiles) t.id};
        _incompleteEnterFromBelow = false;
      }
      _incompleteFlip.arm(prevRects, _enteringIncomplete);
      _incompleteFromHeight = _incompleteHeight;
      _sectionCtrl
        ..duration = const Duration(milliseconds: 280)
        ..forward(from: 0.0);
    }
    setState(
      () => fold
          ? _foldedGroups.add(group.id)
          : _foldedGroups.remove(group.id),
    );
    widget.onGroupFoldedChanged?.call(group.id, fold);
  }

  /// Folds (towards 0) and opens (towards 1) the Completed tiles.
  late final AnimationController _foldCtrl = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 280),
  );

  /// Each tile's card, built once per change of the habits or of Edit layout
  /// and reused by every frame of the jiggle and reorder animations, which
  /// then only move it (its pixels are kept by a [RepaintBoundary]).
  final _cards = <String, Widget>{};

  // Jiggle: ±0.5° over 320 ms alternating (even tiles offset -160 ms).
  late final AnimationController _jiggle = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 320),
  );

  // Edit button check draw & tilt (420 ms) + resize badge spring pop.
  late final AnimationController _editAnim = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 420),
    value: 0.0,
  );

  // FLIP slot-swap animation (260 ms ease-slide) for neighbours shifting during drag.
  late final AnimationController _flipCtrl = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 260),
    value: 1.0,
  );

  static const _completeHoldDuration = Duration(milliseconds: 350);
  static const _completeGlideDuration = Duration(milliseconds: 650);
  static const _uncompleteGlideDuration = Duration(milliseconds: 550);

  // Smooth Incomplete ↔ Completed hide-and-reveal + neighbour glide.
  late final AnimationController _sectionCtrl = AnimationController(
    vsync: this,
    duration: _completeGlideDuration,
    value: 1.0,
  );
  final Set<String> _holdingInIncomplete = <String>{};
  final Map<String, Timer> _holdTimers = <String, Timer>{};
  final _incompleteFlip = _MasonryFlipState();
  final _completedFlip = _MasonryFlipState();
  double _incompleteHeight = 0.0;
  double _completedHeight = 0.0;
  double? _incompleteFromHeight;
  double? _completedFromHeight;
  List<_ExitingTileGhost> _incompleteGhosts = const [];
  List<_ExitingTileGhost> _completedGhosts = const [];
  Set<String> _enteringIncomplete = const {};
  Set<String> _enteringCompleted = const {};
  bool _completedAppearing = false;
  bool _incompleteClosing = false;
  bool _completedClosing = false;
  double _closingIncompleteHeight = 0.0;
  double _closingCompletedHeight = 0.0;

  // Layout rects in masonry coordinates (origin = top-left of inner masonry box).
  Map<String, Rect> _tileRects = const {};
  Map<String, Rect> _incompleteRects = const {};
  Map<String, Rect> _completedRects = const {};

  /// Tiles far from the screen, drawn as an empty box of their last size
  /// (never in Edit layout). A day change then builds, lays out and paints
  /// only the tiles near the screen: all ~50 cost a weak phone 150–200 ms.
  /// A tile is filled in a screen before it scrolls into view.
  Set<String> _farTiles = const {};
  final _masonryKey = GlobalKey();
  final _incompleteMasonryKey = GlobalKey();
  final _completedMasonryKey = GlobalKey();
  final Map<String, GlobalKey> _tileSlotKeys = <String, GlobalKey>{};
  bool _farCheckQueued = false;
  Map<String, Rect> _beforeFlipRects = const {};
  Map<String, Offset> _flipOffsets = const {};
  bool _pendingFlip = false;

  // Drag-to-reorder state.
  String? _draggingId;
  List<TodayHabitTile>? _draftOrder;
  Rect? _dragStartRect;
  Offset _dragOffset = Offset.zero;
  double? _lastGlobalY;
  Offset _lastPressOffset = Offset.zero;
  Offset? _lastCarryGlobal;
  Timer? _autoScrollTimer;
  int? _activePointer;
  Offset? _activePointerGlobal;
  String? _pendingCarryDragId;
  Offset? _pendingCarryGlobal;
  bool _carryDragging = false;
  DateTime? _lastSwapAt;
  String? _lastSwappedId;
  Offset? _lastSwapCenter;

  List<TodayHabitTile> get _visibleTiles => _draftOrder ?? widget.habits;

  void _syncJiggle() {
    if (_editing && hpRunAmbientLoops(context)) {
      if (!_jiggle.isAnimating) _jiggle.repeat(reverse: true);
    } else if (_jiggle.isAnimating) {
      _jiggle.stop();
      _jiggle.value = 0.5;
    }
  }

  @override
  void initState() {
    super.initState();
    _editing = widget.editing ?? false;
    if (_editing) _editAnim.value = 1.0;
    _completedFolded = widget.completedFolded;
    _foldCtrl.value = _completedFolded ? 0.0 : 1.0;
    _foldCtrl.addStatusListener(_onFoldStatus);
    widget.scrollController?.addListener(_checkFarTiles);
    _sectionCtrl.addStatusListener(_onSectionAnimStatus);
  }

  void _onFoldStatus(AnimationStatus status) {
    if (status == AnimationStatus.dismissed && mounted) {
      // Folded: the Completed tiles are no longer built at all.
      setState(() {
        _completedRects = const {};
        _completedHeight = 0.0;
      });
      _queueFarCheck();
    }
  }

  void _toggleCompletedFold() {
    final folded = !_completedFolded;
    setState(() => _completedFolded = folded);
    if (_editing || hpNoMotion(context)) {
      _foldCtrl.value = folded ? 0.0 : 1.0;
    } else if (folded) {
      _foldCtrl.reverse();
    } else {
      _foldCtrl.forward();
    }
    widget.onCompletedFoldedChanged?.call(folded);
  }

  /// The tiles a lifted tile may move among in Edit layout: those in its own
  /// part, not done or done (owner, 19 Dec 2026, `G3`; a future day has no
  /// Completed section), and of its own group (G25), so a habit's group
  /// never changes on Today.
  List<TodayHabitTile> _dragPart(
    List<TodayHabitTile> order,
    TodayHabitTile dragged,
  ) {
    final group = _groupOf(dragged);
    return [
      for (final t in order)
        if ((widget.isFuture || t.complete == dragged.complete) &&
            _groupOf(t) == group)
          t,
    ];
  }

  /// The top and bottom of [part]'s tiles in the grid, or null before layout.
  ({double top, double bottom})? _partBounds(List<TodayHabitTile> part) {
    double? top;
    double? bottom;
    for (final t in part) {
      final r = _tileRects[t.id];
      if (r == null) continue;
      top = top == null ? r.top : math.min(top, r.top);
      bottom = bottom == null ? r.bottom : math.max(bottom, r.bottom);
    }
    if (top == null || bottom == null) return null;
    return (top: top, bottom: bottom);
  }

  /// The lifted tile's offset, held inside its own part's box (plus a little
  /// slack) so it never hovers over the other part.
  Offset _clampedDragOffset(Rect startRect, List<TodayHabitTile> part) {
    if (widget.isFuture) return _dragOffset;
    final bounds = _partBounds(part);
    if (bounds == null) return _dragOffset;
    const slack = 16.0;
    final minDy = bounds.top - slack - startRect.top;
    final maxDy = bounds.bottom + slack - startRect.bottom;
    if (maxDy < minDy) return _dragOffset;
    return Offset(_dragOffset.dx, _dragOffset.dy.clamp(minDy, maxDy));
  }

  void _onSectionAnimStatus(AnimationStatus status) {
    if (status == AnimationStatus.completed && mounted) {
      setState(_clearSectionTransition);
      _queueFarCheck();
    }
  }

  void _clearSectionTransition() {
    _incompleteFlip.clear();
    _completedFlip.clear();
    _incompleteFromHeight = null;
    _completedFromHeight = null;
    _incompleteGhosts = const [];
    _completedGhosts = const [];
    _enteringIncomplete = const {};
    _enteringCompleted = const {};
    _completedAppearing = false;
    _incompleteClosing = false;
    _completedClosing = false;
    _closingIncompleteHeight = 0.0;
    _closingCompletedHeight = 0.0;
    _enteringHeadings = const {};
    _headingGhosts = const [];
    _incompleteEnterFromBelow = true;
  }

  Map<String, Rect> _visualRectsFor(
    Map<String, Rect> layoutRects,
    _MasonryFlipState flip,
  ) {
    if (!_sectionCtrl.isAnimating || flip.deltas.isEmpty) {
      return Map<String, Rect>.of(layoutRects);
    }
    final slideT = HpCurves.easeSlide.transform(
      _sectionCtrl.value.clamp(0.0, 1.0),
    );
    final remain = 1.0 - slideT;
    return {
      for (final e in layoutRects.entries)
        e.key: flip.deltas.containsKey(e.key)
            ? e.value.shift(flip.deltas[e.key]! * remain)
            : e.value,
    };
  }

  double _currentSectionHeight(double layoutHeight, double? fromHeight) {
    if (!_sectionCtrl.isAnimating || fromHeight == null) return layoutHeight;
    final slideT = HpCurves.easeSlide.transform(
      _sectionCtrl.value.clamp(0.0, 1.0),
    );
    return fromHeight + (layoutHeight - fromHeight) * slideT;
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    _syncJiggle();
    MediaQuery.sizeOf(context); // a new screen size checks far tiles again
    _queueFarCheck();
  }

  void _collectFarTiles(
    GlobalKey key,
    Map<String, Rect> rects,
    double screenH,
    Set<String> far,
  ) {
    final box = key.currentContext?.findRenderObject();
    if (box is! RenderBox || !box.attached || !box.hasSize) return;
    final top = box.localToGlobal(Offset.zero).dy;
    for (final entry in rects.entries) {
      final margin = screenH * (_farTiles.contains(entry.key) ? 1.0 : 1.5);
      final r = entry.value.shift(Offset(0, top));
      if (r.bottom < -margin || r.top > screenH + margin) far.add(entry.key);
    }
  }

  /// Works out which tiles are far from the screen (see [_farTiles]): more
  /// than a screen away, or a screen and a half for one shown now, so a tile
  /// doesn't flip back and forth at the edge.
  void _checkFarTiles() {
    if (!mounted) return;
    if (_editing || _sectionCtrl.isAnimating) {
      if (_editing && _farTiles.isNotEmpty) {
        setState(() => _farTiles = const {});
      }
      return;
    }
    final screenH = MediaQuery.sizeOf(context).height;
    final far = <String>{};
    if (widget.isFuture) {
      _collectFarTiles(_masonryKey, _tileRects, screenH, far);
    } else {
      _collectFarTiles(_incompleteMasonryKey, _incompleteRects, screenH, far);
      _collectFarTiles(_completedMasonryKey, _completedRects, screenH, far);
    }
    if (far.length == _farTiles.length && far.containsAll(_farTiles)) return;
    setState(() => _farTiles = far);
  }

  void _queueFarCheck() {
    if (_farCheckQueued) return;
    _farCheckQueued = true;
    WidgetsBinding.instance.addPostFrameCallback((_) {
      _farCheckQueued = false;
      _checkFarTiles();
    });
  }

  void _cancelHoldTimers() {
    for (final t in _holdTimers.values) {
      t.cancel();
    }
    _holdTimers.clear();
    _holdingInIncomplete.clear();
  }

  void _startSectionTransition({
    required List<TodayHabitTile> movedToCompleted,
    required List<TodayHabitTile> movedToIncomplete,
    required bool hadIncomplete,
    required bool hadCompleted,
    required bool hasIncomplete,
    required bool hasCompleted,
    required Duration duration,
  }) {
    final noSlide = hpNoMotion(context);
    final prevIncompleteRects = _visualRectsFor(
      _incompleteRects,
      _incompleteFlip,
    );
    final prevCompletedRects = _visualRectsFor(_completedRects, _completedFlip);
    final prevIncompleteH = _currentSectionHeight(
      _incompleteHeight,
      _incompleteFromHeight,
    );
    final prevCompletedH = _currentSectionHeight(
      _completedHeight,
      _completedFromHeight,
    );

    final enterInc = {for (final t in movedToIncomplete) t.id};
    final enterComp = {for (final t in movedToCompleted) t.id};

    final incGhosts = <_ExitingTileGhost>[
      for (final t in movedToCompleted)
        if (prevIncompleteRects[t.id] != null)
          _ExitingTileGhost(tile: t, rect: prevIncompleteRects[t.id]!),
    ];
    final compGhosts = <_ExitingTileGhost>[
      for (final t in movedToIncomplete)
        if (prevCompletedRects[t.id] != null)
          _ExitingTileGhost(tile: t, rect: prevCompletedRects[t.id]!),
    ];

    _enteringIncomplete = enterInc;
    _enteringCompleted = enterComp;
    _incompleteGhosts = incGhosts;
    _completedGhosts = compGhosts;

    // A group whose last not-done tile left loses its heading; one whose
    // tile came back gets it again (G24).
    final shownGroups = _incompleteGroups();
    final byId = {for (final g in widget.groups) g.id: g};
    _enteringHeadings = {
      for (final g in shownGroups)
        if (!prevIncompleteRects.containsKey(_headingId(g))) g,
    };
    _headingGhosts = [
      for (final e in prevIncompleteRects.entries)
        if (e.key.startsWith(_headingPrefix))
          if (byId[e.key.substring(_headingPrefix.length)] case final g?)
            if (!shownGroups.contains(g.id))
              _HeadingGhost(group: g, rect: e.value),
    ];
    _completedAppearing = !hadCompleted && hasCompleted;
    _incompleteClosing =
        hadIncomplete && !hasIncomplete && incGhosts.isNotEmpty;
    _completedClosing = hadCompleted && !hasCompleted && compGhosts.isNotEmpty;
    _closingIncompleteHeight = _incompleteClosing ? prevIncompleteH : 0.0;
    _closingCompletedHeight = _completedClosing ? prevCompletedH : 0.0;

    if (!noSlide) {
      _incompleteFlip.arm(prevIncompleteRects, enterInc);
      _completedFlip.arm(prevCompletedRects, enterComp);
      _incompleteFromHeight = hadIncomplete ? prevIncompleteH : 0.0;
      _completedFromHeight = hadCompleted ? prevCompletedH : 0.0;
      _sectionCtrl
        ..duration = duration
        ..forward(from: 0.0);
    } else {
      _incompleteFlip.clear();
      _completedFlip.clear();
      _incompleteFromHeight = null;
      _completedFromHeight = null;
      _incompleteClosing = false;
      _completedClosing = false;
      _sectionCtrl
        ..duration = const Duration(milliseconds: 120)
        ..forward(from: 0.0);
    }
  }

  void _releaseHeldHabit(String id) {
    _holdTimers.remove(id);
    if (!mounted || !_holdingInIncomplete.contains(id)) return;
    if (_editing || widget.isFuture) {
      _holdingInIncomplete.remove(id);
      return;
    }
    TodayHabitTile? tile;
    for (final t in widget.habits) {
      if (t.id == id) {
        tile = t;
        break;
      }
    }
    final hadIncomplete = widget.habits.any(
      (t) => !t.complete || _holdingInIncomplete.contains(t.id),
    );
    final hadCompleted = widget.habits.any(
      (t) => t.complete && !_holdingInIncomplete.contains(t.id),
    );
    _holdingInIncomplete.remove(id);
    if (tile == null || !tile.complete) {
      setState(() {});
      return;
    }
    final hasIncomplete = widget.habits.any(
      (t) => !t.complete || _holdingInIncomplete.contains(t.id),
    );
    final hasCompleted = widget.habits.any(
      (t) => t.complete && !_holdingInIncomplete.contains(t.id),
    );
    setState(() {
      if (!MediaQuery.disableAnimationsOf(context)) {
        _startSectionTransition(
          movedToCompleted: [tile!],
          movedToIncomplete: const [],
          hadIncomplete: hadIncomplete,
          hadCompleted: hadCompleted,
          hasIncomplete: hasIncomplete,
          hasCompleted: hasCompleted,
          duration: _completeGlideDuration,
        );
      }
    });
  }

  @override
  void didUpdateWidget(covariant TodayHabitGrid old) {
    super.didUpdateWidget(old);
    if (old.scrollController != widget.scrollController) {
      old.scrollController?.removeListener(_checkFarTiles);
      widget.scrollController?.addListener(_checkFarTiles);
    }
    // Keep the card of every tile that shows the same as before, so a tick
    // or a sync rebuilds only the tiles that changed (all ~50 cards cost a
    // weak phone several frames). A day change still rebuilds them all.
    if (old.isFuture != widget.isFuture ||
        old.selectedDay != widget.selectedDay) {
      _cancelHoldTimers();
      _sectionCtrl.stop();
      _sectionCtrl.value = 1.0;
      _clearSectionTransition();
      _cards.clear();
      _tileRects = const {};
      _incompleteRects = const {};
      _completedRects = const {};
      _incompleteHeight = 0.0;
      _completedHeight = 0.0;
      _farTiles = const {};
    } else {
      final before = {for (final t in old.habits) t.id: t};
      final now = {for (final t in widget.habits) t.id: t};
      // Drop any hold timers for habits removed from this day.
      final staleHeld = [
        for (final id in _holdingInIncomplete)
          if (!now.containsKey(id)) id,
      ];
      for (final id in staleHeld) {
        _holdTimers.remove(id)?.cancel();
        _holdingInIncomplete.remove(id);
      }
      final prevHeld = Set<String>.of(_holdingInIncomplete);
      final hadIncomplete = old.habits.any(
        (t) => !t.complete || prevHeld.contains(t.id),
      );
      final hadCompleted = old.habits.any(
        (t) => t.complete && !prevHeld.contains(t.id),
      );
      final movedToCompleted = <TodayHabitTile>[];
      final movedToIncomplete = <TodayHabitTile>[];
      if (!_editing && !widget.isFuture) {
        for (final t in widget.habits) {
          final prev = before[t.id];
          if (prev == null || prev.complete == t.complete) continue;
          if (t.complete) {
            movedToCompleted.add(t);
          } else {
            if (_holdingInIncomplete.remove(t.id)) {
              // Untapped during the in-place celebration beat: stay smoothly in
              // Incomplete with zero jump.
              _holdTimers.remove(t.id)?.cancel();
            } else {
              movedToIncomplete.add(t);
            }
          }
        }
      }
      final disableAnims = MediaQuery.disableAnimationsOf(context);
      final noSlide = hpNoMotion(context);
      final immediateCompleted = <TodayHabitTile>[];
      if (movedToCompleted.isNotEmpty && !disableAnims && !noSlide) {
        // Beat 1 (~350 ms): keep newly completed habits in place in Incomplete
        // while the checkmark, tint, and streak flame light up, then release
        // them smoothly down to Completed.
        for (final t in movedToCompleted) {
          _holdingInIncomplete.add(t.id);
          _holdTimers.remove(t.id)?.cancel();
          _holdTimers[t.id] = Timer(
            _completeHoldDuration,
            () => _releaseHeldHabit(t.id),
          );
        }
      } else {
        immediateCompleted.addAll(movedToCompleted);
      }
      if ((immediateCompleted.isNotEmpty || movedToIncomplete.isNotEmpty) &&
          !disableAnims) {
        final hasIncomplete = widget.habits.any(
          (t) => !t.complete || _holdingInIncomplete.contains(t.id),
        );
        final hasCompleted = widget.habits.any(
          (t) => t.complete && !_holdingInIncomplete.contains(t.id),
        );
        _startSectionTransition(
          movedToCompleted: immediateCompleted,
          movedToIncomplete: movedToIncomplete,
          hadIncomplete: hadIncomplete,
          hadCompleted: hadCompleted,
          hasIncomplete: hasIncomplete,
          hasCompleted: hasCompleted,
          duration: immediateCompleted.isNotEmpty
              ? _completeGlideDuration
              : _uncompleteGlideDuration,
        );
      }
      var droppedFar = false;
      Set<String>? nextFar;
      _cards.removeWhere((id, _) {
        final a = before[id];
        final b = now[id];
        final changed = a == null || b == null || !a.sameAs(b);
        if (changed &&
            _farTiles.contains(id) &&
            (a == null ||
                b == null ||
                a.wide != b.wide ||
                a.name != b.name ||
                a.complete != b.complete)) {
          nextFar ??= Set<String>.of(_farTiles);
          nextFar!.remove(id);
          droppedFar = true;
        }
        return changed;
      });
      if (droppedFar && nextFar != null) {
        _farTiles = nextFar!;
      }
      _tileSlotKeys.removeWhere((id, _) => !now.containsKey(id));
    }
    if (widget.editing != null && widget.editing != _editing) {
      _applyEditing(widget.editing!, notifyParent: false);
    }
    if (_draggingId != null && !widget.habits.any((t) => t.id == _draggingId)) {
      _cancelDrag();
    }
  }

  @override
  void dispose() {
    if (_draggingId != null) widget.onDraggingChanged?.call(false);
    if (_editing) widget.onEditingChanged?.call(false);
    _cancelHoldTimers();
    widget.scrollController?.removeListener(_checkFarTiles);
    _autoScrollTimer?.cancel();
    _jiggle.dispose();
    _editAnim.dispose();
    _flipCtrl.dispose();
    _sectionCtrl.removeStatusListener(_onSectionAnimStatus);
    _sectionCtrl.dispose();
    _foldCtrl.removeStatusListener(_onFoldStatus);
    _foldCtrl.dispose();
    super.dispose();
  }

  void _enterEditingForTile(String tileId) {
    if (_editing) return;
    DeviceFeedback.tick(enabled: hpHapticsOn(context));
    if (_activePointer != null && widget.onReorder != null) {
      _pendingCarryDragId = tileId;
      _pendingCarryGlobal = _activePointerGlobal;
    }
    _toggleEditing();
  }

  void _toggleEditing() => _applyEditing(!_editing, notifyParent: true);

  void _applyEditing(bool next, {required bool notifyParent}) {
    if (next == _editing) return;
    if (_draggingId != null) _cancelDrag();
    _cancelHoldTimers();
    _sectionCtrl.stop();
    _sectionCtrl.value = 1.0;
    _clearSectionTransition();
    if (!next) {
      _pendingCarryDragId = null;
      _pendingCarryGlobal = null;
      _carryDragging = false;
    }
    setState(() {
      _editing = next;
      _cards.clear();
      _farTiles = const {};
    });
    if (notifyParent) {
      widget.onEditingChanged?.call(next);
    }
    _syncJiggle();
    if (next) {
      if (hpNoMotion(context)) {
        _editAnim.value = 1.0;
      } else {
        _editAnim.forward(from: 0.0);
      }
    } else {
      _editAnim.value = 0.0;
    }
  }

  void _onLayoutRects(Map<String, Rect> rects) {
    final prev = _tileRects;
    _tileRects = rects;
    if (!_editing) _queueFarCheck();
    if (_editing &&
        _pendingCarryDragId != null &&
        _activePointer != null &&
        _draggingId == null &&
        rects.containsKey(_pendingCarryDragId)) {
      final id = _pendingCarryDragId!;
      final origin = _pendingCarryGlobal ?? _activePointerGlobal;
      _pendingCarryDragId = null;
      _pendingCarryGlobal = null;
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (!mounted || !_editing || _activePointer == null) return;
        _startCarryDrag(id, origin);
      });
    }
    if (_pendingFlip && !hpNoMotion(context)) {
      _pendingFlip = false;
      final deltas = <String, Offset>{};
      for (final entry in rects.entries) {
        if (entry.key == _draggingId) continue;
        final oldRect = _beforeFlipRects[entry.key];
        if (oldRect != null) {
          final d = oldRect.topLeft - entry.value.topLeft;
          if (d.distance > 1.0) {
            deltas[entry.key] = d;
          }
        }
      }
      if (deltas.isNotEmpty) {
        WidgetsBinding.instance.addPostFrameCallback((_) {
          if (!mounted) return;
          setState(() => _flipOffsets = deltas);
          _flipCtrl.forward(from: 0.0);
        });
      }
    } else if (prev.length != rects.length && _editing) {
      // Refresh badge positions when a tile's size/count changes.
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted) setState(() {});
      });
    } else if (_editing) {
      var moved = false;
      for (final entry in rects.entries) {
        final old = prev[entry.key];
        if (old == null ||
            (old.topLeft - entry.value.topLeft).distance > 0.5 ||
            (old.size.width - entry.value.size.width).abs() > 0.5 ||
            (old.size.height - entry.value.size.height).abs() > 0.5) {
          moved = true;
          break;
        }
      }
      if (moved) {
        WidgetsBinding.instance.addPostFrameCallback((_) {
          if (mounted) setState(() {});
        });
      }
    }
  }

  void _startCarryDrag(String tileId, Offset? globalOrigin) {
    if (!_editing || widget.onReorder == null || _draggingId != null) return;
    final rect = _tileRects[tileId];
    if (rect == null) return;
    final startGlobal = globalOrigin ?? _activePointerGlobal;
    _lastSwapAt = null;
    _lastSwappedId = null;
    _lastSwapCenter = null;
    setState(() {
      _draggingId = tileId;
      _carryDragging = true;
      _draftOrder = List<TodayHabitTile>.of(widget.habits);
      _dragStartRect = rect;
      _dragOffset = Offset.zero;
      _lastPressOffset = Offset.zero;
      _lastCarryGlobal = startGlobal;
      _lastGlobalY = startGlobal?.dy;
    });
    widget.onDraggingChanged?.call(true);
    _startAutoScrollLoop();
  }

  void _updateCarryDrag(Offset globalPosition) {
    if (!_carryDragging ||
        _draggingId == null ||
        _draftOrder == null ||
        _dragStartRect == null) {
      return;
    }
    final prev = _lastCarryGlobal ?? globalPosition;
    final delta = globalPosition - prev;
    _lastCarryGlobal = globalPosition;
    setState(() {
      _dragOffset += delta;
      _lastGlobalY = globalPosition.dy;
    });
    _maybeSwapDuringDrag();
  }

  void _startDrag(TodayHabitTile tile, LongPressStartDetails details) {
    if (!_editing || widget.onReorder == null || _draggingId != null) return;
    final rect = _tileRects[tile.id];
    if (rect == null) return;
    DeviceFeedback.tick(enabled: hpHapticsOn(context));
    _lastSwapAt = null;
    _lastSwappedId = null;
    _lastSwapCenter = null;
    setState(() {
      _draggingId = tile.id;
      _carryDragging = false;
      _draftOrder = List<TodayHabitTile>.of(widget.habits);
      _dragStartRect = rect;
      _dragOffset = Offset.zero;
      _lastPressOffset = Offset.zero;
      _lastGlobalY = details.globalPosition.dy;
    });
    widget.onDraggingChanged?.call(true);
    _startAutoScrollLoop();
  }

  void _updateDrag(LongPressMoveUpdateDetails details) {
    if (_draggingId == null || _draftOrder == null || _dragStartRect == null) {
      return;
    }
    final delta = details.offsetFromOrigin - _lastPressOffset;
    _lastPressOffset = details.offsetFromOrigin;
    setState(() {
      _dragOffset += delta;
      _lastGlobalY = details.globalPosition.dy;
    });
    _maybeSwapDuringDrag();
  }

  void _maybeSwapDuringDrag() {
    final dragId = _draggingId;
    final order = _draftOrder;
    final startRect = _dragStartRect;
    if (dragId == null || order == null || startRect == null) return;

    final now = DateTime.now();
    if (_lastSwapAt != null &&
        now.difference(_lastSwapAt!) < const Duration(milliseconds: 150)) {
      return;
    }

    final currentIdx = order.indexWhere((t) => t.id == dragId);
    if (currentIdx < 0) return;
    // Only tiles of the dragged tile's own part (not done / done) make room.
    final part = _dragPart(order, order[currentIdx]);

    final draggedCenter = startRect
        .shift(_clampedDragOffset(startRect, part))
        .center;
    // Never swap while the dragged tile's center is still inside its own slot.
    final ownRect = _tileRects[dragId];
    if (ownRect != null && ownRect.contains(draggedCenter)) {
      return;
    }

    String? targetId;
    for (final t in part) {
      if (t.id == dragId) continue;
      final r = _tileRects[t.id];
      if (r == null) continue;
      final hit = r.width > 16 && r.height > 16 ? r.deflate(4.0) : r;
      if (hit.contains(draggedCenter)) {
        targetId = t.id;
        break;
      }
    }
    // Only clamp when dragged past the top or bottom edge of its own part;
    // never force a swap with a neighbour while hovering over a gap.
    final bounds = _partBounds(part);
    if (targetId == null && bounds != null && part.isNotEmpty) {
      if (draggedCenter.dy < bounds.top && part.first.id != dragId) {
        targetId = part.first.id;
      } else if (draggedCenter.dy > bounds.bottom && part.last.id != dragId) {
        targetId = part.last.id;
      }
    }
    if (targetId == null) return;
    final targetIdx = order.indexWhere((t) => t.id == targetId);
    if (targetIdx < 0) return;
    // Hysteresis: don't immediately ping-pong back onto the tile we just
    // swapped with until the pointer moves at least 16 dp away.
    if (targetId == _lastSwappedId &&
        _lastSwapCenter != null &&
        (draggedCenter - _lastSwapCenter!).distance < 16.0) {
      return;
    }

    // Snapshot each tile's current painted visual rect so back-to-back swaps
    // redirect smoothly mid-flight instead of jumping back to layout origins.
    final curFlipT = hpNoMotion(context)
        ? 1.0
        : HpCurves.easeSlide.transform(_flipCtrl.value.clamp(0.0, 1.0));
    final remain = 1.0 - curFlipT;
    _beforeFlipRects = {
      for (final entry in _tileRects.entries)
        entry.key: _flipOffsets.containsKey(entry.key)
            ? entry.value.shift(_flipOffsets[entry.key]! * remain)
            : entry.value,
    };
    _lastSwapAt = now;
    _lastSwappedId = targetId;
    _lastSwapCenter = draggedCenter;
    _pendingFlip = true;
    final next = List<TodayHabitTile>.of(order);
    final moved = next.removeAt(currentIdx);
    next.insert(targetIdx, moved);
    if (hpHapticsOn(context)) {
      HapticFeedback.selectionClick();
    }
    setState(() => _draftOrder = next);
  }

  void _endDrag() {
    _autoScrollTimer?.cancel();
    _autoScrollTimer = null;
    final finalOrder = _draftOrder;
    final hadDrag = _draggingId != null;
    _carryDragging = false;
    _lastCarryGlobal = null;
    _pendingCarryDragId = null;
    _pendingCarryGlobal = null;
    _lastSwapAt = null;
    _lastSwappedId = null;
    _lastSwapCenter = null;
    setState(() {
      _draggingId = null;
      _draftOrder = null;
      _dragStartRect = null;
      _dragOffset = Offset.zero;
      _lastGlobalY = null;
      _flipOffsets = const {};
    });
    if (hadDrag) {
      widget.onDraggingChanged?.call(false);
    }
    if (hadDrag && finalOrder != null) {
      widget.onReorder?.call(finalOrder);
    }
  }

  void _cancelDrag() {
    _autoScrollTimer?.cancel();
    _autoScrollTimer = null;
    final hadDrag = _draggingId != null;
    _carryDragging = false;
    _lastCarryGlobal = null;
    _pendingCarryDragId = null;
    _pendingCarryGlobal = null;
    _lastSwapAt = null;
    _lastSwappedId = null;
    _lastSwapCenter = null;
    setState(() {
      _draggingId = null;
      _draftOrder = null;
      _dragStartRect = null;
      _dragOffset = Offset.zero;
      _lastGlobalY = null;
      _flipOffsets = const {};
    });
    if (hadDrag) {
      widget.onDraggingChanged?.call(false);
    }
  }

  void _startAutoScrollLoop() {
    _autoScrollTimer?.cancel();
    final ctrl = widget.scrollController;
    if (ctrl == null || !ctrl.hasClients) return;
    _autoScrollTimer = Timer.periodic(const Duration(milliseconds: 16), (_) {
      if (!mounted || _draggingId == null || _lastGlobalY == null) {
        _autoScrollTimer?.cancel();
        return;
      }
      final sc = widget.scrollController;
      if (sc == null || !sc.hasClients) return;
      final viewH = MediaQuery.sizeOf(context).height;
      final y = _lastGlobalY!;
      double delta = 0;
      if (y < 60.0) {
        delta = -((60.0 - y) / 60.0).clamp(0.2, 1.0) * 10.0;
      } else if (y > viewH - 150.0) {
        delta = ((y - (viewH - 150.0)) / 150.0).clamp(0.2, 1.0) * 10.0;
      }
      if (delta == 0) return;
      final pos = sc.position;
      final target = (pos.pixels + delta).clamp(
        pos.minScrollExtent,
        pos.maxScrollExtent,
      );
      final applied = target - pos.pixels;
      if (applied.abs() < 0.2) return;
      sc.jumpTo(target);
      setState(() {
        _dragOffset = Offset(_dragOffset.dx, _dragOffset.dy + applied);
      });
      _maybeSwapDuringDrag();
    });
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final ambientOn = hpRunAmbientLoops(context);
    final noMotion = hpNoMotion(context);
    final tiles = _visibleTiles;

    return Listener(
      behavior: HitTestBehavior.translucent,
      onPointerDown: (e) {
        _activePointer = e.pointer;
        _activePointerGlobal = e.position;
      },
      onPointerMove: (e) {
        if (e.pointer != _activePointer) return;
        _activePointerGlobal = e.position;
        if (_carryDragging) {
          _updateCarryDrag(e.position);
        }
      },
      onPointerUp: (e) {
        if (e.pointer != _activePointer) return;
        _activePointer = null;
        _activePointerGlobal = null;
        _pendingCarryDragId = null;
        _pendingCarryGlobal = null;
        if (_carryDragging) {
          _endDrag();
        }
      },
      onPointerCancel: (e) {
        if (e.pointer != _activePointer) return;
        _activePointer = null;
        _activePointerGlobal = null;
        _pendingCarryDragId = null;
        _pendingCarryGlobal = null;
        if (_carryDragging) {
          _cancelDrag();
        }
      },
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          // Heading "Habits" + Edit layout button (hidden while editing; floating Done pill takes over)
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: _horizPad),
            // As tall as the Edit layout button (48 dp), so hiding it while
            // editing doesn't move the tiles.
            child: ConstrainedBox(
              constraints: const BoxConstraints(minHeight: 48),
              child: Align(
                alignment: Alignment.centerLeft,
                child: SizedBox(
                  width: double.infinity,
                  child: Wrap(
                    alignment: WrapAlignment.spaceBetween,
                    crossAxisAlignment: WrapCrossAlignment.center,
                    spacing: 8,
                    runSpacing: 6,
                    children: [
                      Text(
                        'Habits',
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: HpType.display(
                          22,
                          weight: FontWeight.w600,
                          color: tokens.ink,
                          height: 1.2,
                        ),
                      ),
                      if (widget.habits.isNotEmpty && !_editing)
                        HpSurfaceButton(
                          key: const ValueKey('hp-edit-layout-btn'),
                          icon: HpIconName.layout,
                          iconSize: 19,
                          label: 'Edit layout',
                          semanticLabel: 'Edit layout',
                          onTap: _toggleEditing,
                        ),
                    ],
                  ),
                ),
              ),
            ),
          ),

          if (widget.habits.isEmpty) ...[
            const SizedBox(height: 12),
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: _horizPad),
              child: _EmptyHabitsState(
                hasAnyHabits: widget.hasAnyHabits,
                isFuture: widget.isFuture,
                journalEntryCount: widget.journalEntryCount,
                onAddHabit: widget.onAddHabit,
                onWriteToday: widget.onWriteToday,
              ),
            ),
          ] else if (!_editing && !widget.isFuture) ...[
            () {
              final incomplete = _inParts([
                for (final t in tiles)
                  if (!t.complete || _holdingInIncomplete.contains(t.id)) t,
              ]);
              // One Completed section, no group headings in it (G24).
              final completed = _inParts([
                for (final t in tiles)
                  if (t.complete && !_holdingInIncomplete.contains(t.id)) t,
              ]);
              final incompleteItems = _withHeadings(incomplete);
              if (incomplete.isEmpty && _incompleteRects.isNotEmpty) {
                _incompleteRects = const {};
                _incompleteHeight = 0.0;
              }
              if (completed.isEmpty && _completedRects.isNotEmpty) {
                _completedRects = const {};
                _completedHeight = 0.0;
              }
              final animActive = _sectionCtrl.isAnimating;

              // A part's tiles (not done, or done), padded left and right; the
              // not-done part has its group headings among them.
              Widget buildPartTiles({
                required GlobalKey masonryKey,
                required List<_GridItem> list,
                required Map<String, Rect> rects,
                required void Function(Map<String, Rect> r, double h) onLayout,
                required _MasonryFlipState flipState,
                required double? fromHeight,
                required List<_ExitingTileGhost> ghosts,
                required Set<String> enteringIds,
                required bool enteringFromBelow,
                List<_HeadingGhost> headingGhosts = const [],
              }) {
                Widget tileEntry(TodayHabitTile tile, int i) =>
                    _MasonryTileEntry(
                      key: ValueKey('hp-masonry-${tile.id}'),
                      tileId: tile.id,
                      wide: tile.wide,
                      child:
                          !animActive &&
                              _farTiles.contains(tile.id) &&
                              rects[tile.id] != null
                          ? SizedBox(height: rects[tile.id]!.height)
                          : () {
                              Widget tileChild = _wrapTile(
                                tile: tile,
                                index: i,
                                total: list.length,
                                ambientOn: ambientOn,
                                flipT: 1.0,
                                isDraggingSlot: false,
                              );
                              if (animActive && enteringIds.contains(tile.id)) {
                                tileChild = _SectionRevealTile(
                                  animation: _sectionCtrl,
                                  fromBelow: enteringFromBelow,
                                  noSlide: noMotion,
                                  child: tileChild,
                                );
                              }
                              return tileChild;
                            }(),
                    );

                final masonry = _HpMasonryLayout(
                  key: masonryKey,
                  gap: _gridGap,
                  flipAnimation: animActive && !noMotion ? _sectionCtrl : null,
                  flipState: animActive && !noMotion ? flipState : null,
                  onLayoutRects: (r) {
                    var h = 0.0;
                    for (final rect in r.values) {
                      if (rect.bottom > h) h = rect.bottom;
                    }
                    onLayout(r, h);
                  },
                  children: [
                    for (var i = 0; i < list.length; i++)
                      if (list[i].group case final group?)
                        _MasonryTileEntry(
                          key: ValueKey('hp-masonry-${list[i].id}'),
                          tileId: list[i].id,
                          wide: true,
                          breakBefore: _partGap,
                          child: _groupHeading(
                            group,
                            fadeIn:
                                animActive &&
                                _enteringHeadings.contains(group.id),
                          ),
                        )
                      else
                        tileEntry(list[i].tile!, i),
                  ],
                );

                Widget body = masonry;
                if (animActive &&
                    (ghosts.isNotEmpty || headingGhosts.isNotEmpty)) {
                  body = Stack(
                    clipBehavior: Clip.none,
                    children: [
                      masonry,
                      for (final g in headingGhosts) _headingGhost(g),
                      for (final g in ghosts)
                        Positioned(
                          left: g.rect.left,
                          top: g.rect.top,
                          width: g.rect.width,
                          child: _ExitingGhostOverlay(
                            animation: _sectionCtrl,
                            noSlide: noMotion,
                            tile: g.tile,
                            isFuture: widget.isFuture,
                          ),
                        ),
                    ],
                  );
                }
                if (animActive && !noMotion && fromHeight != null) {
                  body = _AnimatedSectionHeight(
                    fromHeight: fromHeight,
                    animation: _sectionCtrl,
                    child: body,
                  );
                }

                return Padding(
                  padding: const EdgeInsets.symmetric(horizontal: _horizPad),
                  child: body,
                );
              }

              // A part whose last tile just left: its tiles fade out while its
              // space (and the Completed heading, for done tiles) closes up.
              Widget buildClosingPart({
                required bool withHeading,
                required double fromHeight,
                required List<_ExitingTileGhost> ghosts,
                required double topSpacing,
                List<_HeadingGhost> headingGhosts = const [],
              }) {
                final headingHeight = withHeading ? HpFoldHeading.height : 0.0;
                return _AnimatedSectionHeight(
                  fromHeight: fromHeight + topSpacing + headingHeight,
                  targetHeightOverride: 0.0,
                  clip: true,
                  animation: _sectionCtrl,
                  child: IgnorePointer(
                    child: ExcludeSemantics(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.stretch,
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          SizedBox(height: topSpacing),
                          if (withHeading)
                            _SectionHeaderFade(
                              animation: _sectionCtrl,
                              fadeIn: false,
                              child: HpFoldHeading(
                                title: 'Completed',
                                open: !_completedFolded,
                                padding: const EdgeInsets.symmetric(
                                  horizontal: _horizPad,
                                ),
                              ),
                            ),
                          Padding(
                            padding: const EdgeInsets.symmetric(
                              horizontal: _horizPad,
                            ),
                            child: SizedBox(
                              height: fromHeight,
                              child: Stack(
                                clipBehavior: Clip.none,
                                children: [
                                  for (final g in headingGhosts)
                                    _headingGhost(g),
                                  for (final g in ghosts)
                                    Positioned(
                                      left: g.rect.left,
                                      top: g.rect.top,
                                      width: g.rect.width,
                                      child: _ExitingGhostOverlay(
                                        animation: _sectionCtrl,
                                        noSlide: noMotion,
                                        tile: g.tile,
                                        isFuture: widget.isFuture,
                                      ),
                                    ),
                                ],
                              ),
                            ),
                          ),
                        ],
                      ),
                    ),
                  ),
                );
              }

              final completedTop = incomplete.isNotEmpty ? _partGap : _topPad;
              Widget? completedHeading;
              if (completed.isNotEmpty) {
                completedHeading = HpFoldHeading(
                  key: const ValueKey('hp-habits-section-completed'),
                  title: 'Completed',
                  open: !_completedFolded,
                  onToggle: _toggleCompletedFold,
                  padding: const EdgeInsets.symmetric(horizontal: _horizPad),
                );
                if (animActive && _completedAppearing) {
                  completedHeading = _SectionHeaderFade(
                    animation: _sectionCtrl,
                    fadeIn: true,
                    child: completedHeading,
                  );
                }
              }
              // While folded (and once its fold has finished), the Completed
              // tiles aren't built at all.
              final showCompletedTiles =
                  !_completedFolded || _foldCtrl.value > 0.0;

              return Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  // Not-done tiles: no heading (owner, 19 Dec 2026, `G2`).
                  if (incomplete.isNotEmpty)
                    Column(
                      key: const ValueKey('hp-habits-section-incomplete'),
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        const SizedBox(height: _topPad),
                        buildPartTiles(
                          masonryKey: _incompleteMasonryKey,
                          list: incompleteItems,
                          rects: _incompleteRects,
                          onLayout: (rects, h) {
                            _incompleteRects = rects;
                            _incompleteHeight = h;
                            _queueFarCheck();
                          },
                          flipState: _incompleteFlip,
                          fromHeight: _incompleteFromHeight,
                          ghosts: _incompleteGhosts,
                          headingGhosts: _headingGhosts,
                          enteringIds: _enteringIncomplete,
                          enteringFromBelow: _incompleteEnterFromBelow,
                        ),
                      ],
                    )
                  else if (animActive && _incompleteClosing)
                    buildClosingPart(
                      withHeading: false,
                      fromHeight: _closingIncompleteHeight,
                      ghosts: _incompleteGhosts,
                      headingGhosts: _headingGhosts,
                      topSpacing: _topPad,
                    ),
                  if (completedHeading != null) ...[
                    SizedBox(height: completedTop),
                    completedHeading,
                    if (showCompletedTiles)
                      HpHeightReveal(
                        progress: _foldCtrl,
                        from: 0.0,
                        child: FadeTransition(
                          opacity: _foldCtrl,
                          child: buildPartTiles(
                            masonryKey: _completedMasonryKey,
                            list: [for (final t in completed) _GridItem.tile(t)],
                            rects: _completedRects,
                            onLayout: (rects, h) {
                              _completedRects = rects;
                              _completedHeight = h;
                              _queueFarCheck();
                            },
                            flipState: _completedFlip,
                            fromHeight: _completedFromHeight,
                            ghosts: _completedGhosts,
                            enteringIds: _enteringCompleted,
                            enteringFromBelow: false,
                          ),
                        ),
                      ),
                  ] else if (animActive && _completedClosing)
                    buildClosingPart(
                      withHeading: true,
                      fromHeight: _completedFolded
                          ? 0.0
                          : _closingCompletedHeight,
                      ghosts: _completedFolded ? const [] : _completedGhosts,
                      topSpacing: completedTop,
                    ),
                ],
              );
            }(),
          ] else
            // Outer Stack includes horizontal & top padding so protruding top-right
            // 32 dp resize badges (with 48×48 tap targets) remain 100% hit-testable.
            // Not the jiggle: each tile turns itself ([_JiggleTurn]), so the
            // grid isn't rebuilt on every frame of Edit layout (16 ms a frame
            // on a weak phone with ~50 tiles).
            AnimatedBuilder(
              animation: Listenable.merge([_flipCtrl, _editAnim]),
              builder: (context, _) {
                assert(() {
                  debugGridBuilds++;
                  return true;
                }());
                final flipT = noMotion
                    ? 1.0
                    : HpCurves.easeSlide.transform(_flipCtrl.value);
                final badgeScale = _editing
                    ? (noMotion
                          ? 1.0
                          : (0.6 +
                                    0.4 *
                                        HpCurves.spring.transform(
                                          _editAnim.value,
                                        ))
                                .clamp(0.0, 1.15))
                    : 0.0;

                TodayHabitTile? draggingTile;
                if (_draggingId != null) {
                  for (final t in tiles) {
                    if (t.id == _draggingId) {
                      draggingTile = t;
                      break;
                    }
                  }
                }

                // Edit layout keeps the parts apart (owner, 19 Dec 2026, `G3`,
                // `G25`): not-done tiles (ungrouped, then each group under its
                // heading), the Completed heading, done tiles. A future day
                // has no Completed section: every tile in its group (G27).
                final split = !widget.isFuture;
                final ordered = _inParts(tiles);
                final firstPart = split
                    ? [
                        for (final t in ordered)
                          if (!t.complete) t,
                      ]
                    : ordered;
                final firstItems = _withHeadings(firstPart);
                final donePart = split
                    ? [
                        for (final t in ordered)
                          if (t.complete) t,
                      ]
                    : const <TodayHabitTile>[];
                final shownDone = _completedFolded
                    ? const <TodayHabitTile>[]
                    : donePart;
                final shownTiles = [
                  for (final item in firstItems) ?item.tile,
                  ...shownDone,
                ];
                // Each tile's place in the part it moves within (for the
                // jiggle's direction and TalkBack's Move earlier / later).
                final partIds = <String, List<String>>{};
                String partKey(TodayHabitTile t) =>
                    '${split && t.complete ? 'done' : 'todo'}:'
                    '${_groupOf(t) ?? ''}';
                for (final t in shownTiles) {
                  (partIds[partKey(t)] ??= []).add(t.id);
                }
                final dragOffset =
                    draggingTile != null && _dragStartRect != null
                    ? _clampedDragOffset(
                        _dragStartRect!,
                        _dragPart(tiles, draggingTile),
                      )
                    : _dragOffset;

                Widget tileEntry(TodayHabitTile tile) {
                  final part = partIds[partKey(tile)]!;
                  final index = part.indexOf(tile.id);
                  final total = part.length;
                  return _MasonryTileEntry(
                      key: ValueKey('hp-masonry-${tile.id}'),
                      tileId: tile.id,
                      wide: tile.wide,
                      child:
                          !_editing &&
                              _farTiles.contains(tile.id) &&
                              _tileRects[tile.id] != null
                          ? SizedBox(height: _tileRects[tile.id]!.height)
                          : _wrapTile(
                              tile: tile,
                              index: index,
                              total: total,
                              ambientOn: ambientOn,
                              flipT: flipT,
                              isDraggingSlot: tile.id == _draggingId,
                            ),
                  );
                }

                return Stack(
                  clipBehavior: Clip.none,
                  children: [
                    Padding(
                      padding: const EdgeInsets.fromLTRB(
                        _horizPad,
                        _topPad,
                        _horizPad,
                        0,
                      ),
                      child: _HpMasonryLayout(
                        key: _masonryKey,
                        gap: _gridGap,
                        onLayoutRects: _onLayoutRects,
                        children: [
                          for (final item in firstItems)
                            if (item.group case final group?)
                              _MasonryTileEntry(
                                key: ValueKey('hp-masonry-${item.id}'),
                                tileId: item.id,
                                wide: true,
                                breakBefore: _partGap,
                                child: Transform.translate(
                                  offset:
                                      (_flipOffsets[item.id] ?? Offset.zero) *
                                      (1.0 - flipT),
                                  child: _groupHeading(group),
                                ),
                              )
                            else
                              tileEntry(item.tile!),
                          if (donePart.isNotEmpty)
                            _MasonryTileEntry(
                              key: const ValueKey(
                                'hp-masonry-completed-heading',
                              ),
                              tileId: _completedHeadingId,
                              wide: true,
                              breakBefore: _partGap,
                              child: Transform.translate(
                                offset:
                                    (_flipOffsets[_completedHeadingId] ??
                                        Offset.zero) *
                                    (1.0 - flipT),
                                child: HpFoldHeading(
                                  key: const ValueKey(
                                    'hp-habits-section-completed',
                                  ),
                                  title: 'Completed',
                                  open: !_completedFolded,
                                  onToggle: _toggleCompletedFold,
                                ),
                              ),
                            ),
                          for (final t in shownDone) tileEntry(t),
                        ],
                      ),
                    ),

                    // Edit layout: top-right 32 dp raised resize badges (48×48 tap box)
                    if (_editing)
                      for (final tile in shownTiles)
                        if (tile.id != _draggingId &&
                            _tileRects.containsKey(tile.id))
                          () {
                            final r = _tileRects[tile.id]!;
                            final flipDelta =
                                (_flipOffsets[tile.id] ?? Offset.zero) *
                                (1.0 - flipT);
                            final left =
                                _horizPad + r.right - 34.0 + flipDelta.dx;
                            final top = _topPad + r.top - 14.0 + flipDelta.dy;
                            return Positioned(
                              key: ValueKey('hp-resize-pos-${tile.id}'),
                              left: left,
                              top: top,
                              width: 48,
                              height: 48,
                              child: IgnorePointer(
                                ignoring: _draggingId != null,
                                child: AnimatedOpacity(
                                  opacity: _draggingId == null ? 1.0 : 0.0,
                                  duration: hpFadeDuration(
                                    context,
                                    const Duration(milliseconds: 140),
                                  ),
                                  curve: Curves.easeOut,
                                  child: Transform.scale(
                                    scale: badgeScale,
                                    child: _ResizeBadge(
                                      key: ValueKey('hp-resize-${tile.id}'),
                                      habitName: tile.name,
                                      wide: tile.wide,
                                      onTap: () => widget.onSetTileSize(
                                        tile,
                                        tile.wide ? 'compact' : 'wide',
                                      ),
                                    ),
                                  ),
                                ),
                              ),
                            );
                          }(),

                    // Floating elevated dragged tile
                    if (draggingTile != null && _dragStartRect != null)
                      Positioned(
                        left: _horizPad + _dragStartRect!.left + dragOffset.dx,
                        top: _topPad + _dragStartRect!.top + dragOffset.dy,
                        width: _dragStartRect!.width,
                        child: IgnorePointer(
                          child: Transform.scale(
                            scale: 1.04,
                            child: DecoratedBox(
                              decoration: BoxDecoration(
                                borderRadius: BorderRadius.circular(
                                  draggingTile.wide ? 20 : 22,
                                ),
                                boxShadow: [
                                  BoxShadow(
                                    color: Colors.black.withValues(
                                      alpha: tokens.isDark ? 0.55 : 0.22,
                                    ),
                                    blurRadius: 24,
                                    spreadRadius: -4,
                                    offset: const Offset(0, 12),
                                  ),
                                ],
                              ),
                              child: TodayHabitTileCard(
                                tile: draggingTile,
                                editing: true,
                                lifted: true,
                                isFuture: widget.isFuture,
                                onTick: () {},
                                onSetValue: (_) {},
                                onOpenHabit: () {},
                              ),
                            ),
                          ),
                        ),
                      ),
                  ],
                );
              },
            ),
        ],
      ),
    );
  }

  Widget _wrapTile({
    required TodayHabitTile tile,
    required int index,
    required int total,
    required bool ambientOn,
    required double flipT,
    required bool isDraggingSlot,
  }) {
    final flipDelta = (_flipOffsets[tile.id] ?? Offset.zero) * (1.0 - flipT);

    final jiggles = _editing && ambientOn && !isDraggingSlot;

    Widget card = _cards[tile.id] ??= RepaintBoundary(
      child: TodayHabitTileCard(
        key: ValueKey('hp-tile-${tile.id}'),
        tile: tile,
        editing: _editing,
        isFuture: widget.isFuture,
        onTick: () {
          if (!widget.isFuture) widget.onTick(tile);
        },
        onSetValue: (v) {
          if (!widget.isFuture) widget.onSetValue(tile, v);
        },
        onOpenHabit: () => widget.onOpenHabit(tile),
        onLongPress: _editing ? null : () => _enterEditingForTile(tile.id),
      ),
    );

    if (!isDraggingSlot && !_editing) {
      card = KeyedSubtree(
        key: _tileSlotKeys.putIfAbsent(tile.id, GlobalKey.new),
        child: card,
      );
    }

    if (isDraggingSlot) {
      card = Opacity(opacity: 0.22, child: card);
    }

    // Always present (identity at rest), so starting or ending a jiggle or a
    // reorder slide never rebuilds the card underneath.
    card = Transform.translate(
      offset: flipDelta,
      child: _JiggleTurn(
        animation: _jiggle,
        active: jiggles,
        reversed: index.isEven,
        child: card,
      ),
    );

    if (_editing) {
      final actions = <CustomSemanticsAction, VoidCallback>{};
      if (widget.onMove != null) {
        if (index > 0) {
          actions[CustomSemanticsAction(
            label: 'Move ${tile.name} earlier',
          )] = () =>
              widget.onMove!(tile, -1);
        }
        if (index < total - 1) {
          actions[CustomSemanticsAction(
            label: 'Move ${tile.name} later',
          )] = () =>
              widget.onMove!(tile, 1);
        }
      }
      card = Semantics(
        container: true,
        label: '${tile.name}, hold and drag to reorder',
        customSemanticsActions: actions,
        child: RawGestureDetector(
          gestures: <Type, GestureRecognizerFactory>{
            LongPressGestureRecognizer:
                GestureRecognizerFactoryWithHandlers<
                  LongPressGestureRecognizer
                >(() => LongPressGestureRecognizer(duration: tileHoldToDrag), (
                  LongPressGestureRecognizer instance,
                ) {
                  instance.onLongPressStart = (d) => _startDrag(tile, d);
                  instance.onLongPressMoveUpdate = _updateDrag;
                  instance.onLongPressEnd = (_) => _endDrag();
                  instance.onLongPressCancel = _cancelDrag;
                }),
          },
          child: card,
        ),
      );
    }

    return card;
  }
}

/// Edit layout's ±0.5° alternating jiggle (`320 ms`, even tiles the other
/// way round). It listens to the animation itself, so a frame of the jiggle
/// rebuilds one small transform per tile, never the grid or the cards.
class _JiggleTurn extends AnimatedWidget {
  const _JiggleTurn({
    required Animation<double> animation,
    required this.active,
    required this.reversed,
    required this.child,
  }) : super(listenable: animation);

  final bool active;
  final bool reversed;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    var angle = 0.0;
    if (active) {
      final value = (listenable as Animation<double>).value;
      final raw = reversed ? 1.0 - value : value;
      angle = (raw * 2.0 - 1.0) * (0.5 * math.pi / 180.0);
    }
    return Transform.rotate(angle: angle, child: child);
  }
}

/// How long a finger rests on a tile in Edit layout before it lifts and can
/// be dragged (the owner, 12 Dec 2026: "hold to drag"; a quick swipe on a
/// tile scrolls the page instead of moving the tile).
/// How many times the habit grid was laid out again (debug builds only), so a
/// test can check the Edit layout wobble doesn't rebuild it on every frame.
@visibleForTesting
int debugGridBuilds = 0;

const tileHoldToDrag = Duration(milliseconds: 180);

// ---------------------------------------------------------------- Masonry

class _MasonryParentData extends ContainerBoxParentData<RenderBox> {
  String tileId = '';
  bool wide = false;

  /// Non-null for a full-width heading between two parts of the grid (Edit
  /// layout's Completed heading): its space above when something is above it.
  /// The next tiles start right under it (the heading is 48 dp tall).
  double? breakBefore;
}

class _MasonryTileEntry extends ParentDataWidget<_MasonryParentData> {
  const _MasonryTileEntry({
    super.key,
    required this.tileId,
    required this.wide,
    this.breakBefore,
    required super.child,
  });

  final String tileId;
  final bool wide;
  final double? breakBefore;

  @override
  void applyParentData(RenderObject renderObject) {
    final data = renderObject.parentData! as _MasonryParentData;
    var needsLayout = false;
    if (data.tileId != tileId) {
      data.tileId = tileId;
      needsLayout = true;
    }
    if (data.wide != wide) {
      data.wide = wide;
      needsLayout = true;
    }
    if (data.breakBefore != breakBefore) {
      data.breakBefore = breakBefore;
      needsLayout = true;
    }
    if (needsLayout) {
      renderObject.parent?.markNeedsLayout();
    }
  }

  @override
  Type get debugTypicalAncestorWidgetClass => _HpMasonryLayout;
}

/// One child of a Today grid: a tile, or a group's heading (G24).
class _GridItem {
  const _GridItem.tile(TodayHabitTile this.tile) : group = null;
  const _GridItem.heading(HabitGroup this.group) : tile = null;

  final TodayHabitTile? tile;
  final HabitGroup? group;

  String get id => tile?.id ?? _TodayHabitGridState._headingId(group!.id);
}

/// A group heading leaving the not-done part, where it stood.
class _HeadingGhost {
  const _HeadingGhost({required this.group, required this.rect});

  final HabitGroup group;
  final Rect rect;
}

class _ExitingTileGhost {
  const _ExitingTileGhost({required this.tile, required this.rect});

  final TodayHabitTile tile;
  final Rect rect;
}

class _MasonryFlipState {
  Map<String, Rect> beforeRects = const {};
  Map<String, Offset> deltas = const {};
  Set<String> enteringIds = const {};
  bool pending = false;

  void arm(Map<String, Rect> before, Set<String> entering) {
    beforeRects = before;
    enteringIds = entering;
    deltas = const {};
    pending = true;
  }

  void clear() {
    beforeRects = const {};
    deltas = const {};
    enteringIds = const {};
    pending = false;
  }
}

class _SectionHeaderFade extends StatelessWidget {
  const _SectionHeaderFade({
    required this.animation,
    required this.fadeIn,
    required this.child,
  });

  final Animation<double> animation;
  final bool fadeIn;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    final bounded = RepaintBoundary(child: child);
    return AnimatedBuilder(
      animation: animation,
      child: bounded,
      builder: (context, inner) {
        final raw = animation.value.clamp(0.0, 1.0);
        final alpha = fadeIn
            ? Curves.easeOutCubic.transform(raw)
            : 1.0 - Curves.easeOutCubic.transform((raw / 0.55).clamp(0.0, 1.0));
        return FadeTransition(
          opacity: AlwaysStoppedAnimation<double>(alpha.clamp(0.0, 1.0)),
          child: inner,
        );
      },
    );
  }
}

class _SectionRevealTile extends StatelessWidget {
  const _SectionRevealTile({
    required this.animation,
    required this.fromBelow,
    required this.noSlide,
    required this.child,
  });

  final Animation<double> animation;
  final bool fromBelow;
  final bool noSlide;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    final bounded = RepaintBoundary(child: child);
    return AnimatedBuilder(
      animation: animation,
      child: bounded,
      builder: (context, inner) {
        final raw = animation.value.clamp(0.0, 1.0);
        final norm = noSlide ? raw : ((raw - 0.22) / 0.78).clamp(0.0, 1.0);
        final t = Curves.easeOutCubic.transform(norm);
        Widget out = FadeTransition(
          opacity: AlwaysStoppedAnimation<double>(t),
          child: inner,
        );
        if (!noSlide) {
          final dy = (fromBelow ? 12.0 : -12.0) * (1.0 - t);
          out = Transform.translate(offset: Offset(0, dy), child: out);
        }
        return out;
      },
    );
  }
}

class _ExitingGhostOverlay extends StatelessWidget {
  const _ExitingGhostOverlay({
    required this.animation,
    required this.noSlide,
    required this.tile,
    required this.isFuture,
  });

  final Animation<double> animation;
  final bool noSlide;
  final TodayHabitTile tile;
  final bool isFuture;

  @override
  Widget build(BuildContext context) {
    final ghost = RepaintBoundary(
      child: IgnorePointer(
        child: ExcludeSemantics(
          child: TodayHabitTileCard(
            tile: tile,
            isFuture: isFuture,
            isGhost: true,
            onTick: () {},
          ),
        ),
      ),
    );
    return AnimatedBuilder(
      animation: animation,
      child: ghost,
      builder: (context, inner) {
        final raw = animation.value.clamp(0.0, 1.0);
        final norm = noSlide ? raw : (raw / 0.54).clamp(0.0, 1.0);
        final t = Curves.easeOutCubic.transform(norm);
        final alpha = (1.0 - t).clamp(0.0, 1.0);
        if (alpha <= 0.001) return const SizedBox.shrink();
        Widget out = FadeTransition(
          opacity: AlwaysStoppedAnimation<double>(alpha),
          child: inner,
        );
        if (!noSlide) {
          out = Transform.scale(scale: 1.0 - 0.06 * t, child: out);
        }
        return out;
      },
    );
  }
}

/// Interpolates a section's vertical footprint from [fromHeight] to its child's
/// laid-out height (or [targetHeightOverride]) over [animation] without
/// re-laying out the child masonry on animation frames.
class _AnimatedSectionHeight extends SingleChildRenderObjectWidget {
  const _AnimatedSectionHeight({
    required this.fromHeight,
    required this.animation,
    this.targetHeightOverride,
    this.clip = false,
    required super.child,
  });

  final double fromHeight;
  final Animation<double> animation;
  final double? targetHeightOverride;
  final bool clip;

  @override
  RenderObject createRenderObject(BuildContext context) =>
      _RenderAnimatedSectionHeight(
        fromHeight,
        animation,
        targetHeightOverride,
        clip,
      );

  @override
  void updateRenderObject(
    BuildContext context,
    _RenderAnimatedSectionHeight renderObject,
  ) {
    renderObject
      ..fromHeight = fromHeight
      ..animation = animation
      ..targetHeightOverride = targetHeightOverride
      ..clip = clip;
  }
}

class _RenderAnimatedSectionHeight extends RenderProxyBox {
  _RenderAnimatedSectionHeight(
    this._fromHeight,
    this._animation,
    this._targetHeightOverride,
    this._clip,
  );

  double _fromHeight;
  set fromHeight(double value) {
    if (_fromHeight == value) return;
    _fromHeight = value;
    markNeedsLayout();
  }

  Animation<double> _animation;
  set animation(Animation<double> value) {
    if (_animation == value) return;
    if (attached) _animation.removeListener(markNeedsLayout);
    _animation = value;
    if (attached) _animation.addListener(markNeedsLayout);
    markNeedsLayout();
  }

  double? _targetHeightOverride;
  set targetHeightOverride(double? value) {
    if (_targetHeightOverride == value) return;
    _targetHeightOverride = value;
    markNeedsLayout();
  }

  bool _clip;
  set clip(bool value) {
    if (_clip == value) return;
    _clip = value;
    markNeedsPaint();
  }

  @override
  void attach(PipelineOwner owner) {
    super.attach(owner);
    _animation.addListener(markNeedsLayout);
  }

  @override
  void detach() {
    _animation.removeListener(markNeedsLayout);
    super.detach();
  }

  @override
  void performLayout() {
    final childBox = child;
    if (childBox == null) {
      size = constraints.smallest;
      return;
    }
    childBox.layout(
      BoxConstraints(
        minWidth: constraints.maxWidth,
        maxWidth: constraints.maxWidth,
      ),
      parentUsesSize: true,
    );
    final targetH = _targetHeightOverride ?? childBox.size.height;
    final raw = _animation.value.clamp(0.0, 1.0);
    final h = raw >= 0.999
        ? targetH
        : _fromHeight +
              (targetH - _fromHeight) * HpCurves.easeSlide.transform(raw);
    size = constraints.constrain(Size(constraints.maxWidth, math.max(0.0, h)));
  }

  @override
  void paint(PaintingContext context, Offset offset) {
    final childBox = child;
    if (childBox == null) return;
    if (_clip) {
      context.pushClipRect(
        needsCompositing,
        offset,
        Offset.zero & size,
        (ctx, o) => ctx.paintChild(childBox, o),
      );
    } else {
      context.paintChild(childBox, offset);
    }
  }
}

class _HpMasonryLayout extends MultiChildRenderObjectWidget {
  const _HpMasonryLayout({
    super.key,
    required this.gap,
    required this.onLayoutRects,
    this.flipAnimation,
    this.flipState,
    required super.children,
  });

  final double gap;
  final ValueChanged<Map<String, Rect>> onLayoutRects;
  final Animation<double>? flipAnimation;
  final _MasonryFlipState? flipState;

  @override
  RenderObject createRenderObject(BuildContext context) =>
      _RenderMasonry(gap, onLayoutRects, flipAnimation, flipState);

  @override
  void updateRenderObject(BuildContext context, _RenderMasonry renderObject) {
    renderObject
      ..gap = gap
      ..onLayoutRects = onLayoutRects
      ..flipAnimation = flipAnimation
      ..flipState = flipState;
  }
}

class _RenderMasonry extends RenderBox
    with
        ContainerRenderObjectMixin<RenderBox, _MasonryParentData>,
        RenderBoxContainerDefaultsMixin<RenderBox, _MasonryParentData> {
  _RenderMasonry(
    this._gap,
    this.onLayoutRects,
    this._flipAnimation,
    this._flipState,
  );

  double _gap;
  double get gap => _gap;
  set gap(double value) {
    if (_gap == value) return;
    _gap = value;
    markNeedsLayout();
  }

  ValueChanged<Map<String, Rect>> onLayoutRects;

  Animation<double>? _flipAnimation;
  set flipAnimation(Animation<double>? value) {
    if (_flipAnimation == value) return;
    if (attached) _flipAnimation?.removeListener(markNeedsPaint);
    _flipAnimation = value;
    if (attached) _flipAnimation?.addListener(markNeedsPaint);
    markNeedsPaint();
  }

  _MasonryFlipState? _flipState;
  set flipState(_MasonryFlipState? value) {
    if (identical(_flipState, value)) return;
    _flipState = value;
    markNeedsPaint();
  }

  @override
  void attach(PipelineOwner owner) {
    super.attach(owner);
    _flipAnimation?.addListener(markNeedsPaint);
  }

  @override
  void detach() {
    _flipAnimation?.removeListener(markNeedsPaint);
    super.detach();
  }

  @override
  void setupParentData(RenderBox child) {
    if (child.parentData is! _MasonryParentData) {
      child.parentData = _MasonryParentData();
    }
  }

  @override
  void performLayout() {
    final maxW = constraints.maxWidth;
    final colW = math.max(0.0, (maxW - _gap) / 2.0);
    // Where each column's next tile starts: 0 while the column is empty, the
    // last tile's bottom + gap after a tile, a heading's bottom after a
    // heading.
    var next0 = 0.0;
    var next1 = 0.0;
    var bottom = 0.0;
    final rects = <String, Rect>{};

    RenderBox? child = firstChild;
    while (child != null) {
      final data = child.parentData! as _MasonryParentData;
      final breakBefore = data.breakBefore;
      if (breakBefore != null) {
        final y = bottom > 0 ? bottom + breakBefore : 0.0;
        child.layout(
          BoxConstraints(minWidth: maxW, maxWidth: maxW),
          parentUsesSize: true,
        );
        data.offset = Offset(0, y);
        bottom = y + child.size.height;
        next0 = bottom;
        next1 = next0;
        rects[data.tileId] = data.offset & child.size;
      } else if (data.wide) {
        final y = math.max(next0, next1);
        child.layout(
          BoxConstraints(minWidth: maxW, maxWidth: maxW),
          parentUsesSize: true,
        );
        data.offset = Offset(0, y);
        final tileBottom = y + child.size.height;
        bottom = math.max(bottom, tileBottom);
        next0 = tileBottom + _gap;
        next1 = next0;
        rects[data.tileId] = data.offset & child.size;
      } else {
        final useCol0 = next0 <= next1;
        final y = useCol0 ? next0 : next1;
        final x = useCol0 ? 0.0 : colW + _gap;
        child.layout(
          BoxConstraints(minWidth: colW, maxWidth: colW),
          parentUsesSize: true,
        );
        data.offset = Offset(x, y);
        final tileBottom = y + child.size.height;
        bottom = math.max(bottom, tileBottom);
        if (useCol0) {
          next0 = tileBottom + _gap;
        } else {
          next1 = tileBottom + _gap;
        }
        rects[data.tileId] = data.offset & child.size;
      }
      child = data.nextSibling;
    }

    final flip = _flipState;
    if (flip != null && flip.pending) {
      final deltas = <String, Offset>{};
      for (final entry in rects.entries) {
        if (flip.enteringIds.contains(entry.key)) continue;
        final oldRect = flip.beforeRects[entry.key];
        if (oldRect != null) {
          final d = oldRect.topLeft - entry.value.topLeft;
          if (d.distance > 0.5) deltas[entry.key] = d;
        }
      }
      flip.deltas = deltas;
      flip.pending = false;
    }

    size = constraints.constrain(Size(maxW, bottom));
    onLayoutRects(rects);
  }

  @override
  void paint(PaintingContext context, Offset offset) {
    final flip = _flipState;
    final anim = _flipAnimation;
    if (flip == null ||
        flip.deltas.isEmpty ||
        anim == null ||
        anim.value >= 0.999) {
      defaultPaint(context, offset);
      return;
    }
    final remain =
        1.0 - HpCurves.easeSlide.transform(anim.value.clamp(0.0, 1.0));
    RenderBox? child = firstChild;
    while (child != null) {
      final data = child.parentData! as _MasonryParentData;
      final d = flip.deltas[data.tileId];
      final childOffset = d == null ? data.offset : data.offset + d * remain;
      context.paintChild(child, offset + childOffset);
      child = data.nextSibling;
    }
  }

  @override
  bool hitTestChildren(BoxHitTestResult result, {required Offset position}) =>
      defaultHitTestChildren(result, position: position);
}

// ---------------------------------------------------------------- Resize Badge

class _ResizeBadge extends StatelessWidget {
  const _ResizeBadge({
    super.key,
    required this.habitName,
    required this.wide,
    required this.onTap,
  });

  final String habitName;
  final bool wide;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final radius = BorderRadius.circular(16);
    // Solid (100% opaque) in Light, Dark, and Black; >= 96% opaque in Liquid
    // Glass so the resize button stays crisp over any habit colour tint.
    final bg = tokens.isGlass ? const Color(0xF724242E) : tokens.raise;
    final borderColor = switch (tokens.id) {
      HpThemeId.glass => const Color(0x5CFFFFFF),
      HpThemeId.black => const Color(0x40FFFFFF),
      _ => tokens.raiseBorder,
    };
    final shadows = tokens.isGlass
        ? const [
            BoxShadow(
              color: Color(0x99000000),
              blurRadius: 10,
              spreadRadius: -2,
              offset: Offset(0, 3),
            ),
          ]
        : tokens.raiseShadows;
    return HpPress(
      pressedScale: 0.92,
      minTap: 48,
      semanticLabel: 'Make $habitName ${wide ? 'compact' : 'wide'}',
      onTap: onTap,
      child: HpFrost(
        borderRadius: radius,
        // It sits over a tile's corner, so it keeps its frost in Glass.
        sigma: tokens.liftedBlurSigma,
        topHighlight: tokens.raiseTopHighlight,
        shadows: shadows,
        child: Container(
          width: 32,
          height: 32,
          decoration: BoxDecoration(
            color: bg,
            shape: BoxShape.circle,
            border: Border.all(color: borderColor, width: 1),
          ),
          alignment: Alignment.center,
          child: HpIcon(
            wide ? HpIconName.shrink : HpIconName.grow,
            size: 16,
            strokeWidth: 2.0,
            color: tokens.on2,
            active: true,
            accentColor: tokens.bacc,
          ),
        ),
      ),
    );
  }
}

// ---------------------------------------------------------------- Habit Tile

/// Pure presentational habit tile shared by [TodayHabitGrid] and the welcome
/// screen preview. Renders identical radii, padding, icon boxes, palette tints,
/// [TodayHabitStreak], and [HpTickCircle].
class TodayHabitTileCard extends StatefulWidget {
  const TodayHabitTileCard({
    super.key,
    required this.tile,
    this.editing = false,
    this.isFuture = false,
    required this.onTick,
    this.onSetValue,
    this.onOpenHabit,
    this.onLongPress,
    this.lifted = false,
    this.isGhost = false,
    this.tickButtonKey,
    this.tickSemanticLabel,
    this.tickForcedPressed = false,
    this.tickPressedScale = 0.92,
    this.tickUnderlay,
  });

  final TodayHabitTile tile;
  final bool editing;

  /// The copy that follows the finger while dragging in Edit layout: it
  /// floats over other tiles, so it keeps its frost in Liquid Glass.
  final bool lifted;

  /// True for a short-lived non-interactive exiting ghost during Incomplete ↔
  /// Completed transitions (omits interactive widget keys to avoid duplicates).
  final bool isGhost;
  final bool isFuture;
  final VoidCallback onTick;
  final ValueChanged<int>? onSetValue;
  final VoidCallback? onOpenHabit;
  final VoidCallback? onLongPress;

  /// Optional key placed on the tick circle for measurement/testing.
  final Key? tickButtonKey;

  /// Optional override for the tick button's TalkBack label.
  final String? tickSemanticLabel;

  /// Holds the tick button in its pressed visual scale (for the welcome demo).
  final bool tickForcedPressed;

  /// Scale applied while the tick button is pressed.
  final double tickPressedScale;

  /// Decorative widget painted directly behind the tick circle (e.g. ripple).
  final Widget? tickUnderlay;

  @override
  State<TodayHabitTileCard> createState() => _TodayHabitTileCardState();
}

class _TodayHabitTileCardState extends State<TodayHabitTileCard> {
  int? _draggingPct;

  @override
  void didUpdateWidget(covariant TodayHabitTileCard old) {
    super.didUpdateWidget(old);
    if (widget.tile.id != old.tile.id) {
      _draggingPct = null;
    }
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final h = widget.tile;
    final locked = widget.isFuture || widget.editing;
    final habitColor = h.palette.color;
    final cleanOn = h.kind == HabitKind.avoid && h.logged && h.value >= 100;
    final slipOn = h.kind == HabitKind.avoid && h.logged && h.value == 0;
    final pct = _draggingPct ?? h.value;
    final pctFull = h.kind == HabitKind.percent && pct >= 100;
    final checkDone = h.kind == HabitKind.check && h.complete;
    final iconActive = checkDone || cleanOn || pctFull;

    final radius = BorderRadius.circular(h.wide ? 20 : 22);

    Color bg = tokens.hsrf;
    if (checkDone || cleanOn) {
      bg = Color.lerp(tokens.hsrf, habitColor, 0.14)!;
    } else if (pctFull) {
      bg = Color.lerp(tokens.hsrf, habitColor, 0.09)!;
    }

    // [box] is 44 dp, or 36 dp on a compact tile of a narrow phone (360 dp
    // Galaxy A01 and smaller) so the name keeps room for whole words.
    Widget iconTileOf(double box) {
      final Widget iconVisual = Container(
        width: box,
        height: box,
        decoration: BoxDecoration(
          color: slipOn
              ? tokens.tint
              : habitColor.withValues(alpha: tokens.isDark ? 0.22 : 0.16),
          borderRadius: BorderRadius.circular(box * 14 / 44),
        ),
        alignment: Alignment.center,
        child: HpIcon(
          h.icon,
          size: box >= 44 ? 24 : 22,
          strokeWidth: 1.8,
          color: slipOn ? tokens.mute : habitColor,
          active: iconActive && !slipOn,
          fillColor: habitColor.withValues(alpha: 0.28),
          accentColor: habitColor,
        ),
      );
      if (widget.onOpenHabit == null) return iconVisual;
      return !widget.editing && !widget.isGhost
          ? HpPress(
              key: ValueKey('hp-tile-icon-${h.id}'),
              pressedScale: 0.90,
              minTap: 48,
              semanticLabel: 'Open ${h.name}',
              onTap: widget.onOpenHabit,
              child: iconVisual,
            )
          : SizedBox(width: 48, height: 48, child: Center(child: iconVisual));
    }

    final iconTile = iconTileOf(44);

    // Any percent progress (> 0%) lights & increments the streak flame live
    // while dragging, and dims back cleanly if dragged back to 0%.
    final liveStreak =
        h.kind == HabitKind.percent && _draggingPct != null && !widget.isFuture
        ? liveHabitStreak(
            HabitKind.percent,
            h.streakBefore,
            value: _draggingPct!,
            logged: _draggingPct! > 0,
          )
        : (count: h.streak, lit: h.streakLit);

    final streak = TodayHabitStreak(
      key: widget.isGhost ? null : ValueKey('hp-streak-${h.id}'),
      count: liveStreak.count,
      lit: liveStreak.lit,
      onTintedLight: !tokens.isDark && (checkDone || cleanOn || pctFull),
    );

    final nameStyle = HpType.body(
      16,
      weight: FontWeight.w500,
      color: tokens.ink,
      height: 1.25,
    );

    Widget checkButton() {
      Widget tickCircle = HpTickCircle(
        key: widget.tickButtonKey,
        checked: h.complete,
        color: habitColor,
        size: 40,
        disabled: widget.isFuture,
      );
      if (widget.tickUnderlay != null) {
        tickCircle = Stack(
          clipBehavior: Clip.none,
          alignment: Alignment.center,
          children: [widget.tickUnderlay!, tickCircle],
        );
      }
      return ExcludeSemantics(
        excluding: widget.editing,
        child: IgnorePointer(
          ignoring: widget.editing,
          child: GestureDetector(
            behavior: HitTestBehavior.opaque,
            onTap: widget.isFuture ? () {} : null,
            child: HpPress(
              key: widget.isGhost ? null : ValueKey('hp-check-${h.id}'),
              pressedScale: widget.tickPressedScale,
              pressDuration: const Duration(milliseconds: 120),
              forcedPressed: widget.tickForcedPressed,
              minTap: 48,
              semanticLabel:
                  widget.tickSemanticLabel ??
                  '${h.name}, ${h.complete ? 'done' : 'not done'}',
              toggled: h.complete,
              enabled: !widget.isFuture,
              onTap: widget.isFuture ? null : widget.onTick,
              child: tickCircle,
            ),
          ),
        ),
      );
    }

    Widget buildBody() {
      if (h.wide) {
        return _buildWideBody(
          tokens: tokens,
          h: h,
          habitColor: habitColor,
          cleanOn: cleanOn,
          slipOn: slipOn,
          pct: pct,
          locked: locked,
          iconTile: iconTile,
          streak: streak,
          nameStyle: nameStyle,
          checkButton: checkButton,
        );
      }
      return _buildCompactBody(
        tokens: tokens,
        h: h,
        habitColor: habitColor,
        cleanOn: cleanOn,
        slipOn: slipOn,
        pct: pct,
        locked: locked,
        iconTileOf: iconTileOf,
        streak: streak,
        nameStyle: nameStyle,
        checkButton: checkButton,
      );
    }

    Widget surface = HpFrost(
      borderRadius: radius,
      sigma: widget.lifted ? tokens.liftedBlurSigma : tokens.surfaceBlurSigma,
      topHighlight: tokens.hairTopHighlight,
      child: AnimatedContainer(
        duration: hpFadeDuration(context, const Duration(milliseconds: 280)),
        curve: HpCurves.easeSlide,
        constraints: BoxConstraints(minHeight: h.wide ? 64 : 114),
        decoration: BoxDecoration(
          color: bg,
          borderRadius: radius,
          border: Border.all(color: tokens.hairBorder, width: 1),
        ),
        child: ClipRRect(
          // Only the slip stripes and the welcome tap ripple reach the
          // corners; everything else sits inside the 12 dp padding. A
          // rounded clip per tile costs a weak phone ~30% of Today's drawing.
          clipBehavior: slipOn || widget.tickUnderlay != null
              ? Clip.antiAlias
              : Clip.none,
          borderRadius: radius,
          child: CustomPaint(
            painter: slipOn ? _SlipStripesPainter(color: tokens.tint) : null,
            child: Padding(
              padding: const EdgeInsets.all(12),
              child: buildBody(),
            ),
          ),
        ),
      ),
    );

    if (widget.editing || widget.isGhost || widget.onLongPress == null) {
      return surface;
    }

    return GestureDetector(
      key: ValueKey('hp-tile-body-${h.id}'),
      behavior: HitTestBehavior.translucent,
      onLongPress: widget.onLongPress,
      child: surface,
    );
  }

  Widget _buildWideBody({
    required HpTokens tokens,
    required TodayHabitTile h,
    required Color habitColor,
    required bool cleanOn,
    required bool slipOn,
    required int pct,
    required bool locked,
    required Widget iconTile,
    required Widget streak,
    required TextStyle nameStyle,
    required Widget Function() checkButton,
  }) {
    if (h.kind == HabitKind.percent) {
      return Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        mainAxisSize: MainAxisSize.min,
        children: [
          Row(
            crossAxisAlignment: CrossAxisAlignment.center,
            children: [
              iconTile,
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Text(
                      h.name,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: nameStyle,
                    ),
                    const SizedBox(height: 3),
                    streak,
                  ],
                ),
              ),
              const SizedBox(width: 8),
              _AnimatedPercentText(
                value: pct,
                color: habitColor,
                immediate: _draggingPct != null,
              ),
            ],
          ),
          const SizedBox(height: 6),
          ExcludeSemantics(
            excluding: widget.editing,
            child: IgnorePointer(
              ignoring: widget.editing,
              child: _PercentFillBar(
                key: widget.isGhost ? null : ValueKey('hp-percent-bar-${h.id}'),
                habitName: h.name,
                value: pct,
                color: habitColor,
                locked: locked,
                onDragChanged: (v) => setState(() => _draggingPct = v),
                onCommit: (v) {
                  widget.onSetValue?.call(v);
                  if (mounted) setState(() => _draggingPct = null);
                },
              ),
            ),
          ),
        ],
      );
    }

    if (h.kind == HabitKind.avoid) {
      return Row(
        crossAxisAlignment: CrossAxisAlignment.center,
        children: [
          iconTile,
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              mainAxisSize: MainAxisSize.min,
              children: [
                Text(
                  h.name,
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                  style: nameStyle,
                ),
                const SizedBox(height: 3),
                streak,
              ],
            ),
          ),
          const SizedBox(width: 8),
          ExcludeSemantics(
            excluding: widget.editing,
            child: IgnorePointer(
              ignoring: widget.editing,
              child: SizedBox(
                width: 104,
                child: _AvoidToggle(
                  key: widget.isGhost ? null : ValueKey('hp-avoid-${h.id}'),
                  habitName: h.name,
                  habitColor: habitColor,
                  cleanOn: cleanOn,
                  slipOn: slipOn,
                  locked: locked,
                  forceIconOnly: true,
                  onPick: (v) => widget.onSetValue?.call(v),
                ),
              ),
            ),
          ),
        ],
      );
    }

    // Wide Check row
    return Row(
      crossAxisAlignment: CrossAxisAlignment.center,
      children: [
        iconTile,
        const SizedBox(width: 12),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            mainAxisSize: MainAxisSize.min,
            children: [
              Text(
                h.name,
                maxLines: 2,
                overflow: TextOverflow.ellipsis,
                style: nameStyle,
              ),
              const SizedBox(height: 3),
              streak,
            ],
          ),
        ),
        const SizedBox(width: 4),
        checkButton(),
      ],
    );
  }

  Widget _buildCompactBody({
    required HpTokens tokens,
    required TodayHabitTile h,
    required Color habitColor,
    required bool cleanOn,
    required bool slipOn,
    required int pct,
    required bool locked,
    required Widget Function(double box) iconTileOf,
    required Widget streak,
    required TextStyle nameStyle,
    required Widget Function() checkButton,
  }) {
    final topRow = Builder(
      builder: (context) {
        // Narrow phones (< 380 dp, e.g. the 360 dp Galaxy A01) use a smaller
        // icon box so names wrap at spaces rather than mid-word; on the
        // narrowest (< 340 dp) the name goes under the icon and gets the
        // tile's whole width. Screen width, not a LayoutBuilder: the welcome
        // preview sizes tiles with IntrinsicHeight.
        final screenW = MediaQuery.sizeOf(context).width;
        final narrow = screenW < 380;
        final name = Text(
          h.name,
          maxLines: 2,
          overflow: TextOverflow.ellipsis,
          style: nameStyle,
        );
        if (screenW < 340) {
          return Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            mainAxisSize: MainAxisSize.min,
            children: [iconTileOf(36), const SizedBox(height: 8), name],
          );
        }
        return Row(
          crossAxisAlignment: CrossAxisAlignment.center,
          children: [
            iconTileOf(narrow ? 36 : 44),
            SizedBox(width: narrow ? 8 : 10),
            Expanded(child: name),
          ],
        );
      },
    );

    if (h.kind == HabitKind.check) {
      return Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        mainAxisSize: MainAxisSize.min,
        children: [
          topRow,
          const SizedBox(height: 10),
          Row(
            crossAxisAlignment: CrossAxisAlignment.center,
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            children: [
              Flexible(
                child: FittedBox(
                  fit: BoxFit.scaleDown,
                  alignment: Alignment.centerLeft,
                  child: streak,
                ),
              ),
              checkButton(),
            ],
          ),
        ],
      );
    }

    if (h.kind == HabitKind.avoid) {
      return Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        mainAxisSize: MainAxisSize.min,
        children: [
          topRow,
          const SizedBox(height: 10),
          streak,
          const SizedBox(height: 10),
          ExcludeSemantics(
            excluding: widget.editing,
            child: IgnorePointer(
              ignoring: widget.editing,
              child: _AvoidToggle(
                key: widget.isGhost ? null : ValueKey('hp-avoid-${h.id}'),
                habitName: h.name,
                habitColor: habitColor,
                cleanOn: cleanOn,
                slipOn: slipOn,
                locked: locked,
                forceIconOnly: false,
                onPick: (v) => widget.onSetValue?.call(v),
              ),
            ),
          ),
        ],
      );
    }

    // Compact Percent tile
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      mainAxisSize: MainAxisSize.min,
      children: [
        topRow,
        const SizedBox(height: 10),
        Row(
          crossAxisAlignment: CrossAxisAlignment.center,
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: [
            Flexible(
              child: FittedBox(
                fit: BoxFit.scaleDown,
                alignment: Alignment.centerLeft,
                child: streak,
              ),
            ),
            const SizedBox(width: 6),
            Flexible(
              child: FittedBox(
                fit: BoxFit.scaleDown,
                alignment: Alignment.centerRight,
                child: _AnimatedPercentText(
                  value: pct,
                  color: habitColor,
                  immediate: _draggingPct != null,
                ),
              ),
            ),
          ],
        ),
        const SizedBox(height: 2),
        ExcludeSemantics(
          excluding: widget.editing,
          child: IgnorePointer(
            ignoring: widget.editing,
            child: _PercentFillBar(
              key: widget.isGhost ? null : ValueKey('hp-percent-bar-${h.id}'),
              habitName: h.name,
              value: pct,
              color: habitColor,
              locked: locked,
              onDragChanged: (v) => setState(() => _draggingPct = v),
              onCommit: (v) {
                widget.onSetValue?.call(v);
                if (mounted) setState(() => _draggingPct = null);
              },
            ),
          ),
        ),
      ],
    );
  }
}

// ---------------------------------------------------------------- Streak

const _grayscaleMatrixValues = <double>[
  0.2126, 0.7152, 0.0722, 0, 0, //
  0.2126, 0.7152, 0.0722, 0, 0,
  0.2126, 0.7152, 0.0722, 0, 0,
  0, 0, 0, 1, 0,
];

/// Habit streak indicator (`🔥` + bold tabular count). Only when changed,
/// never on the first build (phone, 12 Dec 2026, "feel premium"):
/// - the count rolls like an odometer ([HpRollingNumber]) 120 ms after the
///   tick, so it reads as the tick's result;
/// - lighting (700 ms): the colour warms from grey over 280 ms, the flame
///   grows up from its base, a soft warm glow blooms and fades, and one small
///   flicker settles it;
/// - going out (450 ms): it sinks a little while the colour drains to grey.
class TodayHabitStreak extends StatefulWidget {
  const TodayHabitStreak({
    super.key,
    required this.count,
    required this.lit,
    this.onTintedLight = false,
  });

  final int count;
  final bool lit;
  final bool onTintedLight;

  static const igniteDuration = Duration(milliseconds: 700);
  static const outDuration = Duration(milliseconds: 450);

  @override
  State<TodayHabitStreak> createState() => _TodayHabitStreakState();
}

class _TodayHabitStreakState extends State<TodayHabitStreak>
    with SingleTickerProviderStateMixin {
  late final AnimationController _flameCtrl = AnimationController(
    vsync: this,
    duration: TodayHabitStreak.igniteDuration,
    value: 1.0,
  );

  @override
  void didUpdateWidget(covariant TodayHabitStreak old) {
    super.didUpdateWidget(old);
    if (widget.lit != old.lit) {
      _flameCtrl.duration = widget.lit
          ? TodayHabitStreak.igniteDuration
          : TodayHabitStreak.outDuration;
      if (hpNoMotion(context)) {
        _flameCtrl.value = 1.0;
      } else {
        _flameCtrl.forward(from: 0.0);
      }
    }
  }

  @override
  void dispose() {
    _flameCtrl.dispose();
    super.dispose();
  }

  static double _seg(double ms, double from, double to, Curve curve) {
    if (ms <= from) return 0.0;
    if (ms >= to) return 1.0;
    return curve.transform((ms - from) / (to - from));
  }

  /// A colour matrix between full colour (0) and the unlit grey (1).
  static ColorFilter _greyFilter(double amount) {
    final a = amount.clamp(0.0, 1.0);
    final m = <double>[];
    for (var row = 0; row < 4; row++) {
      for (var col = 0; col < 5; col++) {
        final id = row == col ? 1.0 : 0.0;
        final grey = _grayscaleMatrixValues[row * 5 + col];
        m.add(id + (grey - id) * a);
      }
    }
    return ColorFilter.matrix(m);
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final mutedColor = widget.onTintedLight
        ? const Color(0xFF52525B)
        : tokens.mute;
    final numStyle = HpType.body(
      15.5,
      weight: FontWeight.w700,
      color: widget.lit ? tokens.ink : mutedColor,
      tabular: true,
      height: 1.15,
    );

    final flame = RepaintBoundary(
      child: AnimatedBuilder(
        animation: _flameCtrl,
        builder: (context, _) {
          final animating = _flameCtrl.value < 0.999;
          final ms = _flameCtrl.value * _flameCtrl.duration!.inMilliseconds;
          double grey = widget.lit ? 0.0 : 1.0;
          double opacity = widget.lit ? 1.0 : 0.68;
          double sx = 1.0;
          double sy = 1.0;
          double glow = 0.0;
          if (animating) {
            if (widget.lit) {
              grey = 1.0 - _seg(ms, 0, 280, Curves.easeOut);
              opacity = 0.68 + 0.32 * _seg(ms, 0, 280, Curves.easeOut);
              final grow = _seg(ms, 0, 380, Curves.easeOutCubic);
              sx = 0.85 + 0.15 * grow;
              sy = 0.6 + 0.4 * grow;
              if (ms > 380) {
                // One settling flicker: 1 -> 1.06 -> 0.98 -> 1.
                final f = (ms - 380) / 320;
                sy =
                    1.0 +
                    0.06 * math.sin(f * math.pi) * (1.0 - f) -
                    0.02 * math.sin(f * 2 * math.pi) * f;
              }
              final bloom = _seg(ms, 0, 220, Curves.easeOut);
              final fade = _seg(ms, 220, 700, Curves.easeInOut);
              glow = bloom * (1.0 - fade);
            } else {
              final e = _seg(ms, 0, 450, Curves.easeInOutCubic);
              grey = e;
              opacity = 1.0 - 0.32 * e;
              sy = 1.0 - 0.15 * math.sin(e * math.pi);
              sx = 1.0 - 0.06 * math.sin(e * math.pi);
            }
          }

          Widget glyph = const _StreakFlameGlyph(size: 17);
          if (grey > 0.001) {
            glyph = ColorFiltered(colorFilter: _greyFilter(grey), child: glyph);
          }
          if (opacity < 0.999) {
            glyph = Opacity(opacity: opacity, child: glyph);
          }
          if (sx != 1.0 || sy != 1.0) {
            glyph = Transform(
              alignment: Alignment.bottomCenter,
              transform: Matrix4.diagonal3Values(sx, sy, 1.0),
              child: glyph,
            );
          }
          return SizedBox.square(
            dimension: 17,
            child: Stack(
              clipBehavior: Clip.none,
              alignment: Alignment.center,
              children: [
                if (glow > 0.01)
                  Positioned(
                    left: -9,
                    top: -9,
                    right: -9,
                    bottom: -9,
                    child: CustomPaint(painter: _FlameGlowPainter(glow)),
                  ),
                glyph,
              ],
            ),
          );
        },
      ),
    );

    return Semantics(
      label: '${widget.count}-day streak',
      excludeSemantics: true,
      child: Row(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.center,
        children: [
          flame,
          const SizedBox(width: 4),
          HpRollingNumber(
            value: widget.count,
            style: numStyle,
            delay: const Duration(milliseconds: 120),
          ),
        ],
      ),
    );
  }
}

/// A soft warm bloom behind a lighting flame: a radial gradient, no blur.
class _FlameGlowPainter extends CustomPainter {
  const _FlameGlowPainter(this.strength);

  final double strength;

  @override
  void paint(Canvas canvas, Size size) {
    final rect = Offset.zero & size;
    canvas.drawCircle(
      rect.center.translate(0, size.height * 0.06),
      size.shortestSide / 2,
      Paint()
        ..shader = RadialGradient(
          colors: [
            const Color(0xFFFB923C).withValues(alpha: 0.42 * strength),
            const Color(0xFFFDE047).withValues(alpha: 0.16 * strength),
            const Color(0x00FB923C),
          ],
          stops: const [0.0, 0.45, 1.0],
        ).createShader(rect),
    );
  }

  @override
  bool shouldRepaint(_FlameGlowPainter old) => old.strength != strength;
}

/// Crisp vector flame matching `🔥` across every Android device and headless
/// screenshot environment (tinted grayscale + 0.55 opacity when unlit).
class _StreakFlameGlyph extends StatelessWidget {
  const _StreakFlameGlyph({required this.size});

  final double size;

  @override
  Widget build(BuildContext context) {
    return CustomPaint(
      size: Size.square(size),
      painter: const _StreakFlamePainter(),
    );
  }
}

class _StreakFlamePainter extends CustomPainter {
  const _StreakFlamePainter();

  static final _outer = parseSvgPath(
    'M12 22c-4.7 0-8-3.2-8-7.8 0-3.8 2.1-6.2 3.8-8.1.3 2.1 1.3 3.1 2.4 3.4'
    '-.6-3-.2-6.1 1.4-9.1 2.4 3.9 7.8 6.8 7.8 13.8 0 4.6-3.1 7.8-7.4 7.8z',
  );
  static final _mid = parseSvgPath(
    'M12 22c-3.1 0-5.4-2.1-5.4-5.2 0-2.5 1.5-4.1 2.7-5.4.2 1.5.9 2.2 1.8 2.4'
    '-.4-2.1-.1-4.1 1.0-6.1 1.7 2.8 4.7 4.8 4.7 9.1 0 3.1-2.1 5.2-4.8 5.2z',
  );
  static final _core = parseSvgPath(
    'M12 21.5c-1.7 0-3-1.2-3-2.9 0-1.5.9-2.5 1.8-3.4.2.9.6 1.3 1.2 1.5'
    '-.2-1.1 0-2.2.7-3.3 1.0 1.6 2.3 2.8 2.3 5.2 0 1.7-1.3 2.9-3 2.9z',
  );

  @override
  void paint(Canvas canvas, Size size) {
    canvas.save();
    canvas.scale(size.width / 24.0, size.height / 24.0);
    canvas.drawPath(_outer, Paint()..color = const Color(0xFFEA580C));
    canvas.drawPath(_mid, Paint()..color = const Color(0xFFF97316));
    canvas.drawPath(_core, Paint()..color = const Color(0xFFFDE047));
    canvas.restore();
  }

  @override
  bool shouldRepaint(_StreakFlamePainter old) => false;
}

// ---------------------------------------------------------------- Avoid Toggle

enum _AvoidChoice { none, clean, slip }

class _AvoidToggle extends StatefulWidget {
  const _AvoidToggle({
    super.key,
    required this.habitName,
    required this.habitColor,
    required this.cleanOn,
    required this.slipOn,
    required this.locked,
    required this.forceIconOnly,
    required this.onPick,
  });

  final String habitName;
  final Color habitColor;
  final bool cleanOn;
  final bool slipOn;
  final bool locked;
  final bool forceIconOnly;
  final ValueChanged<int> onPick;

  @override
  State<_AvoidToggle> createState() => _AvoidToggleState();
}

class _AvoidToggleState extends State<_AvoidToggle>
    with TickerProviderStateMixin {
  late _AvoidChoice _choice = _choiceOf(widget.cleanOn, widget.slipOn);
  late _AvoidChoice _lastNonNone = _choice == _AvoidChoice.none
      ? _AvoidChoice.clean
      : _choice;

  late final AnimationController _popCtrl = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 300),
    value: _choice == _AvoidChoice.none ? 0.0 : 1.0,
  );

  static _AvoidChoice _choiceOf(bool clean, bool slip) => clean
      ? _AvoidChoice.clean
      : slip
      ? _AvoidChoice.slip
      : _AvoidChoice.none;

  @override
  void didUpdateWidget(covariant _AvoidToggle old) {
    super.didUpdateWidget(old);
    final next = _choiceOf(widget.cleanOn, widget.slipOn);
    if (next == _choice) return;
    final prev = _choice;
    _choice = next;
    if (next != _AvoidChoice.none) {
      _lastNonNone = next;
    }
    final noMotion = hpNoMotion(context);
    if (prev == _AvoidChoice.none && next != _AvoidChoice.none) {
      if (noMotion) {
        _popCtrl.value = 1.0;
      } else {
        _popCtrl.forward(from: 0.0);
      }
    } else if (prev != _AvoidChoice.none && next == _AvoidChoice.none) {
      if (noMotion) {
        _popCtrl.value = 0.0;
      } else {
        _popCtrl.reverse();
      }
    } else {
      // Clean <-> Slip: keep knob at full scale while AnimatedAlign slides it.
      _popCtrl.value = 1.0;
    }
  }

  @override
  void dispose() {
    _popCtrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final noMotion = hpNoMotion(context);
    final slideDur = noMotion
        ? Duration.zero
        : const Duration(milliseconds: 380);
    final knobChoice = _choice == _AvoidChoice.none ? _lastNonNone : _choice;
    final isSlipKnob = knobChoice == _AvoidChoice.slip;

    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onTap: widget.locked ? () {} : null,
      child: Opacity(
        opacity: widget.locked ? 0.55 : 1.0,
        child: LayoutBuilder(
          builder: (context, constraints) {
            final showLabels =
                !widget.forceIconOnly && constraints.maxWidth > 150.0;
            const trackHeight = 48.0;
            final knobWidth = math.max(0.0, (constraints.maxWidth - 8.0) / 2.0);
            const knobHeight = trackHeight - 8.0;

            return SizedBox(
              height: trackHeight,
              child: Stack(
                fit: StackFit.expand,
                children: [
                  // Track + sliding/popping knob (visual 40 dp knob inside 48 dp track)
                  Container(
                    padding: const EdgeInsets.all(3),
                    decoration: BoxDecoration(
                      color: tokens.tint,
                      borderRadius: BorderRadius.circular(999),
                      border: Border.all(color: tokens.line2, width: 1),
                    ),
                    child: AnimatedAlign(
                      duration: _choice == _AvoidChoice.none
                          ? Duration.zero
                          : slideDur,
                      curve: HpCurves.easeSlide,
                      alignment: isSlipKnob
                          ? Alignment.centerRight
                          : Alignment.centerLeft,
                      child: AnimatedBuilder(
                        animation: _popCtrl,
                        builder: (context, child) {
                          if (_popCtrl.value <= 0.001) {
                            return const SizedBox.shrink();
                          }
                          final t = noMotion
                              ? 1.0
                              : HpCurves.spring.transform(_popCtrl.value);
                          final scale = 0.72 + 0.28 * t;
                          return Opacity(
                            opacity: _popCtrl.value.clamp(0.0, 1.0),
                            child: Transform.scale(scale: scale, child: child),
                          );
                        },
                        child: AnimatedContainer(
                          duration: hpFadeDuration(
                            context,
                            const Duration(milliseconds: 200),
                          ),
                          width: knobWidth,
                          height: knobHeight,
                          decoration: BoxDecoration(
                            color: isSlipKnob
                                ? tokens.cor.withValues(alpha: 0.24)
                                : widget.habitColor,
                            borderRadius: BorderRadius.circular(999),
                            border: isSlipKnob
                                ? Border.all(
                                    color: tokens.cor.withValues(alpha: 0.55),
                                    width: 1.5,
                                  )
                                : null,
                          ),
                        ),
                      ),
                    ),
                  ),

                  // Two full-48 dp-tall buttons (Clean | Slip) for Android tap-target compliance
                  Row(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      Expanded(
                        child: HpPress(
                          key: ValueKey('hp-avoid-clean-${widget.habitName}'),
                          pressedScale: 0.94,
                          semanticLabel: '${widget.habitName}, stayed clean',
                          toggled: widget.cleanOn,
                          enabled: !widget.locked,
                          onTap: widget.locked
                              ? null
                              : () => widget.onPick(100),
                          child: Center(
                            child: Row(
                              mainAxisAlignment: MainAxisAlignment.center,
                              mainAxisSize: MainAxisSize.min,
                              children: [
                                HpIcon(
                                  HpIconName.shield,
                                  size: 18,
                                  strokeWidth: 1.8,
                                  color: widget.cleanOn
                                      ? tokens.sxk
                                      : tokens.mute,
                                ),
                                if (showLabels) ...[
                                  const SizedBox(width: 5),
                                  Flexible(
                                    child: Text(
                                      'Clean',
                                      maxLines: 1,
                                      overflow: TextOverflow.ellipsis,
                                      style: HpType.body(
                                        14,
                                        weight: FontWeight.w700,
                                        color: widget.cleanOn
                                            ? tokens.sxk
                                            : tokens.mute,
                                      ),
                                    ),
                                  ),
                                ],
                              ],
                            ),
                          ),
                        ),
                      ),
                      Expanded(
                        child: HpPress(
                          key: ValueKey('hp-avoid-slip-${widget.habitName}'),
                          pressedScale: 0.94,
                          semanticLabel: '${widget.habitName}, slipped',
                          toggled: widget.slipOn,
                          enabled: !widget.locked,
                          onTap: widget.locked ? null : () => widget.onPick(0),
                          child: Center(
                            child: Row(
                              mainAxisAlignment: MainAxisAlignment.center,
                              mainAxisSize: MainAxisSize.min,
                              children: [
                                HpIcon(
                                  HpIconName.slip,
                                  size: 18,
                                  strokeWidth: 1.8,
                                  color: widget.slipOn
                                      ? tokens.cor
                                      : tokens.mute,
                                ),
                                if (showLabels) ...[
                                  const SizedBox(width: 5),
                                  Flexible(
                                    child: Text(
                                      'Slip',
                                      maxLines: 1,
                                      overflow: TextOverflow.ellipsis,
                                      style: HpType.body(
                                        14,
                                        weight: FontWeight.w700,
                                        color: widget.slipOn
                                            ? tokens.cor
                                            : tokens.mute,
                                      ),
                                    ),
                                  ),
                                ],
                              ],
                            ),
                          ),
                        ),
                      ),
                    ],
                  ),
                ],
              ),
            );
          },
        ),
      ),
    );
  }
}

/// Diagonal `135°` subtle stripes rendered behind a Slipped Avoid habit tile.
class _SlipStripesPainter extends CustomPainter {
  const _SlipStripesPainter({required this.color});

  final Color color;

  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint()
      ..color = color
      ..strokeWidth = 5.0
      ..style = PaintingStyle.stroke;
    const step = 13.0;
    final diag = size.width + size.height;
    for (var d = -size.height; d < diag; d += step) {
      canvas.drawLine(
        Offset(d, 0),
        Offset(d - size.height, size.height),
        paint,
      );
    }
  }

  @override
  bool shouldRepaint(_SlipStripesPainter old) => old.color != color;
}

// ---------------------------------------------------------------- Percent

/// Tabular `Outfit 600 21` + `14 dp %` label tweening smoothly over `280 ms`
/// (turns habit colour at `100%`).
class _AnimatedPercentText extends StatelessWidget {
  const _AnimatedPercentText({
    required this.value,
    required this.color,
    required this.immediate,
  });

  final int value;
  final Color color;
  final bool immediate;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final dur = immediate || hpNoMotion(context)
        ? Duration.zero
        : const Duration(milliseconds: 280);
    return TweenAnimationBuilder<double>(
      tween: Tween<double>(end: value.toDouble()),
      duration: dur,
      curve: Curves.easeOutCubic,
      builder: (context, animVal, _) {
        final shown = animVal.round();
        final full = shown >= 100;
        return Text.rich(
          TextSpan(
            text: '$shown',
            style: HpType.display(
              21,
              weight: FontWeight.w600,
              color: full ? color : tokens.ink,
              letterSpacing: -0.4,
              height: 1.0,
            ),
            children: [
              TextSpan(
                text: '%',
                style: HpType.body(
                  14,
                  weight: FontWeight.w600,
                  color: full ? color : tokens.mute,
                ),
              ),
            ],
          ),
          maxLines: 1,
          softWrap: false,
        );
      },
    );
  }
}

/// Interactive `28 dp` fill bar (`radius 14`, `18%` fill + `3 dp` leading edge;
/// `38%` fill and hidden edge at `100%`), snapping to steps of `5` on tap or
/// horizontal drag inside a `48 dp` tall touch zone.
class _PercentFillBar extends StatefulWidget {
  const _PercentFillBar({
    super.key,
    required this.habitName,
    required this.value,
    required this.color,
    required this.locked,
    required this.onDragChanged,
    required this.onCommit,
  });

  final String habitName;
  final int value;
  final Color color;
  final bool locked;
  final ValueChanged<int> onDragChanged;
  final ValueChanged<int> onCommit;

  @override
  State<_PercentFillBar> createState() => _PercentFillBarState();
}

/// Smooth fill (phone, 12 Dec 2026): while a finger drags, the fill follows
/// it exactly and only the number snaps to steps of 5 (a light tick every
/// 10%); on release the fill glides to the saved step. Only the bar repaints
/// on a drag frame ([_fill] drives a painter); the tile rebuilds per step.
class _PercentFillBarState extends State<_PercentFillBar>
    with SingleTickerProviderStateMixin {
  static const _catchUp = Duration(milliseconds: 100);
  static const _release = Duration(milliseconds: 180);
  static const _external = Duration(milliseconds: 220);

  late final ValueNotifier<double> _fill = ValueNotifier(
    widget.value.clamp(0, 100) / 100.0,
  );
  late final AnimationController _glide = AnimationController(vsync: this)
    ..addListener(_onGlide);
  Curve _glideCurve = Curves.easeOutCubic;
  double _from = 0;
  double _to = 0;
  bool _dragging = false;
  int? _activeDrag;

  @override
  void didUpdateWidget(covariant _PercentFillBar old) {
    super.didUpdateWidget(old);
    if (!_dragging && widget.value != old.value) {
      final target = widget.value.clamp(0, 100) / 100.0;
      final settledThere =
          !_glide.isAnimating && (target - _fill.value).abs() < 0.0001;
      final glidingThere = _glide.isAnimating && (target - _to).abs() < 0.0001;
      if (!settledThere && !glidingThere) {
        _glideTo(target, _external, HpCurves.easeSlide);
      }
    }
  }

  @override
  void dispose() {
    _glide.dispose();
    _fill.dispose();
    super.dispose();
  }

  void _onGlide() {
    _fill.value = _from + (_to - _from) * _glideCurve.transform(_glide.value);
  }

  void _glideTo(double target, Duration duration, Curve curve) {
    if (hpNoMotion(context)) {
      _glide.stop();
      _from = _to = target;
      _fill.value = target;
      return;
    }
    _from = _fill.value;
    _to = target;
    _glideCurve = curve;
    _glide.duration = duration;
    _glide.forward(from: 0.0);
  }

  void _follow(double fraction) {
    // Catching up after the drag starts: move the glide's end with the finger.
    if (_glide.isAnimating) {
      _to = fraction;
      _onGlide();
    } else {
      _fill.value = fraction;
    }
  }

  static int _snap(double fraction) =>
      ((fraction * 100.0 / 5.0).round() * 5).clamp(0, 100);

  double _fractionOf(double dx, double width) =>
      width <= 0 ? _fill.value : (dx / width).clamp(0.0, 1.0);

  void _stepTo(int next) {
    if (next == _activeDrag) return;
    final prev = _activeDrag;
    _activeDrag = next;
    if (prev != null && prev ~/ 10 != next ~/ 10 && hpHapticsOn(context)) {
      HapticFeedback.selectionClick();
    }
    widget.onDragChanged(next);
  }

  void _endDrag() {
    if (!_dragging) return;
    _dragging = false;
    final commit = _activeDrag ?? widget.value;
    _activeDrag = null;
    _glideTo(commit / 100.0, _release, Curves.easeOutCubic);
    widget.onCommit(commit);
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final pct = widget.value.clamp(0, 100);

    return LayoutBuilder(
      builder: (context, constraints) {
        final width = constraints.maxWidth;
        return Semantics(
          container: true,
          slider: true,
          enabled: !widget.locked,
          label: '${widget.habitName} progress',
          value: '$pct%',
          increasedValue: '${math.min(100, pct + 5)}%',
          decreasedValue: '${math.max(0, pct - 5)}%',
          onIncrease: widget.locked
              ? null
              : () => widget.onCommit(math.min(100, pct + 5)),
          onDecrease: widget.locked
              ? null
              : () => widget.onCommit(math.max(0, pct - 5)),
          child: Opacity(
            opacity: widget.locked ? 0.55 : 1.0,
            child: GestureDetector(
              behavior: HitTestBehavior.opaque,
              onTap: widget.locked ? () {} : null,
              onTapUp: widget.locked
                  ? null
                  : (details) => widget.onCommit(
                      _snap(_fractionOf(details.localPosition.dx, width)),
                    ),
              onHorizontalDragStart: widget.locked
                  ? null
                  : (details) {
                      _dragging = true;
                      final f = _fractionOf(details.localPosition.dx, width);
                      _glideTo(f, _catchUp, Curves.easeOutCubic);
                      _stepTo(_snap(f));
                    },
              onHorizontalDragUpdate: widget.locked
                  ? null
                  : (details) {
                      final f = _fractionOf(details.localPosition.dx, width);
                      _follow(f);
                      _stepTo(_snap(f));
                    },
              onHorizontalDragEnd: widget.locked ? null : (_) => _endDrag(),
              onHorizontalDragCancel: widget.locked ? null : _endDrag,
              child: SizedBox(
                height: 48,
                child: Center(
                  child: RepaintBoundary(
                    child: CustomPaint(
                      key: const ValueKey('hp-percent-fill'),
                      size: Size(width, 28),
                      painter: _PercentFillPainter(
                        fill: _fill,
                        track: tokens.tint,
                        color: widget.color,
                      ),
                    ),
                  ),
                ),
              ),
            ),
          ),
        );
      },
    );
  }
}

/// The % bar: track, fill (stronger at 100%) and the edge handle, all eased
/// by the fill itself so the 100% change never jumps.
class _PercentFillPainter extends CustomPainter {
  _PercentFillPainter({
    required this.fill,
    required this.track,
    required this.color,
  }) : super(repaint: fill);

  final ValueNotifier<double> fill;
  final Color track;
  final Color color;

  @override
  void paint(Canvas canvas, Size size) {
    final f = fill.value.clamp(0.0, 1.0);
    final rrect = RRect.fromRectAndRadius(
      Offset.zero & size,
      const Radius.circular(14),
    );
    canvas.save();
    canvas.clipRRect(rrect);
    canvas.drawRect(Offset.zero & size, Paint()..color = track);
    final w = size.width * f;
    if (w > 0) {
      // 0 below 97%, 1 at 100%: the fill deepens and the handle fades out.
      final full = ((f - 0.97) / 0.03).clamp(0.0, 1.0);
      canvas.drawRect(
        Rect.fromLTWH(0, 0, w, size.height),
        Paint()..color = color.withValues(alpha: 0.18 + 0.20 * full),
      );
      final handle = (1.0 - full) * (w / 6.0).clamp(0.0, 1.0);
      if (handle > 0.01) {
        canvas.drawRRect(
          RRect.fromRectAndRadius(
            Rect.fromLTWH(math.max(0, w - 3), 5, 3, size.height - 10),
            const Radius.circular(2),
          ),
          Paint()..color = color.withValues(alpha: handle),
        );
      }
    }
    canvas.restore();
  }

  @override
  bool shouldRepaint(_PercentFillPainter old) =>
      old.fill != fill || old.track != track || old.color != color;
}

// ---------------------------------------------------------------- Empty State

class _EmptyHabitsState extends StatelessWidget {
  const _EmptyHabitsState({
    required this.hasAnyHabits,
    required this.isFuture,
    required this.journalEntryCount,
    required this.onAddHabit,
    this.onWriteToday,
  });

  final bool hasAnyHabits;
  final bool isFuture;
  final int journalEntryCount;
  final VoidCallback onAddHabit;
  final VoidCallback? onWriteToday;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final writeLabel = journalEntryCount == 0
        ? 'Write about today'
        : 'Write about today · $journalEntryCount';
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 28),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          Text(
            hasAnyHabits
                ? 'Rest day — nothing scheduled'
                : 'No habits yet — add your first habit',
            textAlign: TextAlign.center,
            style: HpType.body(
              15,
              weight: FontWeight.w500,
              color: tokens.mute,
              height: 1.4,
            ),
          ),
          const SizedBox(height: 16),
          Wrap(
            alignment: WrapAlignment.center,
            crossAxisAlignment: WrapCrossAlignment.center,
            spacing: 10,
            runSpacing: 10,
            children: [
              HpPillButton(
                key: const ValueKey('hp-today-create-habit'),
                label: 'Create habit',
                icon: HpIconName.plus,
                variant: HpPillVariant.reversed,
                minHeight: 40,
                padding: const EdgeInsets.symmetric(
                  horizontal: 16,
                  vertical: 8,
                ),
                semanticLabel: 'Create habit',
                onTap: onAddHabit,
              ),
              if (!isFuture && onWriteToday != null)
                HpPillButton(
                  key: const ValueKey('hp-today-journal-add'),
                  icon: HpIconName.pen,
                  label: writeLabel,
                  variant: HpPillVariant.surface,
                  minHeight: 40,
                  padding: const EdgeInsets.symmetric(
                    horizontal: 14,
                    vertical: 8,
                  ),
                  semanticLabel: journalEntryCount == 0
                      ? 'Write about today'
                      : 'Write about today, $journalEntryCount ${journalEntryCount == 1 ? 'entry' : 'entries'}',
                  onTap: onWriteToday!,
                ),
            ],
          ),
        ],
      ),
    );
  }
}
