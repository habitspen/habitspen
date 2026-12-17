/// Finger-following pages for Today's week strip and the month calendars on
/// Today, Stats and the habit page (owner, 16 Dec 2026).
///
/// The page under the finger moves with it and the next or previous page
/// slides in beside it (never on top of it); on release the page settles on a
/// critically damped spring that keeps the fling's speed. When the pages
/// differ in height (a 5-row and a 6-row month), the pager's height follows
/// the swipe. Built for weak phones: at most two pages exist, each page is
/// built once per swipe (not per frame) and sits in its own layer, and a
/// moving frame only re-lays out this box and shifts those layers.
library;

import 'dart:math' as math;
import 'dart:ui' show lerpDouble;

import 'package:flutter/gestures.dart';
import 'package:flutter/physics.dart';
import 'package:flutter/rendering.dart';
import 'package:flutter/scheduler.dart';
import 'package:flutter/widgets.dart';

import 'hp_theme.dart';

/// The spring that settles a page after the finger lifts: critically damped
/// (no bounce), about 0.3 s from a standstill.
final hpSlideSpring = SpringDescription.withDampingRatio(
  mass: 1,
  stiffness: 320,
  ratio: 1.0,
);

/// How long a page change that wasn't a swipe takes (arrows, Today).
const hpSlideGlideDuration = Duration(milliseconds: 380);

/// A swipe faster than this (dp per second) turns the page whatever its
/// distance.
const hpSlideFlingVelocity = 300.0;

/// A slow drag turns the page once it is this share of the way across.
const hpSlideTurnShare = 0.35;

/// Space between two months while a calendar slides.
const hpMonthPageGap = 24.0;

/// Where a sliding pager is: the page shown, the page coming in (if any) on
/// side [dir] (+1 right, -1 left), and how far across it is ([t], -1..1;
/// positive moves towards the page on the right).
@immutable
class HpSlideState<T> {
  const HpSlideState(this.shown, this.incoming, this.dir, this.t);

  final T shown;
  final T? incoming;
  final int dir;
  final double t;
}

/// Shared between an [HpSlidePager] and the [HpSlideLabel]s that move with
/// it. Owned by the screen that shows both.
class HpSlideController<T> extends ChangeNotifier {
  HpSlideState<T>? _state;

  /// The pager's position, or null before the pager is shown.
  HpSlideState<T>? get state => _state;

  void _set(HpSlideState<T> next) {
    _state = next;
    notifyListeners();
  }
}

/// Pages that follow the finger. [current] is owned by the parent: after a
/// swipe comes to rest on another page, [onSettled] reports it (never during
/// the motion, so heavy work it starts can't stutter the slide). When the
/// parent changes [current] itself, the new page glides in from the side it
/// lies on, in one page-width slide however far away it is, unless
/// [glideChanges] is false or Reduce motion is on.
class HpSlidePager<T extends Object> extends StatefulWidget {
  const HpSlidePager({
    super.key,
    required this.current,
    required this.prev,
    required this.next,
    required this.compare,
    required this.pageBuilder,
    required this.onSettled,
    this.controller,
    this.glideChanges = true,
    this.pageGap = 0,
    this.yieldAtEdges = false,
    this.interruptible = false,
    this.swipeEnabled = true,
    this.prevActionLabel,
    this.nextActionLabel,
  });

  final T current;

  /// The page before / after [page], or null at the first / last one.
  final T? Function(T page) prev;
  final T? Function(T page) next;

  /// Orders two pages (< 0 when [a] comes before [b]).
  final int Function(T a, T b) compare;
  final Widget Function(BuildContext context, T page) pageBuilder;
  final ValueChanged<T> onSettled;
  final HpSlideController<T>? controller;
  final bool glideChanges;

  /// Space between two pages while they slide (0: one continuous strip, as
  /// the week's days; a month calendar gets a gap so the months read apart).
  final double pageGap;

  /// When true, a horizontal drag heading past the first or last page rejects
  /// the gesture arena instead of stretching, so an outer pager (e.g. main
  /// bottom tabs) can take over cleanly.
  final bool yieldAtEdges;

  /// When true, changing [current] back to the currently shown page mid-glide
  /// reverses immediately from the current offset instead of waiting for the
  /// first glide to finish.
  final bool interruptible;

