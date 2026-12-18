/// Habits Pen role-based vector icons (24×24 grid, 1.8 stroke, round caps and
/// joins), brand notebook mark, wordmark, animated password eye, and gold crown.
///
/// Matches `SPEC-tokens-and-icons.md` §4 and `frontends/browser/src/lib/icons.tsx`
/// in pure Dart without extra third-party packages.
library;

import 'dart:math' as math;

import 'package:flutter/material.dart';

import 'hp_theme.dart';

enum HpIconName {
  run,
  water,
  calm,
  book,
  shield,
  phone,
  check,
  plus,
  bell,
  clock,
  later,
  pencil,
  sound,
  vibe,
  left,
  right,
  arrow,
  layout,
  expand,
  shrink,
  today,
  list,
  stats,
  settings,
  globe,
  offline,
  finger,
  sync,
  star,
  flame,
  moon,
  heart,
  sun,
  coffee,
  music,
  leaf,
  bed,
  archive,
  trash,
  mail,
  key,
  signin,
  signout,
  download,
  info,
  external,
  laptop,
  down,
  close,
  shieldAlert,
  history,
  cloudCheck,
  refresh,
  bellOff,
  code,
  user,
  sparkle,
  monitor,
  arrowUpRight,
  arrowDownRight,
  play,
  minus,
  // Habit icons added with server migration 0014 + reorder handle & up chevron.
  dumbbell,
  utensils,
  prayer,
  wallet,
  pill,
  broom,
  walk,
  graduation,
  grip,
  up,
  journal,
  search,
  calendar,
  shuffle,
  ai,
  copy,
  // Role-based icons added for the Final UI Rebuild (`SPEC-tokens-and-icons.md` §4).
  tiles,
  sunrise,
  diamond,
  slip,
  pen,
  grow,
  cl,
  cr,
  calendarMonth,
  filter,
  smile,
  link,
  lightbulb,
  hash,
  // Habit and routine icons added with server migration 0023
  // (shared/habit-icons.json).
  tooth,
  eye,
  scale,
  bath,
  alarm,
  bike,
  swim,
  stretch,
  ball,
  hike,
  timer,
  target,
  hourglass,
  fruit,
  veggies,
  salad,
  drink,
  cooking,
  sweets,
  alcohol,
  briefcase,
  checklist,
  house,
  plant,
  laundry,
  dishes,
  groceries,
  savings,
  card,
  investing,
  budget,
  shopping,
  friends,
  chat,
  gift,
  pet,
  headphones,
  mic,
  camera,
  art,
  games,
  movies,
  tree,
  car,
  ban,
  smoking,
  tv,
  server,
  // Rich text formatting & overflow menu icons for Journal composer.
  bold,
  italic,
  underline,
  moreHorizontal,
}

/// The 81 habit icon names accepted by the server (`backend/app/models.py`
/// HABIT_ICONS, migration 0023), as listed in `shared/habit-icons.json`.
const hpHabitIconNames = <String>{
  'heart',
  'water',
  'pill',
  'bed',
  'alarm',
  'tooth',
  'eye',
  'scale',
  'bath',
  'run',
  'walk',
  'dumbbell',
  'bike',
  'swim',
  'stretch',
  'ball',
  'hike',
  'timer',
  'flame',
  'calm',
  'prayer',
  'smile',
  'journal',
  'target',
  'hourglass',
  'star',
  'utensils',
  'coffee',
  'fruit',
  'veggies',
  'salad',
  'drink',
  'cooking',
  'book',
  'graduation',
  'pencil',
  'laptop',
  'briefcase',
  'lightbulb',
  'code',
  'checklist',
  'calendar',
  'mail',
  'house',
  'broom',
  'laundry',
  'dishes',
  'plant',
  'trash',
  'groceries',
  'wallet',
  'savings',
  'card',
  'budget',
  'investing',
  'shopping',
  'phone',
  'friends',
  'chat',
  'gift',
  'pet',
  'music',
  'headphones',
  'mic',
  'camera',
  'art',
  'games',
  'movies',
  'sun',
  'sunrise',
  'moon',
  'leaf',
  'tree',
  'globe',
  'car',
  'shield',
  'ban',
  'smoking',
  'alcohol',
  'sweets',
  'tv',
};

/// The 20 routine icon names accepted by the server (`backend/app/models.py`
/// ROUTINE_ICONS, migration 0023).
const hpRoutineIconNames = <String>{
  'sunrise',
  'sun',
  'moon',
  'clock',
  'coffee',
  'utensils',
  'briefcase',
  'book',
  'dumbbell',
  'run',
  'calm',
  'prayer',
  'house',
  'broom',
  'friends',
  'car',
  'pill',
  'bed',
  'leaf',
  'heart',
};

HpIconName? hpIconByName(String? name) {
  if (name == null || name.isEmpty) return null;
  for (final value in HpIconName.values) {
    if (value.name == name) return value;
  }
  return null;
}

/// Visual part role matching `SPEC-tokens-and-icons.md` §4 CSS classes.
enum HpIconRole {
  /// Plain outline stroke (`currentColor`).
  stroke,

  /// `.f`: outline at rest; filled (`--nav-fill` or 28% tint) when active.
  f,

  /// `.f` fill-only accent body (used for open-bottom shapes like `bed`).
  fFillOnly,

  /// `.o`: single accent shape (outline at rest; filled + stroked in accent when active).
  o,

  /// `.os`: accent stroke when active.
  os,

  /// `.ko`: accent stroke when active, supporting `drawProgress` path reveal.
  ko,
}

/// Part-level motion tags matching bottom-bar micro-animations.
enum HpIconMotion { none, dp, rb, br, k1, k2 }

/// Per-frame transforms for bottom-bar tab micro-animations.
@immutable
class HpIconMotionState {
  const HpIconMotionState({
    this.dpScales,
    this.ribbonClip,
    this.barScales,
    this.knob1Dx = 0.0,
    this.knob2Dx = 0.0,
    this.koDraw,
  });

  /// Scale factors for the 4 `.dp` squares on the Tiles tab (`0.48 -> 1.0`).
  final List<double>? dpScales;

  /// Vertical clip progress for the `.rb` bookmark ribbon on Journal (`0 -> 1`).
  final double? ribbonClip;

  /// ScaleY factors for the 3 `.br` bars on Stats (`0.55 -> 1.0`).
  final List<double>? barScales;

  /// Horizontal offset in 24×24 units for Settings top knob (`.k1`, `-7 -> 0`).
  final double knob1Dx;

  /// Horizontal offset in 24×24 units for Settings bottom knob (`.k2`, `+7 -> 0`).
  final double knob2Dx;

  /// Optional override for `.ko` draw progress (`0 -> 1`).
  final double? koDraw;

  @override
  bool operator ==(Object other) {
    if (identical(this, other)) return true;
    if (other is! HpIconMotionState) return false;
    return ribbonClip == other.ribbonClip &&
        knob1Dx == other.knob1Dx &&
        knob2Dx == other.knob2Dx &&
        koDraw == other.koDraw &&
        _listEquals(dpScales, other.dpScales) &&
        _listEquals(barScales, other.barScales);
  }

  @override
  int get hashCode => Object.hash(
    ribbonClip,
    knob1Dx,
    knob2Dx,
    koDraw,
    dpScales == null ? null : Object.hashAll(dpScales!),
    barScales == null ? null : Object.hashAll(barScales!),
  );

  static bool _listEquals(List<double>? a, List<double>? b) {
    if (identical(a, b)) return true;
    if (a == null || b == null || a.length != b.length) return false;
    for (var i = 0; i < a.length; i++) {
      if (a[i] != b[i]) return false;
    }
    return true;
  }
}

class _PartSpec {
  const _PartSpec.path(
    this.d, {
    this.role = HpIconRole.stroke,
    this.motion = HpIconMotion.none,
    this.dx = 0,
    this.dy = 0,
  }) : x = 0,
       y = 0,
       w = 0,
       h = 0,
       r = 0,
       motionIndex = 0,
       kind = _PartKind.path;

  const _PartSpec.rect(
    this.x,
    this.y,
    this.w,
    this.h,
    this.r, {
    this.role = HpIconRole.stroke,
    this.motion = HpIconMotion.none,
    this.motionIndex = 0,
  }) : d = '',
       dx = 0,
       dy = 0,
       kind = _PartKind.rect;

  const _PartSpec.circle(
    this.x,
    this.y,
    this.r, {
    this.role = HpIconRole.stroke,
    this.motion = HpIconMotion.none,
  }) : d = '',
       w = 0,
       h = 0,
       dx = 0,
       dy = 0,
       motionIndex = 0,
       kind = _PartKind.circle;

  final _PartKind kind;
  final String d;
  final double x;
  final double y;
  final double w;
  final double h;
  final double r;
  final double dx;
  final double dy;
  final HpIconRole role;
  final HpIconMotion motion;
  final int motionIndex;

  Path compile() {
    switch (kind) {
      case _PartKind.path:
        final p = parseSvgPath(d);
        return (dx != 0 || dy != 0) ? p.shift(Offset(dx, dy)) : p;
      case _PartKind.rect:
        return Path()..addRRect(
          RRect.fromRectAndRadius(
            Rect.fromLTWH(x, y, w, h),
            Radius.circular(r),
          ),
        );
      case _PartKind.circle:
        return Path()
          ..addOval(Rect.fromCircle(center: Offset(x, y), radius: r));
    }
  }
}

enum _PartKind { path, rect, circle }

class _CompiledPart {
  const _CompiledPart(this.path, this.role, this.motion, this.motionIndex);

  final Path path;
  final HpIconRole role;
  final HpIconMotion motion;
  final int motionIndex;
}

