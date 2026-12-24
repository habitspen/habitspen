/// Shared Habits Pen UI controls and formatting helpers used by the Habits
/// screen, Habit & Routine editor sheets, Today, and Settings.
///
/// Matches `frontends/browser/src/lib/hp-days.ts` and
/// `frontends/browser/src/components/hp/controls.tsx`.
library;

import 'dart:math' as math;
import 'dart:ui' as ui show Image;

import 'package:flutter/foundation.dart' show ValueListenable;
import 'package:flutter/material.dart'; // ignore: deprecated_member_use
import 'package:flutter/services.dart';

import '../core/models.dart';
import 'hp_icons.dart';
import 'hp_theme.dart';
import 'today_week_header.dart' show hpRunAmbientLoops;

const hpDayShort = ['M', 'T', 'W', 'T', 'F', 'S', 'S'];
const hpDayThree = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];
const hpDayFull = [
  'Monday',
  'Tuesday',
  'Wednesday',
  'Thursday',
  'Friday',
  'Saturday',
  'Sunday',
];

const hpHabitNameSoftMax = 60;
const hpHabitNameHardMax = 100;
const hpRoutineNameSoftMax = 40;
const hpRoutineNameHardMax = 60;

/// Description: typing stops at 100; the server keeps up to 2000
/// (`backend/app/schemas.py` Description), so an older one stays saveable.
const hpHabitDescriptionSoftMax = 100;
const hpHabitDescriptionHardMax = 2000;

/// Length as the server counts it (Python `len()`: code points), so an emoji
/// counts once (matches the web's `textLength`).
int hpTextLength(String text) => text.runes.length;

String _takeCodePoints(String s, int maxCodePoints) {
  if (s.runes.length <= maxCodePoints) return s;
  final buf = StringBuffer();
  var count = 0;
  for (final cluster in s.characters) {
    final len = cluster.runes.length;
    if (count + len > maxCodePoints) break;
    buf.write(cluster);
    count += len;
  }
  return buf.toString();
}

/// [order] with [item] moved to just before (or, [after], just after)
/// [target]: how Today's Edit layout moves a tile past its neighbour while
/// habits that day doesn't show keep their places (the web's moveNextTo).
List<T> hpMoveNextTo<T>(
  List<T> order,
  T item,
  T target, {
  required bool after,
}) {
  if (item == target || !order.contains(item) || !order.contains(target)) {
    return [...order];
  }
  final rest = [
    for (final x in order)
      if (x != item) x,
  ];
  rest.insert(rest.indexOf(target) + (after ? 1 : 0), item);
  return rest;
}

/// Soft-caps new typing at [softMax] Unicode code points (matching backend
/// `len()`) while keeping an existing longer name (up to [hardMax]) intact or
/// editable down without truncating on open, and never splitting UTF-16
/// surrogate pairs or grapheme clusters.
String hpClampEditorName(String next, String prev, int softMax, int hardMax) {
  final nextLen = next.runes.length;
  if (nextLen <= softMax) return next;
  final prevLen = prev.runes.length;
  if (prevLen > softMax && nextLen <= prevLen) {
    return _takeCodePoints(next, hardMax);
  }
  // Already at the cap: refuse the extra text (never cut the end off).
  if (prevLen >= softMax) {
    return _takeCodePoints(prev, hardMax);
  }
  return _takeCodePoints(next, softMax);
}

/// [hpClampEditorName] for a text box: the clamped text with the cursor kept
/// where the person was typing (it used to jump to the end whenever a name
/// was clamped), never inside an emoji.
TextEditingValue hpClampEditorValue(
  TextEditingValue next,
  String prev,
  int softMax,
  int hardMax,
) {
  final text = hpClampEditorName(next.text, prev, softMax, hardMax);
  if (text == next.text) return next;
  var offset = next.selection.isValid
      ? next.selection.extentOffset
      : text.length;
  if (!next.text.startsWith(text)) {
    // The typing was refused (back to [prev]): the cursor goes back by
    // what was typed, to where it was.
    offset -= next.text.length - text.length;
  }
  offset = offset.clamp(0, text.length);
  if (offset > 0 && offset < text.length) {
    final before = text.codeUnitAt(offset - 1);
    if (before >= 0xD800 && before <= 0xDBFF) offset -= 1;
  }
  return TextEditingValue(
    text: text,
    selection: TextSelection.collapsed(offset: offset),
  );
}

/// The note under a name box holding a saved name longer than new names may
/// be (an older or synced one): it can stay or be shortened, not grown.
String? hpLongNameCaption(String name, int softMax) =>
    name.runes.length > softMax
    ? 'Longer than $softMax characters. You can keep it or shorten it.'
    : null;

/// Bitmask (bit 0 = Monday .. bit 6 = Sunday) as human words matching web
/// `daysText`: "Every day", "No days", "Weekdays", "Weekends", "Mon, Wed",
/// "4 days a week".
String hpDaysText(int mask) {
  final m = mask & 127;
  if (m == 127) return 'Every day';
  if (m == 0) return 'No days';
  if (m == 0x1F) return 'Weekdays';
  if (m == 0x60) return 'Weekends';
  final picked = <String>[
    for (var i = 0; i < 7; i++)
      if ((m & (1 << i)) != 0) hpDayThree[i],
  ];
  if (picked.length <= 3) return picked.join(', ');
  return '${picked.length} days a week';
}

/// Lower-cases "Every day", "Weekdays", "Weekends", "No days", "N days a week"
/// for inline phrases after a middle dot while keeping day names capitalised.
String hpLowerDaysPhrase(String days) {
  if (days == 'Every day' ||
      days == 'Weekdays' ||
      days == 'Weekends' ||
      days == 'No days' ||
      days.endsWith('days a week')) {
    return days[0].toLowerCase() + days.substring(1);
  }
  return days;
}

/// Minutes after midnight as `(clock: "6:30", ampm: "AM")`, or
/// `(clock: "06:30", ampm: "")` when [use24Hour] is true.
({String clock, String ampm}) hpClockOf(int mins, {bool use24Hour = false}) {
  final wrapped = ((mins % 1440) + 1440) % 1440;
  final h = wrapped ~/ 60;
  final m = wrapped % 60;
  if (use24Hour) {
    return (
      clock: '${h.toString().padLeft(2, '0')}:${m.toString().padLeft(2, '0')}',
      ampm: '',
    );
  }
  final h12 = h % 12 == 0 ? 12 : h % 12;
  return (
    clock: '$h12:${m.toString().padLeft(2, '0')}',
    ampm: h < 12 ? 'AM' : 'PM',
  );
}

/// Minutes after midnight as "6:30 AM" (12h) or "06:30" (24h).
String hpTimeText(int mins, {bool use24Hour = false}) {
  final c = hpClockOf(mins, use24Hour: use24Hour);
  return c.ampm.isEmpty ? c.clock : '${c.clock} ${c.ampm}';
}

/// Minutes after midnight as 24-hour "HH:MM" for storage/API.
String hpMinsToClock(int mins) {
  final wrapped = ((mins % 1440) + 1440) % 1440;
  final h = wrapped ~/ 60;
  final m = wrapped % 60;
  return '${h.toString().padLeft(2, '0')}:${m.toString().padLeft(2, '0')}';
}

/// 24-hour "HH:MM" -> minutes after midnight, or null.
int? hpClockToMins(String? time) {
  if (time == null || time.length != 5 || time[2] != ':') return null;
  final h = int.tryParse(time.substring(0, 2));
  final m = int.tryParse(time.substring(3, 5));
  if (h == null || m == null || h < 0 || h > 23 || m < 0 || m > 59) return null;
  return h * 60 + m;
}

String hpLogLabel(HabitKind kind) => switch (kind) {
  HabitKind.check => 'Check-off',
  HabitKind.percent => 'Percentage',
  HabitKind.avoid => 'Avoid',
};

String hpLogHint(HabitKind kind) => switch (kind) {
  HabitKind.check => 'Tap when done.',
  HabitKind.percent => 'Log 0–100%. Partial days count.',
  HabitKind.avoid => 'Mark each day clean or slipped.',
};

String hpWeightLabel(int weight) => switch (weight) {
  1 => 'Low',
  3 => 'High',
  _ => 'Medium',
};

String hpWeightHint(int weight) => switch (weight) {
  1 => 'Counts 1× in your daily score.',
  3 => 'Counts 3× in your daily score.',
  _ => 'Counts 2× in your daily score.',
};

/// One icon choice: its server name, drawing and words (shown on long-press
/// and read by screen readers).
typedef HpIconChoice = ({String key, HpIconName icon, String label});