  /// Whether horizontal finger swiping is enabled on this pager.
  final bool swipeEnabled;

  /// TalkBack actions that turn one page ("Previous week", "Next week").
  final String? prevActionLabel;
  final String? nextActionLabel;

  @override
  State<HpSlidePager<T>> createState() => _HpSlidePagerState<T>();
}

class _HpSlidePagerState<T extends Object> extends State<HpSlidePager<T>>
    with SingleTickerProviderStateMixin {
  late final AnimationController _pos = AnimationController.unbounded(
    vsync: this,
  )..addListener(_report);

  late T _shown = widget.current;
  T? _incoming;
  int _dir = 0;

  /// Where the parent asked to go while a slide was still running.
  T? _pending;

  /// Where the running slide will stop.
  late T _heading = widget.current;
  bool _dragging = false;
  double _width = 1;

  /// Each page is built once and reused until the parent rebuilds.
  final Map<T, Widget> _pages = {};

  @override
  void initState() {
    super.initState();
    _report();
  }

  @override
  void didUpdateWidget(covariant HpSlidePager<T> old) {
    super.didUpdateWidget(old);
    _pages.clear();
    final target = widget.current;
    // Only a changed [current] is a request; other rebuilds (a tick, a sync)
    // just refresh the pages.
    final changed = widget.compare(target, old.current) != 0;
    if (_pos.isAnimating && !_dragging) {
      if (widget.interruptible && changed) {
        _pending = null;
        if (widget.compare(target, _shown) == 0) {
          _heading = _shown;
          _pos
              .animateTo(
                0.0,
                duration: hpSlideGlideDuration,
                curve: HpCurves.easeSlide,
              )
              .then((_) => _arrive(0, report: false));
          return;
        }
        _pos.stop();
        _moveTo(target);
        return;
      }
      // Mid-slide: finish it first, then go on to where the parent wants.
      if (changed) {
        _pending = widget.compare(target, _heading) == 0 ? null : target;
      }
      return;
    }
    if (_dragging && !changed) return;
    if (widget.compare(target, _shown) == 0) return;
    _dragging = false;
    _pos.stop();
    _moveTo(target);
  }

  @override
  void dispose() {
    _pos.dispose();
    super.dispose();
  }

  void _report() {
    final controller = widget.controller;
    if (controller == null) return;
    final state = HpSlideState<T>(
      _shown,
      _incoming,
      _dir,
      _pos.value.clamp(-1.0, 1.0),
    );
    // Labels elsewhere in the tree may not be marked dirty mid-build.
    if (SchedulerBinding.instance.schedulerPhase ==
        SchedulerPhase.persistentCallbacks) {
      SchedulerBinding.instance.addPostFrameCallback((_) {
        if (mounted) controller._set(state);
      });
    } else {
      controller._set(state);
    }
  }

  /// Glides to [target], or jumps there when gliding is off.
  void _moveTo(T target) {
    final glide =
        widget.glideChanges &&
        !hpNoMotion(context) &&
        TickerMode.valuesOf(context).enabled;
    if (glide) {
      _glideTo(target, report: false);
      return;
    }
    setState(() {
      _shown = target;
      _incoming = null;
      _dir = 0;
    });
    if (_pos.value != 0) {
      _pos.value = 0;
    } else {
      _report();
    }
  }

  T get _effectiveShown => _pos.isAnimating && !_dragging ? _heading : _shown;

  T? _neighbour(int dir) => dir > 0
      ? widget.next(_shown)
      : dir < 0
      ? widget.prev(_shown)
      : null;

  /// Slides [target] in as the incoming page (from wherever the pager is).
  void _glideTo(T target, {required bool report}) {
    final dir = widget.compare(target, _shown) > 0 ? 1 : -1;
    _heading = target;
    setState(() {
      _incoming = target;
      _dir = dir;
    });
    _pos
        .animateTo(
          dir.toDouble(),
          duration: hpSlideGlideDuration,
          curve: HpCurves.easeSlide,
        )
        .then((_) => _arrive(dir, report: report));
  }

  /// The motion has stopped at [end] (-1, 0 or 1).
  void _arrive(int end, {required bool report}) {
    if (!mounted) return;
    setState(() {
      if (end != 0 && _incoming != null) _shown = _incoming as T;
      _incoming = null;
      _dir = 0;
    });
    _pos.value = 0;
    final pending = _pending;
    _pending = null;
    if (pending != null) {
      // The parent moved on meanwhile: follow it, and don't report this stop.
      if (widget.compare(pending, _shown) != 0) _moveTo(pending);
      return;
    }
    if (report && widget.compare(_shown, widget.current) != 0) {
      widget.onSettled(_shown);
    }
  }

  void _setIncomingFor(double t) {
    final dir = t > 0 ? 1 : (t < 0 ? -1 : _dir);
    final page = t == 0 ? _incoming : _neighbour(dir);
    if (dir != _dir || page != _incoming) {
      setState(() {
        _dir = page == null ? 0 : dir;
        _incoming = page;
      });
    }
  }

  void _onDragStart(DragStartDetails _) {
    // The finger wins over any slide that was running or queued.
    _pos.stop();
    _pending = null;
    _dragging = true;
  }

  void _onDragUpdate(DragUpdateDetails d) {
    if (!_dragging) return;
    var t = _pos.value;
    var dt = -d.delta.dx / _width;
    // Heading past the first or last page: stretch, with resistance.
    final heading = (t + dt).sign.toInt();
    if (heading != 0 && _neighbour(heading) == null) {
      dt *= 0.3;
      t = (t + dt).clamp(-0.12, 0.12);
    } else {
      t += dt;
    }
    // A long drag carries on past the incoming page.
    while (t >= 1 && widget.next(_shown) != null) {
      _shown = widget.next(_shown) as T;
      t -= 1;
      _pages.removeWhere((k, _) => k != _shown);
    }
    while (t <= -1 && widget.prev(_shown) != null) {
      _shown = widget.prev(_shown) as T;
      t += 1;
      _pages.removeWhere((k, _) => k != _shown);
    }
    t = t.clamp(-1.0, 1.0);
    _setIncomingFor(t);
    _pos.value = t;
  }

  void _onDragEnd(DragEndDetails d) {
    if (!_dragging) return;
    _dragging = false;
    final t = _pos.value;
    final v = -(d.primaryVelocity ?? 0) / _width; // pages a second
    final flingDir = v.abs() * _width > hpSlideFlingVelocity
        ? v.sign.toInt()
        : 0;
    var end = 0;
    if (flingDir != 0) {
      // A fling turns the page it heads to, or cancels a drag the other way.
      end = (t == 0 || t.sign.toInt() == flingDir) ? flingDir : 0;
    } else if (t.abs() > hpSlideTurnShare) {
      end = t.sign.toInt();
    }
    if (end != 0 && _neighbour(end) == null) end = 0;
    if (end != 0) _setIncomingFor(end.toDouble());
    _settle(end, v);
  }

  void _settle(int end, double velocity) {
    _heading = end != 0 && _incoming != null ? _incoming as T : _shown;
    if (hpNoMotion(context) || !TickerMode.valuesOf(context).enabled) {
      _arrive(end, report: true);
      return;
    }
    final sim = SpringSimulation(
      hpSlideSpring,
      _pos.value,
      end.toDouble(),
      velocity,
      tolerance: const Tolerance(distance: 0.001, velocity: 0.01),
    );
    _pos.animateWith(sim).then((_) => _arrive(end, report: true));
  }

  void _turn(int dir) {
    final page = _neighbour(dir);
    if (page == null || _pos.isAnimating) return;
    if (hpNoMotion(context)) {
      setState(() => _incoming = page);
      _arrive(dir, report: true);
      return;
    }
    _glideTo(page, report: true);
  }

  Widget _page(T page) => _pages.putIfAbsent(
    page,
    () => KeyedSubtree(
      key: ValueKey<T>(page),
      child: RepaintBoundary(child: widget.pageBuilder(context, page)),
    ),
  );

  @override
  Widget build(BuildContext context) {
    final children = [
      _page(_shown),
      if (_incoming != null) _page(_incoming as T),
    ];
    final actions = <CustomSemanticsAction, VoidCallback>{
      if (widget.prevActionLabel != null && widget.prev(_shown) != null)
        CustomSemanticsAction(label: widget.prevActionLabel!): () => _turn(-1),
      if (widget.nextActionLabel != null && widget.next(_shown) != null)
        CustomSemanticsAction(label: widget.nextActionLabel!): () => _turn(1),
    };
    final box = LayoutBuilder(
      builder: (context, constraints) {
        // One page is a page and its gap, so the finger moves it 1:1.
        _width = math.max(1, constraints.maxWidth + widget.pageGap);
        return _SlidePagerBox(
          position: _pos,
          dir: _dir,
          gap: widget.pageGap,
          children: children,
        );
      },
    );

    Widget interactive;
    if (!widget.swipeEnabled) {
      interactive = box;
    } else if (widget.yieldAtEdges) {
      final tabScope = HpTabSwipeScope.maybeOf(context);
      interactive = RawGestureDetector(
        behavior: HitTestBehavior.translucent,
        gestures: <Type, GestureRecognizerFactory>{
          _EdgeYieldHorizontalDragRecognizer:
              GestureRecognizerFactoryWithHandlers<
                _EdgeYieldHorizontalDragRecognizer
              >(
                () => _EdgeYieldHorizontalDragRecognizer(
                  canDragPrev: () => widget.prev(_effectiveShown) != null,
                  canDragNext: () => widget.next(_effectiveShown) != null,
                  isOuterSwiping: () => tabScope?.isTabSwiping() ?? false,
                ),
                (instance) {
                  instance.canDragPrev = () =>
                      widget.prev(_effectiveShown) != null;
                  instance.canDragNext = () =>
                      widget.next(_effectiveShown) != null;
                  instance.isOuterSwiping = () =>
                      tabScope?.isTabSwiping() ?? false;
                  instance.onStart = _onDragStart;
                  instance.onUpdate = _onDragUpdate;
                  instance.onEnd = _onDragEnd;
                  instance.onCancel = () {
                    if (_dragging) {
                      _onDragEnd(DragEndDetails(primaryVelocity: 0));
                    }
                  };
                },
              ),
        },
        child: box,
      );
    } else {
      interactive = GestureDetector(
        behavior: HitTestBehavior.translucent,
        onHorizontalDragStart: _onDragStart,
        onHorizontalDragUpdate: _onDragUpdate,
        onHorizontalDragEnd: _onDragEnd,
        onHorizontalDragCancel: () {
          if (_dragging) _onDragEnd(DragEndDetails(primaryVelocity: 0));
        },
        child: box,
      );
    }

    return Semantics(
      customSemanticsActions: actions.isEmpty ? null : actions,
      child: interactive,
    );
  }
}

