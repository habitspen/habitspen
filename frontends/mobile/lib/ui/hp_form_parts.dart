/// Shared parts of the habit and routine editors: the form's spacing, a
/// labelled section, the grouped icon picker with names on long-press, and
/// the "More options" fold that keeps the less-used settings out of the way.
library;

import 'dart:async';

import 'package:flutter/material.dart'; // ignore: deprecated_member_use

import '../data/device_feedback.dart';
import 'hp_controls.dart';
import 'hp_icons.dart';
import 'hp_theme.dart';

/// A form section: its label (and an optional value on the right), the
/// control, and an optional one-line hint under it.
class HpFormSection extends StatelessWidget {
  const HpFormSection({
    super.key,
    required this.label,
    required this.child,
    this.trailing,
    this.hint,
    this.hintKey,
    this.hintIsError = false,
  });

  final String label;
  final Widget child;
  final Widget? trailing;
  final String? hint;
  final Key? hintKey;
  final bool hintIsError;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        HpFieldHeader(label: label, trailing: trailing),
        const SizedBox(height: HpSpace.m),
        child,
        if (hint != null) ...[
          const SizedBox(height: HpSpace.s),
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: HpSpace.xs),
            child: Text(
              hint!,
              key: hintKey,
              style: HpType.body(
                14,
                weight: hintIsError ? FontWeight.w600 : FontWeight.w500,
                color: hintIsError ? tokens.del : tokens.mute,
                height: 1.4,
              ),
            ),
          ),
        ],
      ],
    );
  }
}

/// A value shown on the right of a section's label.
class HpFieldValue extends StatelessWidget {
  const HpFieldValue(this.text, {super.key, this.valueKey, this.muted = false});

  final String text;
  final Key? valueKey;
  final bool muted;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return Text(
      text,
      key: valueKey,
      maxLines: 1,
      overflow: TextOverflow.ellipsis,
      textAlign: TextAlign.end,
      style: HpType.body(
        14,
        weight: FontWeight.w700,
        color: muted ? tokens.mute : tokens.ink,
        tabular: true,
      ),
    );
  }
}

/// Icon size in the pickers: 10% bigger than the 20 dp the editors used
/// (owner, 16 Dec 2026).
const hpPickerIconSize = 22.0;

/// The grouped icon picker: group names in a row of chips, the picked
/// group's icons in a grid of six, and each icon's name in a small bubble
/// while it is held (and in the label's right-hand side once picked).
///
/// [lead] is an extra first choice shown before every group (the routine
/// editor's "Auto"); its key may be ''.
class HpIconPicker extends StatefulWidget {
  const HpIconPicker({
    super.key,
    required this.groups,
    required this.value,
    required this.color,
    required this.onChanged,
    this.lead,
    this.label = 'Icon',
    this.keyPrefix = 'hp-icon',
    this.horizontalPadding = 0.0,
  });

  final List<({String name, List<HpIconChoice> icons})> groups;

  /// The picked choice's key.
  final String value;

  /// The picked icon's background (the habit or routine's colour).
  final Color color;
  final ValueChanged<String> onChanged;
  final HpIconChoice? lead;
  final String label;

  /// Keys are `<keyPrefix>-<icon>` (`auto` for an empty key), the grid is
  /// `<keyPrefix>-grid` and a group chip `<keyPrefix>-group-<n>`.
  final String keyPrefix;

  /// Side padding applied to the header, icon grid, and inside the scrollable
  /// group chip row so the chip row scrolls edge-to-edge without overflowing
  /// its own paint bounds (preventing margin clipping during fade-in reveals).
  final double horizontalPadding;

  @override
  State<HpIconPicker> createState() => _HpIconPickerState();
}

class _HpIconPickerState extends State<HpIconPicker> {
  static const _columns = 6;
  static const _cell = 48.0;
  static const _rowGap = 10.0;