/// Single-path fallback icons (includes the 15 unchanged server habit icons +
/// `ai`/`copy`, kept verbatim to match `frontends/browser/src/lib/icons.tsx`
/// and `icons.test.tsx`).
const _svgPaths = <HpIconName, String>{
  HpIconName.plus: 'M12 5v14M5 12h14',
  HpIconName.bell:
      'M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9M10.3 21a1.94 1.94 0 0 0 3.4 0',
  HpIconName.later: 'M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20zM12 6v6l4 2',
  HpIconName.pencil:
      'M12 20h9M16.5 3.5a2.12 2.12 0 0 1 3 3L7 19l-4 1 1-4L16.5 3.5z',
  HpIconName.sound: 'M11 5L6 9H2v6h4l5 4V5zM15.54 8.46a5 5 0 0 1 0 7.07M19.07 4.93a10 10 0 0 1 0 14.14',
  HpIconName.vibe: 'M8 4h8a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H8a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1zM3 9v6M21 9v6',
  HpIconName.left: 'm14.5 6-6 6 6 6',
  HpIconName.right: 'm9.5 6 6 6-6 6',
  HpIconName.arrow: 'M5 12h14M13 6l6 6-6 6',
  HpIconName.list: 'M10 6h11M10 12h11M10 18h11M3 6l1.5 1.5L7 5M3 12l1.5 1.5L7 11M3 18l1.5 1.5L7 17',
  HpIconName.globe: 'M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20zM2 12h20M12 2a15.3 15.3 0 0 1 4 10 15.3 15.3 0 0 1-4 10 15.3 15.3 0 0 1-4-10 15.3 15.3 0 0 1 4-10z',
  HpIconName.offline: 'M1 1l22 22M16.72 11.06A10.94 10.94 0 0 1 19 12.55M5 12.55a10.94 10.94 0 0 1 5.17-2.39M10.71 5.05A16 16 0 0 1 22.58 9M1.42 9a15.91 15.91 0 0 1 4.7-2.88M8.53 16.11a6 6 0 0 1 6.95 0M12 20h.01',
  HpIconName.finger: 'M12 11v4M8 8.5a5 5 0 0 1 8.5 2.5c0 3-1 5-2 7M6.5 12c0 3.5.8 5.5 2 7.5M12 3a8 8 0 0 1 8 8c0 2.5-.3 4.5-1 6.5M4.3 8A8 8 0 0 1 8 4',
  HpIconName.sync: 'M23 4v6h-6M1 20v-6h6M3.51 9a9 9 0 0 1 14.85-3.36L23 10M1 14l4.64 4.36A9 9 0 0 0 20.49 15',
  HpIconName.star: 'M12 2l3.09 6.26L22 9.27l-5 4.87 1.18 6.88L12 17.77l-6.18 3.25L7 14.14 2 9.27l6.91-1.01L12 2z',
  HpIconName.flame: 'M12 2.3c2.1 4.2 6.3 7 6.3 12.88A6.3 6.3 0 0 1 12 21.48a6.3 6.3 0 0 1-6.3-6.3c0-2.8 1.4-4.62 2.8-6.16.28 2.24 1.4 3.36 2.8 3.64-.56-3.22-.42-6.44.7-10.36z',
  HpIconName.heart: 'M20.84 4.61a5.5 5.5 0 0 0-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 0 0-7.78 7.78L12 21.23l8.84-8.84a5.5 5.5 0 0 0 0-7.78z',
  HpIconName.coffee: 'M18 8h1a4 4 0 0 1 0 8h-1M2 8h16v9a4 4 0 0 1-4 4H6a4 4 0 0 1-4-4V8zM6 1v3M10 1v3M14 1v3',
  HpIconName.music: 'M9 18V5l12-2v13M9 18a3 3 0 1 1-6 0 3 3 0 0 1 6 0zM21 16a3 3 0 1 1-6 0 3 3 0 0 1 6 0z',
  HpIconName.leaf: 'M11 20A7 7 0 0 1 9.8 6.1C15.5 5 17 4.48 19 2c1 2 2 4.18 2 8 0 5.5-4.78 10-10 10zM2 21c0-3 1.85-5.36 5.08-6',
  HpIconName.bed: 'M2 4v16M2 8h18a2 2 0 0 1 2 2v10M2 17h20M6 8v9',
  HpIconName.archive: 'M21 8v13H3V8M1 3h22v5H1zM10 12h4',
  HpIconName.mail: 'M4 4h16c1.1 0 2 .9 2 2v12c0 1.1-.9 2-2 2H4c-1.1 0-2-.9-2-2V6c0-1.1.9-2 2-2zM22 6l-10 7L2 6',
  HpIconName.key: 'M21 2l-2 2m-7.61 7.61a5.5 5.5 0 1 1-7.78 7.78 5.5 5.5 0 0 1 7.78-7.78zm0 0L15.5 7.5m0 0l3 3L22 7l-3-3m-3.5 3.5L19 4',
  HpIconName.signin:
      'M15 3h4a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-4M10 17l5-5-5-5M15 12H3',
  HpIconName.signout:
      'M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4M16 17l5-5-5-5M21 12H9',
  HpIconName.download:
      'M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4M7 10l5 5 5-5M12 15V3',
  HpIconName.info:
      'M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20zM12 16v-4M12 8h.01',
  HpIconName.external: 'M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6M15 3h6v6M10 14L21 3',
  HpIconName.laptop: 'M4 5h16a1 1 0 0 1 1 1v10H3V6a1 1 0 0 1 1-1zM1 19h22',
  HpIconName.down: 'M6 9l6 6 6-6',
  HpIconName.close: 'M18 6L6 18M6 6l12 12',
  HpIconName.shieldAlert:
      'M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10zM12 8v4M12 16h.01',
  HpIconName.history: 'M3 12a9 9 0 1 0 3-6.7L3 8M3 3v5h5M12 7v5l3 3',
  HpIconName.cloudCheck:
      'M17.5 19H9a7 7 0 1 1 6.71-9h1.79a4.5 4.5 0 1 1 0 9zM9 14l2 2 4-4',
  HpIconName.refresh: 'M21 12a9 9 0 1 1-3-6.7L21 8M21 3v5h-5',
  HpIconName.bellOff: 'M13.73 21a2 2 0 0 1-3.46 0M18.63 13A17.9 17.9 0 0 1 18 8M6.26 6.26A5.9 5.9 0 0 0 6 8c0 7-3 9-3 9h14M18 8a6 6 0 0 0-9.33-5M1 1l22 22',
  HpIconName.code: 'M16 18l6-6-6-6M8 6l-6 6 6 6',
  HpIconName.user: 'M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2M12 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8z',
  HpIconName.sparkle:
      'M12 2.5l2.6 5.6 6.1.7-4.5 4.2 1.2 6-5.4-3-5.4 3 1.2-6-4.5-4.2 6.1-.7z',
  HpIconName.monitor: 'M4 4h16a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1zM8 20h8M12 16v4',
  HpIconName.arrowUpRight: 'M7 17L17 7M8 7h9v9',
  HpIconName.arrowDownRight: 'M7 7l10 10M17 8v9H8',
  HpIconName.play: 'M7 4l13 8-13 8z',
  HpIconName.minus: 'M5 12h14',
  HpIconName.dumbbell: 'M7 12h10M5 6h1a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1zM18 6h1a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1h-1a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1zM2 9.5v5M22 9.5v5',
  HpIconName.utensils:
      'M4 2v6a3 3 0 0 0 6 0V2M7 2v20M19 22V2c-2.2 1.2-3.5 3.8-3.5 7v4.5H19',
  HpIconName.prayer: 'M2 21h20M5 21v-9h14v9M6 12a6 6 0 0 1 12 0M12 6V3M10 21v-3a2 2 0 0 1 4 0v3',
  HpIconName.wallet: 'M3 7a2 2 0 0 1 2-2h13a1 1 0 0 1 1 1v2M3 7v11a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-8a1 1 0 0 0-1-1H5a2 2 0 0 1-2-2zM17 14.5h.01',
  HpIconName.pill:
      'M10.5 20.5a4.95 4.95 0 0 1-7-7l10-10a4.95 4.95 0 0 1 7 7zM8.5 8.5l7 7',
  HpIconName.broom: 'M21 3l-8.5 8.5M10.5 9.5l4 4M10.5 9.5C7 10.5 4.5 13.5 3 18l3 3c4.5-1.5 7.5-4 8.5-7.5M7.5 14.5L5 17M10 16.5l-2 2',
  HpIconName.graduation:
      'M12 4L2 9l10 5 10-5zM6 11v5c0 1.5 2.7 3 6 3s6-1.5 6-3v-5M22 9v6',
  HpIconName.grip: 'M9 5h.01M15 5h.01M9 12h.01M15 12h.01M9 19h.01M15 19h.01',
  HpIconName.up: 'M18 15l-6-6-6 6',
  HpIconName.search: 'M11 19a8 8 0 1 0 0-16 8 8 0 0 0 0 16zM21 21l-4.35-4.35',
  HpIconName.shuffle: 'M16 3h5v5M4 20L21 3M21 16v5h-5M15 15l6 6M4 4l5 5',
  HpIconName.ai: 'M12 3c.6 4.2 2.8 6.4 7 7-4.2.6-6.4 2.8-7 7-.6-4.2-2.8-6.4-7-7 4.2-.6 6.4-2.8 7-7zM19 16c.3 1.4 1.1 2.2 2.5 2.5-1.4.3-2.2 1.1-2.5 2.5-.3-1.4-1.1-2.2-2.5-2.5 1.4-.3 2.2-1.1 2.5-2.5z',
  HpIconName.copy: 'M9 9h11a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H9a2 2 0 0 1-2-2v-9a2 2 0 0 1 2-2zM5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1',
};

const _calendarMonthParts = <_PartSpec>[
  _PartSpec.rect(3.5, 5, 17, 15.5, 3.5, role: HpIconRole.f),
  _PartSpec.path('M8 3v3.5M16 3v3.5M3.5 10h17'),
  _PartSpec.circle(15.5, 15.25, 1.5, role: HpIconRole.o),
];

const _growParts = <_PartSpec>[
  _PartSpec.path('M20.5 3.5l-6 6M3.5 20.5l6-6'),
  _PartSpec.path('M14.5 3.5h6v6M9.5 20.5h-6v-6', role: HpIconRole.os),
];