/// Horizontal drag recognizer that rejects the gesture arena early when the
/// user drags past the first or last page (or while an enclosing tab swipe is
/// already active), letting the outer pager take over cleanly per pointer.
class _EdgeYieldHorizontalDragRecognizer
    extends HorizontalDragGestureRecognizer {
  _EdgeYieldHorizontalDragRecognizer({
    required this.canDragPrev,
    required this.canDragNext,
    required this.isOuterSwiping,
  }) {
    multitouchDragStrategy = MultitouchDragStrategy.latestPointer;
  }

  bool Function() canDragPrev;
  bool Function() canDragNext;
  bool Function() isOuterSwiping;

  final Map<int, Offset> _downPos = <int, Offset>{};
  final Set<int> _decided = <int>{};

  @override
  void addAllowedPointer(PointerDownEvent event) {
    super.addAllowedPointer(event);
    if (isOuterSwiping()) {
      _decided.add(event.pointer);
      resolvePointer(event.pointer, GestureDisposition.rejected);
      return;
    }
    _downPos[event.pointer] = event.position;
    _decided.remove(event.pointer);
  }

  @override
  void acceptGesture(int pointer) {
    _decided.add(pointer);
    _downPos.remove(pointer);
    super.acceptGesture(pointer);
  }

  @override
  void rejectGesture(int pointer) {
    _decided.remove(pointer);
    _downPos.remove(pointer);
    super.rejectGesture(pointer);
  }

  @override
  void handleEvent(PointerEvent event) {
    if (event is PointerUpEvent || event is PointerCancelEvent) {
      _downPos.remove(event.pointer);
      _decided.remove(event.pointer);
    } else if (event is PointerMoveEvent && !_decided.contains(event.pointer)) {
      if (isOuterSwiping()) {
        _decided.add(event.pointer);
        _downPos.remove(event.pointer);
        resolvePointer(event.pointer, GestureDisposition.rejected);
        return;
      }
      final down = _downPos[event.pointer];
      if (down != null) {
        final dx = event.position.dx - down.dx;
        final dy = event.position.dy - down.dy;
        if (dx.abs() > 4.0 && dx.abs() > dy.abs()) {
          if ((dx > 0 && !canDragPrev()) || (dx < 0 && !canDragNext())) {
            _decided.add(event.pointer);
            _downPos.remove(event.pointer);
            resolvePointer(event.pointer, GestureDisposition.rejected);
            return;
          }
        }
      }
    }
    super.handleEvent(event);
  }
}