  late int _group = _groupOf(widget.value);
  final ScrollController _groupScroll = ScrollController();

  /// Stable per-group keys so switching groups never reparents a shared key.
  late List<GlobalKey> _chipKeys = List<GlobalKey>.generate(
    widget.groups.length,
    (_) => GlobalKey(),
  );

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted || _group == 0) return;
      _scrollGroupIntoView(_group, animate: false);
    });
  }

  void _scrollGroupIntoView(int g, {required bool animate}) {
    if (g < 0 || g >= _chipKeys.length || !_groupScroll.hasClients) return;
    final chip = _chipKeys[g].currentContext;
    if (chip == null) return;
    final renderObj = chip.findRenderObject();
    if (renderObj == null || !renderObj.attached) return;
    final dur = animate
        ? hpDuration(context, const Duration(milliseconds: 200))
        : Duration.zero;
    _groupScroll.position.ensureVisible(
      renderObj,
      alignment: 0.5,
      duration: dur,
      curve: HpCurves.easeSlide,
    );
  }

  /// The choice whose name is showing, and where in the grid it is.
  ({HpIconChoice choice, int index})? _hint;
  Timer? _hintTimer;

  int _groupOf(String key) {
    for (var g = 0; g < widget.groups.length; g++) {
      if (widget.groups[g].icons.any((c) => c.key == key)) return g;
    }
    return 0;
  }

  @override
  void didUpdateWidget(covariant HpIconPicker old) {
    super.didUpdateWidget(old);
    if (widget.groups.length != _chipKeys.length) {
      _chipKeys = List<GlobalKey>.generate(
        widget.groups.length,
        (_) => GlobalKey(),
      );
    }
    if (_group >= widget.groups.length) _group = 0;
  }

  @override
  void dispose() {
    _hintTimer?.cancel();
    _groupScroll.dispose();
    super.dispose();
  }

  HpIconChoice? get _picked {
    final lead = widget.lead;
    if (lead != null && lead.key == widget.value) return lead;
    for (final g in widget.groups) {
      for (final c in g.icons) {
        if (c.key == widget.value) return c;
      }
    }
    return null;
  }

  void _showName(HpIconChoice choice, int index) {
    DeviceFeedback.tick(enabled: hpHapticsOn(context));
    _hintTimer?.cancel();
    setState(() => _hint = (choice: choice, index: index));
    _hintTimer = Timer(const Duration(milliseconds: 1500), () {
      if (mounted) setState(() => _hint = null);
    });
  }

  /// The chip of group [g]: the open group is dark; the group holding the
  /// picked icon has a dot in the picked colour.
  Widget _groupChip(HpTokens tokens, int g) {
    final on = g == _group;
    final holdsPick = widget.groups[g].icons.any((c) => c.key == widget.value);
    return HpPress(
      key: ValueKey('${widget.keyPrefix}-group-$g'),
      pressedScale: 0.96,
      semanticLabel: '${widget.groups[g].name} icons',
      selected: on,
      onTap: () {
        if (_group != g) {
          setState(() {
            _group = g;
            _hint = null;
          });
          WidgetsBinding.instance.addPostFrameCallback((_) {
            if (mounted && _group == g) {
              _scrollGroupIntoView(g, animate: true);
            }
          });
        } else if (_hint != null) {
          setState(() => _hint = null);
        }
      },
      child: Container(
        height: 40,
        padding: const EdgeInsets.symmetric(horizontal: 14),
        alignment: Alignment.center,
        decoration: BoxDecoration(
          color: on ? tokens.rev : tokens.card,
          borderRadius: BorderRadius.circular(20),
          border: on ? null : Border.all(color: tokens.hairBorder),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Text(
              widget.groups[g].name,
              style: HpType.body(
                14,
                weight: FontWeight.w700,
                color: on ? tokens.revi : tokens.ink,
              ),
            ),
            if (holdsPick && !on) ...[
              const SizedBox(width: 6),
              Container(
                width: 6,
                height: 6,
                decoration: BoxDecoration(
                  color: widget.color,
                  shape: BoxShape.circle,
                ),
              ),
            ],
          ],
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final picked = _picked;
    final choices = [
      if (widget.lead != null) widget.lead!,
      ...widget.groups[_group].icons,
    ];
    final rows = (choices.length + _columns - 1) ~/ _columns;

    final hPad = EdgeInsets.symmetric(horizontal: widget.horizontalPadding);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Padding(
          padding: hPad,
          child: HpFieldHeader(
            label: widget.label,
            trailing: picked == null
                ? null
                : HpFieldValue(
                    picked.label,
                    valueKey: ValueKey('${widget.keyPrefix}-name'),
                  ),
          ),
        ),
        if (widget.groups.length > 1) ...[
          const SizedBox(height: HpSpace.m),
          SizedBox(
            height: 40,
            // A dozen chips: one row, built at once, so the open group's chip
            // can be scrolled into view cleanly without overflowing the widget
            // bounds during fade-in reveals.
            child: SingleChildScrollView(
              key: ValueKey('${widget.keyPrefix}-groups'),
              controller: _groupScroll,
              scrollDirection: Axis.horizontal,
              padding: hPad,
              clipBehavior: widget.horizontalPadding > 0
                  ? Clip.hardEdge
                  : Clip.none,
              child: Row(
                children: [
                  for (var g = 0; g < widget.groups.length; g++) ...[
                    if (g > 0) const SizedBox(width: HpSpace.s),
                    KeyedSubtree(
                      key: _chipKeys[g],
                      child: _groupChip(tokens, g),
                    ),
                  ],
                ],
              ),
            ),
          ),
        ],
        const SizedBox(height: HpSpace.m),
        Padding(
          padding: hPad,
          child: LayoutBuilder(
            builder: (context, constraints) {
              final width = constraints.maxWidth;
              final step = width / _columns;
              final hint = _hint;
              return AnimatedSize(
                duration: hpDuration(
                  context,
                  const Duration(milliseconds: 200),
                ),
                curve: HpCurves.easeSlide,
                alignment: Alignment.topCenter,
                child: SizedBox(
                  key: ValueKey('${widget.keyPrefix}-grid'),
                  height: rows * _cell + (rows - 1) * _rowGap,
                  child: Stack(
                    clipBehavior: Clip.none,
                    children: [
                      for (final (i, choice) in choices.indexed)
                        Positioned(
                          left: (i % _columns) * step + (step - _cell) / 2,
                          top: (i ~/ _columns) * (_cell + _rowGap),
                          width: _cell,
                          height: _cell,
                          child: _IconCell(
                            key: ValueKey(
                              '${widget.keyPrefix}-'
                              '${choice.key.isEmpty ? 'auto' : choice.key}',
                            ),
                            choice: choice,
                            on: choice.key == widget.value,
                            color: widget.color,
                            onTap: () {
                              if (choice.key != widget.value) {
                                widget.onChanged(choice.key);
                              }
                            },
                            onLongPress: () => _showName(choice, i),
                          ),
                        ),
                      if (hint != null)
                        _NameBubble(
                          key: ValueKey('${widget.keyPrefix}-bubble'),
                          text: hint.choice.label,
                          centerX: (hint.index % _columns) * step + step / 2,
                          cellTop: (hint.index ~/ _columns) * (_cell + _rowGap),
                          cellHeight: _cell,
                          // Above the held icon; below it on the first row,
                          // where above could be hidden under the header.
                          below: hint.index < _columns,
                        ),
                    ],
                  ),
                ),
              );
            },
          ),
        ),
      ],
    );
  }
}