/// Verbatim multi-part role icons (`SPEC-tokens-and-icons.md` §4):
/// - 5 bottom bar icons (`today`, `tiles`, `journal`, `stats`, `settings`)
/// - UI, header & routine icons (`cl`, `cr`, `pen`, `trash`, `check`,
///   `calendar`/`calendarMonth`, `layout`, `grow`/`expand`, `shrink`, `diamond`,
///   `sunrise`, `sun`, `moon`, `clock`, `slip`)
/// - All 24 server habit icons with `.f`/`.o`/`.os`/`.ko` active roles.
const _roleIcons = <HpIconName, List<_PartSpec>>{
  // ---- Bottom Bar (NI + TILES_TAB) ----
  HpIconName.today: [
    _PartSpec.rect(3, 5, 18, 15.5, 3.5, role: HpIconRole.f),
    _PartSpec.path('M8 3v4M16 3v4'),
    _PartSpec.path('M8.75 13l2.25 2.25 4.25-4.5', role: HpIconRole.ko),
  ],
  HpIconName.tiles: [
    _PartSpec.rect(
      3.5,
      3.5,
      7.25,
      7.25,
      1.5,
      role: HpIconRole.f,
      motion: HpIconMotion.dp,
      motionIndex: 0,
    ),
    _PartSpec.rect(
      13.25,
      3.5,
      7.25,
      7.25,
      1.5,
      role: HpIconRole.o,
      motion: HpIconMotion.dp,
      motionIndex: 1,
    ),
    _PartSpec.rect(
      3.5,
      13.25,
      7.25,
      7.25,
      1.5,
      role: HpIconRole.f,
      motion: HpIconMotion.dp,
      motionIndex: 2,
    ),
    _PartSpec.rect(
      13.25,
      13.25,
      7.25,
      7.25,
      1.5,
      role: HpIconRole.f,
      motion: HpIconMotion.dp,
      motionIndex: 3,
    ),
  ],
  HpIconName.journal: [
    _PartSpec.path(
      'M7 3.5h10.5A3.5 3.5 0 0 1 21 7v10a3.5 3.5 0 0 1-3.5 3.5H7A3.5 3.5 0 0 1 3.5 17V7A3.5 3.5 0 0 1 7 3.5z',
      role: HpIconRole.f,
    ),
    _PartSpec.path(
      'M13 3.5v6l2-1.5 2 1.5v-6',
      role: HpIconRole.o,
      motion: HpIconMotion.rb,
    ),
  ],
  HpIconName.stats: [
    _PartSpec.rect(
      3.5,
      12,
      4,
      8.5,
      1.5,
      role: HpIconRole.f,
      motion: HpIconMotion.br,
      motionIndex: 0,
    ),
    _PartSpec.rect(
      10,
      3.5,
      4,
      17,
      1.5,
      role: HpIconRole.o,
      motion: HpIconMotion.br,
      motionIndex: 1,
    ),
    _PartSpec.rect(
      16.5,
      8,
      4,
      12.5,
      1.5,
      role: HpIconRole.f,
      motion: HpIconMotion.br,
      motionIndex: 2,
    ),
  ],
  HpIconName.settings: [
    _PartSpec.path('M3 7.5h9.5M17.5 7.5H21M3 16.5h3.5M11.5 16.5H21'),
    _PartSpec.circle(15, 7.5, 2.5, role: HpIconRole.f, motion: HpIconMotion.k1),
    _PartSpec.circle(9, 16.5, 2.5, role: HpIconRole.o, motion: HpIconMotion.k2),
  ],

  // ---- UI, Header & Routine Icons (NV2, RI, Diamond) ----
  HpIconName.cl: [_PartSpec.path('m14.5 6-6 6 6 6')],
  HpIconName.cr: [_PartSpec.path('m9.5 6 6 6-6 6')],
  HpIconName.pen: [
    _PartSpec.path('M15.5 4.5a2.12 2.12 0 0 1 3 3L8 18l-4 1 1-4z'),
    _PartSpec.path('M13.5 6.5l3 3', role: HpIconRole.os),
  ],
  HpIconName.trash: [
    _PartSpec.path(
      'M6 6.5l.9 12.1a2 2 0 0 0 2 1.9h6.2a2 2 0 0 0 2-1.9L18 6.5',
      role: HpIconRole.f,
    ),
    _PartSpec.path(
      'M4 6.5h16M9.5 6.5V4.75c0-.7.55-1.25 1.25-1.25h2.5c.7 0 1.25.55 1.25 1.25V6.5',
      role: HpIconRole.os,
    ),
  ],
  HpIconName.check: [
    _PartSpec.path('M5 12.5l4.5 4.5L19 7.5', role: HpIconRole.ko),
  ],
  HpIconName.calendarMonth: _calendarMonthParts,
  HpIconName.calendar: _calendarMonthParts,
  HpIconName.layout: [
    _PartSpec.rect(3.5, 3.5, 17, 7.25, 1.5, role: HpIconRole.o),
    _PartSpec.rect(3.5, 13.25, 7.25, 7.25, 1.5, role: HpIconRole.f),
    _PartSpec.rect(13.25, 13.25, 7.25, 7.25, 1.5, role: HpIconRole.f),
  ],
  HpIconName.grow: _growParts,
  HpIconName.expand: _growParts,
  HpIconName.shrink: [
    _PartSpec.path('M14 10l6.5-6.5M10 14l-6.5 6.5'),
    _PartSpec.path('M14 4v6h6M10 20v-6H4', role: HpIconRole.os),
  ],
  HpIconName.diamond: [
    _PartSpec.path('M6.5 4.5h11l3 4.5L12 20 3.5 9z', role: HpIconRole.f),
    _PartSpec.path('M3.5 9h17M10 4.5 8.5 9 12 20l3.5-11L14 4.5'),
  ],
  HpIconName.sunrise: [
    _PartSpec.path('M3 19h18'),
    _PartSpec.path('M6.5 19a5.5 5.5 0 0 1 11 0z', role: HpIconRole.f),
    _PartSpec.path(
      'M12 5v3M5.3 8.8l1.8 1.8M18.7 8.8l-1.8 1.8',
      role: HpIconRole.os,
    ),
  ],
  HpIconName.sun: [
    _PartSpec.circle(12, 12, 4, role: HpIconRole.f),
    _PartSpec.path(
      'M12 3.5v2M12 18.5v2M3.5 12h2M18.5 12h2M6 6l1.4 1.4M16.6 16.6 18 18M6 18l1.4-1.4M16.6 7.4 18 6',
      role: HpIconRole.os,
    ),
  ],
  HpIconName.moon: [
    _PartSpec.path(
      'M19.5 14.5A7.5 7.5 0 0 1 9.5 4.5a7.5 7.5 0 1 0 10 10z',
      role: HpIconRole.f,
    ),
    _PartSpec.circle(17.5, 5.5, 1.2, role: HpIconRole.o),
  ],
  HpIconName.clock: [
    _PartSpec.circle(12, 12, 8.5, role: HpIconRole.f),
    _PartSpec.path('M12 7.5V12'),
    _PartSpec.path('m12 12 3 2', role: HpIconRole.os),
  ],
  HpIconName.filter: [_PartSpec.path('M4 6h16M7 12h10M10 18h4')],
  // Also a habit icon since 0023: face fills and the smile takes the accent
  // when done (web's ICON_PARTS.smile).
  HpIconName.smile: [
    _PartSpec.circle(12, 12, 9, role: HpIconRole.f),
    _PartSpec.circle(9, 10, 0.8),
    _PartSpec.circle(15, 10, 0.8),
    _PartSpec.path('M8.5 14.5a4.2 4.2 0 0 0 7 0', role: HpIconRole.os),
  ],
  HpIconName.link: [
    _PartSpec.path(
      'M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71',
    ),
    _PartSpec.path(
      'M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71',
    ),
  ],
  HpIconName.lightbulb: [
    _PartSpec.path('M9 18h6M10 21.5h4', role: HpIconRole.os),
    _PartSpec.path(
      'M9 14.5c0-1-.6-1.9-1.4-2.6A6 6 0 1 1 16.4 11.9c-.8.7-1.4 1.6-1.4 2.6v.5H9v-.5z',
      role: HpIconRole.f,
    ),
  ],
  HpIconName.hash: [_PartSpec.path('M4 9h16M4 15h16M10 3L8 21M16 3l-2 18')],
  HpIconName.server: [
    _PartSpec.rect(3.5, 4, 17, 6.5, 2.2, role: HpIconRole.f),
    _PartSpec.rect(3.5, 13.5, 17, 6.5, 2.2, role: HpIconRole.f),
    _PartSpec.circle(7.25, 7.25, 1.0, role: HpIconRole.o),
    _PartSpec.circle(7.25, 16.75, 1.0, role: HpIconRole.o),
    _PartSpec.path('M11.5 7.25h5M11.5 16.75h5'),
  ],
  HpIconName.bold: [
    _PartSpec.path('M7 5h6a3.5 3.5 0 0 1 0 7H7z'),
    _PartSpec.path('M7 12h7a3.5 3.5 0 0 1 0 7H7z'),
  ],
  HpIconName.italic: [_PartSpec.path('M10 5h8M6 19h8M14 5l-4 14')],
  HpIconName.underline: [
    _PartSpec.path('M7 4.5v7a5 5 0 0 0 10 0v-7M5.5 19.5h13'),
  ],
  HpIconName.moreHorizontal: [
    _PartSpec.circle(6, 12, 1.5, role: HpIconRole.f),
    _PartSpec.circle(12, 12, 1.5, role: HpIconRole.f),
    _PartSpec.circle(18, 12, 1.5, role: HpIconRole.f),
  ],

  // ---- Verbatim Prototype Habit Icons (HPI) + Avoid Slip ----
  HpIconName.run: [
    _PartSpec.path('M3 12.5h3.5L9 6l5 12.5 2.5-6H18'),
    _PartSpec.circle(20, 12.5, 1.5, role: HpIconRole.o),
  ],
  HpIconName.water: [
    _PartSpec.path(
      'M12 3.5s6.5 6.4 6.5 10.9a6.5 6.5 0 0 1-13 0C5.5 9.9 12 3.5 12 3.5z',
      role: HpIconRole.f,
    ),
    _PartSpec.path('M9 14.5a3 3 0 0 0 3 3', role: HpIconRole.os),
  ],
  HpIconName.calm: [
    _PartSpec.path('M3.5 9h9.5a2.5 2.5 0 1 0-2.5-2.5'),
    _PartSpec.path('M3.5 13h13.5a2.5 2.5 0 1 1-2.5 2.5', role: HpIconRole.os),
    _PartSpec.path('M3.5 17h5'),
  ],
  HpIconName.shield: [
    _PartSpec.path(
      'M12 3.5l7 2.5v5.5c0 4.5-3 7.5-7 9-4-1.5-7-4.5-7-9V6z',
      role: HpIconRole.f,
    ),
    _PartSpec.path('M9 12.25l2 2 4-4.25', role: HpIconRole.ko),
  ],
  HpIconName.slip: [
    _PartSpec.circle(12, 12, 8.5, role: HpIconRole.f),
    _PartSpec.path('M9.5 9.5l5 5M14.5 9.5l-5 5', role: HpIconRole.os),
  ],
  HpIconName.phone: [
    _PartSpec.rect(6.5, 3, 11, 18, 3.5, role: HpIconRole.f),
    _PartSpec.path('M10.5 17.5h3', role: HpIconRole.os),
  ],
  HpIconName.book: [
    _PartSpec.path(
      'M3.5 5.5h5A3.5 3.5 0 0 1 12 9v11.5a2.5 2.5 0 0 0-2.5-2.5h-6z',
      role: HpIconRole.f,
    ),
    _PartSpec.path(
      'M20.5 5.5h-5A3.5 3.5 0 0 0 12 9v11.5a2.5 2.5 0 0 1 2.5-2.5h6z',
    ),
    _PartSpec.path('M15 9.5h2.5', role: HpIconRole.os),
  ],
  HpIconName.walk: [
    _PartSpec.path(
      'M8 3.5c1.66 0 2.75 2 2.75 4.5S9.66 12 8 12 5.25 10.5 5.25 8 6.34 3.5 8 3.5z',
      role: HpIconRole.f,
    ),
    _PartSpec.path('M5.75 14.25h4.5V16a2.25 2.25 0 0 1-4.5 0z'),
    _PartSpec.path(
      'M8 3.5c1.66 0 2.75 2 2.75 4.5S9.66 12 8 12 5.25 10.5 5.25 8 6.34 3.5 8 3.5z',
      role: HpIconRole.f,
      dx: 8,
      dy: 2.75,
    ),
    _PartSpec.path(
      'M5.75 14.25h4.5V16a2.25 2.25 0 0 1-4.5 0z',
      role: HpIconRole.o,
      dx: 8,
      dy: 2.75,
    ),
  ],

  // ---- Remaining 15 Server Habit Icons with Active .f / .os Roles (U5) ----
  HpIconName.pencil: [
    _PartSpec.path(
      'M16.5 3.5a2.12 2.12 0 0 1 3 3L7 19l-4 1 1-4L16.5 3.5z',
      role: HpIconRole.f,
    ),
    _PartSpec.path('M12 20h9', role: HpIconRole.os),
  ],
  HpIconName.heart: [
    _PartSpec.path(
      'M20.84 4.61a5.5 5.5 0 0 0-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 0 0-7.78 7.78L12 21.23l8.84-8.84a5.5 5.5 0 0 0 0-7.78z',
      role: HpIconRole.f,
    ),
  ],
  HpIconName.coffee: [
    _PartSpec.path(
      'M2 8h16v9a4 4 0 0 1-4 4H6a4 4 0 0 1-4-4V8z',
      role: HpIconRole.f,
    ),
    _PartSpec.path('M18 8h1a4 4 0 0 1 0 8h-1'),
    _PartSpec.path('M6 1v3M10 1v3M14 1v3', role: HpIconRole.os),
  ],
  HpIconName.music: [
    _PartSpec.path('M9 18V5l12-2v13'),
    _PartSpec.path(
      'M9 18a3 3 0 1 1-6 0 3 3 0 0 1 6 0zM21 16a3 3 0 1 1-6 0 3 3 0 0 1 6 0z',
      role: HpIconRole.f,
    ),
  ],
  HpIconName.leaf: [
    _PartSpec.path(
      'M11 20A7 7 0 0 1 9.8 6.1C15.5 5 17 4.48 19 2c1 2 2 4.18 2 8 0 5.5-4.78 10-10 10z',
      role: HpIconRole.f,
    ),
    _PartSpec.path('M2 21c0-3 1.85-5.36 5.08-6', role: HpIconRole.os),
  ],
  HpIconName.bed: [
    _PartSpec.path('M6 8h14a2 2 0 0 1 2 2v7H6z', role: HpIconRole.fFillOnly),
    _PartSpec.path('M2 4v16M2 8h18a2 2 0 0 1 2 2v10M2 17h20'),
    _PartSpec.path('M6 8v9', role: HpIconRole.os),
  ],
  HpIconName.dumbbell: [
    _PartSpec.path(
      'M5 6h1a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1zM18 6h1a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1h-1a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1z',
      role: HpIconRole.f,
    ),
    _PartSpec.path('M7 12h10', role: HpIconRole.os),
    _PartSpec.path('M2 9.5v5M22 9.5v5'),
  ],
  HpIconName.utensils: [
    _PartSpec.path(
      'M19 22V2c-2.2 1.2-3.5 3.8-3.5 7v4.5H19',
      role: HpIconRole.f,
    ),
    _PartSpec.path('M4 2v6a3 3 0 0 0 6 0V2M7 2v20', role: HpIconRole.os),
  ],
  HpIconName.prayer: [
    _PartSpec.path('M6 12a6 6 0 0 1 12 0z', role: HpIconRole.f),
    _PartSpec.path('M2 21h20M5 21v-9h14v9'),
    _PartSpec.path('M12 6V3M10 21v-3a2 2 0 0 1 4 0v3', role: HpIconRole.os),
  ],
  HpIconName.laptop: [
    _PartSpec.path(
      'M4 5h16a1 1 0 0 1 1 1v10H3V6a1 1 0 0 1 1-1z',
      role: HpIconRole.f,
    ),
    _PartSpec.path('M1 19h22', role: HpIconRole.os),
  ],
  HpIconName.wallet: [
    _PartSpec.path(
      'M3 7v11a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-8a1 1 0 0 0-1-1H5a2 2 0 0 1-2-2z',
      role: HpIconRole.f,
    ),
    _PartSpec.path('M3 7a2 2 0 0 1 2-2h13a1 1 0 0 1 1 1v2'),
    _PartSpec.path('M17 14.5h.01', role: HpIconRole.os),
  ],
  HpIconName.pill: [
    _PartSpec.path(
      'M10.5 20.5a4.95 4.95 0 0 1-7-7l10-10a4.95 4.95 0 0 1 7 7z',
      role: HpIconRole.f,
    ),
    _PartSpec.path('M8.5 8.5l7 7', role: HpIconRole.os),
  ],
  HpIconName.broom: [
    _PartSpec.path(
      'M10.5 9.5C7 10.5 4.5 13.5 3 18l3 3c4.5-1.5 7.5-4 8.5-7.5',
      role: HpIconRole.f,
    ),
    _PartSpec.path('M21 3l-8.5 8.5M10.5 9.5l4 4'),
    _PartSpec.path('M7.5 14.5L5 17M10 16.5l-2 2', role: HpIconRole.os),
  ],
  HpIconName.graduation: [
    _PartSpec.path('M12 4L2 9l10 5 10-5z', role: HpIconRole.f),
    _PartSpec.path('M6 11v5c0 1.5 2.7 3 6 3s6-1.5 6-3v-5'),
    _PartSpec.path('M22 9v6', role: HpIconRole.os),
  ],
  HpIconName.flame: [
    _PartSpec.path(
      'M12 2.3c2.1 4.2 6.3 7 6.3 12.88A6.3 6.3 0 0 1 12 21.48a6.3 6.3 0 0 1-6.3-6.3c0-2.8 1.4-4.62 2.8-6.16.28 2.24 1.4 3.36 2.8 3.64-.56-3.22-.42-6.44.7-10.36z',
      role: HpIconRole.f,
    ),
  ],

  // ---- Habit & routine icons added with migration 0023 (shared/habit-icons.json)
  HpIconName.star: [
    _PartSpec.path(
      'M12 2l3.09 6.26L22 9.27l-5 4.87 1.18 6.88L12 17.77l-6.18 3.25L7 14.14 2 9.27l6.91-1.01L12 2z',
      role: HpIconRole.f,
    ),
  ],
  HpIconName.code: [
    _PartSpec.path('M16 18l6-6-6-6M8 6l-6 6 6 6', role: HpIconRole.os),
  ],
  HpIconName.mail: [
    _PartSpec.path(
      'M4 4h16c1.1 0 2 .9 2 2v12c0 1.1-.9 2-2 2H4c-1.1 0-2-.9-2-2V6c0-1.1.9-2 2-2z',
      role: HpIconRole.f,
    ),
    _PartSpec.path('M22 6l-10 7L2 6', role: HpIconRole.os),
  ],
  HpIconName.globe: [
    _PartSpec.path(
      'M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20z',
      role: HpIconRole.f,
    ),
    _PartSpec.path(
      'M2 12h20M12 2a15.3 15.3 0 0 1 4 10 15.3 15.3 0 0 1-4 10 15.3 15.3 0 0 1-4-10 15.3 15.3 0 0 1 4-10z',
      role: HpIconRole.os,
    ),
  ],
  HpIconName.tooth: [
    _PartSpec.path(
      'M7.5 3.5C5 3.5 3.5 5.5 3.5 8c0 2.5 1 4 1.5 6.5.45 2.2.9 6 2.75 6 1.75 0 1.75-4.5 3.25-4.5h2c1.5 0 1.5 4.5 3.25 4.5 1.85 0 2.3-3.8 2.75-6 .5-2.5 1.5-4 1.5-6.5 0-2.5-1.5-4.5-4-4.5-1.8 0-2.7 1-4.5 1s-2.7-1-4.5-1z',
      role: HpIconRole.f,
    ),
    _PartSpec.path('M9 8c.9.4 1.9.6 3 .6', role: HpIconRole.os),
  ],
  HpIconName.eye: [
    _PartSpec.path(
      'M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z',
      role: HpIconRole.f,
    ),
    _PartSpec.circle(12, 12, 2.75, role: HpIconRole.o),
  ],
  HpIconName.scale: [
    _PartSpec.rect(3.5, 3.5, 17, 17, 4.5, role: HpIconRole.f),
    _PartSpec.path('M8 10.5a5 5 0 0 1 8 0'),
    _PartSpec.path('M12 12l1.6-2.6', role: HpIconRole.os),
  ],
  HpIconName.bath: [
    _PartSpec.path(
      'M3 12h18v2a5 5 0 0 1-5 5H8a5 5 0 0 1-5-5z',
      role: HpIconRole.f,
    ),
    _PartSpec.path('M6 12V6.5a2.5 2.5 0 0 1 4.6-1.4'),
    _PartSpec.path('M7 19l-1 2M17 19l1 2', role: HpIconRole.os),
  ],
  HpIconName.alarm: [
    _PartSpec.circle(12, 13, 7.5, role: HpIconRole.f),
    _PartSpec.path('M12 9.5V13l2.5 1.75', role: HpIconRole.os),
    _PartSpec.path('M3.5 5.5L6.5 3M20.5 5.5L17.5 3'),
  ],
  HpIconName.bike: [
    _PartSpec.circle(5.5, 16.5, 3.5, role: HpIconRole.f),
    _PartSpec.circle(18.5, 16.5, 3.5, role: HpIconRole.f),
    _PartSpec.path(
      'M5.5 16.5L9 9h6.5l3 7.5M9 9l3.5 7.5 3-7.5',
      role: HpIconRole.os,
    ),
    _PartSpec.path('M7.5 6h3'),
  ],
  HpIconName.swim: [
    _PartSpec.circle(16.5, 6, 2, role: HpIconRole.o),
    _PartSpec.path('M4.5 13l4.5-4 3 2.5 3-2', role: HpIconRole.os),
    _PartSpec.path(
      'M2.5 17.5c1.5 0 2.25-1 3.5-1s2 1 3.5 1 2.25-1 3.5-1 2 1 3.5 1 2.25-1 3.5-1',
    ),
    _PartSpec.path(
      'M2.5 21c1.5 0 2.25-1 3.5-1s2 1 3.5 1 2.25-1 3.5-1 2 1 3.5 1 2.25-1 3.5-1',
    ),
  ],
  HpIconName.stretch: [
    _PartSpec.circle(12, 4.5, 2.25, role: HpIconRole.o),
    _PartSpec.path('M3.5 10l8.5 1.75L20.5 10', role: HpIconRole.os),
    _PartSpec.path('M12 11.75v4.25M8 21l4-5 4 5'),
  ],
  HpIconName.ball: [
    _PartSpec.circle(12, 12, 9, role: HpIconRole.f),
    _PartSpec.path('M3 12h18M12 3v18'),
    _PartSpec.path(
      'M5.6 5.6c3 3 3 9.8 0 12.8M18.4 5.6c-3 3-3 9.8 0 12.8',
      role: HpIconRole.os,
    ),
  ],
  HpIconName.hike: [
    _PartSpec.path('M2.5 20.5L9 9l4 6 2.5-3.5 6 9z', role: HpIconRole.f),
    _PartSpec.path('M7.1 12.4l1.2.9 1.4-1.1', role: HpIconRole.os),
    _PartSpec.path('M15 3.5v4.5l2.5-1.25L15 5.5', role: HpIconRole.os),
  ],
  HpIconName.timer: [
    _PartSpec.circle(12, 13.5, 7.5, role: HpIconRole.f),
    _PartSpec.path('M10 2.5h4M12 2.5V6M18.5 7l1.5-1.5'),
    _PartSpec.path('M12 13.5l3-3', role: HpIconRole.os),
  ],
  HpIconName.target: [
    _PartSpec.circle(12, 12, 9, role: HpIconRole.f),
    _PartSpec.circle(12, 12, 5),
    _PartSpec.circle(12, 12, 1.5, role: HpIconRole.o),
  ],
  HpIconName.hourglass: [
    _PartSpec.path('M6 2.5h12M6 21.5h12'),
    _PartSpec.path(
      'M7.5 2.5v3.25c0 2.25 4.5 4 4.5 6.25 0-2.25 4.5-4 4.5-6.25V2.5M7.5 21.5v-3.25c0-2.25 4.5-4 4.5-6.25 0 2.25 4.5 4 4.5 6.25v3.25',
      role: HpIconRole.f,
    ),
    _PartSpec.path('M9.5 19.5h5', role: HpIconRole.os),
  ],
  HpIconName.fruit: [
    _PartSpec.path(
      'M12 7.5c-1-1.5-2.75-2-4.25-2C5 5.5 3.5 8 3.5 11c0 4.5 3 9.5 6 9.5 1 0 1.5-.5 2.5-.5s1.5.5 2.5.5c3 0 6-5 6-9.5 0-3-1.5-5.5-4.25-5.5-1.5 0-3.25.5-4.25 2z',
      role: HpIconRole.f,
    ),
    _PartSpec.path('M12 7.5c0-2 1-3.5 2.5-4.5', role: HpIconRole.os),
  ],
  HpIconName.veggies: [
    _PartSpec.path(
      'M15.5 8.5c-2-2-5-1.5-6.5 0L3 21l12.5-6c1.5-1.5 2-4.5 0-6.5z',
      role: HpIconRole.f,
    ),
    _PartSpec.path(
      'M15.5 8.5L20.5 3.5M15.5 8.5c0-2 1-4 3-5M15.5 8.5c2 0 4-1 5-3',
      role: HpIconRole.os,
    ),
    _PartSpec.path('M8 13.5l1.5 1.5M10.5 11l1 1'),
  ],
  HpIconName.salad: [
    _PartSpec.path('M2.5 11h19a9.5 9.5 0 0 1-19 0z', role: HpIconRole.f),
    _PartSpec.path(
      'M7 11c0-2.75 1.75-4.5 4.5-5M11.5 11c0-3.25 2.25-6 5.75-6.5',
      role: HpIconRole.os,
    ),
    _PartSpec.path('M8.5 20.5h7'),
  ],
  HpIconName.drink: [
    _PartSpec.path(
      'M5.5 3.5h13l-1.6 16.15a2 2 0 0 1-2 1.85H9.1a2 2 0 0 1-2-1.85z',
      role: HpIconRole.f,
    ),
    _PartSpec.path('M6.3 10h11.4', role: HpIconRole.os),
  ],
  HpIconName.cooking: [
    _PartSpec.path(
      'M4 10.5h16v5.5a4.5 4.5 0 0 1-4.5 4.5h-7A4.5 4.5 0 0 1 4 16z',
      role: HpIconRole.f,
    ),
    _PartSpec.path('M2 10.5h20'),
    _PartSpec.path(
      'M9 7.5c0-1.25 1.25-1.25 1.25-2.5S9 3.75 9 2.5M14.25 7.5c0-1.25 1.25-1.25 1.25-2.5s-1.25-1.25-1.25-2.5',
      role: HpIconRole.os,
    ),
  ],
  HpIconName.sweets: [
    _PartSpec.circle(12, 12, 4.75, role: HpIconRole.f),
    _PartSpec.path('M7.25 12L3 8v8zM16.75 12L21 8v8z', role: HpIconRole.os),
    _PartSpec.path('M10 9.5l3.5 5'),
  ],
  HpIconName.alcohol: [
    _PartSpec.path('M7.5 2.5h9v4.5a4.5 4.5 0 0 1-9 0z', role: HpIconRole.f),
    _PartSpec.path('M12 11.5v9.5M8.5 21h7'),
    _PartSpec.path('M7.75 5.5h8.5', role: HpIconRole.os),
  ],
  HpIconName.briefcase: [
    _PartSpec.rect(2.5, 7, 19, 13.5, 2.5, role: HpIconRole.f),
    _PartSpec.path('M8.5 7V5a1.5 1.5 0 0 1 1.5-1.5h4A1.5 1.5 0 0 1 15.5 5v2'),
    _PartSpec.path('M2.5 13h19M12 12v2', role: HpIconRole.os),
  ],
  HpIconName.checklist: [
    _PartSpec.rect(4, 3, 16, 18, 3, role: HpIconRole.f),
    _PartSpec.path(
      'M7.75 8.75l1.5 1.5 2.5-2.5M7.75 14.75l1.5 1.5 2.5-2.5',
      role: HpIconRole.os,
    ),
    _PartSpec.path('M14 9.25h2.5M14 15.25h2.5'),
  ],
  HpIconName.house: [
    _PartSpec.path(
      'M3.5 10.5L12 3.5l8.5 7V19a1.5 1.5 0 0 1-1.5 1.5H5A1.5 1.5 0 0 1 3.5 19z',
      role: HpIconRole.f,
    ),
    _PartSpec.path('M9.5 20.5v-5.5h5v5.5', role: HpIconRole.os),
  ],
  HpIconName.plant: [
    _PartSpec.path(
      'M6.5 13.5h11l-1.4 6.6a1.5 1.5 0 0 1-1.5 1.4H9.4a1.5 1.5 0 0 1-1.5-1.4z',
      role: HpIconRole.f,
    ),
    _PartSpec.path('M12 13.5V8'),
    _PartSpec.path(
      'M12 10c0-3-2-5-5.5-5 0 3 2 5 5.5 5zM12 8.5c0-2.5 2-4.5 5-4.5 0 2.5-2 4.5-5 4.5z',
      role: HpIconRole.os,
    ),
  ],
  HpIconName.laundry: [
    _PartSpec.path(
      'M8.5 3.5L3 6.5 5 11l2-1v10.5h10V10l2 1 2-4.5-5.5-3a3.5 3.5 0 0 1-7 0z',
      role: HpIconRole.f,
    ),
    _PartSpec.path('M10 14.5h4', role: HpIconRole.os),
  ],
  HpIconName.dishes: [
    _PartSpec.circle(12, 12, 9, role: HpIconRole.f),
    _PartSpec.circle(12, 12, 5, role: HpIconRole.o),
  ],
  HpIconName.groceries: [
    _PartSpec.path(
      'M2.5 3.5h3l2.3 11a1.5 1.5 0 0 0 1.5 1.2h8.5a1.5 1.5 0 0 0 1.5-1.2L21 7.5H6.3',
      role: HpIconRole.f,
    ),
    _PartSpec.circle(9.5, 20, 1.4, role: HpIconRole.o),
    _PartSpec.circle(17.5, 20, 1.4, role: HpIconRole.o),
  ],
  HpIconName.savings: [
    _PartSpec.path(
      'M12 7.5c4.15 0 7.5-1.1 7.5-2.5S16.15 2.5 12 2.5 4.5 3.6 4.5 5s3.35 2.5 7.5 2.5z',
      role: HpIconRole.f,
    ),
    _PartSpec.path('M4.5 5v14c0 1.4 3.35 2.5 7.5 2.5s7.5-1.1 7.5-2.5V5'),
    _PartSpec.path(
      'M4.5 12c0 1.4 3.35 2.5 7.5 2.5s7.5-1.1 7.5-2.5',
      role: HpIconRole.os,
    ),
  ],
  HpIconName.card: [
    _PartSpec.rect(2.5, 5, 19, 14, 2.5, role: HpIconRole.f),
    _PartSpec.path('M2.5 10h19'),
    _PartSpec.path('M6 15h4', role: HpIconRole.os),
  ],
  HpIconName.investing: [
    _PartSpec.path('M3.5 20.5h17'),
    _PartSpec.path('M3.5 16.5l5.5-5.5 4 4 7.5-8', role: HpIconRole.os),
    _PartSpec.path('M15.5 7h5v5'),
  ],
  HpIconName.budget: [
    _PartSpec.path(
      'M5 2.5h14v19l-2.5-1.5-2.25 1.5-2.25-1.5-2.25 1.5-2.25-1.5L5 21.5z',
      role: HpIconRole.f,
    ),
    _PartSpec.path('M8.5 7.5h7M8.5 11.5h7', role: HpIconRole.os),
    _PartSpec.path('M8.5 15.5h4'),
  ],
  HpIconName.shopping: [
    _PartSpec.path('M5 8h14l-1 12.5H6z', role: HpIconRole.f),
    _PartSpec.path('M9 8V6.5a3 3 0 0 1 6 0V8', role: HpIconRole.os),
  ],
  HpIconName.friends: [
    _PartSpec.circle(9, 7.5, 3.5, role: HpIconRole.f),
    _PartSpec.path('M2.5 20.5v-1a5 5 0 0 1 5-5h3a5 5 0 0 1 5 5v1'),
    _PartSpec.path(
      'M16 4.25a3.5 3.5 0 0 1 0 6.5M21.5 20.5v-1a5 5 0 0 0-3.5-4.75',
      role: HpIconRole.os,
    ),
  ],
  HpIconName.chat: [
    _PartSpec.path(
      'M4 4.5h16A1.5 1.5 0 0 1 21.5 6v10a1.5 1.5 0 0 1-1.5 1.5H9l-5 4v-4A1.5 1.5 0 0 1 2.5 16V6A1.5 1.5 0 0 1 4 4.5z',
      role: HpIconRole.f,
    ),
    _PartSpec.path('M7.5 9.5h9M7.5 13h5.5', role: HpIconRole.os),
  ],
  HpIconName.gift: [
    _PartSpec.rect(5, 12, 14, 8.5, 1.5, role: HpIconRole.f),
    _PartSpec.rect(3.5, 8, 17, 4, 1),
    _PartSpec.path('M12 8v12.5'),
    _PartSpec.path(
      'M12 8C10.5 4 6.5 4 7.5 6.5 8 8 12 8 12 8zM12 8c1.5-4 5.5-4 4.5-1.5C16 8 12 8 12 8z',
      role: HpIconRole.os,
    ),
  ],
  HpIconName.pet: [
    _PartSpec.path(
      'M12 12c-3 0-5.5 3.5-5.5 6a2.5 2.5 0 0 0 2.5 2.5c1.2 0 1.8-.75 3-.75s1.8.75 3 .75a2.5 2.5 0 0 0 2.5-2.5c0-2.5-2.5-6-5.5-6z',
      role: HpIconRole.f,
    ),
    _PartSpec.circle(5.5, 10, 1.75, role: HpIconRole.o),
    _PartSpec.circle(9.5, 5.5, 1.75, role: HpIconRole.o),
    _PartSpec.circle(14.5, 5.5, 1.75, role: HpIconRole.o),
    _PartSpec.circle(18.5, 10, 1.75, role: HpIconRole.o),
  ],
  HpIconName.headphones: [
    _PartSpec.path('M3.5 18v-6a8.5 8.5 0 0 1 17 0v6'),
    _PartSpec.path(
      'M3.5 14h3a1 1 0 0 1 1 1v4.5a1 1 0 0 1-1 1h-1a2 2 0 0 1-2-2zM20.5 14h-3a1 1 0 0 0-1 1v4.5a1 1 0 0 0 1 1h1a2 2 0 0 0 2-2z',
      role: HpIconRole.f,
    ),
  ],
  HpIconName.mic: [
    _PartSpec.rect(9, 2.5, 6, 11.5, 3, role: HpIconRole.f),
    _PartSpec.path(
      'M5.5 11a6.5 6.5 0 0 0 13 0M12 17.5v4M9 21.5h6',
      role: HpIconRole.os,
    ),
  ],
  HpIconName.camera: [
    _PartSpec.path(
      'M4 7h3l1.5-2.5h7L17 7h3a1.5 1.5 0 0 1 1.5 1.5v10A1.5 1.5 0 0 1 20 20H4a1.5 1.5 0 0 1-1.5-1.5v-10A1.5 1.5 0 0 1 4 7z',
      role: HpIconRole.f,
    ),
    _PartSpec.circle(12, 13.25, 3.5, role: HpIconRole.o),
  ],
  HpIconName.art: [
    _PartSpec.path(
      'M12 3a9 9 0 0 0 0 18c1.2 0 1.8-.8 1.8-1.8 0-1.3-1-1.5-1-2.6 0-1 .8-1.6 1.8-1.6H17a4 4 0 0 0 4-4C21 6.6 17 3 12 3z',
      role: HpIconRole.f,
    ),
    _PartSpec.circle(7.5, 11, 1.25, role: HpIconRole.o),
    _PartSpec.circle(10, 7, 1.25, role: HpIconRole.o),
    _PartSpec.circle(14.75, 7, 1.25, role: HpIconRole.o),
  ],
  HpIconName.games: [
    _PartSpec.path(
      'M7 7h10a5 5 0 0 1 5 5v1.5a3.5 3.5 0 0 1-6.25 2.15L14.5 14h-5l-1.25 1.65A3.5 3.5 0 0 1 2 13.5V12a5 5 0 0 1 5-5z',
      role: HpIconRole.f,
    ),
    _PartSpec.path('M7 9.75v4M5 11.75h4'),
    _PartSpec.path('M15.5 10.5h.01M17.5 12.75h.01', role: HpIconRole.os),
  ],
  HpIconName.movies: [
    _PartSpec.rect(3, 4, 18, 16, 2.5, role: HpIconRole.f),
    _PartSpec.path('M7.5 4v16M16.5 4v16'),
    _PartSpec.path(
      'M3 9h4.5M3 15h4.5M16.5 9H21M16.5 15H21',
      role: HpIconRole.os,
    ),
  ],
  HpIconName.tree: [
    _PartSpec.path('M12 2.5l6 8h-2.5l4 5.5h-15l4-5.5H6z', role: HpIconRole.f),
    _PartSpec.path('M12 16v5.5', role: HpIconRole.os),
  ],
  HpIconName.car: [
    _PartSpec.path('M5 11l1.6-4.5A2 2 0 0 1 8.5 5h7a2 2 0 0 1 1.9 1.5L19 11'),
    _PartSpec.rect(3, 11, 18, 6.5, 2, role: HpIconRole.f),
    _PartSpec.path('M6 17.5v2M18 17.5v2M3 11h18'),
    _PartSpec.path('M7 14.25h1.5M15.5 14.25H17', role: HpIconRole.os),
  ],
  HpIconName.ban: [
    _PartSpec.circle(12, 12, 9, role: HpIconRole.f),
    _PartSpec.path('M5.65 5.65l12.7 12.7', role: HpIconRole.os),
  ],
  HpIconName.smoking: [
    _PartSpec.rect(2.5, 14.5, 15, 4, 1, role: HpIconRole.f),
    _PartSpec.path('M20 14.5v4'),
    _PartSpec.path('M17 11.5c0-2 2-2 2-4s-2-2-2-4', role: HpIconRole.os),
  ],
  HpIconName.tv: [
    _PartSpec.rect(2.5, 6, 19, 13, 2.5, role: HpIconRole.f),
    _PartSpec.path('M8 21.5h8'),
    _PartSpec.path('M8.5 2.5L12 6l3.5-3.5', role: HpIconRole.os),
  ],
};