class _SlidePagerBox extends MultiChildRenderObjectWidget {
  const _SlidePagerBox({
    required this.position,
    required this.dir,
    required this.gap,
    required super.children,
  });

  final Animation<double> position;
  final int dir;
  final double gap;

  @override
  RenderSlidePager createRenderObject(BuildContext context) =>
      RenderSlidePager(position, dir, gap);

  @override
  void updateRenderObject(BuildContext context, RenderSlidePager renderObject) {
    renderObject
      ..position = position
      ..dir = dir
      ..gap = gap;
  }
}

class _SlideParentData extends ContainerBoxParentData<RenderBox> {}

/// Lays out the shown page and (when there is one) the incoming page at their
/// own heights, sizes itself between the two as far as the slide has gone,
/// and paints them side by side, clipped. A frame where only the position
/// changes and both pages are as tall re-paints this layer only.
class RenderSlidePager extends RenderBox
    with
        ContainerRenderObjectMixin<RenderBox, _SlideParentData>,
        RenderBoxContainerDefaultsMixin<RenderBox, _SlideParentData> {
  RenderSlidePager(this._position, this._dir, this._gap);

  double _gap;
  set gap(double value) {
    if (value == _gap) return;
    _gap = value;
    markNeedsPaint();
  }

  Animation<double> _position;
  set position(Animation<double> value) {
    if (identical(value, _position)) return;
    if (attached) _position.removeListener(_moved);
    _position = value;
    if (attached) _position.addListener(_moved);
    markNeedsLayout();
  }

  int _dir;
  int get dir => _dir;
  set dir(int value) {
    if (value == _dir) return;
    _dir = value;
    markNeedsLayout();
  }

  double _laidOutT = 0;
  final _clip = LayerHandle<ClipRectLayer>();

  double get _t => _position.value.clamp(-1.0, 1.0);

  void _moved() {
    final first = firstChild;
    final second = first == null ? null : childAfter(first);
    final sameHeight =
        second == null || first!.size.height == second.size.height;
    // Equal heights: nothing moves but the pages, so only paint again.
    // Never dirty semantics 60 times a second mid-slide.
    if (sameHeight && hasSize && !debugNeedsLayout) {
      markNeedsPaint();
    } else {
      markNeedsLayout();
    }
  }

  @override
  bool get isRepaintBoundary => true;

  @override
  void attach(PipelineOwner owner) {
    super.attach(owner);
    _position.addListener(_moved);
  }

  @override
  void detach() {
    _position.removeListener(_moved);
    super.detach();
  }

  @override
  void dispose() {
    _clip.layer = null;
    super.dispose();
  }

  @override
  void setupParentData(RenderBox child) {
    if (child.parentData is! _SlideParentData) {
      child.parentData = _SlideParentData();
    }
  }

  BoxConstraints _pageConstraints(BoxConstraints c) =>
      BoxConstraints(minWidth: c.maxWidth, maxWidth: c.maxWidth);

  double _heightFor(double t, double h0, double? h1) =>
      h1 == null ? h0 : lerpDouble(h0, h1, t.abs())!;

  @override
  Size computeDryLayout(covariant BoxConstraints constraints) {
    final first = firstChild;
    if (first == null) return constraints.smallest;
    final page = first.getDryLayout(_pageConstraints(constraints));
    return constraints.constrain(Size(constraints.maxWidth, page.height));
  }

  @override
  double computeMinIntrinsicHeight(double width) =>
      firstChild?.getMinIntrinsicHeight(width) ?? 0;

  @override
  double computeMaxIntrinsicHeight(double width) =>
      firstChild?.getMaxIntrinsicHeight(width) ?? 0;

  @override
  double computeMinIntrinsicWidth(double height) =>
      firstChild?.getMinIntrinsicWidth(height) ?? 0;

  @override
  double computeMaxIntrinsicWidth(double height) =>
      firstChild?.getMaxIntrinsicWidth(height) ?? 0;

  @override
  void performLayout() {
    final first = firstChild;
    if (first == null) {
      size = constraints.smallest;
      return;
    }
    final pageConstraints = _pageConstraints(constraints);
    first.layout(pageConstraints, parentUsesSize: true);
    final second = childAfter(first);
    second?.layout(pageConstraints, parentUsesSize: true);
    _laidOutT = _t;
    size = constraints.constrain(
      Size(
        constraints.maxWidth,
        _heightFor(_laidOutT, first.size.height, second?.size.height),
      ),
    );
  }

  Offset _offsetOf(RenderBox child, double t) {
    final w = size.width + _gap;
    if (child == firstChild) return Offset(-t * w, 0);
    return Offset((_dir - t) * w, 0);
  }

  @override
  void paint(PaintingContext context, Offset offset) {
    final t = _t;
    final first = firstChild;
    if (first == null) return;
    final moving = t != 0 || childAfter(first) != null;
    final clip = moving || first.size.height > size.height;
    if (!clip) {
      _clip.layer = null;
      context.paintChild(first, offset);
      return;
    }
    _clip.layer = context.pushClipRect(
      needsCompositing,
      offset,
      Offset.zero & size,
      (context, offset) {
        var child = firstChild;
        while (child != null) {
          context.paintChild(child, offset + _offsetOf(child, t));
          child = childAfter(child);
        }
      },
      oldLayer: _clip.layer,
    );
  }

  @override
  void applyPaintTransform(RenderBox child, Matrix4 transform) {
    final o = _offsetOf(child, _t);
    transform.translateByDouble(o.dx, o.dy, 0, 1);
  }

  @override
  bool hitTestChildren(BoxHitTestResult result, {required Offset position}) {
    final t = _t;
    var child = lastChild;
    while (child != null) {
      final o = _offsetOf(child, t);
      final hit = result.addWithPaintOffset(
        offset: o,
        position: position,
        hitTest: (result, transformed) =>
            child!.hitTest(result, position: transformed),
      );
      if (hit) return true;
      child = childBefore(child);
    }
    return false;
  }

  @override
  Rect? describeApproximatePaintClip(RenderObject child) => Offset.zero & size;
}