class _IconCell extends StatelessWidget {
  const _IconCell({
    super.key,
    required this.choice,
    required this.on,
    required this.color,
    required this.onTap,
    required this.onLongPress,
  });

  final HpIconChoice choice;
  final bool on;
  final Color color;
  final VoidCallback onTap;
  final VoidCallback onLongPress;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return HpPress(
      pressedScale: 0.92,
      semanticLabel: choice.label,
      selected: on,
      onTap: onTap,
      onLongPress: onLongPress,
      child: Container(
        decoration: BoxDecoration(
          color: on ? color : tokens.card,
          borderRadius: BorderRadius.circular(16),
          border: on ? null : Border.all(color: tokens.hairBorder),
        ),
        alignment: Alignment.center,
        child: HpIcon(
          choice.icon,
          size: hpPickerIconSize,
          color: on ? tokens.sxk : tokens.ink,
          active: on,
          fillColor: on ? tokens.sxk.withValues(alpha: 0.22) : null,
          accentColor: on ? tokens.sxk : null,
        ),
      ),
    );
  }
}

/// The held icon's name, in a small dark pill above (or below) it, as wide
/// as its text and kept inside the grid's edges.
class _NameBubble extends StatelessWidget {
  const _NameBubble({
    super.key,
    required this.text,
    required this.centerX,
    required this.cellTop,
    required this.cellHeight,
    required this.below,
  });