final _partsCache = <HpIconName, List<_CompiledPart>>{};
final _combinedPathCache = <HpIconName, Path>{};

/// Parses a standard SVG path string (on a 24×24 coordinate space) into a
/// Flutter [Path]. Supports M/m, L/l, H/h, V/v, C/c, S/s, A/a, Z/z.
Path parseSvgPath(String d) {
  final path = Path();
  var i = 0;
  final n = d.length;

  void skipSep() {
    while (i < n &&
        (d[i] == ' ' || d[i] == ',' || d[i] == '\n' || d[i] == '\t')) {
      i++;
    }
  }

  bool isCmd(String c) {
    final code = c.codeUnitAt(0);
    return (code >= 65 && code <= 90) || (code >= 97 && code <= 122);
  }

  bool hasNumber() {
    skipSep();
    if (i >= n) return false;
    final c = d[i];
    return c == '-' ||
        c == '+' ||
        c == '.' ||
        (c.codeUnitAt(0) >= 48 && c.codeUnitAt(0) <= 57);
  }

  double readNum() {
    skipSep();
    final start = i;
    if (i < n && (d[i] == '-' || d[i] == '+')) i++;
    var seenDot = false;
    while (i < n) {
      final c = d[i];
      if (c.codeUnitAt(0) >= 48 && c.codeUnitAt(0) <= 57) {
        i++;
      } else if (c == '.' && !seenDot) {
        seenDot = true;
        i++;
      } else {
        break;
      }
    }
    return double.parse(d.substring(start, i));
  }

  bool readFlag() {
    skipSep();
    final c = d[i++];
    return c == '1';
  }

  var cx = 0.0, cy = 0.0;
  var sx = 0.0, sy = 0.0;
  var lastCtrlX = 0.0, lastCtrlY = 0.0;
  var lastCmd = '';
  var cmd = '';

  while (i < n) {
    skipSep();
    if (i >= n) break;
    if (isCmd(d[i])) {
      cmd = d[i++];
    } else if (cmd.isEmpty) {
      break;
    }

    switch (cmd) {
      case 'M' || 'm':
        final rel = cmd == 'm';
        var first = true;
        while (hasNumber()) {
          final x = readNum() + (rel ? cx : 0);
          final y = readNum() + (rel ? cy : 0);
          if (first) {
            path.moveTo(x, y);
            sx = x;
            sy = y;
            first = false;
          } else {
            path.lineTo(x, y);
          }
          cx = x;
          cy = y;
          lastCtrlX = cx;
          lastCtrlY = cy;
        }
        lastCmd = cmd;
      case 'L' || 'l':
        final rel = cmd == 'l';
        while (hasNumber()) {
          final x = readNum() + (rel ? cx : 0);
          final y = readNum() + (rel ? cy : 0);
          path.lineTo(x, y);
          cx = x;
          cy = y;
          lastCtrlX = cx;
          lastCtrlY = cy;
        }
        lastCmd = cmd;
      case 'H' || 'h':
        final rel = cmd == 'h';
        while (hasNumber()) {
          final x = readNum() + (rel ? cx : 0);
          path.lineTo(x, cy);
          cx = x;
          lastCtrlX = cx;
          lastCtrlY = cy;
        }
        lastCmd = cmd;
      case 'V' || 'v':
        final rel = cmd == 'v';
        while (hasNumber()) {
          final y = readNum() + (rel ? cy : 0);
          path.lineTo(cx, y);
          cy = y;
          lastCtrlX = cx;
          lastCtrlY = cy;
        }
        lastCmd = cmd;
      case 'C' || 'c':
        final rel = cmd == 'c';
        while (hasNumber()) {
          final x1 = readNum() + (rel ? cx : 0);
          final y1 = readNum() + (rel ? cy : 0);
          final x2 = readNum() + (rel ? cx : 0);
          final y2 = readNum() + (rel ? cy : 0);
          final x = readNum() + (rel ? cx : 0);
          final y = readNum() + (rel ? cy : 0);
          path.cubicTo(x1, y1, x2, y2, x, y);
          lastCtrlX = x2;
          lastCtrlY = y2;
          cx = x;
          cy = y;
        }
        lastCmd = cmd;
      case 'S' || 's':
        final rel = cmd == 's';
        while (hasNumber()) {
          final reflect =
              lastCmd == 'C' ||
              lastCmd == 'c' ||
              lastCmd == 'S' ||
              lastCmd == 's';
          final x1 = reflect ? 2 * cx - lastCtrlX : cx;
          final y1 = reflect ? 2 * cy - lastCtrlY : cy;
          final x2 = readNum() + (rel ? cx : 0);
          final y2 = readNum() + (rel ? cy : 0);
          final x = readNum() + (rel ? cx : 0);
          final y = readNum() + (rel ? cy : 0);
          path.cubicTo(x1, y1, x2, y2, x, y);
          lastCtrlX = x2;
          lastCtrlY = y2;
          cx = x;
          cy = y;
          lastCmd = cmd;
        }
      case 'A' || 'a':
        final rel = cmd == 'a';
        while (hasNumber()) {
          final rx = readNum().abs();
          final ry = readNum().abs();
          final rot = readNum();
          final largeArc = readFlag();
          final sweep = readFlag();
          final x = readNum() + (rel ? cx : 0);
          final y = readNum() + (rel ? cy : 0);
          if (rx == 0 || ry == 0) {
            path.lineTo(x, y);
          } else {
            path.arcToPoint(
              Offset(x, y),
              radius: Radius.elliptical(rx, ry),
              rotation: rot,
              largeArc: largeArc,
              clockwise: sweep,
            );
          }
          cx = x;
          cy = y;
          lastCtrlX = cx;
          lastCtrlY = cy;
        }
        lastCmd = cmd;
      case 'Z' || 'z':
        path.close();
        cx = sx;
        cy = sy;
        lastCtrlX = cx;
        lastCtrlY = cy;
        lastCmd = cmd;
        cmd = '';
      default:
        break;
    }
  }
  return path;
}