/// The month name (and sub-line) above a sliding calendar, moving with its
/// [HpSlidePager]: the old label drifts out and is gone by halfway, then the
/// new one drifts in, so the two never show at once.
class HpSlideLabel<T extends Object> extends StatefulWidget {
  const HpSlideLabel({
    super.key,
    required this.controller,
    required this.fallback,
    required this.builder,
    this.alignment = Alignment.center,
    this.drift = 28,
  });

  final HpSlideController<T> controller;

  /// The page the parent shows; labelled whenever the pager is at rest.
  final T fallback;
  final Widget Function(BuildContext context, T page) builder;
  final AlignmentGeometry alignment;

  /// How far (dp) a label drifts while it fades.
  final double drift;

  @override
  State<HpSlideLabel<T>> createState() => _HpSlideLabelState<T>();
}

class _HpSlideLabelState<T extends Object> extends State<HpSlideLabel<T>> {
  final Map<T, Widget> _labels = {};

  @override
  void didUpdateWidget(covariant HpSlideLabel<T> old) {
    super.didUpdateWidget(old);
    _labels.clear();
  }

  Widget _label(T page) => _labels.putIfAbsent(
    page,
    () => KeyedSubtree(
      key: ValueKey<T>(page),
      child: RepaintBoundary(child: widget.builder(context, page)),
    ),
  );