  final String text;
  final double centerX;
  final double cellTop;
  final double cellHeight;
  final bool below;

  static const _gap = 6.0;
  static const _padV = 6.0;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final style = HpType.body(14, weight: FontWeight.w700, color: tokens.revi);
    // One line of text at the person's text size, plus padding.
    final height =
        MediaQuery.textScalerOf(context).scale(14) * (style.height ?? 1.3) +
        2 * _padV +
        4;
    return Positioned(
      left: 0,
      right: 0,
      top: below ? cellTop + cellHeight + _gap : cellTop - _gap - height,
      height: height,
      child: IgnorePointer(
        child: TweenAnimationBuilder<double>(
          tween: Tween(begin: 0, end: 1),
          duration: hpDuration(context, const Duration(milliseconds: 140)),
          builder: (context, t, child) => Opacity(
            opacity: t,
            child: Transform.translate(
              offset: Offset(0, (below ? -4 : 4) * (1 - t)),
              child: child,
            ),
          ),
          child: CustomSingleChildLayout(
            delegate: _BubbleLayout(centerX),
            child: Container(
              padding: const EdgeInsets.symmetric(
                horizontal: 12,
                vertical: _padV,
              ),
              decoration: BoxDecoration(
                color: tokens.rev,
                borderRadius: BorderRadius.circular(height / 2),
              ),
              child: Text(
                text,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: style,
              ),
            ),
          ),
        ),
      ),
    );
  }
}

/// Centres the bubble on the held icon, slid back inside the edges.
class _BubbleLayout extends SingleChildLayoutDelegate {
  const _BubbleLayout(this.centerX);

  final double centerX;

  @override
  BoxConstraints getConstraintsForChild(BoxConstraints constraints) =>
      BoxConstraints(
        maxWidth: constraints.maxWidth,
        minHeight: constraints.maxHeight,
        maxHeight: constraints.maxHeight,
      );

  @override
  Offset getPositionForChild(Size size, Size childSize) => Offset(
    (centerX - childSize.width / 2).clamp(0.0, size.width - childSize.width),
    0,
  );

  @override
  bool shouldRelayout(_BubbleLayout old) => old.centerX != centerX;
}

/// Transparent fixed-height spacer shown below the fold inside tall editor
/// sheets while Frame 1 and the initial slide-in frames run, avoiding stark
/// blank bordered boxes before [HpRevealIn] glides the real controls in.
class HpDeferredFormPlaceholder extends StatelessWidget {
  const HpDeferredFormPlaceholder({
    super.key,
    required this.height,
    this.radius = 20,
  });

  final double height;
  final double radius;

  @override
  Widget build(BuildContext context) => SizedBox(height: height);
}