List<_CompiledPart> _cachedParts(HpIconName name) {
  return _partsCache.putIfAbsent(name, () {
    final specs = _roleIcons[name];
    if (specs != null) {
      return [
        for (final s in specs)
          _CompiledPart(s.compile(), s.role, s.motion, s.motionIndex),
      ];
    }
    final d = _svgPaths[name];
    if (d != null) {
      return [
        _CompiledPart(parseSvgPath(d), HpIconRole.stroke, HpIconMotion.none, 0),
      ];
    }
    return const [];
  });
}

/// The combined 24×24 path an [HpIcon] draws (tests verify every icon draws a
/// real non-empty shape).
@visibleForTesting
Path hpIconPath(HpIconName name) => _combinedPathCache.putIfAbsent(name, () {
  final out = Path();
  for (final p in _cachedParts(name)) {
    out.addPath(p.path, Offset.zero);
  }
  return out;
});

/// Whether [name] has active role parts (`.f`, `.o`, `.os`, or `.ko`).
@visibleForTesting
bool hpIconHasRoleParts(HpIconName name) =>
    _cachedParts(name).any((p) => p.role != HpIconRole.stroke);

/// A 24×24 role-based vector icon matching `SPEC-tokens-and-icons.md` §4.
///
/// - Resting (`active == false`): clean stroke (`1.8 × scale`, round caps/joins).
/// - Active (`active == true`): `.f` fills with [fillColor] (defaults to
///   `28%` of stroke), `.o` fills & strokes with [accentColor] (defaults to
///   `context.hp.acc`), and `.os`/`.ko` stroke with [accentColor].
/// - Animated checkmarks: pass [drawProgress] (`0.0..1.0`) to reveal `.ko`
///   paths smoothly via `PathMetric.extractPath`.
class HpIcon extends StatelessWidget {
  const HpIcon(
    this.name, {
    super.key,
    this.size = 20,
    this.color,
    this.strokeWidth = 1.8,
    this.active = false,
    this.fillColor,
    this.accentColor,
    this.drawProgress = 1.0,
    this.motionState,
  });