  // Always keeps the same FadeTransition + Transform wrapper around the cached
  // RepaintBoundary label so Drag Frame 1 never unmounts/remounts the label
  // and at rest (opacity 1.0) RenderAnimatedOpacity paints directly with zero
  // offscreen layer overhead.
  Widget _place(Widget child, double opacity, double dx) => FadeTransition(
    opacity: AlwaysStoppedAnimation<double>(opacity),
    child: Transform.translate(offset: Offset(dx, 0), child: child),
  );

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: widget.controller,
      builder: (context, _) {
        final s = widget.controller.state;
        final moving = s != null && (s.incoming != null || s.t != 0);
        // At rest the parent's page is the truth (a jump may not have been
        // reported yet).
        final shown = moving ? s.shown : widget.fallback;
        final incoming = moving ? s.incoming : null;
        final t = moving ? s.t : 0.0;
        final f = t.abs();
        if (_labels.length > 4) {
          _labels.removeWhere((k, _) => k != shown && k != incoming);
        }
        final children = <Widget>[
          if (incoming == null || f < 0.5)
            _place(
              _label(shown),
              (1 - f * 2).clamp(0.0, 1.0),
              -t * widget.drift,
            ),
          if (incoming != null && f > 0.4)
            _place(
              _label(incoming),
              ((f - 0.4) / 0.6).clamp(0.0, 1.0),
              (s!.dir - t) * widget.drift,
            ),
        ];
        return ClipRect(
          child: Stack(alignment: widget.alignment, children: children),
        );
      },
    );
  }
}