/// The 81 habit icons offered in the editor, in their groups, matching
/// `shared/habit-icons.json`, `backend/app/models.py` HABIT_ICONS and the
/// web's `HABIT_ICON_GROUPS`.
const hpHabitIconGroups = <({String name, List<HpIconChoice> icons})>[
  (
    name: 'Health',
    icons: [
      (key: 'heart', icon: HpIconName.heart, label: 'Heart'),
      (key: 'water', icon: HpIconName.water, label: 'Water'),
      (key: 'pill', icon: HpIconName.pill, label: 'Medicine'),
      (key: 'bed', icon: HpIconName.bed, label: 'Sleep'),
      (key: 'alarm', icon: HpIconName.alarm, label: 'Wake up'),
      (key: 'tooth', icon: HpIconName.tooth, label: 'Teeth'),
      (key: 'eye', icon: HpIconName.eye, label: 'Eyes'),
      (key: 'scale', icon: HpIconName.scale, label: 'Weight'),
      (key: 'bath', icon: HpIconName.bath, label: 'Bath'),
    ],
  ),
  (
    name: 'Fitness',
    icons: [
      (key: 'run', icon: HpIconName.run, label: 'Running'),
      (key: 'walk', icon: HpIconName.walk, label: 'Walking'),
      (key: 'dumbbell', icon: HpIconName.dumbbell, label: 'Workout'),
      (key: 'bike', icon: HpIconName.bike, label: 'Cycling'),
      (key: 'swim', icon: HpIconName.swim, label: 'Swimming'),
      (key: 'stretch', icon: HpIconName.stretch, label: 'Stretching'),
      (key: 'ball', icon: HpIconName.ball, label: 'Sports'),
      (key: 'hike', icon: HpIconName.hike, label: 'Hiking'),
      (key: 'timer', icon: HpIconName.timer, label: 'Timer'),
      (key: 'flame', icon: HpIconName.flame, label: 'Flame'),
    ],
  ),
  (
    name: 'Mind',
    icons: [
      (key: 'calm', icon: HpIconName.calm, label: 'Breathing'),
      (key: 'prayer', icon: HpIconName.prayer, label: 'Prayer'),
      (key: 'smile', icon: HpIconName.smile, label: 'Mood'),
      (key: 'journal', icon: HpIconName.journal, label: 'Journal'),
      (key: 'target', icon: HpIconName.target, label: 'Goal'),
      (key: 'hourglass', icon: HpIconName.hourglass, label: 'Patience'),
      (key: 'star', icon: HpIconName.star, label: 'Star'),
    ],
  ),
  (
    name: 'Food & drink',
    icons: [
      (key: 'utensils', icon: HpIconName.utensils, label: 'Meal'),
      (key: 'coffee', icon: HpIconName.coffee, label: 'Cup'),
      (key: 'fruit', icon: HpIconName.fruit, label: 'Fruit'),
      (key: 'veggies', icon: HpIconName.veggies, label: 'Veggies'),
      (key: 'salad', icon: HpIconName.salad, label: 'Salad'),
      (key: 'drink', icon: HpIconName.drink, label: 'Drink'),
      (key: 'cooking', icon: HpIconName.cooking, label: 'Cooking'),
    ],
  ),
  (
    name: 'Learning & work',
    icons: [
      (key: 'book', icon: HpIconName.book, label: 'Book'),
      (key: 'graduation', icon: HpIconName.graduation, label: 'Study'),
      (key: 'pencil', icon: HpIconName.pencil, label: 'Pen'),
      (key: 'laptop', icon: HpIconName.laptop, label: 'Laptop'),
      (key: 'briefcase', icon: HpIconName.briefcase, label: 'Work'),
      (key: 'lightbulb', icon: HpIconName.lightbulb, label: 'Idea'),
      (key: 'code', icon: HpIconName.code, label: 'Code'),
      (key: 'checklist', icon: HpIconName.checklist, label: 'To-do'),
      (key: 'calendar', icon: HpIconName.calendar, label: 'Plan'),
      (key: 'mail', icon: HpIconName.mail, label: 'Email'),
    ],
  ),
  (
    name: 'Home',
    icons: [
      (key: 'house', icon: HpIconName.house, label: 'Home'),
      (key: 'broom', icon: HpIconName.broom, label: 'Cleaning'),
      (key: 'laundry', icon: HpIconName.laundry, label: 'Laundry'),
      (key: 'dishes', icon: HpIconName.dishes, label: 'Dishes'),
      (key: 'plant', icon: HpIconName.plant, label: 'Plants'),
      (key: 'trash', icon: HpIconName.trash, label: 'Bins'),
      (key: 'groceries', icon: HpIconName.groceries, label: 'Groceries'),
    ],
  ),
  (
    name: 'Money',
    icons: [
      (key: 'wallet', icon: HpIconName.wallet, label: 'Money'),
      (key: 'savings', icon: HpIconName.savings, label: 'Savings'),
      (key: 'card', icon: HpIconName.card, label: 'Spending'),
      (key: 'budget', icon: HpIconName.budget, label: 'Budget'),
      (key: 'investing', icon: HpIconName.investing, label: 'Investing'),
      (key: 'shopping', icon: HpIconName.shopping, label: 'Shopping'),
    ],
  ),
  (
    name: 'People',
    icons: [
      (key: 'phone', icon: HpIconName.phone, label: 'Phone'),
      (key: 'friends', icon: HpIconName.friends, label: 'Friends'),
      (key: 'chat', icon: HpIconName.chat, label: 'Message'),
      (key: 'gift', icon: HpIconName.gift, label: 'Gift'),
      (key: 'pet', icon: HpIconName.pet, label: 'Pet'),
    ],
  ),
  (
    name: 'Hobbies',
    icons: [
      (key: 'music', icon: HpIconName.music, label: 'Music'),
      (key: 'headphones', icon: HpIconName.headphones, label: 'Listening'),
      (key: 'mic', icon: HpIconName.mic, label: 'Singing'),
      (key: 'camera', icon: HpIconName.camera, label: 'Photos'),
      (key: 'art', icon: HpIconName.art, label: 'Art'),
      (key: 'games', icon: HpIconName.games, label: 'Games'),
      (key: 'movies', icon: HpIconName.movies, label: 'Movies'),
    ],
  ),
  (
    name: 'Outdoors',
    icons: [
      (key: 'sun', icon: HpIconName.sun, label: 'Sun'),
      (key: 'sunrise', icon: HpIconName.sunrise, label: 'Sunrise'),
      (key: 'moon', icon: HpIconName.moon, label: 'Moon'),
      (key: 'leaf', icon: HpIconName.leaf, label: 'Leaf'),
      (key: 'tree', icon: HpIconName.tree, label: 'Nature'),
      (key: 'globe', icon: HpIconName.globe, label: 'Travel'),
      (key: 'car', icon: HpIconName.car, label: 'Driving'),
    ],
  ),
  (
    name: 'Cut back',
    icons: [
      (key: 'shield', icon: HpIconName.shield, label: 'Shield'),
      (key: 'ban', icon: HpIconName.ban, label: 'Stop'),
      (key: 'smoking', icon: HpIconName.smoking, label: 'Smoking'),
      (key: 'alcohol', icon: HpIconName.alcohol, label: 'Alcohol'),
      (key: 'sweets', icon: HpIconName.sweets, label: 'Sweets'),
      (key: 'tv', icon: HpIconName.tv, label: 'TV'),
    ],
  ),
];

/// Every habit icon, group by group.
final List<HpIconChoice> hpHabitIconChoices = [
  for (final g in hpHabitIconGroups) ...g.icons,
];

/// The 20 routine icons, matching `shared/habit-icons.json` and the web's
/// `ROUTINE_ICON_CHOICES` (an empty choice, Auto, picks one from the time).
const hpRoutineIconChoices = <HpIconChoice>[
  (key: 'sunrise', icon: HpIconName.sunrise, label: 'Morning'),
  (key: 'sun', icon: HpIconName.sun, label: 'Day'),
  (key: 'moon', icon: HpIconName.moon, label: 'Evening'),
  (key: 'clock', icon: HpIconName.clock, label: 'Any time'),
  (key: 'coffee', icon: HpIconName.coffee, label: 'Break'),
  (key: 'utensils', icon: HpIconName.utensils, label: 'Meal'),
  (key: 'briefcase', icon: HpIconName.briefcase, label: 'Work'),
  (key: 'book', icon: HpIconName.book, label: 'Study'),
  (key: 'dumbbell', icon: HpIconName.dumbbell, label: 'Workout'),
  (key: 'run', icon: HpIconName.run, label: 'Running'),
  (key: 'calm', icon: HpIconName.calm, label: 'Mindful'),
  (key: 'prayer', icon: HpIconName.prayer, label: 'Prayer'),
  (key: 'house', icon: HpIconName.house, label: 'Home'),
  (key: 'broom', icon: HpIconName.broom, label: 'Chores'),
  (key: 'friends', icon: HpIconName.friends, label: 'Family'),
  (key: 'car', icon: HpIconName.car, label: 'Commute'),
  (key: 'pill', icon: HpIconName.pill, label: 'Medicine'),
  (key: 'bed', icon: HpIconName.bed, label: 'Bedtime'),
  (key: 'leaf', icon: HpIconName.leaf, label: 'Outdoors'),
  (key: 'heart', icon: HpIconName.heart, label: 'Self-care'),
];

@immutable
class HpRoutineSound {
  const HpRoutineSound({
    required this.id,
    required this.name,
    required this.desc,
    required this.rawResource,
    required this.durationMs,
  });

  final String id;
  final String name;
  final String desc;

  /// Android `res/raw` file name (without extension), or null for silent.
  final String? rawResource;

  /// Approximate preview playback length in milliseconds (0 for silent).
  final int durationMs;

  bool get hasAudio => rawResource != null;
}

const hpRoutineSounds = <HpRoutineSound>[
  HpRoutineSound(
    id: 'sunrise',
    name: 'Sunrise',
    desc: 'Four rising tones',
    rawResource: 'hp_sunrise',
    durationMs: 1350,
  ),
  HpRoutineSound(
    id: 'chime',
    name: 'Chime',
    desc: 'Two bright notes',
    rawResource: 'hp_chime',
    durationMs: 1000,
  ),
  HpRoutineSound(
    id: 'soft_bell',
    name: 'Soft bell',
    desc: 'One warm ring',
    rawResource: 'hp_soft_bell',
    durationMs: 1250,
  ),
  HpRoutineSound(
    id: 'marimba',
    name: 'Marimba',
    desc: 'A quick wooden roll',
    rawResource: 'hp_marimba',
    durationMs: 900,
  ),
  HpRoutineSound(
    id: 'silent',
    name: 'Silent',
    desc: 'Vibration only',
    rawResource: null,
    durationMs: 0,
  ),
];

@immutable
class HpRoutineVibe {
  const HpRoutineVibe({
    required this.id,
    required this.name,
    required this.desc,
    required this.pattern,
    required this.segs,
  });

  final String id;
  final String name;

  /// What the choice means, under its name (matches the web's ROUTINE_VIBES).
  final String desc;

  /// Alternating [on, off, on, ...] durations in milliseconds.
  final List<int> pattern;

  /// Visual bars: `(width, isOn)` matching the Habits Pen design.
  final List<(double, bool)> segs;

  bool get hasVibration => pattern.isNotEmpty;

  /// Android `NotificationChannel.vibrationPattern` / `VibrationEffect` waveform
  /// (prefixed with a 0 ms initial delay), or null when vibration is off (`none`).
  List<int>? get androidWaveform => hasVibration ? [0, ...pattern] : null;
}

const hpRoutineVibes = <HpRoutineVibe>[
  HpRoutineVibe(
    id: 'none',
    name: 'None',
    desc: 'Sound only',
    pattern: [],
    segs: [],
  ),
  HpRoutineVibe(
    id: 'heartbeat',
    name: 'Heartbeat',
    desc: 'Two quick beats',
    pattern: [120, 80, 220],
    segs: [(14, true), (8, false), (28, true)],
  ),
  HpRoutineVibe(
    id: 'pulse',
    name: 'Pulse',
    desc: 'Three even buzzes',
    pattern: [150, 150, 150, 150, 150],
    segs: [(16, true), (10, false), (16, true), (10, false), (16, true)],
  ),
  HpRoutineVibe(
    id: 'long_wave',
    name: 'Long wave',
    desc: 'One long buzz',
    pattern: [700],
    segs: [(72, true)],
  ),
  HpRoutineVibe(
    id: 'rapid',
    name: 'Rapid',
    desc: 'Four short taps',
    pattern: [60, 50, 60, 50, 60, 50, 60],
    segs: [
      (8, true),
      (6, false),
      (8, true),
      (6, false),
      (8, true),
      (6, false),
      (8, true),
    ],
  ),
];

HpRoutineSound hpRoutineSoundEntry(String? id) {
  final key = normalizeRoutineSound(id);
  return hpRoutineSounds.firstWhere((s) => s.id == key);
}

HpRoutineVibe hpRoutineVibeEntry(String? id) {
  final key = normalizeRoutineVibration(id);
  return hpRoutineVibes.firstWhere((v) => v.id == key);
}

/// How a routine that rings will sound: "Chime · Pulse", "Chime · No
/// vibration", or "Silent · Banner only" (matches the web's routineAlertText).
String hpRoutineAlertText(String? sound, String? vibration) {
  final s = hpRoutineSoundEntry(sound);
  final v = hpRoutineVibeEntry(vibration);
  if (s.id == 'silent' && v.id == 'none') return 'Silent · Banner only';
  return '${s.name} · ${v.id == 'none' ? 'No vibration' : v.name}';
}

// ---------------------------------------------------------------- widgets

/// Surface pill button (`--srf` + `--hair`, `15 px 600`, press `0.92`, Glass
/// blur `18`). Matches Web `SurfaceButton` (`SPEC-components-and-motion.md` §2).
class HpSurfaceButton extends StatelessWidget {
  const HpSurfaceButton({
    super.key,
    this.label,
    this.icon,
    this.iconSize = 20,
    this.iconActive = false,
    this.iconColor,
    this.destructive = false,
    this.minHeight = 40,
    this.padding,
    this.onTap,
    this.enabled = true,
    this.semanticLabel,
    this.selected,
    this.minTap = 48,
  });

  final String? label;
  final HpIconName? icon;
  final double iconSize;
  final bool iconActive;
  final Color? iconColor;
  final bool destructive;
  final double minHeight;
  final EdgeInsetsGeometry? padding;
  final VoidCallback? onTap;
  final bool enabled;
  final String? semanticLabel;
  final bool? selected;
  final double minTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final active = enabled && onTap != null;
    final fg = destructive ? tokens.del : tokens.on2;
    final radius = BorderRadius.circular(999);
    final pad =
        padding ??
        EdgeInsets.fromLTRB(
          icon != null ? 10 : 16,
          0,
          label != null ? 14 : 10,
          0,
        );