  final HpIconName name;
  final double size;
  final Color? color;
  final double strokeWidth;
  final bool active;
  final Color? fillColor;
  final Color? accentColor;
  final double drawProgress;
  final HpIconMotionState? motionState;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final stroke = color ?? IconTheme.of(context).color ?? tokens.ink;
    final resolvedFill = fillColor ?? stroke.withValues(alpha: 0.28);
    final resolvedAccent = accentColor ?? tokens.acc;
    return RepaintBoundary(
      child: CustomPaint(
        size: Size.square(size),
        painter: _HpIconPainter(
          parts: _cachedParts(name),
          strokeColor: stroke,
          fillColor: resolvedFill,
          accentColor: resolvedAccent,
          strokeWidth: strokeWidth,
          active: active,
          drawProgress: drawProgress.clamp(0.0, 1.0),
          motionState: motionState,
        ),
      ),
    );
  }
}

class _HpIconPainter extends CustomPainter {
  const _HpIconPainter({
    required this.parts,
    required this.strokeColor,
    required this.fillColor,
    required this.accentColor,
    required this.strokeWidth,
    required this.active,
    required this.drawProgress,
    required this.motionState,
  });

  final List<_CompiledPart> parts;
  final Color strokeColor;
  final Color fillColor;
  final Color accentColor;
  final double strokeWidth;
  final bool active;
  final double drawProgress;
  final HpIconMotionState? motionState;