/// Grows or shrinks from [from] dp to its child's own height as [progress]
/// runs from 0 to 1 (eased), clipping the child meanwhile. At 1 it is exactly
/// as tall as the child, so a child whose height changes (a sliding month
/// calendar) is followed at once rather than chased like `AnimatedSize` does.
class HpHeightReveal extends SingleChildRenderObjectWidget {
  const HpHeightReveal({
    super.key,
    required this.progress,
    required this.from,
    this.curve = HpCurves.easeSlide,
    super.child,
  });

  final Animation<double> progress;

  /// The height to start from, or null to be the child's height throughout.
  final double? from;
  final Curve curve;

  @override
  RenderHeightReveal createRenderObject(BuildContext context) =>
      RenderHeightReveal(progress, from, curve);

  @override
  void updateRenderObject(
    BuildContext context,
    RenderHeightReveal renderObject,
  ) {
    renderObject
      ..progress = progress
      ..from = from
      ..curve = curve;
  }
}

class RenderHeightReveal extends RenderProxyBox {
  RenderHeightReveal(this._progress, this._from, this._curve);

  Animation<double> _progress;
  set progress(Animation<double> value) {
    if (identical(value, _progress)) return;
    if (attached) _progress.removeListener(markNeedsLayout);
    _progress = value;
    if (attached) _progress.addListener(markNeedsLayout);
    markNeedsLayout();
  }

  double? _from;
  set from(double? value) {
    if (value == _from) return;
    _from = value;
    markNeedsLayout();
  }

  Curve _curve;
  set curve(Curve value) {
    if (value == _curve) return;
    _curve = value;
    markNeedsLayout();
  }

  final _clip = LayerHandle<ClipRectLayer>();

  @override
  void attach(PipelineOwner owner) {
    super.attach(owner);
    _progress.addListener(markNeedsLayout);
  }

  @override
  void detach() {
    _progress.removeListener(markNeedsLayout);
    super.detach();
  }

  @override
  void dispose() {
    _clip.layer = null;
    super.dispose();
  }

  @override
  Size computeDryLayout(covariant BoxConstraints constraints) =>
      child?.getDryLayout(constraints) ?? constraints.smallest;

  @override
  void performLayout() {
    final child = this.child;
    if (child == null) {
      size = constraints.smallest;
      return;
    }
    child.layout(constraints, parentUsesSize: true);
    final from = _from;
    final p = _progress.value.clamp(0.0, 1.0);
    final height = from == null || p >= 1
        ? child.size.height
        : lerpDouble(from, child.size.height, _curve.transform(p))!;
    size = constraints.constrain(Size(child.size.width, height));
  }

  @override
  void paint(PaintingContext context, Offset offset) {
    final child = this.child;
    if (child == null) return;
    if (child.size.height <= size.height) {
      _clip.layer = null;
      context.paintChild(child, offset);
      return;
    }
    _clip.layer = context.pushClipRect(
      needsCompositing,
      offset,
      Offset.zero & size,
      super.paint,
      oldLayer: _clip.layer,
    );
  }

  @override
  Rect? describeApproximatePaintClip(RenderObject child) =>
      child.paintBounds.height > size.height ? Offset.zero & size : null;
}

/// Months as pager pages.
typedef HpYearMonth = ({int year, int month});