    return Opacity(
      opacity: active ? 1.0 : 0.35,
      child: HpPress(
        pressedScale: 0.92,
        minTap: minTap,
        enabled: active,
        semanticLabel: semanticLabel ?? label,
        selected: selected,
        onTap: onTap,
        child: HpFrost(
          borderRadius: radius,
          sigma: tokens.surfaceBlurSigma,
          topHighlight: tokens.hairTopHighlight,
          child: Container(
            constraints: BoxConstraints(minHeight: minHeight),
            padding: pad,
            decoration: tokens.surfaceDecoration(borderRadius: radius),
            child: Row(
              mainAxisSize: MainAxisSize.min,
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                if (icon != null)
                  HpIcon(
                    icon!,
                    size: iconSize,
                    strokeWidth: 1.8,
                    color: iconColor ?? fg,
                    active: iconActive,
                    fillColor: tokens.navFill,
                    accentColor: tokens.bacc,
                  ),
                if (icon != null && label != null) const SizedBox(width: 8),
                if (label != null)
                  Flexible(
                    child: Text(
                      label!,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: HpType.body(
                        15,
                        weight: FontWeight.w600,
                        color: fg,
                        height: 1.1,
                      ),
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

/// Raised pill button (`--raise` + `--raisesh`, `15 px 700`, press `0.92`,
/// Glass blur `18`). Matches Web `RaisedButton` (`SPEC-components-and-motion.md` §2).
class HpRaisedButton extends StatelessWidget {
  const HpRaisedButton({
    super.key,
    this.label,
    this.icon,
    this.iconSize = 20,
    this.iconActive = false,
    this.iconColor,
    this.iconAccentColor,
    this.iconDrawProgress = 1.0,
    this.destructive = false,
    this.minHeight = 40,
    this.padding,
    this.onTap,
    this.enabled = true,
    this.semanticLabel,
    this.selected,
    this.minTap = 48,
  });

  final String? label;
  final HpIconName? icon;
  final double iconSize;
  final bool iconActive;
  final Color? iconColor;
  final Color? iconAccentColor;
  final double iconDrawProgress;
  final bool destructive;
  final double minHeight;
  final EdgeInsetsGeometry? padding;
  final VoidCallback? onTap;
  final bool enabled;
  final String? semanticLabel;
  final bool? selected;
  final double minTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final active = enabled && onTap != null;
    final fg = destructive ? tokens.del : tokens.on2;
    final radius = BorderRadius.circular(999);
    final pad =
        padding ??
        EdgeInsets.fromLTRB(
          icon != null ? 10 : 16,
          0,
          label != null ? 14 : 10,
          0,
        );

    return Opacity(
      opacity: active ? 1.0 : 0.35,
      child: HpPress(
        pressedScale: 0.92,
        minTap: minTap,
        enabled: active,
        semanticLabel: semanticLabel ?? label,
        selected: selected,
        onTap: onTap,
        child: HpFrost(
          borderRadius: radius,
          sigma: tokens.surfaceBlurSigma,
          topHighlight: tokens.raiseTopHighlight,
          shadows: tokens.raiseShadows,
          child: Container(
            constraints: BoxConstraints(minHeight: minHeight),
            padding: pad,
            decoration: BoxDecoration(
              color: tokens.raise,
              borderRadius: radius,
              border: Border.all(color: tokens.raiseBorder, width: 1),
            ),
            child: Row(
              mainAxisSize: MainAxisSize.min,
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                if (icon != null)
                  HpIcon(
                    icon!,
                    size: iconSize,
                    strokeWidth: 1.8,
                    color: iconColor ?? fg,
                    active: iconActive,
                    fillColor: tokens.navFill,
                    accentColor: iconAccentColor ?? tokens.bacc,
                    drawProgress: iconDrawProgress,
                  ),
                if (icon != null && label != null) const SizedBox(width: 8),
                if (label != null)
                  Flexible(
                    child: Text(
                      label!,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: HpType.body(
                        15,
                        weight: FontWeight.w700,
                        color: fg,
                        height: 1.1,
                      ),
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

/// Direction for [HpCircleButton]'s `±3 dp` chevron nudge (`300 ms`).
enum HpCircleNudge { none, left, right }

/// Circular icon button (`40` or `44 dp`, press `0.92`, chevron nudge `±3 dp`,
/// active icon tilt). Matches Web `CircleButton` (`SPEC-components-and-motion.md` §2).
class HpCircleButton extends StatefulWidget {
  const HpCircleButton({
    super.key,
    required this.icon,
    this.size = 44,
    this.iconSize,
    this.raised = true,
    this.active = false,
    this.destructive = false,
    this.nudge = HpCircleNudge.none,
    this.onTap,
    this.enabled = true,
    this.semanticLabel,
    this.selected,
    this.minTap = 48,
  });

  final HpIconName icon;
  final double size;
  final double? iconSize;
  final bool raised;
  final bool active;
  final bool destructive;
  final HpCircleNudge nudge;
  final VoidCallback? onTap;
  final bool enabled;
  final String? semanticLabel;
  final bool? selected;
  final double minTap;

  @override
  State<HpCircleButton> createState() => _HpCircleButtonState();
}

class _HpCircleButtonState extends State<HpCircleButton>
    with TickerProviderStateMixin {
  late final AnimationController _nudgeCtrl = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 300),
    value: 1.0,
  );
  late final AnimationController _tiltCtrl = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 420),
    value: 1.0,
  );

  @override
  void didUpdateWidget(HpCircleButton oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (!oldWidget.active && widget.active && !hpNoMotion(context)) {
      _tiltCtrl.forward(from: 0.0);
    }
  }

  @override
  void dispose() {
    _nudgeCtrl.dispose();
    _tiltCtrl.dispose();
    super.dispose();
  }

  void _handleTap() {
    if (widget.nudge != HpCircleNudge.none && !hpNoMotion(context)) {
      _nudgeCtrl.forward(from: 0.0);
    }
    widget.onTap?.call();
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final active = widget.enabled && widget.onTap != null;
    final fg = widget.destructive ? tokens.del : tokens.on2;
    final radius = BorderRadius.circular(widget.size / 2);
    final iSize = widget.iconSize ?? (widget.size >= 44 ? 22.0 : 20.0);

    return Opacity(
      opacity: active ? 1.0 : 0.35,
      child: HpPress(
        pressedScale: 0.92,
        minTap: widget.minTap,
        enabled: active,
        semanticLabel: widget.semanticLabel,
        selected: widget.selected ?? (widget.active ? true : null),
        onTap: active ? _handleTap : null,
        child: HpFrost(
          borderRadius: radius,
          sigma: tokens.surfaceBlurSigma,
          topHighlight: widget.raised
              ? tokens.raiseTopHighlight
              : tokens.hairTopHighlight,
          shadows: widget.raised ? tokens.raiseShadows : const [],
          child: Container(
            width: widget.size,
            height: widget.size,
            decoration: BoxDecoration(
              color: widget.raised ? tokens.raise : tokens.srf,
              borderRadius: radius,
              border: Border.all(
                color: widget.raised ? tokens.raiseBorder : tokens.hairBorder,
                width: 1,
              ),
            ),
            alignment: Alignment.center,
            child: AnimatedBuilder(
              animation: Listenable.merge([_nudgeCtrl, _tiltCtrl]),
              builder: (context, child) {
                var dx = 0.0;
                if (widget.nudge != HpCircleNudge.none &&
                    _nudgeCtrl.value < 0.999) {
                  // Peak at 40% (`±3 dp`), then settle back to 0 (`button-lab.html`).
                  final v = _nudgeCtrl.value;
                  final mag = v < 0.4
                      ? Curves.easeOut.transform(v / 0.4)
                      : 1.0 - Curves.easeOut.transform((v - 0.4) / 0.6);
                  dx = (widget.nudge == HpCircleNudge.left ? -3.0 : 3.0) * mag;
                }
                final tiltT = _tiltCtrl.value < 0.999
                    ? HpCurves.easeTilt.transform(_tiltCtrl.value)
                    : 1.0;
                final angle = -3.0 * (math.pi / 180.0) * (1.0 - tiltT);
                final scale = 0.96 + 0.04 * tiltT;

                Widget inner = child!;
                if (dx.abs() > 0.001) {
                  inner = Transform.translate(
                    offset: Offset(dx, 0),
                    child: inner,
                  );
                }
                if (angle.abs() > 0.0001 || (scale - 1.0).abs() > 0.0001) {
                  inner = Transform(
                    alignment: Alignment.bottomCenter,
                    transform: Matrix4.identity()
                      ..rotateZ(angle)
                      ..scaleByDouble(scale, scale, 1.0, 1.0),
                    child: inner,
                  );
                }
                return inner;
              },
              child: HpIcon(
                widget.icon,
                size: iSize,
                strokeWidth: 1.8,
                color: fg,
                active: widget.active,
                fillColor: tokens.navFill,
                accentColor: tokens.acc,
              ),
            ),
          ),
        ),
      ),
    );
  }
}

/// Visual emphasis variants for [HpPillButton].
enum HpPillVariant { surface, raised, reversed, accent }

/// Shared rounded pill button (`radius 999`, press `0.92`, `minTap 48`).
/// Use [HpPillVariant.reversed] for the Today pill and Save/Add (`U3`), and
/// [HpPillVariant.accent] only for a sheet's one primary action (Import).
class HpPillButton extends StatelessWidget {
  const HpPillButton({
    super.key,
    required this.label,
    this.leading,
    this.icon,
    this.variant = HpPillVariant.surface,
    this.minHeight = 40,
    this.padding = const EdgeInsets.symmetric(horizontal: 15, vertical: 8),
    this.onTap,
    this.enabled = true,
    this.semanticLabel,
    this.selected,
    this.minTap = 48,
  });

  final String label;
  final Widget? leading;
  final HpIconName? icon;
  final HpPillVariant variant;
  final double minHeight;
  final EdgeInsetsGeometry padding;
  final VoidCallback? onTap;
  final bool enabled;
  final String? semanticLabel;
  final bool? selected;
  final double minTap;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final active = enabled && onTap != null;
    final radius = BorderRadius.circular(999);

    final (
      bg,
      fg,
      border,
      shadows,
      highlight,
      blur,
      weight,
    ) = switch (variant) {
      HpPillVariant.surface => (
        tokens.srf,
        tokens.on2,
        tokens.hairBorder,
        const <BoxShadow>[],
        tokens.hairTopHighlight,
        tokens.surfaceBlurSigma,
        FontWeight.w600,
      ),
      HpPillVariant.raised => (
        tokens.raise,
        tokens.on2,
        tokens.raiseBorder,
        tokens.raiseShadows,
        tokens.raiseTopHighlight,
        tokens.surfaceBlurSigma,
        FontWeight.w700,
      ),
      HpPillVariant.reversed => (
        tokens.rev,
        tokens.revi,
        tokens.isGlass ? tokens.raiseBorder : Colors.transparent,
        const <BoxShadow>[],
        tokens.isGlass ? tokens.raiseTopHighlight : null,
        tokens.surfaceBlurSigma,
        FontWeight.w700,
      ),
      HpPillVariant.accent => (
        tokens.ctaBg,
        tokens.ctaFg,
        Colors.transparent,
        const <BoxShadow>[],
        null,
        0.0,
        FontWeight.w700,
      ),
    };

    return Opacity(
      opacity: active ? 1.0 : 0.35,
      child: HpPress(
        pressedScale: 0.92,
        minTap: minTap,
        enabled: active,
        semanticLabel: semanticLabel ?? label,
        selected: selected,
        onTap: onTap,
        child: HpFrost(
          borderRadius: radius,
          sigma: blur,
          topHighlight: highlight,
          shadows: shadows,
          child: Container(
            constraints: BoxConstraints(minHeight: minHeight),
            padding: padding,
            decoration: BoxDecoration(
              color: bg,
              borderRadius: radius,
              border: border == Colors.transparent
                  ? null
                  : Border.all(color: border, width: 1),
            ),
            child: Row(
              mainAxisSize: MainAxisSize.min,
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                if (leading != null) ...[leading!, const SizedBox(width: 7)],
                if (icon != null) ...[
                  HpIcon(icon!, size: 18, strokeWidth: 1.8, color: fg),
                  const SizedBox(width: 7),
                ],
                Flexible(
                  child: Text(
                    label,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: HpType.body(
                      14,
                      weight: weight,
                      color: fg,
                      height: 1.15,
                    ),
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

/// Today header score ring (`56 dp`, `5 dp` round stroke, `--line` track,
/// `--acc` progress, centred tabular `Outfit 600 17` number without `%`,
/// `700 ms` ease-out cubic animation). Matches `SPEC-components-and-motion.md` §3.
class HpScoreRing extends StatefulWidget {
  const HpScoreRing({
    super.key,
    required this.score,
    this.size = 56,
    this.strokeWidth = 5,
    this.duration = const Duration(milliseconds: 700),
    this.labelOverride,
    this.muted = false,
    this.semanticLabel,
  });

  final double score;
  final double size;
  final double strokeWidth;
  final Duration duration;

  /// Optional text shown inside the ring instead of the animated number
  /// (e.g. `'–'` on future or rest days).
  final String? labelOverride;

  /// Draws the inner label in muted colour when true.
  final bool muted;
  final String? semanticLabel;

  @override
  State<HpScoreRing> createState() => _HpScoreRingState();
}

class _HpScoreRingState extends State<HpScoreRing>
    with SingleTickerProviderStateMixin {
  late double _from = widget.score.clamp(0.0, 100.0);
  late double _to = _from;
  late final AnimationController _ctrl = AnimationController(
    vsync: this,
    duration: widget.duration,
    value: 1.0,
  );

  @override
  void didUpdateWidget(HpScoreRing oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (widget.duration != oldWidget.duration) {
      _ctrl.duration = widget.duration;
    }
    final next = widget.score.clamp(0.0, 100.0);
    if ((next - _to).abs() < 0.01) return;
    _from = _currentValue();
    _to = next;
    if (hpNoMotion(context)) {
      _ctrl.value = 1.0;
    } else {
      _ctrl.forward(from: 0.0);
    }
  }

  double _currentValue() {
    final t = Curves.easeOutCubic.transform(_ctrl.value);
    return _from + (_to - _from) * t;
  }

  @override
  void dispose() {
    _ctrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final targetRounded = _to.round();
    return Semantics(
      label: widget.semanticLabel ?? 'Daily score $targetRounded percent',
      excludeSemantics: true,
      child: AnimatedBuilder(
        animation: _ctrl,
        builder: (context, _) {
          final current = _currentValue();
          return SizedBox.square(
            dimension: widget.size,
            child: Stack(
              alignment: Alignment.center,
              children: [
                CustomPaint(
                  size: Size.square(widget.size),
                  painter: _HpScoreRingPainter(
                    fraction: (current / 100.0).clamp(0.0, 1.0),
                    strokeWidth: widget.strokeWidth,
                    trackColor: tokens.line,
                    progressColor: tokens.acc,
                  ),
                ),
                Text(
                  widget.labelOverride ?? '${current.round()}',
                  key: const ValueKey('hp-score-ring-value'),
                  style: HpType.display(
                    17,
                    weight: FontWeight.w600,
                    color: widget.muted ? tokens.mute : tokens.ink,
                    height: 1.0,
                  ),
                ),
              ],
            ),
          );
        },
      ),
    );
  }
}

class _HpScoreRingPainter extends CustomPainter {
  const _HpScoreRingPainter({
    required this.fraction,
    required this.strokeWidth,
    required this.trackColor,
    required this.progressColor,
  });

  final double fraction;
  final double strokeWidth;
  final Color trackColor;
  final Color progressColor;

  @override
  void paint(Canvas canvas, Size size) {
    final center = Offset(size.width / 2, size.height / 2);
    final radius = (math.min(size.width, size.height) - strokeWidth) / 2;
    final trackPaint = Paint()
      ..color = trackColor
      ..style = PaintingStyle.stroke
      ..strokeWidth = strokeWidth;
    canvas.drawCircle(center, radius, trackPaint);

    if (fraction > 0.001) {
      final progressPaint = Paint()
        ..color = progressColor
        ..style = PaintingStyle.stroke
        ..strokeWidth = strokeWidth
        ..strokeCap = StrokeCap.round;
      canvas.drawArc(
        Rect.fromCircle(center: center, radius: radius),
        -math.pi / 2,
        2 * math.pi * fraction,
        false,
        progressPaint,
      );
    }
  }

  @override
  bool shouldRepaint(_HpScoreRingPainter old) =>
      old.fraction != fraction ||
      old.strokeWidth != strokeWidth ||
      old.trackColor != trackColor ||
      old.progressColor != progressColor;
}

/// Animated check circle (`40 dp` on Today tiles, `32 dp` in open Snap Cards).
/// Unchecked draws a `1.5 dp` `--line2` outline. Ticking (phone, 12 Dec 2026,
/// "feel premium") is one painted layer, about 520 ms: the colour fills out
/// from the centre (0-260 ms), the circle squashes gently
/// (`1 -> 0.92 -> 1.03 -> 1`), the check draws (80-380 ms) and a thin halo in
/// the habit's colour spreads and fades (0-450 ms). Un-ticking shrinks the
/// fill back into the centre (220 ms) instead of snapping off.
class HpTickCircle extends StatefulWidget {
  const HpTickCircle({
    super.key,
    required this.checked,
    required this.color,
    this.size = 40,
    this.disabled = false,
  });

  final bool checked;
  final Color color;
  final double size;
  final bool disabled;

  /// Length of the tick animation.
  static const onDuration = Duration(milliseconds: 520);

  /// Length of the un-tick animation.
  static const offDuration = Duration(milliseconds: 220);

  @override
  State<HpTickCircle> createState() => _HpTickCircleState();
}

class _HpTickCircleState extends State<HpTickCircle>
    with SingleTickerProviderStateMixin {
  // 1.0 = at rest in the widget's current state; below 1.0 = animating
  // towards it (ticking on, or un-ticking off).
  late final AnimationController _ctrl = AnimationController(
    vsync: this,
    duration: HpTickCircle.onDuration,
    value: 1.0,
  );

  @override
  void didUpdateWidget(covariant HpTickCircle old) {
    super.didUpdateWidget(old);
    if (widget.checked == old.checked) return;
    _ctrl.duration = widget.checked
        ? HpTickCircle.onDuration
        : HpTickCircle.offDuration;
    if (hpNoMotion(context)) {
      _ctrl.value = 1.0;
    } else {
      _ctrl.forward(from: 0.0);
    }
  }

  @override
  void dispose() {
    _ctrl.dispose();
    super.dispose();
  }

  static double _seg(double ms, double from, double to, Curve curve) {
    if (ms <= from) return 0.0;
    if (ms >= to) return 1.0;
    return curve.transform((ms - from) / (to - from));
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final iconSize = widget.size * 0.48;

    return Opacity(
      opacity: widget.disabled ? 0.45 : 1.0,
      child: RepaintBoundary(
        child: AnimatedBuilder(
          animation: _ctrl,
          builder: (context, _) {
            final checked = widget.checked;
            final t = _ctrl.value;
            final settled = t >= 0.999;
            double fill;
            double draw;
            double checkOpacity = 1.0;
            double scale = 1.0;
            double halo = 1.0; // 1.0 = gone
            if (checked) {
              final ms = t * HpTickCircle.onDuration.inMilliseconds;
              fill = settled ? 1.0 : _seg(ms, 0, 260, Curves.easeOutCubic);
              draw = settled ? 1.0 : _seg(ms, 80, 380, Curves.easeOutCubic);
              halo = settled ? 1.0 : _seg(ms, 0, 450, Curves.easeOutCubic);
              if (!settled) {
                if (ms < 90) {
                  scale = 1.0 - 0.08 * _seg(ms, 0, 90, Curves.easeOut);
                } else if (ms < 260) {
                  scale = 0.92 + 0.11 * _seg(ms, 90, 260, Curves.easeOutCubic);
                } else {
                  scale =
                      1.03 - 0.03 * _seg(ms, 260, 420, Curves.easeInOutCubic);
                }
              }
            } else {
              final e = settled ? 1.0 : Curves.easeInOutCubic.transform(t);
              fill = 1.0 - e;
              draw = fill > 0 ? 1.0 : 0.0;
              checkOpacity = (1.0 - t * 1.8).clamp(0.0, 1.0);
            }

            Widget circle = CustomPaint(
              size: Size.square(widget.size),
              painter: _TickCirclePainter(
                fill: fill,
                halo: halo,
                color: widget.color,
                outline: tokens.line2,
              ),
              child: SizedBox.square(
                dimension: widget.size,
                child: fill > 0 && draw > 0 && checkOpacity > 0
                    ? Center(
                        child: Opacity(
                          opacity: checkOpacity,
                          child: HpIcon(
                            HpIconName.check,
                            size: iconSize,
                            strokeWidth: 2.1,
                            color: tokens.sxk,
                            active: true,
                            accentColor: tokens.sxk,
                            drawProgress: draw,
                          ),
                        ),
                      )
                    : null,
              ),
            );
            if (scale != 1.0) {
              circle = Transform.scale(scale: scale, child: circle);
            }
            return circle;
          },
        ),
      ),
    );
  }
}

class _TickCirclePainter extends CustomPainter {
  const _TickCirclePainter({
    required this.fill,
    required this.halo,
    required this.color,
    required this.outline,
  });

  /// 0 = empty outline, 1 = fully filled disc.
  final double fill;

  /// Halo progress: 0 = just started, 1 = gone.
  final double halo;
  final Color color;
  final Color outline;

  @override
  void paint(Canvas canvas, Size size) {
    final c = size.center(Offset.zero);
    final r = size.shortestSide / 2;
    if (fill < 1.0) {
      canvas.drawCircle(
        c,
        r - 0.875,
        Paint()
          ..style = PaintingStyle.stroke
          ..strokeWidth = 1.75
          ..color = outline,
      );
    }
    if (fill > 0) {
      canvas.drawCircle(c, r * fill, Paint()..color = color);
    }
    if (halo < 1.0) {
      final a = 0.38 * (1.0 - halo);
      canvas.drawCircle(
        c,
        r * (1.0 + 0.45 * halo),
        Paint()
          ..style = PaintingStyle.stroke
          ..strokeWidth = 2.0 * (1.0 - 0.5 * halo)
          ..color = color.withValues(alpha: a),
      );
    }
  }

  @override
  bool shouldRepaint(_TickCirclePainter old) =>
      old.fill != fill ||
      old.halo != halo ||
      old.color != color ||
      old.outline != outline;
}

/// A whole number that rolls like an odometer when it changes (phone,
/// 12 Dec 2026): only the digits that differ slide (the old one up and out,
/// the new one in from below; downward for a smaller number), 380 ms,
/// `easeOutCubic`, after an optional [delay]. At rest, and with Reduce
/// motion, it is one plain `Text('$value$suffix')`.
class HpRollingNumber extends StatefulWidget {
  const HpRollingNumber({
    super.key,
    required this.value,
    required this.style,
    this.suffix = '',
    this.delay = Duration.zero,
    this.maxLines = 1,
  });

  final int value;
  final TextStyle style;

  /// Static text after the number (e.g. `' of 3 habits'`).
  final String suffix;
  final Duration delay;
  final int maxLines;

  static const rollDuration = Duration(milliseconds: 380);

  @override
  State<HpRollingNumber> createState() => _HpRollingNumberState();
}

class _HpRollingNumberState extends State<HpRollingNumber>
    with SingleTickerProviderStateMixin {
  late int _from = widget.value;
  late final AnimationController _ctrl = AnimationController(
    vsync: this,
    duration: HpRollingNumber.rollDuration,
    value: 1.0,
  );

  TextStyle? _metricsStyle;
  TextScaler? _metricsScaler;
  TextDirection? _metricsDir;
  double _lineHeight = 0.0;
  double _zeroWidth = 0.0;
  final Map<String, double> _charWidths = {};

  void _ensureMetrics(TextStyle style, TextScaler scaler, TextDirection dir) {
    if (_metricsStyle == style &&
        _metricsScaler == scaler &&
        _metricsDir == dir) {
      return;
    }
    _metricsStyle = style;
    _metricsScaler = scaler;
    _metricsDir = dir;
    _charWidths.clear();
    final zero = TextPainter(
      text: TextSpan(text: '0', style: style),
      textDirection: dir,
      textScaler: scaler,
      maxLines: 1,
    )..layout();
    _zeroWidth = zero.width;
    _lineHeight = zero.height;
    _charWidths['0'] = _zeroWidth;
  }

  double _charWidth(String ch) {
    if (ch.isEmpty || ch == ' ') return 0.0;
    return _charWidths.putIfAbsent(ch, () {
      final p = TextPainter(
        text: TextSpan(text: ch, style: _metricsStyle),
        textDirection: _metricsDir!,
        textScaler: _metricsScaler!,
        maxLines: 1,
      )..layout();
      return p.width;
    });
  }

  @override
  void didUpdateWidget(covariant HpRollingNumber old) {
    super.didUpdateWidget(old);
    if (widget.value == old.value) return;
    _from = old.value;
    if (hpNoMotion(context)) {
      _ctrl.value = 1.0;
      return;
    }
    _ctrl.duration = widget.delay + HpRollingNumber.rollDuration;
    _ctrl.forward(from: 0.0);
  }

  @override
  void dispose() {
    _ctrl.dispose();
    super.dispose();
  }

  Widget _stabilize(Widget child) {
    if (widget.suffix.isNotEmpty) return child;
    return ConstrainedBox(
      constraints: BoxConstraints(minWidth: _zeroWidth),
      child: Align(
        alignment: Alignment.centerLeft,
        widthFactor: 1.0,
        child: child,
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final effectiveStyle = DefaultTextStyle.of(context).style
        .merge(widget.style);
    final scaler = MediaQuery.textScalerOf(context);
    final dir = Directionality.of(context);
    _ensureMetrics(effectiveStyle, scaler, dir);

    return AnimatedBuilder(
      animation: _ctrl,
      builder: (context, _) {
        if (_ctrl.value >= 0.999 || _from == widget.value) {
          return _stabilize(
            Text(
              '${widget.value}${widget.suffix}',
              maxLines: widget.maxLines,
              overflow: TextOverflow.ellipsis,
              style: widget.style,
            ),
          );
        }
        final totalMs = _ctrl.duration!.inMilliseconds.toDouble();
        final delayMs = widget.delay.inMilliseconds.toDouble();
        final ms = _ctrl.value * totalMs;
        final raw = ((ms - delayMs) / (totalMs - delayMs)).clamp(0.0, 1.0);
        final t = Curves.easeOutCubic.transform(raw);
        final up = widget.value >= _from;
        final oldText = '$_from';
        final newText = '${widget.value}';
        final width = math.max(oldText.length, newText.length);
        final o = oldText.padLeft(width);
        final n = newText.padLeft(width);
        final shift = (widget.style.fontSize ?? 14) * 0.85;
        return _stabilize(
          Semantics(
            label: '${widget.value}${widget.suffix}',
            excludeSemantics: true,
            child: Row(
              mainAxisSize: MainAxisSize.min,
              children: [
                ClipRect(
                  child: Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      for (var i = 0; i < width; i++)
                        if (o[i] == n[i])
                          Text(
                            n[i] == ' ' ? '' : n[i],
                            softWrap: false,
                            style: widget.style,
                          )
                        else
                          () {
                            final wOld = _charWidth(o[i]);
                            final wNew = _charWidth(n[i]);
                            final slotW = wOld + (wNew - wOld) * t;
                            return SizedBox(
                              width: slotW,
                              height: _lineHeight,
                              child: Stack(
                                clipBehavior: Clip.none,
                                alignment: Alignment.centerLeft,
                                children: [
                                  if (o[i] != ' ')
                                    Positioned(
                                      left: 0,
                                      child: Opacity(
                                        opacity: (1.0 - t * 1.4).clamp(
                                          0.0,
                                          1.0,
                                        ),
                                        child: Transform.translate(
                                          offset: Offset(
                                            0,
                                            (up ? -1 : 1) * shift * t,
                                          ),
                                          child: Text(
                                            o[i],
                                            softWrap: false,
                                            style: widget.style,
                                          ),
                                        ),
                                      ),
                                    ),
                                  if (n[i] != ' ')
                                    Positioned(
                                      left: 0,
                                      child: Opacity(
                                        opacity: t,
                                        child: Transform.translate(
                                          offset: Offset(
                                            0,
                                            (up ? 1 : -1) * shift * (1.0 - t),
                                          ),
                                          child: Text(
                                            n[i],
                                            softWrap: false,
                                            style: widget.style,
                                          ),
                                        ),
                                      ),
                                    ),
                                ],
                              ),
                            );
                          }(),
                    ],
                  ),
                ),
                if (widget.suffix.isNotEmpty)
                  Flexible(
                    child: Text(
                      widget.suffix,
                      maxLines: widget.maxLines,
                      overflow: TextOverflow.ellipsis,
                      style: widget.style,
                    ),
                  ),
              ],
            ),
          ),
        );
      },
    );
  }
}

/// Habits Pen pill toggle switch (`50×30 dp` visual track, `24 dp` white knob,
/// `300 ms Cubic(0.3, 1.3, 0.5, 1)` inside a `60×48 dp` tap target).
class HpSwitch extends StatelessWidget {
  const HpSwitch({
    super.key,
    required this.value,
    required this.onChanged,
    this.semanticLabel,
    this.activeColor,
    this.enabled = true,
  });

  final bool value;
  final ValueChanged<bool>? onChanged;
  final String? semanticLabel;
  final Color? activeColor;
  final bool enabled;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final active = enabled && onChanged != null;
    final dur = hpDuration(context, const Duration(milliseconds: 300));
    final onTrack = activeColor ?? tokens.acc;
    return Semantics(
      // Its own TalkBack item, never merged into the card's text around it.
      container: true,
      toggled: value,
      enabled: active,
      label: semanticLabel,
      child: GestureDetector(
        behavior: HitTestBehavior.opaque,
        onTap: active ? () => onChanged!(!value) : null,
        child: SizedBox(
          width: 60,
          height: 48,
          child: Center(
            child: AnimatedContainer(
              duration: hpFadeDuration(
                context,
                const Duration(milliseconds: 250),
              ),
              curve: HpCurves.easeOut,
              width: 50,
              height: 30,
              padding: const EdgeInsets.all(3),
              decoration: BoxDecoration(
                color: value ? onTrack : tokens.line,
                borderRadius: BorderRadius.circular(15),
              ),
              child: AnimatedAlign(
                duration: dur,
                curve: HpCurves.spring,
                alignment: value ? Alignment.centerRight : Alignment.centerLeft,
                child: Container(
                  width: 24,
                  height: 24,
                  decoration: const BoxDecoration(
                    color: Colors.white,
                    shape: BoxShape.circle,
                    boxShadow: [
                      BoxShadow(
                        color: Color(0x4D000000),
                        blurRadius: 6,
                        spreadRadius: -1,
                        offset: Offset(0, 2),
                      ),
                    ],
                  ),
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}

/// Three vertical importance bars (heights 7, 11, 15).
class HpWeightBars extends StatelessWidget {
  const HpWeightBars({
    super.key,
    required this.weight,
    this.barWidth = 4,
    this.onColor,
    this.offColor,
  });

  final int weight;
  final double barWidth;
  final Color? onColor;
  final Color? offColor;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final onC = onColor ?? tokens.ink;
    final offC = offColor ?? tokens.line2;
    return Row(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.end,
      children: [
        for (var i = 1; i <= 3; i++) ...[
          if (i > 1) const SizedBox(width: 2.5),
          Container(
            width: barWidth,
            height: 3.0 + i * 4.0,
            decoration: BoxDecoration(
              color: i <= weight ? onC : offC,
              borderRadius: BorderRadius.circular(2),
            ),
          ),
        ],
      ],
    );
  }
}

class HpSegmentOption<T> {
  const HpSegmentOption({
    required this.value,
    required this.child,
    this.semanticLabel,
  });

  final T value;
  final Widget child;
  final String? semanticLabel;
}

class _StepSegmentIntent extends Intent {
  const _StepSegmentIntent(this.delta);
  final int delta;
}

/// Pill segmented control matching web `Segmented` (`--card` track, GPU-shifted
/// sliding `--raise` knob, smooth label tinting, keyboard & TalkBack semantics).
///
/// When [position] is supplied (e.g. driven by an `HpSlidePager`), the pill
/// follows the finger 1:1 and glides in lockstep with the page underneath.
class HpSegmented<T> extends StatefulWidget {
  const HpSegmented({
    super.key,
    required this.value,
    required this.options,
    required this.onChanged,
    this.slide = true,
    this.height = 48,
    this.fontSize = 15,
    this.padding = const EdgeInsets.all(4),
    this.position,
    this.disabled = false,
  });

  final T value;
  final List<HpSegmentOption<T>> options;
  final ValueChanged<T> onChanged;
  final bool slide;
  final double height;
  final double fontSize;
  final EdgeInsetsGeometry padding;

  /// Optional continuous slot index (`0 .. options.length - 1`) for live
  /// finger-following synchronization with a pager.
  final ValueListenable<double>? position;
  final bool disabled;

  @override
  State<HpSegmented<T>> createState() => _HpSegmentedState<T>();
}

class _HpSegmentedState<T> extends State<HpSegmented<T>>
    with SingleTickerProviderStateMixin {
  late final AnimationController _slide = AnimationController.unbounded(
    vsync: this,
    value: _targetIndex().toDouble(),
  );

  int _targetIndex() =>
      math.max(0, widget.options.indexWhere((o) => o.value == widget.value));

  @override
  void didUpdateWidget(covariant HpSegmented<T> oldWidget) {
    super.didUpdateWidget(oldWidget);
    final nextIdx = _targetIndex().toDouble();
    if (widget.position != null) {
      _slide.value = nextIdx;
      return;
    }
    if ((_slide.value - nextIdx).abs() < 0.0001) return;
    if (!widget.slide || hpNoMotion(context)) {
      _slide.value = nextIdx;
    } else {
      _slide.animateTo(
        nextIdx,
        duration: const Duration(milliseconds: 300),
        curve: HpCurves.navGlide,
      );
    }
  }

  @override
  void dispose() {
    _slide.dispose();
    super.dispose();
  }

  void _step(int delta) {
    if (widget.disabled || widget.options.isEmpty) return;
    final current = _targetIndex();
    final next =
        (current + delta + widget.options.length) % widget.options.length;
    widget.onChanged(widget.options[next].value);
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final count = widget.options.length;
    final trackRadius = BorderRadius.circular(999);
    final knobRadius = BorderRadius.circular(999);
    final listenable = widget.position ?? _slide;
    final maxPos = math.max(0, count - 1).toDouble();

    return HpFrost(
      borderRadius: trackRadius,
      sigma: tokens.surfaceBlurSigma,
      topHighlight: tokens.hairTopHighlight,
      child: Container(
        padding: widget.padding,
        decoration: BoxDecoration(
          color: tokens.card,
          borderRadius: trackRadius,
          border: tokens.isGlass
              ? Border.all(color: tokens.hairBorder, width: 1)
              : null,
        ),
        child: AnimatedBuilder(
          animation: listenable,
          builder: (context, _) {
            final rawPos = widget.position != null
                ? widget.position!.value
                : _slide.value;
            final pos = rawPos.clamp(0.0, maxPos);
            return Stack(
              children: [
                if (widget.slide && count > 0)
                  Positioned.fill(
                    child: IgnorePointer(
                      child: Align(
                        alignment: Alignment.centerLeft,
                        child: FractionallySizedBox(
                          widthFactor: 1.0 / count,
                          heightFactor: 1.0,
                          child: RepaintBoundary(
                            child: FractionalTranslation(
                              translation: Offset(pos, 0.0),
                              child: HpFrost(
                                borderRadius: knobRadius,
                                topHighlight: tokens.raiseTopHighlight,
                                shadows: tokens.raiseShadows,
                                child: DecoratedBox(
                                  key: const ValueKey('hp-seg-knob'),
                                  decoration: BoxDecoration(
                                    color: tokens.raise,
                                    borderRadius: knobRadius,
                                    border: Border.all(
                                      color: tokens.raiseBorder,
                                      width: 1,
                                    ),
                                  ),
                                ),
                              ),
                            ),
                          ),
                        ),
                      ),
                    ),
                  ),
                IntrinsicHeight(
                  child: Row(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      for (var i = 0; i < count; i++)
                        Expanded(
                          child: _HpSegmentButton<T>(
                            option: widget.options[i],
                            selected: widget.options[i].value == widget.value,
                            activeWeight: widget.slide
                                ? (1.0 - (pos - i).abs()).clamp(0.0, 1.0)
                                : (widget.options[i].value == widget.value
                                      ? 1.0
                                      : 0.0),
                            slide: widget.slide,
                            height: widget.height,
                            fontSize: widget.fontSize,
                            disabled: widget.disabled,
                            onTap: () =>
                                widget.onChanged(widget.options[i].value),
                            onStep: _step,
                          ),
                        ),
                    ],
                  ),
                ),
              ],
            );
          },
        ),
      ),
    );
  }
}

class _HpSegmentButton<T> extends StatelessWidget {
  const _HpSegmentButton({
    required this.option,
    required this.selected,
    required this.activeWeight,
    required this.slide,
    required this.height,
    required this.fontSize,
    required this.disabled,
    required this.onTap,
    required this.onStep,
  });

  final HpSegmentOption<T> option;
  final bool selected;
  final double activeWeight;
  final bool slide;
  final double height;
  final double fontSize;
  final bool disabled;
  final VoidCallback onTap;
  final ValueChanged<int> onStep;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final knobRadius = BorderRadius.circular(999);
    final labelColor = Color.lerp(tokens.mute, tokens.on2, activeWeight)!;
    return Semantics(
      container: true,
      button: true,
      selected: selected,
      enabled: !disabled,
      label: option.semanticLabel,
      excludeSemantics: option.semanticLabel != null,
      child: FocusableActionDetector(
        enabled: !disabled,
        shortcuts: const <ShortcutActivator, Intent>{
          SingleActivator(LogicalKeyboardKey.arrowLeft): _StepSegmentIntent(-1),
          SingleActivator(LogicalKeyboardKey.arrowRight): _StepSegmentIntent(1),
        },
        actions: <Type, Action<Intent>>{
          ActivateIntent: CallbackAction<ActivateIntent>(
            onInvoke: (_) {
              if (!disabled) onTap();
              return null;
            },
          ),
          _StepSegmentIntent: CallbackAction<_StepSegmentIntent>(
            onInvoke: (intent) {
              if (!disabled) onStep(intent.delta);
              return null;
            },
          ),
        },
        child: Builder(
          builder: (focusContext) => GestureDetector(
            behavior: HitTestBehavior.opaque,
            onTap: disabled
                ? null
                : () {
                    Focus.maybeOf(focusContext)?.requestFocus();
                    onTap();
                  },
            child: AnimatedContainer(
              duration: hpFadeDuration(
                context,
                const Duration(milliseconds: 220),
              ),
              constraints: BoxConstraints(minHeight: height),
              decoration: !slide && selected
                  ? tokens.raisedDecoration(borderRadius: knobRadius)
                  : null,
              alignment: Alignment.center,
              child: Opacity(
                opacity: disabled && !selected ? 0.55 : 1.0,
                child: DefaultTextStyle(
                  style: HpType.body(
                    fontSize,
                    weight: FontWeight.w700,
                    color: labelColor,
                  ),
                  child: FittedBox(fit: BoxFit.scaleDown, child: option.child),
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}

/// Section label with optional right-aligned status/count text.
class HpFieldHeader extends StatelessWidget {
  const HpFieldHeader({super.key, required this.label, this.trailing});

  final String label;
  final Widget? trailing;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return Row(
      mainAxisAlignment: MainAxisAlignment.spaceBetween,
      crossAxisAlignment: CrossAxisAlignment.baseline,
      textBaseline: TextBaseline.alphabetic,
      children: [
        Flexible(
          child: Text(
            label,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: HpType.body(14, weight: FontWeight.w700, color: tokens.mute),
          ),
        ),
        if (trailing != null) ...[
          const SizedBox(width: 8),
          Flexible(child: trailing!),
        ],
      ],
    );
  }
}

/// 7-day Monday..Sunday picker with Every day / Weekdays / Weekends presets.
class HpDaysPicker extends StatelessWidget {
  const HpDaysPicker({
    super.key,
    required this.label,
    required this.mask,
    required this.onChanged,
    required this.color,
  });

  final String label;
  final int mask;
  final ValueChanged<int> onChanged;
  final Color color;

  static const _presets = [
    (label: 'Every day', mask: 127),
    (label: 'Weekdays', mask: 0x1F),
    (label: 'Weekends', mask: 0x60),
  ];

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        HpFieldHeader(
          label: label,
          trailing: Text(
            hpDaysText(mask),
            style: HpType.body(14, weight: FontWeight.w700, color: tokens.ink),
          ),
        ),
        const SizedBox(height: 10),
        Wrap(
          spacing: 8,
          // Each chip is 48 dp tall to touch (40 dp drawn): rows already
          // sit 8 dp apart.
          runSpacing: 0,
          children: [
            for (final preset in _presets)
              () {
                final on = (mask & 127) == preset.mask;
                return HpPress(
                  pressedScale: 0.96,
                  minTap: 48,
                  semanticLabel: preset.label,
                  selected: on,
                  onTap: () => onChanged(preset.mask),
                  child: AnimatedContainer(
                    duration: hpDuration(
                      context,
                      const Duration(milliseconds: 180),
                    ),
                    constraints: const BoxConstraints(minHeight: 40),
                    padding: const EdgeInsets.symmetric(
                      horizontal: 14,
                      vertical: 6,
                    ),
                    decoration: BoxDecoration(
                      color: on ? tokens.rev : tokens.card,
                      borderRadius: BorderRadius.circular(20),
                    ),
                    child: Center(
                      widthFactor: 1,
                      child: Text(
                        preset.label,
                        style: HpType.body(
                          14,
                          weight: FontWeight.w700,
                          color: on ? tokens.revi : tokens.ink,
                        ),
                      ),
                    ),
                  ),
                );
              }(),
          ],
        ),
        const SizedBox(height: 12),
        Row(
          children: [
            for (var i = 0; i < 7; i++)
              Expanded(
                child: () {
                  final on = (mask & (1 << i)) != 0;
                  return HpPress(
                    pressedScale: 0.94,
                    minTap: 48,
                    semanticLabel: '${hpDayFull[i]}, ${on ? 'on' : 'off'}',
                    toggled: on,
                    onTap: () => onChanged(mask ^ (1 << i)),
                    child: AnimatedContainer(
                      duration: hpDuration(
                        context,
                        const Duration(milliseconds: 180),
                      ),
                      width: 44,
                      height: 44,
                      decoration: BoxDecoration(
                        color: on ? color : tokens.card,
                        shape: BoxShape.circle,
                      ),
                      alignment: Alignment.center,
                      child: Text(
                        hpDayShort[i],
                        style: HpType.body(
                          15,
                          weight: FontWeight.w700,
                          color: on ? tokens.sxk : tokens.mute,
                        ),
                      ),
                    ),
                  );
                }(),
              ),
          ],
        ),
      ],
    );
  }
}

/// 15-minute time stepper (− / clock readout / +); tapping the readout opens
/// the exact-minute picker (owner's decision, 26 Nov 2026). The readout is a
/// pill with a small pencil and the caption "Tap time for exact minute" under
/// it, so the picker can be found (the web's TimeStepper shows the same).
class HpTimeStepper extends StatelessWidget {
  const HpTimeStepper({
    super.key,
    required this.mins,
    required this.onChanged,
    this.large = true,
  });

  final int mins;
  final ValueChanged<int> onChanged;
  final bool large;

  Future<void> _pickExact(BuildContext context) async {
    final initial = TimeOfDay(hour: (mins ~/ 60) % 24, minute: mins % 60);
    final theme = Theme.of(context);
    final picked = await showTimePicker(
      context: context,
      initialTime: initial,
      builder: (context, child) => Theme(data: theme, child: child!),
    );
    if (picked != null) {
      onChanged(picked.hour * 60 + picked.minute);
    }
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final use24 = MediaQuery.alwaysUse24HourFormatOf(context);
    final c = hpClockOf(mins, use24Hour: use24);
    final readoutLabel = c.ampm.isEmpty ? c.clock : '${c.clock} ${c.ampm}';
    final btnSize = large ? 48.0 : 44.0;
    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: [
            HpPress(
              pressedScale: 0.92,
              minTap: 48,
              semanticLabel: '15 minutes earlier',
              onTap: () => onChanged((mins - 15 + 1440) % 1440),
              child: Container(
                width: btnSize,
                height: btnSize,
                decoration: tokens.raisedDecoration(shape: BoxShape.circle),
                alignment: Alignment.center,
                child: HpIcon(
                  HpIconName.minus,
                  size: 18,
                  strokeWidth: 2.2,
                  color: tokens.on2,
                ),
              ),
            ),
            Flexible(
              child: FittedBox(
                fit: BoxFit.scaleDown,
                child: HpPress(
                  key: const ValueKey('hp-time-readout'),
                  pressedScale: 0.97,
                  minTap: 48,
                  semanticLabel: '$readoutLabel, tap to set exact minute',
                  onTap: () => _pickExact(context),
                  child: Container(
                    padding: const EdgeInsets.fromLTRB(14, 6, 12, 6),
                    decoration: BoxDecoration(
                      color: tokens.isDark
                          ? tokens.raise
                          : const Color(0x8CFFFFFF),
                      borderRadius: BorderRadius.circular(18),
                      border: Border.all(
                        color: tokens.isDark
                            ? tokens.line2
                            : const Color(0x240A0A0A),
                        width: 1.5,
                      ),
                    ),
                    child: Row(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        Text.rich(
                          TextSpan(
                            text: c.clock,
                            style: HpType.display(
                              large ? 46 : 30,
                              weight: FontWeight.w600,
                              color: tokens.ink,
                              letterSpacing: large ? -1.8 : -1.0,
                              height: 1.0,
                            ),
                            children: [
                              if (c.ampm.isNotEmpty)
                                TextSpan(
                                  text: ' ${c.ampm}',
                                  style: HpType.display(
                                    large ? 20 : 15,
                                    weight: FontWeight.w600,
                                    color: tokens.ink,
                                    letterSpacing: 0,
                                  ),
                                ),
                            ],
                          ),
                        ),
                        const SizedBox(width: 8),
                        HpIcon(
                          HpIconName.pen,
                          size: large ? 16 : 14,
                          strokeWidth: 2.0,
                          color: tokens.mute,
                        ),
                      ],
                    ),
                  ),
                ),
              ),
            ),
            HpPress(
              pressedScale: 0.92,
              minTap: 48,
              semanticLabel: '15 minutes later',
              onTap: () => onChanged((mins + 15) % 1440),
              child: Container(
                width: btnSize,
                height: btnSize,
                decoration: tokens.raisedDecoration(shape: BoxShape.circle),
                alignment: Alignment.center,
                child: HpIcon(
                  HpIconName.plus,
                  size: 18,
                  strokeWidth: 2.2,
                  color: tokens.on2,
                ),
              ),
            ),
          ],
        ),
        const SizedBox(height: 8),
        Text(
          'Tap time for exact minute',
          textAlign: TextAlign.center,
          style: HpType.body(14, weight: FontWeight.w600, color: tokens.mute),
        ),
      ],
    );
  }
}

/// Nine Habits Pen colour swatches (44×44 circles, check on selected) as two
/// centred rows, 5 + 4: never a lone colour on a row of its own.
class HpColorSwatches extends StatelessWidget {
  const HpColorSwatches({
    super.key,
    required this.label,
    required this.value,
    required this.onChanged,
  });

  final String label;
  final String value;
  final ValueChanged<String> onChanged;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final norm = hpNormalizeColor(value, fallback: 'blue');
    final chosen = hpPalette.firstWhere((p) => p.key == norm);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        HpFieldHeader(
          label: label,
          trailing: Text(
            chosen.name,
            style: HpType.body(14, weight: FontWeight.w700, color: tokens.ink),
          ),
        ),
        const SizedBox(height: 10),
        for (final (r, row) in [
          hpPalette.sublist(0, 5),
          hpPalette.sublist(5),
        ].indexed) ...[
          if (r > 0) const SizedBox(height: 12),
          Row(
            key: ValueKey('hp-swatch-row-$r'),
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              for (final (i, entry) in row.indexed) ...[
                // 44 dp swatches in 48 dp touch areas: 4 dp each side, so the
                // gap stays 16 dp apart.
                if (i > 0) const SizedBox(width: 8),
                () {
                  final on = entry.key == norm;
                  final tone = entry.resolve(tokens.isDark);
                  return HpPress(
                    pressedScale: 0.94,
                    minTap: 48,
                    semanticLabel: entry.name,
                    selected: on,
                    onTap: () => onChanged(entry.key),
                    child: Container(
                      width: 44,
                      height: 44,
                      padding: on ? const EdgeInsets.all(2.5) : EdgeInsets.zero,
                      decoration: BoxDecoration(
                        shape: BoxShape.circle,
                        border: on ? Border.all(color: tone, width: 2.5) : null,
                      ),
                      child: Container(
                        decoration: BoxDecoration(
                          color: tone,
                          shape: BoxShape.circle,
                        ),
                        alignment: Alignment.center,
                        child: on
                            ? HpIcon(
                                HpIconName.check,
                                size: 18,
                                strokeWidth: 2.8,
                                color: tokens.sxk,
                              )
                            : null,
                      ),
                    ),
                  );
                }(),
              ],
            ],
          ),
        ],
      ],
    );
  }
}

/// Three animated white equaliser bars shown while a sound preview is playing.
class HpEqualizer extends StatefulWidget {
  const HpEqualizer({super.key, this.color = Colors.white});

  final Color color;

  @override
  State<HpEqualizer> createState() => _HpEqualizerState();
}

class _HpEqualizerState extends State<HpEqualizer>
    with SingleTickerProviderStateMixin {
  late final AnimationController _controller = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 600),
  );

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (hpRunAmbientLoops(context)) {
      if (!_controller.isAnimating) _controller.repeat();
    } else if (_controller.isAnimating) {
      _controller.stop();
    }
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final running = hpRunAmbientLoops(context);
    return AnimatedBuilder(
      animation: _controller,
      builder: (context, _) {
        return SizedBox(
          height: 16,
          child: Row(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.center,
            children: [
              for (var i = 0; i < 3; i++) ...[
                if (i > 0) const SizedBox(width: 2.5),
                () {
                  final phase = running
                      ? ((_controller.value + i * 0.33) % 1.0)
                      : (i == 1 ? 0.5 : 0.2);
                  final scale = 0.35 + 0.65 * math.sin(phase * math.pi);
                  return Container(
                    width: 3,
                    height: 16 * scale,
                    decoration: BoxDecoration(
                      color: widget.color,
                      borderRadius: BorderRadius.circular(2),
                    ),
                  );
                }(),
              ],
            ],
          ),
        );
      },
    );
  }
}

/// In-sheet blurred delete confirmation overlay matching web `Confirm`.
class HpConfirmOverlay extends StatelessWidget {
  const HpConfirmOverlay({
    super.key,
    required this.title,
    required this.body,
    required this.ctaLabel,
    required this.keepLabel,
    required this.onConfirm,
    required this.onCancel,
  });

  final String title;
  final String body;
  final String ctaLabel;
  final String keepLabel;
  final VoidCallback onConfirm;
  final VoidCallback onCancel;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return Positioned.fill(
      child: ClipRRect(
        borderRadius: const BorderRadius.vertical(top: Radius.circular(28)),
        child: Container(
          color: tokens.isDark
              ? const Color(0xCC000000)
              : const Color(0xDDFFFFFF),
          padding: EdgeInsets.fromLTRB(
            18,
            18,
            18,
            18 + MediaQuery.paddingOf(context).bottom,
          ),
          alignment: Alignment.bottomCenter,
          child: Container(
            width: double.infinity,
            padding: const EdgeInsets.fromLTRB(20, 22, 20, 18),
            decoration: BoxDecoration(
              color: tokens.isGlass
                  ? tokens.sheetBg
                  : (tokens.isDark ? tokens.card : Colors.white),
              borderRadius: BorderRadius.circular(28),
              border: Border.all(color: tokens.line),
              boxShadow: tokens.isDark
                  ? const []
                  : const [
                      BoxShadow(
                        color: Color(0x24000000),
                        blurRadius: 12,
                        offset: Offset(0, 4),
                      ),
                    ],
            ),
            child: SingleChildScrollView(
              child: Column(
                mainAxisSize: MainAxisSize.min,
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  Text(
                    title,
                    style: HpType.display(
                      22,
                      weight: FontWeight.w600,
                      color: tokens.ink,
                      letterSpacing: -0.4,
                    ),
                  ),
                  const SizedBox(height: 8),
                  Text(
                    body,
                    style: HpType.body(
                      15,
                      weight: FontWeight.w500,
                      color: tokens.mute,
                      height: 1.45,
                    ),
                  ),
                  const SizedBox(height: 16),
                  HpPress(
                    pressedScale: 0.97,
                    semanticLabel: ctaLabel,
                    onTap: onConfirm,
                    child: Container(
                      height: 54,
                      decoration: BoxDecoration(
                        color: tokens.isDark
                            ? const Color(0xFFDC2626)
                            : tokens.del,
                        borderRadius: BorderRadius.circular(27),
                      ),
                      alignment: Alignment.center,
                      child: Text(
                        ctaLabel,
                        style: HpType.body(
                          16,
                          weight: FontWeight.w700,
                          color: Colors.white,
                        ),
                      ),
                    ),
                  ),
                  const SizedBox(height: 8),
                  HpPress(
                    pressedScale: 0.97,
                    semanticLabel: keepLabel,
                    onTap: onCancel,
                    child: Container(
                      height: 48,
                      decoration: BoxDecoration(
                        color: tokens.srf,
                        borderRadius: BorderRadius.circular(24),
                        border: Border.all(color: tokens.hairBorder),
                      ),
                      alignment: Alignment.center,
                      child: Text(
                        keepLabel,
                        style: HpType.body(
                          16,
                          weight: FontWeight.w700,
                          color: tokens.on2,
                        ),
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

/// "Discard unsaved changes?" over an editor sheet: Keep editing / Discard
/// (the web's DiscardConfirm). A direct child of the editor's Stack.
class HpDiscardOverlay extends StatelessWidget {
  const HpDiscardOverlay({
    super.key,
    required this.kind,
    required this.onKeep,
    required this.onDiscard,
  });

  /// "habit" or "routine".
  final String kind;
  final VoidCallback onKeep;
  final VoidCallback onDiscard;

  @override
  Widget build(BuildContext context) => HpConfirmOverlay(
    key: const ValueKey('hp-discard-confirm'),
    title: 'Discard unsaved changes?',
    body: 'Your changes to this $kind haven’t been saved.',
    ctaLabel: 'Discard',
    keepLabel: 'Keep editing',
    onConfirm: onDiscard,
    onCancel: onKeep,
  );
}

/// Shared Cancel · Title · Save/Add header for Habits Pen editor sheets.
class HpEditorHeader extends StatelessWidget {
  const HpEditorHeader({
    super.key,
    required this.title,
    required this.saveLabel,
    required this.canSave,
    required this.onSave,
    required this.onCancel,
    this.busy = false,
  });

  final String title;
  final String saveLabel;
  final bool canSave;
  final VoidCallback onSave;
  final VoidCallback onCancel;
  final bool busy;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final active = canSave && !busy;
    return Container(
      padding: const EdgeInsets.fromLTRB(8, 6, 12, 10),
      decoration: BoxDecoration(
        border: Border(bottom: BorderSide(color: tokens.line)),
      ),
      child: LayoutBuilder(
        builder: (context, constraints) {
          final sideMax = math.max(72.0, constraints.maxWidth * 0.28);
          return Row(
            children: [
              ConstrainedBox(
                constraints: BoxConstraints(maxWidth: sideMax),
                child: HpPress(
                  pressedScale: 0.96,
                  minTap: 48,
                  semanticLabel: 'Cancel',
                  onTap: onCancel,
                  child: Container(
                    constraints: const BoxConstraints(minHeight: 44),
                    padding: const EdgeInsets.symmetric(horizontal: 12),
                    child: Center(
                      widthFactor: 1,
                      child: FittedBox(
                        fit: BoxFit.scaleDown,
                        child: Text(
                          'Cancel',
                          maxLines: 1,
                          style: HpType.body(
                            16,
                            weight: FontWeight.w600,
                            color: tokens.mute,
                          ),
                        ),
                      ),
                    ),
                  ),
                ),
              ),
              Expanded(
                child: Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 4),
                  child: Text(
                    title,
                    textAlign: TextAlign.center,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: HpType.display(
                      18,
                      weight: FontWeight.w600,
                      color: tokens.ink,
                    ),
                  ),
                ),
              ),
              ConstrainedBox(
                constraints: BoxConstraints(maxWidth: sideMax),
                child: HpPress(
                  pressedScale: 0.92,
                  minTap: 48,
                  semanticLabel: saveLabel,
                  enabled: active,
                  onTap: active ? onSave : null,
                  child: AnimatedContainer(
                    duration: hpFadeDuration(
                      context,
                      const Duration(milliseconds: 220),
                    ),
                    constraints: const BoxConstraints(minHeight: 42),
                    padding: const EdgeInsets.symmetric(horizontal: 18),
                    decoration: BoxDecoration(
                      color: active ? tokens.rev : tokens.line,
                      borderRadius: BorderRadius.circular(999),
                    ),
                    child: Center(
                      widthFactor: 1,
                      child: FittedBox(
                        fit: BoxFit.scaleDown,
                        child: Text(
                          saveLabel,
                          maxLines: 1,
                          style: HpType.body(
                            16,
                            weight: FontWeight.w700,
                            color: active ? tokens.revi : tokens.mute,
                          ),
                        ),
                      ),
                    ),
                  ),
                ),
              ),
            ],
          );
        },
      ),
    );
  }
}

/// Presents a themed Habits Pen rounded-top bottom sheet (`top radius 28 dp`,
/// Glass `rgba(20,20,26,.85)` + blur `24`, preserving [guardedDrag] & `PopScope`).
Future<T?> showHpBottomSheet<T>({
  required BuildContext context,
  required WidgetBuilder builder,
  bool tall = true,
  bool guardedDrag = false,
  double? maxHeightFactor,
  bool showHandle = true,
  bool freezeBackground = false,
}) {
  final tokens = context.hp;
  const radius = BorderRadius.vertical(top: Radius.circular(28));
  Widget buildSheet(BuildContext sheetContext) {
    final t = sheetContext.hp;
    final h = MediaQuery.sizeOf(sheetContext).height;
    final factor = maxHeightFactor ?? (tall ? 0.92 : 0.85);
    Widget sheet = HpFrost(
      borderRadius: radius,
      sigma: t.sheetBlurSigma,
      topHighlight: t.isGlass ? t.hairTopHighlight : null,
      shadows: t.isDark
          ? const []
          : const [
              BoxShadow(
                color: Color(0x1C000000),
                blurRadius: 10,
                offset: Offset(0, -2),
              ),
            ],
      child: Container(
        key: const ValueKey('hp-bottom-sheet'),
        constraints: BoxConstraints(maxHeight: h * factor),
        decoration: BoxDecoration(
          color: t.sheetBg,
          borderRadius: radius,
          border: t.isDark
              ? Border(
                  top: BorderSide(color: t.hairBorder, width: 1),
                  left: BorderSide(color: t.hairBorder, width: 1),
                  right: BorderSide(color: t.hairBorder, width: 1),
                )
              : null,
        ),
        child: Column(
          mainAxisSize: tall ? MainAxisSize.max : MainAxisSize.min,
          children: [
            if (showHandle) ...[
              const SizedBox(height: 10),
              Container(
                width: 40,
                height: 5,
                decoration: BoxDecoration(
                  color: t.line2,
                  borderRadius: BorderRadius.circular(3),
                ),
              ),
            ],
            if (tall)
              Expanded(child: builder(sheetContext))
            else
              Flexible(child: builder(sheetContext)),
          ],
        ),
      ),
    );
    if (guardedDrag) sheet = _HpGuardedSheetDrag(child: sheet);
    return _HpKeyboardInsetPadding(child: RepaintBoundary(child: sheet));
  }

  final animStyle = hpNoMotion(context)
      ? AnimationStyle.noAnimation
      : const AnimationStyle(
          duration: Duration(milliseconds: 340),
          reverseDuration: Duration(milliseconds: 260),
          curve: Curves.easeOutCubic,
          reverseCurve: Curves.easeOutCubic,
        );

  // Once a frozen sheet is open, the screens under it stop being rasterized on
  // every scroll frame and a lightweight cached picture shows under the scrim.
  final backdrop = freezeBackground
      ? HpScreenSnapshot.capture(
          scale: math.min(MediaQuery.devicePixelRatioOf(context), 1.5),
        )
      : null;
  if (backdrop == null) {
    return showModalBottomSheet<T>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      enableDrag: !guardedDrag,
      backgroundColor: Colors.transparent,
      barrierColor: tokens.scrim,
      sheetAnimationStyle: animStyle,
      builder: buildSheet,
    );
  }
  final navigator = Navigator.of(context);
  final localizations = MaterialLocalizations.of(context);
  return navigator.push(
    _HpFrozenSheetRoute<T>(
      backdrop: backdrop,
      builder: buildSheet,
      capturedThemes: InheritedTheme.capture(
        from: context,
        to: navigator.context,
      ),
      isScrollControlled: true,
      useSafeArea: true,
      enableDrag: !guardedDrag,
      backgroundColor: Colors.transparent,
      modalBarrierColor: tokens.scrim,
      barrierLabel: localizations.scrimLabel,
      barrierOnTapHint: localizations.scrimOnTapHint(
        localizations.bottomSheetLabel,
      ),
      sheetAnimationStyle: animStyle,
    ),
  );
}

/// A bottom sheet route that, once fully open, marks itself opaque so routes
/// underneath stop being rasterized on every scroll frame while showing
/// [backdrop] behind the scrim. While opening or closing, the live routes show.
class _HpFrozenSheetRoute<T> extends ModalBottomSheetRoute<T> {
  _HpFrozenSheetRoute({
    required this.backdrop,
    required super.builder,
    required super.isScrollControlled,
    super.capturedThemes,
    super.useSafeArea,
    super.enableDrag,
    super.backgroundColor,
    super.modalBarrierColor,
    super.barrierLabel,
    super.barrierOnTapHint,
    super.sheetAnimationStyle,
  });

  final ui.Image backdrop;

  @override
  bool get opaque => true;

  @override
  Widget buildModalBarrier() {
    final barrier = super.buildModalBarrier();
    return Stack(
      fit: StackFit.expand,
      children: [
        IgnorePointer(
          child: AnimatedBuilder(
            animation: animation!,
            builder: (context, _) => animation!.isCompleted
                ? RawImage(
                    key: const ValueKey('hp-frozen-backdrop'),
                    image: backdrop,
                    fit: BoxFit.fill,
                    filterQuality: FilterQuality.low,
                  )
                : const SizedBox.shrink(),
          ),
        ),
        barrier,
      ],
    );
  }

  @override
  void dispose() {
    backdrop.dispose();
    super.dispose();
  }
}

/// Isolates `MediaQuery.viewInsetsOf(context).bottom` to a leaf padding widget
/// so opening or closing the Android keyboard shifts the cached sheet smoothly
/// at 60 fps without rebuilding the sheet's contents on every IME frame.
class _HpKeyboardInsetPadding extends StatelessWidget {
  const _HpKeyboardInsetPadding({required this.child});

  final Widget child;

  @override
  Widget build(BuildContext context) {
    final bottom = MediaQuery.viewInsetsOf(context).bottom;
    return Padding(
      padding: EdgeInsets.only(bottom: bottom),
      child: child,
    );
  }
}

/// The swipe-down of a [showHpBottomSheet] with `guardedDrag`: the sheet
/// follows the finger; let go far or fast enough and it asks to close
/// (`maybePop`); if the editor says no, it springs back.
class _HpGuardedSheetDrag extends StatefulWidget {
  const _HpGuardedSheetDrag({required this.child});

  final Widget child;

  @override
  State<_HpGuardedSheetDrag> createState() => _HpGuardedSheetDragState();
}

class _HpGuardedSheetDragState extends State<_HpGuardedSheetDrag> {
  double _dy = 0;
  bool _dragging = false;

  Future<void> _end(double velocity) async {
    final route = ModalRoute.of(context);
    if (_dy > 120 || velocity > 700) {
      setState(() => _dragging = false);
      await Navigator.of(context).maybePop();
      // Still showing: the editor kept it open (unsaved changes).
      if (mounted && (route?.isCurrent ?? false)) setState(() => _dy = 0);
    } else {
      setState(() {
        _dragging = false;
        _dy = 0;
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      onVerticalDragStart: (_) => setState(() => _dragging = true),
      onVerticalDragUpdate: (d) =>
          setState(() => _dy = math.max(0, _dy + (d.primaryDelta ?? 0))),
      onVerticalDragEnd: (d) => _end(d.primaryVelocity ?? 0),
      onVerticalDragCancel: () => setState(() {
        _dragging = false;
        _dy = 0;
      }),
      child: AnimatedContainer(
        duration: _dragging
            ? Duration.zero
            : hpDuration(context, const Duration(milliseconds: 240)),
        curve: HpCurves.easeOut,
        transform: Matrix4.translationValues(0, _dy, 0),
        child: widget.child,
      ),
    );
  }
}

/// A Habits Pen editor text box with a soft/hard cap counted in code points
/// (`hpClampEditorValue`): an emoji is never cut in half, and a clamp keeps
/// the cursor where the person was typing instead of jumping to the end.
class HpNameInput extends StatefulWidget {
  const HpNameInput({
    super.key,
    required this.controller,
    required this.hint,
    required this.softMax,
    required this.hardMax,
    required this.onChanged,
    this.small = false,
  });

  final TextEditingController controller;
  final String hint;
  final int softMax;
  final int hardMax;
  final VoidCallback onChanged;

  /// A one-line body-size box (Description) instead of the large title box.
  final bool small;

  @override
  State<HpNameInput> createState() => _HpNameInputState();
}

class _HpNameInputState extends State<HpNameInput> {
  // Read now, not lazily: a lazy read would first happen inside onChanged,
  // after the box already holds the new text, so the very first keystroke
  // past the cap got through.
  late String _prev;

  @override
  void initState() {
    super.initState();
    _prev = widget.controller.text;
  }

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final style = widget.small
        ? HpType.body(16, weight: FontWeight.w600, color: tokens.ink)
        : HpType.display(
            22,
            weight: FontWeight.w600,
            color: tokens.ink,
            letterSpacing: -0.4,
          );
    return TextField(
      controller: widget.controller,
      textCapitalization: TextCapitalization.sentences,
      maxLines: 1,
      style: style,
      decoration: InputDecoration(
        hintText: widget.hint,
        hintStyle: widget.small
            ? HpType.body(
                16,
                weight: FontWeight.w500,
                color: tokens.placeholder,
              )
            : HpType.display(
                22,
                weight: FontWeight.w500,
                color: tokens.placeholder,
                letterSpacing: -0.4,
              ),
        filled: true,
        fillColor: tokens.card,
        contentPadding: const EdgeInsets.symmetric(
          horizontal: 16,
          vertical: 14,
        ),
        border: OutlineInputBorder(
          borderRadius: BorderRadius.circular(18),
          borderSide: BorderSide.none,
        ),
        focusedBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(18),
          borderSide: BorderSide(color: tokens.acc, width: 2.0),
        ),
      ),
      onChanged: (_) {
        final current = widget.controller.value;
        final clamped = hpClampEditorValue(
          current,
          _prev,
          widget.softMax,
          widget.hardMax,
        );
        if (clamped != current) widget.controller.value = clamped;
        _prev = clamped.text;
        widget.onChanged();
      },
    );
  }
}

/// Importance as a word ("Low", "Med", "High") on a habit row, not
/// signal bars that read like Wi-Fi (the web's ImportancePill). The row's own
/// label already says "… importance", so this stays out of TalkBack.
class HpImportancePill extends StatelessWidget {
  const HpImportancePill({super.key, required this.weight});

  final int weight;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    final w = weight.clamp(1, 3);
    return ExcludeSemantics(
      child: Container(
        key: ValueKey('hp-importance-$w'),
        constraints: const BoxConstraints(minHeight: 28),
        padding: const EdgeInsets.symmetric(horizontal: 9, vertical: 2),
        alignment: Alignment.center,
        decoration: BoxDecoration(
          color: tokens.raise,
          borderRadius: BorderRadius.circular(14),
          border: Border.all(color: tokens.hairBorder),
        ),
        child: Text(
          const ['Low', 'Med', 'High'][w - 1],
          style: HpType.body(14, weight: FontWeight.w700, color: tokens.on2),
        ),
      ),
    );
  }
}