  static Path _extractProgress(Path path, double progress) {
    if (progress >= 0.999) return path;
    if (progress <= 0.001) return Path();
    final out = Path();
    for (final metric in path.computeMetrics()) {
      out.addPath(metric.extractPath(0, metric.length * progress), Offset.zero);
    }
    return out;
  }

  @override
  void paint(Canvas canvas, Size size) {
    final scale = size.width / 24.0;
    canvas.save();
    canvas.scale(scale, scale);

    final baseStroke = Paint()
      ..color = strokeColor
      ..style = PaintingStyle.stroke
      ..strokeWidth = strokeWidth
      ..strokeCap = StrokeCap.round
      ..strokeJoin = StrokeJoin.round;

    final accentStroke = Paint()
      ..color = accentColor
      ..style = PaintingStyle.stroke
      ..strokeWidth = strokeWidth
      ..strokeCap = StrokeCap.round
      ..strokeJoin = StrokeJoin.round;

    final fillPaint = Paint()
      ..color = fillColor
      ..style = PaintingStyle.fill;

    final accentFill = Paint()
      ..color = accentColor
      ..style = PaintingStyle.fill;

    final m = motionState;

    for (final part in parts) {
      var transformed = false;
      if (m != null && part.motion != HpIconMotion.none) {
        switch (part.motion) {
          case HpIconMotion.none:
            break;
          case HpIconMotion.dp:
            final scales = m.dpScales;
            if (scales != null && part.motionIndex < scales.length) {
              final s = scales[part.motionIndex];
              if ((s - 1.0).abs() > 0.001) {
                final c = part.path.getBounds().center;
                canvas.save();
                canvas.translate(c.dx, c.dy);
                canvas.scale(s, s);
                canvas.translate(-c.dx, -c.dy);
                transformed = true;
              }
            }
          case HpIconMotion.rb:
            final clip = m.ribbonClip;
            if (clip != null && clip < 0.999) {
              final b = part.path.getBounds();
              canvas.save();
              canvas.clipRect(
                Rect.fromLTRB(
                  b.left - 2,
                  b.top - 2,
                  b.right + 2,
                  b.top + (b.height + 4) * clip.clamp(0.0, 1.0),
                ),
              );
              transformed = true;
            }
          case HpIconMotion.br:
            final scales = m.barScales;
            if (scales != null && part.motionIndex < scales.length) {
              final sy = scales[part.motionIndex];
              if ((sy - 1.0).abs() > 0.001) {
                final b = part.path.getBounds();
                canvas.save();
                canvas.translate(b.center.dx, b.bottom);
                canvas.scale(1.0, sy);
                canvas.translate(-b.center.dx, -b.bottom);
                transformed = true;
              }
            }
          case HpIconMotion.k1:
            if (m.knob1Dx.abs() > 0.001) {
              canvas.save();
              canvas.translate(m.knob1Dx, 0);
              transformed = true;
            }
          case HpIconMotion.k2:
            if (m.knob2Dx.abs() > 0.001) {
              canvas.save();
              canvas.translate(m.knob2Dx, 0);
              transformed = true;
            }
        }
      }

      switch (part.role) {
        case HpIconRole.stroke:
          canvas.drawPath(part.path, baseStroke);
        case HpIconRole.f:
          if (active) canvas.drawPath(part.path, fillPaint);
          canvas.drawPath(part.path, baseStroke);
        case HpIconRole.fFillOnly:
          if (active) canvas.drawPath(part.path, fillPaint);
        case HpIconRole.o:
          if (active) {
            canvas.drawPath(part.path, accentFill);
            canvas.drawPath(part.path, accentStroke);
          } else {
            canvas.drawPath(part.path, baseStroke);
          }
        case HpIconRole.os:
          canvas.drawPath(part.path, active ? accentStroke : baseStroke);
        case HpIconRole.ko:
          final progress = m?.koDraw ?? drawProgress;
          final pathToDraw = _extractProgress(part.path, progress);
          canvas.drawPath(pathToDraw, active ? accentStroke : baseStroke);
      }

      if (transformed) canvas.restore();
    }

    canvas.restore();
  }