/// Lightweight pure-GPU hide-to-reveal animation for deferred editor and
/// detail sections: fades `0 → 1` and glides upward by [slideOffset] dp over
/// [animation] using a stable widget tree so stateful children (such as
/// [HpIconPicker]) are never unmounted and re-initialized when settled. At
/// `opacity == 1.0` and `Offset.zero`, Flutter skips allocating extra layers.
class HpRevealIn extends StatelessWidget {
  const HpRevealIn({
    super.key,
    required this.animation,
    required this.child,
    this.slideOffset = 10.0,
  });

  final Animation<double> animation;
  final Widget child;
  final double slideOffset;

  @override
  Widget build(BuildContext context) {
    final disableAll = MediaQuery.disableAnimationsOf(context);
    final noSlide = disableAll || hpNoMotion(context) || slideOffset == 0.0;
    return AnimatedBuilder(
      animation: animation,
      child: child,
      builder: (context, inner) {
        final t = disableAll ? 1.0 : animation.value.clamp(0.0, 1.0);
        final settled = t >= 0.999;
        return Transform.translate(
          offset: Offset(
            0,
            (noSlide || settled) ? 0.0 : slideOffset * (1.0 - t),
          ),
          child: FadeTransition(
            opacity: AlwaysStoppedAnimation<double>(settled ? 1.0 : t),
            child: inner,
          ),
        );
      },
    );
  }
}

/// "More options": a row with a one-line summary of what's inside; tapping it
/// unfolds [child] (or [builder] lazily) below.
class HpMoreOptions extends StatelessWidget {
  const HpMoreOptions({
    super.key,
    required this.open,
    required this.summary,
    required this.onToggle,
    this.child,
    this.builder,
  }) : assert(child != null || builder != null);

  final bool open;
  final String summary;
  final VoidCallback onToggle;
  final Widget? child;
  final WidgetBuilder? builder;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        HpPress(
          key: const ValueKey('hp-more-options'),
          pressedScale: 0.98,
          semanticLabel: open ? 'Fewer options' : 'More options, $summary',
          toggled: open,
          onTap: onToggle,
          child: Container(
            constraints: const BoxConstraints(minHeight: 60),
            padding: const EdgeInsets.fromLTRB(
              HpSpace.l,
              HpSpace.m,
              HpSpace.m,
              HpSpace.m,
            ),
            decoration: BoxDecoration(
              color: tokens.card,
              borderRadius: BorderRadius.circular(20),
              border: Border.all(color: tokens.hairBorder),
            ),
            child: Row(
              children: [
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Text(
                        open ? 'Fewer options' : 'More options',
                        style: HpType.body(
                          16,
                          weight: FontWeight.w700,
                          color: tokens.ink,
                        ),
                      ),
                      if (!open) ...[
                        const SizedBox(height: 2),
                        Text(
                          summary,
                          maxLines: 2,
                          overflow: TextOverflow.ellipsis,
                          style: HpType.body(
                            14,
                            weight: FontWeight.w500,
                            color: tokens.mute,
                          ),
                        ),
                      ],
                    ],
                  ),
                ),
                const SizedBox(width: HpSpace.s),
                AnimatedRotation(
                  turns: open ? 0.5 : 0,
                  duration: hpDuration(
                    context,
                    const Duration(milliseconds: 200),
                  ),
                  child: HpIcon(HpIconName.down, size: 20, color: tokens.mute),
                ),
              ],
            ),
          ),
        ),
        AnimatedSize(
          duration: hpDuration(context, const Duration(milliseconds: 240)),
          curve: HpCurves.easeSlide,
          alignment: Alignment.topCenter,
          child: open
              ? Padding(
                  padding: const EdgeInsets.only(top: HpSpace.xl),
                  child: builder != null ? builder!(context) : child!,
                )
              : const SizedBox(width: double.infinity),
        ),
      ],
    );
  }
}