  @override
  bool shouldRepaint(_HpIconPainter old) =>
      old.parts != parts ||
      old.strokeColor != strokeColor ||
      old.fillColor != fillColor ||
      old.accentColor != accentColor ||
      old.strokeWidth != strokeWidth ||
      old.active != active ||
      old.drawProgress != drawProgress ||
      old.motionState != motionState;
}

/// The Habits Pen spiral notebook mark (exact coordinates from `AuthSignup.dc.html`).
class HpBrandMark extends StatelessWidget {
  const HpBrandMark({
    super.key,
    this.size = 60,
    this.tileColor,
    this.accentColor,
  });

  final double size;

  /// Fixed colours instead of the theme's (the launch intro matches
  /// Android's white splash and the launcher icon's orange).
  final Color? tileColor;
  final Color? accentColor;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return Semantics(
      label: 'Habits Pen logo',
      image: true,
      child: SizedBox.square(
        dimension: size,
        child: CustomPaint(
          painter: _HpBrandMarkPainter(
            tileColor:
                tileColor ?? (tokens.isDark ? tokens.raise : HpColors.surface),
            accentColor: accentColor ?? tokens.acc,
          ),
        ),
      ),
    );
  }
}

class _HpBrandMarkPainter extends CustomPainter {
  const _HpBrandMarkPainter({
    required this.tileColor,
    required this.accentColor,
  });

  final Color tileColor;
  final Color accentColor;

  @override
  void paint(Canvas canvas, Size size) {
    final s = size.width / 160.0;
    canvas.save();
    canvas.scale(s, s);

    // Rounded tile background
    canvas.drawRRect(
      RRect.fromRectAndRadius(
        const Rect.fromLTWH(0, 0, 160, 160),
        const Radius.circular(36),
      ),
      Paint()..color = tileColor,
    );

    // Transform: translate(76 80) scale(0.92) rotate(-6deg) translate(-85.5 -83)
    canvas.translate(76, 80);
    canvas.scale(0.92, 0.92);
    canvas.rotate(-6 * math.pi / 180);
    canvas.translate(-85.5, -83);

    // Shadow sheet
    canvas.drawRRect(
      RRect.fromRectAndRadius(
        const Rect.fromLTWH(44, 32, 100, 110),
        const Radius.circular(16),
      ),
      Paint()..color = const Color(0x38000000),
    );
    // Back white page
    canvas.drawRRect(
      RRect.fromRectAndRadius(
        const Rect.fromLTWH(48, 30, 94, 108),
        const Radius.circular(14),
      ),
      Paint()..color = const Color(0x99FFFFFF),
    );
    // Front white page
    canvas.drawRRect(
      RRect.fromRectAndRadius(
        const Rect.fromLTWH(44, 27, 94, 109),
        const Radius.circular(15),
      ),
      Paint()..color = Colors.white,
    );
    // Page edge line
    canvas.drawLine(
      const Offset(131, 40),
      const Offset(131, 124),
      Paint()
        ..color = const Color(0x1F000000)
        ..strokeWidth = 1.5,
    );
    // Black notebook cover
    canvas.drawRRect(
      RRect.fromRectAndRadius(
        const Rect.fromLTWH(38, 24, 90, 112),
        const Radius.circular(16),
      ),
      Paint()..color = const Color(0xFF0A0A0A),
    );
    // Dark grey spine
    canvas.drawRRect(
      RRect.fromRectAndCorners(
        const Rect.fromLTWH(38, 24, 22, 112),
        topLeft: const Radius.circular(16),
        bottomLeft: const Radius.circular(16),
      ),
      Paint()..color = const Color(0xFF262626),
    );
    // Orange bookmark ribbon
    final ribbon = Path()
      ..moveTo(102, 24)
      ..lineTo(114, 24)
      ..lineTo(114, 46)
      ..lineTo(108, 41)
      ..lineTo(102, 46)
      ..close();
    canvas.drawPath(ribbon, Paint()..color = accentColor);

    // Four spiral binding rings
    final holePaint = Paint()..color = const Color(0xFF0A0A0A);
    final ringPaint = Paint()..color = const Color(0xFF404040);
    for (final cy in const [44.0, 68.0, 92.0, 116.0]) {
      canvas.drawCircle(Offset(45, cy), 4.5, holePaint);
      canvas.drawRRect(
        RRect.fromRectAndRadius(
          Rect.fromLTWH(27, cy - 4.5, 18, 9),
          const Radius.circular(4.5),
        ),
        ringPaint,
      );
    }

    // Crisp white tick mark
    final check = Path()
      ..moveTo(71.8, 82.9)
      ..lineTo(85.8, 97.0)
      ..lineTo(112.2, 67.0);
    canvas.drawPath(
      check,
      Paint()
        ..color = Colors.white
        ..style = PaintingStyle.stroke
        ..strokeWidth = 12
        ..strokeCap = StrokeCap.round
        ..strokeJoin = StrokeJoin.round,
    );

    canvas.restore();
  }

  @override
  bool shouldRepaint(_HpBrandMarkPainter old) =>
      old.tileColor != tileColor || old.accentColor != accentColor;
}

/// "Habits Pen" logo lockup (notebook mark + Outfit wordmark).
class HpBrandLockup extends StatelessWidget {
  const HpBrandLockup({
    super.key,
    this.markSize = 54,
    this.fontSize = 23,
    this.gap = 10,
  });

  final double markSize;
  final double fontSize;
  final double gap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        HpBrandMark(size: markSize),
        SizedBox(width: gap),
        Text.rich(
          TextSpan(
            text: 'Habits',
            style: TextStyle(
              fontFamily: HpFonts.display,
              fontSize: fontSize,
              fontWeight: FontWeight.w600,
              letterSpacing: -0.4,
              color: tokens.ink,
            ),
            children: [
              TextSpan(
                text: ' Pen',
                style: TextStyle(
                  fontFamily: HpFonts.display,
                  fontSize: fontSize,
                  fontWeight: FontWeight.w300,
                  color: tokens.acct,
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}

/// Animated password eye: draws a clean diagonal slash across when hidden.
class HpEyeIcon extends StatelessWidget {
  const HpEyeIcon({
    super.key,
    required this.obscured,
    this.size = 20,
    this.color,
    this.bgColor,
  });

  final bool obscured;
  final double size;
  final Color? color;
  final Color? bgColor;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final fg = color ?? tokens.ink;
    final bg = bgColor ?? (tokens.isDark ? tokens.card : Colors.white);
    return TweenAnimationBuilder<double>(
      tween: Tween(end: obscured ? 1.0 : 0.0),
      duration: hpDuration(context, const Duration(milliseconds: 220)),
      curve: HpCurves.easeOut,
      builder: (context, t, _) => CustomPaint(
        size: Size.square(size),
        painter: _HpEyePainter(t, fg, bg),
      ),
    );
  }
}

class _HpEyePainter extends CustomPainter {
  const _HpEyePainter(this.slash, this.color, this.bgColor);

  final double slash;
  final Color color;
  final Color bgColor;

  static final _eyeOutline = parseSvgPath(
    'M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z',
  );

  @override
  void paint(Canvas canvas, Size size) {
    final s = size.width / 24.0;
    canvas.save();
    canvas.scale(s, s);
    final stroke = Paint()
      ..color = color
      ..style = PaintingStyle.stroke
      ..strokeWidth = 2.0
      ..strokeCap = StrokeCap.round
      ..strokeJoin = StrokeJoin.round;

    canvas.drawPath(_eyeOutline, stroke);

    final pupilScale = (1.0 - 0.35 * slash).clamp(0.5, 1.0);
    canvas.drawCircle(
      const Offset(12, 12),
      3.0 * pupilScale,
      stroke..color = color.withValues(alpha: 1.0 - 0.35 * slash),
    );

    if (slash > 0.01) {
      final end = Offset(3 + 18 * slash, 3 + 18 * slash);
      canvas.drawLine(
        const Offset(3, 3),
        end,
        Paint()
          ..color = bgColor
          ..strokeWidth = 4.2
          ..strokeCap = StrokeCap.round,
      );
      canvas.drawLine(
        const Offset(3, 3),
        end,
        Paint()
          ..color = color
          ..strokeWidth = 2.0
          ..strokeCap = StrokeCap.round,
      );
    }
    canvas.restore();
  }

  @override
  bool shouldRepaint(_HpEyePainter old) =>
      old.slash != slash || old.color != color || old.bgColor != bgColor;
}

/// Small gold crown sitting above exact 100% week days.
class HpCrownIcon extends StatelessWidget {
  const HpCrownIcon({super.key, this.size = 14, this.color});

  final double size;
  final Color? color;

  @override
  Widget build(BuildContext context) {
    final c = color ?? context.hp.gold;
    return CustomPaint(
      size: Size(size, size * 0.78),
      painter: _HpCrownPainter(c),
    );
  }
}

class _HpCrownPainter extends CustomPainter {
  const _HpCrownPainter(this.color);

  final Color color;

  @override
  void paint(Canvas canvas, Size size) {
    final w = size.width;
    final h = size.height;
    final path = Path()
      ..moveTo(w * 0.12, h * 0.85)
      ..lineTo(w * 0.06, h * 0.28)
      ..lineTo(w * 0.33, h * 0.55)
      ..lineTo(w * 0.5, h * 0.12)
      ..lineTo(w * 0.67, h * 0.55)
      ..lineTo(w * 0.94, h * 0.28)
      ..lineTo(w * 0.88, h * 0.85)
      ..close();
    canvas.drawPath(
      path,
      Paint()
        ..color = color
        ..style = PaintingStyle.fill,
    );
  }

  @override
  bool shouldRepaint(_HpCrownPainter old) => old.color != color;
}
