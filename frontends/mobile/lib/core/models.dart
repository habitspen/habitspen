/// The records the app stores and syncs. Field names in JSON match the server.
library;

import 'dart:math';

enum HabitKind {
  /// Done or not done.
  check,

  /// A value from 0 to 100 entered by the user.
  percent,

  /// Something to stay away from: 100 = stayed clean, 0 = slipped.
  avoid;

  static HabitKind parse(String name) => HabitKind.values.firstWhere(
    (k) => k.name == name,
    orElse: () => HabitKind.check,
  );
}

/// From [start] onwards the habit is due on [weekdays] (bit 0 = Monday).
class Segment {
  const Segment(this.start, this.weekdays);

  final String start;
  final int weekdays;

  Map<String, dynamic> toJson() => {'start': start, 'weekdays': weekdays};

  static Segment fromJson(Map<String, dynamic> json) =>
      Segment(json['start'] as String, json['weekdays'] as int);
}

const defaultRoutineWeekdays = 127;
const defaultRoutineSound = 'chime';
const defaultRoutineVibration = 'pulse';
const defaultRoutineIcon = '';

/// Routine icons accepted by the server (`backend/app/models.py` ROUTINE_ICONS,
/// migration 0023, `shared/habit-icons.json`). Empty string `''` auto-picks
/// from `start_time`.
const routineIconIds = <String>[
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
];

const routineSoundIds = <String>[
  'sunrise',
  'chime',
  'soft_bell',
  'marimba',
  'silent',
];

const routineVibrationIds = <String>[
  'none',
  'heartbeat',
  'pulse',
  'long_wave',
  'rapid',
];

int normalizeRoutineWeekdays(int? value) =>
    value != null && value >= 0 && value <= 127
    ? value
    : defaultRoutineWeekdays;

String normalizeRoutineSound(String? value) =>
    value != null && routineSoundIds.contains(value)
    ? value
    : defaultRoutineSound;

String normalizeRoutineVibration(String? value) =>
    value != null && routineVibrationIds.contains(value)
    ? value
    : defaultRoutineVibration;

String normalizeRoutineIcon(String? value) =>
    value != null && routineIconIds.contains(value)
    ? value
    : defaultRoutineIcon;

/// Auto-picks a routine icon from 24-hour `"HH:MM"` [startTime] when no
/// explicit icon is saved (matches web `autoRoutineIcon` in `hp-days.ts`).
String autoRoutineIcon(String? startTime) {
  if (startTime == null || startTime.length != 5 || startTime[2] != ':') {
    return 'clock';
  }
  final h = int.tryParse(startTime.substring(0, 2));
  final m = int.tryParse(startTime.substring(3, 5));
  if (h == null || m == null || h < 0 || h > 23 || m < 0 || m > 59) {
    return 'clock';
  }
  final mins = h * 60 + m;
  if (mins < 5 * 60 || mins >= 18 * 60) return 'moon';
  if (mins < 12 * 60) return 'sunrise';
  return 'sun';
}

/// Returns the explicit [icon] if valid, otherwise [autoRoutineIcon(startTime)].
String resolveRoutineIcon(String? icon, String? startTime) =>
    icon != null && routineIconIds.contains(icon)
    ? icon
    : autoRoutineIcon(startTime);

/// A collection of habits (the server's "category"): a part of the day such
/// as Fajr or Morning, or a topic such as Health.
class HabitCategory {
  const HabitCategory({
    required this.id,
    required this.name,
    this.color = 'gray',
    this.position = 0,
    this.startTime,
    this.endTime,
    this.icon = defaultRoutineIcon,
    this.weekdays = defaultRoutineWeekdays,
    this.sound = defaultRoutineSound,
    this.vibration = defaultRoutineVibration,
    this.updatedAt = 0,
    this.deleted = false,
  });

  final String id;
  final String name;

  /// A habit colour's name, or 'gray' (the default): the accent.
  final String color;
  final int position;

  /// When it starts in the day, "HH:MM" in local time, or null: Today's
  /// timeline puts collections in this order (from 1.6.0).
  final String? startTime;

  /// Optional end time, "HH:MM" in local time, or null (from 3.1.0 / migration
  /// 0020). Cleared automatically whenever [startTime] is null.
  final String? endTime;

  /// Optional icon from [routineIconIds], or `''` for auto-pick by [startTime]
  /// (from 3.1.0 / migration 0020).
  final String icon;

  /// Bitmask of weekdays the routine rings (bit 0 = Mon .. bit 6 = Sun;
  /// 127 = every day, 0 = muted) (from 2.0.0).
  final int weekdays;

  /// One of [routineSoundIds] (from 2.0.0).
  final String sound;

  /// One of [routineVibrationIds] (from 2.0.0).
  final String vibration;
  final int updatedAt;
  final bool deleted;

  /// Pass [clearStartTime] to set start (and end) time to null, or
  /// [clearEndTime] to clear only [endTime].
  HabitCategory copyWith({
    String? name,
    String? color,
    int? position,
    String? startTime,
    bool clearStartTime = false,
    String? endTime,
    bool clearEndTime = false,
    String? icon,
    int? weekdays,
    String? sound,
    String? vibration,
    int? updatedAt,
    bool? deleted,
  }) {
    final nextStart = clearStartTime ? null : startTime ?? this.startTime;
    final nextEnd = nextStart == null || clearEndTime
        ? null
        : endTime ?? this.endTime;
    return HabitCategory(
      id: id,
      name: name ?? this.name,
      color: color ?? this.color,
      position: position ?? this.position,
      startTime: nextStart,
      endTime: nextEnd,
      icon: icon != null ? normalizeRoutineIcon(icon) : this.icon,
      weekdays: weekdays != null
          ? normalizeRoutineWeekdays(weekdays)
          : this.weekdays,
      sound: sound != null ? normalizeRoutineSound(sound) : this.sound,
      vibration: vibration != null
          ? normalizeRoutineVibration(vibration)
          : this.vibration,
      updatedAt: updatedAt ?? this.updatedAt,
      deleted: deleted ?? this.deleted,
    );
  }

  /// What a deletion keeps: the id and the time, nothing else (the server
  /// blanks deletions the same way, backend/app/services/store.py).
  HabitCategory deletion(int at) => HabitCategory(
    id: id,
    name: '',
    startTime: null,
    endTime: null,
    icon: '',
    updatedAt: at,
    deleted: true,
  );

  Map<String, dynamic> toJson() => {
    'id': id,
    'name': name,
    'color': color,
    'position': position,
    'start_time': startTime,
    'end_time': startTime == null ? null : endTime,
    'icon': normalizeRoutineIcon(icon),
    'weekdays': normalizeRoutineWeekdays(weekdays),
    'sound': normalizeRoutineSound(sound),
    'vibration': normalizeRoutineVibration(vibration),
    'updated_at': updatedAt,
    'deleted': deleted,
  };

  static HabitCategory fromJson(Map<String, dynamic> json) {
    final start = json['start_time'] as String?;
    return HabitCategory(
      id: json['id'] as String,
      name: json['name'] as String,
      color: json['color'] as String? ?? 'gray',
      position: json['position'] as int? ?? 0,
      // Servers before migration 0009 don't send start_time; before 0013 don't
      // send weekdays/sound/vibration; before 0020 don't send end_time/icon.
      startTime: start,
      endTime: start == null ? null : json['end_time'] as String?,
      icon: normalizeRoutineIcon(json['icon'] as String?),
      weekdays: normalizeRoutineWeekdays(json['weekdays'] as int?),
      sound: normalizeRoutineSound(json['sound'] as String?),
      vibration: normalizeRoutineVibration(json['vibration'] as String?),
      updatedAt: json['updated_at'] as int,
      deleted: json['deleted'] as bool? ?? false,
    );
  }
}

/// Deduplicates [ids] while preserving order, falling back to `[categoryId]`
/// when [ids] is empty. Mirrors `habitCategoryIds` on the web and server.
List<String> normalizeCategoryIds(List<String>? ids, String? categoryId) {
  final out = <String>[];
  if (ids != null) {
    for (final id in ids) {
      if (id.isNotEmpty && !out.contains(id)) out.add(id);
    }
  }
  if (out.isEmpty && categoryId != null && categoryId.isNotEmpty) {
    out.add(categoryId);
  }
  return out;
}

String normalizeTileSize(String? value) => value == 'wide' ? 'wide' : 'compact';

/// The longest group name a person can type (G16). Sync takes up to 60
/// characters, so a name typed elsewhere is never refused.
const maxGroupNameLength = 40;

/// Today's part for done habits: no group may take its name (G16).
const reservedGroupName = 'Completed';

/// A named, collapsible part of the habit list on Tiles and Today (G5). A
/// habit is in one group or none ([Habit.groupId]); unlike a routine it has
/// no time, icon, colour or reminder.
class HabitGroup {
  const HabitGroup({
    required this.id,
    required this.name,
    this.position = 0,
    this.updatedAt = 0,
    this.deleted = false,
  });

  final String id;
  final String name;
  final int position;
  final int updatedAt;
  final bool deleted;

  HabitGroup copyWith({
    String? name,
    int? position,
    int? updatedAt,
    bool? deleted,
  }) => HabitGroup(
    id: id,
    name: name ?? this.name,
    position: position ?? this.position,
    updatedAt: updatedAt ?? this.updatedAt,
    deleted: deleted ?? this.deleted,
  );

  /// What a deletion keeps: the id and the time, nothing else (as the server
  /// blanks deletions, backend/app/services/store.py).
  HabitGroup deletion(int at) =>
      HabitGroup(id: id, name: '', updatedAt: at, deleted: true);

  Map<String, dynamic> toJson() => {
    'id': id,
    'name': name,
    'position': position,
    'updated_at': updatedAt,
    'deleted': deleted,
  };

  static HabitGroup fromJson(Map<String, dynamic> json) => HabitGroup(
    id: json['id'] as String,
    name: json['name'] as String? ?? '',
    position: json['position'] as int? ?? 0,
    updatedAt: json['updated_at'] as int? ?? 0,
    deleted: json['deleted'] as bool? ?? false,
  );
}

class Habit {
  const Habit({
    required this.id,
    required this.name,
    required this.kind,
    required this.schedule,
    required this.startDate,
    this.categoryId,
    this.categoryIds = const [],
    this.groupId,
    this.description = '',
    this.weight = 2,
    this.reminderTime,
    this.color = 'blue',
    this.icon = '',
    this.tileSize = 'compact',
    this.position = 0,
    this.archivedOn,
    this.updatedAt = 0,
    this.deleted = false,
  });

  final String id;
  final String? categoryId;

  /// Ordered, deduplicated routine ids this habit belongs to (from 1.9.0).
  /// [categoryId] mirrors the first entry (or null when empty).
  final List<String> categoryIds;

  /// The habit's group, or null (from 4.1.0, migration 0024). A group that
  /// no longer exists reads as none.
  final String? groupId;
  final String name;
  final String description;
  final HabitKind kind;

  /// Importance for the daily score: 1 low, 2 medium, 3 high.
  final int weight;

  /// Oldest first. A segment is added whenever the weekdays change, so
  /// earlier days keep the schedule they had.
  final List<Segment> schedule;

  /// "HH:MM" in the phone's local time, or null for no reminder.
  final String? reminderTime;
  final String color;

  /// Optional icon name from the Habits Pen 14-icon set, or '' for automatic.
  final String icon;

  /// Today grid tile width: 'compact' (1 column) or 'wide' (2 columns).
  final String tileSize;
  final int position;
  final String startDate;

  /// First day the habit is no longer due. History before it is kept.
  final String? archivedOn;
  final int updatedAt;
  final bool deleted;

  bool get archived => archivedOn != null;

  /// Effective ordered routine list (falls back to `[categoryId]` if needed).
  List<String> get effectiveCategoryIds =>
      normalizeCategoryIds(categoryIds, categoryId);

  /// The weekdays the habit is due on right now.
  int get currentWeekdays => schedule.isEmpty ? 127 : schedule.last.weekdays;

  /// Applies a single-routine picker change (the old editor until prompt 6)
  /// without wiping extra routines assigned on the web:
  /// - unchanged [nextCategoryId] keeps all routines;
  /// - changing it replaces only the front routine while keeping extras;
  /// - clearing it removes only the front routine and shifts the next one up.
  Habit withPrimaryCategory(String? nextCategoryId) {
    final currentIds = effectiveCategoryIds;
    final currentFirst = currentIds.isEmpty ? null : currentIds.first;
    if (nextCategoryId == currentFirst) return this;
    final rest = currentIds.length > 1
        ? currentIds.sublist(1)
        : const <String>[];
    final nextIds = <String>[
      if (nextCategoryId != null && nextCategoryId.isNotEmpty) nextCategoryId,
      for (final id in rest)
        if (id != nextCategoryId) id,
    ];
    return copyWith(categoryIds: nextIds);
  }

  /// Pass [clearCategory], [clearGroup], [clearReminder] or [clearArchived]
  /// to set those to null.
  Habit copyWith({
    String? categoryId,
    bool clearCategory = false,
    List<String>? categoryIds,
    String? groupId,
    bool clearGroup = false,
    String? name,
    String? description,
    int? weight,
    List<Segment>? schedule,
    String? reminderTime,
    bool clearReminder = false,
    String? color,
    String? icon,
    String? tileSize,
    int? position,
    String? startDate,
    String? archivedOn,
    bool clearArchived = false,
    int? updatedAt,
    bool? deleted,
  }) {
    final List<String> resolvedIds;
    final String? resolvedCategoryId;
    if (categoryIds != null) {
      resolvedIds = normalizeCategoryIds(categoryIds, null);
      resolvedCategoryId = resolvedIds.isEmpty ? null : resolvedIds.first;
    } else if (clearCategory) {
      resolvedIds = const [];
      resolvedCategoryId = null;
    } else if (categoryId != null) {
      final rest = effectiveCategoryIds.where(
        (id) => id != this.categoryId && id != categoryId,
      );
      resolvedIds = [categoryId, ...rest];
      resolvedCategoryId = categoryId;
    } else {
      resolvedIds = effectiveCategoryIds;
      resolvedCategoryId = resolvedIds.isEmpty ? null : resolvedIds.first;
    }
    return Habit(
      id: id,
      kind: kind,
      categoryId: resolvedCategoryId,
      categoryIds: resolvedIds,
      groupId: clearGroup ? null : groupId ?? this.groupId,
      name: name ?? this.name,
      description: description ?? this.description,
      weight: weight ?? this.weight,
      schedule: schedule ?? this.schedule,
      reminderTime: clearReminder ? null : reminderTime ?? this.reminderTime,
      color: color ?? this.color,
      icon: icon ?? this.icon,
      tileSize: tileSize != null ? normalizeTileSize(tileSize) : this.tileSize,
      position: position ?? this.position,
      startDate: startDate ?? this.startDate,
      archivedOn: clearArchived ? null : archivedOn ?? this.archivedOn,
      updatedAt: updatedAt ?? this.updatedAt,
      deleted: deleted ?? this.deleted,
    );
  }

  /// What a deletion keeps: the id, the kind and the start, nothing else.
  Habit deletion(int at) => Habit(
    id: id,
    name: '',
    kind: kind,
    schedule: [Segment(startDate, 127)],
    startDate: startDate,
    updatedAt: at,
    deleted: true,
  );

  Map<String, dynamic> toJson() {
    final ids = effectiveCategoryIds;
    return {
      'id': id,
      'category_id': ids.isEmpty ? null : ids.first,
      'category_ids': ids,
      'group_id': deleted ? null : groupId,
      'name': name,
      'description': description,
      'kind': kind.name,
      'weight': weight,
      'schedule': [for (final s in schedule) s.toJson()],
      'reminder_time': reminderTime,
      'color': color,
      'icon': icon,
      'tile_size': normalizeTileSize(tileSize),
      'position': position,
      'start_date': startDate,
      'archived_on': archivedOn,
      'updated_at': updatedAt,
      'deleted': deleted,
    };
  }

  static Habit fromJson(Map<String, dynamic> json) {
    final rawIds = (json['category_ids'] as List?)
        ?.whereType<String>()
        .toList();
    final ids = normalizeCategoryIds(rawIds, json['category_id'] as String?);
    return Habit(
      id: json['id'] as String,
      categoryId: ids.isEmpty ? null : ids.first,
      categoryIds: ids,
      // Servers before migration 0024 don't send it.
      groupId: json['group_id'] as String?,
      name: json['name'] as String,
      description: json['description'] as String? ?? '',
      kind: HabitKind.parse(json['kind'] as String),
      weight: json['weight'] as int? ?? 2,
      schedule: [
        for (final s in json['schedule'] as List)
          Segment.fromJson(s as Map<String, dynamic>),
      ],
      reminderTime: json['reminder_time'] as String?,
      color: json['color'] as String? ?? 'blue',
      icon: json['icon'] as String? ?? '',
      tileSize: normalizeTileSize(json['tile_size'] as String?),
      position: json['position'] as int? ?? 0,
      startDate: json['start_date'] as String,
      archivedOn: json['archived_on'] as String?,
      updatedAt: json['updated_at'] as int,
      deleted: json['deleted'] as bool? ?? false,
    );
  }
}

/// What was logged for one habit on one day.
class Entry {
  const Entry({
    required this.habitId,
    required this.day,
    required this.value,
    this.note = '',
    this.updatedAt = 0,
    this.deleted = false,
  });

  final String habitId;
  final String day;
  final int value;
  final String note;
  final int updatedAt;
  final bool deleted;

  /// What a deletion keeps: the habit and the day, nothing else.
  Entry deletion(int at) =>
      Entry(habitId: habitId, day: day, value: 0, updatedAt: at, deleted: true);

  Map<String, dynamic> toJson() => {
    'habit_id': habitId,
    'day': day,
    'value': value,
    'note': note,
    'updated_at': updatedAt,
    'deleted': deleted,
  };

  static Entry fromJson(Map<String, dynamic> json) => Entry(
    habitId: json['habit_id'] as String,
    day: json['day'] as String,
    value: json['value'] as int,
    note: json['note'] as String? ?? '',
    updatedAt: json['updated_at'] as int,
    deleted: json['deleted'] as bool? ?? false,
  );
}

class DayNote {
  const DayNote({
    required this.day,
    required this.note,
    this.updatedAt = 0,
    this.deleted = false,
  });

  final String day;
  final String note;
  final int updatedAt;
  final bool deleted;

  Map<String, dynamic> toJson() => {
    'day': day,
    'note': note,
    'updated_at': updatedAt,
    'deleted': deleted,
  };

  static DayNote fromJson(Map<String, dynamic> json) => DayNote(
    day: json['day'] as String,
    note: json['note'] as String? ?? '',
    updatedAt: json['updated_at'] as int,
    deleted: json['deleted'] as bool? ?? false,
  );
}

enum JournalMood {
  great,
  good,
  okay,
  low,
  rough;

  String get label => switch (this) {
    JournalMood.great => 'Great',
    JournalMood.good => 'Good',
    JournalMood.okay => 'Okay',
    JournalMood.low => 'Low',
    JournalMood.rough => 'Rough',
  };

  static JournalMood? parse(String? name) {
    if (name == null || name.isEmpty) return null;
    for (final value in JournalMood.values) {
      if (value.name == name) return value;
    }
    return null;
  }
}

final journalTagPattern = RegExp(r'^[a-z0-9][a-z0-9_-]{0,29}$');
final _inlineTagPattern = RegExp(
  r'(?<![A-Za-z0-9_/])#([A-Za-z0-9][A-Za-z0-9_-]{0,29})(?![A-Za-z0-9_-])',
);
const maxJournalTags = 10;

/// Normalizes tags to lowercase without leading `#`, matching the server's
/// `^[a-z0-9][a-z0-9_-]{0,29}$` rule, deduplicated in input order, max 10.
List<String> normalizeJournalTags(Iterable<String> raw) {
  final out = <String>[];
  for (final item in raw) {
    var tag = item.trim().toLowerCase();
    while (tag.startsWith('#')) {
      tag = tag.substring(1);
    }
    if (!journalTagPattern.hasMatch(tag)) continue;
    if (!out.contains(tag)) out.add(tag);
    if (out.length >= maxJournalTags) break;
  }
  return List<String>.unmodifiable(out);
}

/// Extracts inline `#tags` from [body] matching backend `extract_inline_tags`
/// (`backend/app/schemas.py`): lowercased, deduplicated in order, capped at 10.
List<String> extractInlineTags(String body) {
  final out = <String>[];
  for (final match in _inlineTagPattern.allMatches(body)) {
    final tag = match.group(1)!.toLowerCase();
    if (!out.contains(tag)) out.add(tag);
    if (out.length >= maxJournalTags) break;
  }
  return List<String>.unmodifiable(out);
}

class Journal {
  const Journal({
    required this.id,
    required this.name,
    this.color = 'orange',
    this.isMain = false,
    this.position = 0,
    this.updatedAt = 0,
    this.deleted = false,
  });

  final String id;
  final String name;
  final String color;
  final bool isMain;
  final int position;
  final int updatedAt;
  final bool deleted;

  Journal copyWith({
    String? name,
    String? color,
    bool? isMain,
    int? position,
    int? updatedAt,
    bool? deleted,
  }) => Journal(
    id: id,
    name: name ?? this.name,
    color: color ?? this.color,
    isMain: isMain ?? this.isMain,
    position: position ?? this.position,
    updatedAt: updatedAt ?? this.updatedAt,
    deleted: deleted ?? this.deleted,
  );

  Journal deletion(int at) => Journal(
    id: id,
    name: '',
    color: 'orange',
    isMain: false,
    position: 0,
    updatedAt: at,
    deleted: true,
  );

  Map<String, dynamic> toJson() => {
    'id': id,
    'name': name,
    'color': color,
    'is_main': isMain,
    'position': position,
    'updated_at': updatedAt,
    'deleted': deleted,
  };

  static Journal fromJson(Map<String, dynamic> json) => Journal(
    id: json['id'] as String,
    name: json['name'] as String? ?? '',
    color: json['color'] as String? ?? 'orange',
    isMain: json['is_main'] as bool? ?? false,
    position: json['position'] as int? ?? 0,
    updatedAt: json['updated_at'] as int? ?? 0,
    deleted: json['deleted'] as bool? ?? false,
  );
}

class JournalEntry {
  const JournalEntry({
    required this.id,
    required this.day,
    required this.entryAt,
    required this.body,
    this.title = '',
    this.journalId,
    this.mood,
    this.tags = const [],
    this.habitId,
    this.categoryId,
    this.promptText = '',
    this.sourceLabel = '',
    this.updatedAt = 0,
    this.deleted = false,
  });

  final String id;
  final String day;
  final int entryAt;
  final String title;
  final String body;
  final String? journalId;
  final JournalMood? mood;
  final List<String> tags;
  final String? habitId;
  final String? categoryId;
  final String promptText;
  final String sourceLabel;
  final int updatedAt;
  final bool deleted;

  JournalEntry copyWith({
    String? day,
    int? entryAt,
    String? title,
    String? body,
    String? journalId,
    bool clearJournal = false,
    JournalMood? mood,
    bool clearMood = false,
    List<String>? tags,
    String? habitId,
    bool clearHabit = false,
    String? categoryId,
    bool clearCategory = false,
    String? promptText,
    String? sourceLabel,
    int? updatedAt,
    bool? deleted,
  }) => JournalEntry(
    id: id,
    day: day ?? this.day,
    entryAt: entryAt ?? this.entryAt,
    title: title ?? this.title,
    body: body ?? this.body,
    journalId: clearJournal ? null : journalId ?? this.journalId,
    mood: clearMood ? null : mood ?? this.mood,
    tags: tags != null ? normalizeJournalTags(tags) : this.tags,
    habitId: clearHabit ? null : habitId ?? this.habitId,
    categoryId: clearCategory ? null : categoryId ?? this.categoryId,
    promptText: promptText ?? this.promptText,
    sourceLabel: sourceLabel ?? this.sourceLabel,
    updatedAt: updatedAt ?? this.updatedAt,
    deleted: deleted ?? this.deleted,
  );

  /// What a deletion keeps: the id, day, timestamp, and nothing else.
  JournalEntry deletion(int at) => JournalEntry(
    id: id,
    day: day,
    entryAt: entryAt,
    title: '',
    body: '',
    updatedAt: at,
    deleted: true,
  );

  Map<String, dynamic> toJson() => {
    'id': id,
    'day': day,
    'entry_at': entryAt,
    'title': title,
    'body': body,
    'journal_id': journalId,
    'mood': mood?.name,
    'tags': tags,
    'habit_id': habitId,
    'category_id': categoryId,
    'prompt_text': promptText,
    'source_label': sourceLabel,
    'updated_at': updatedAt,
    'deleted': deleted,
  };

  static JournalEntry fromJson(Map<String, dynamic> json) => JournalEntry(
    id: json['id'] as String,
    day: json['day'] as String,
    entryAt: json['entry_at'] as int? ?? 0,
    title: json['title'] as String? ?? '',
    body: json['body'] as String? ?? '',
    journalId: json['journal_id'] as String?,
    mood: JournalMood.parse(json['mood'] as String?),
    tags: normalizeJournalTags(
      (json['tags'] as List?)?.whereType<String>() ?? const [],
    ),
    habitId: json['habit_id'] as String?,
    categoryId: json['category_id'] as String?,
    promptText: json['prompt_text'] as String? ?? '',
    sourceLabel: json['source_label'] as String? ?? '',
    updatedAt: json['updated_at'] as int,
    deleted: json['deleted'] as bool? ?? false,
  );
}

class JournalPrompt {
  const JournalPrompt({
    required this.id,
    required this.text,
    this.position = 0,
    this.updatedAt = 0,
    this.deleted = false,
  });

  final String id;
  final String text;
  final int position;
  final int updatedAt;
  final bool deleted;

  JournalPrompt copyWith({
    String? text,
    int? position,
    int? updatedAt,
    bool? deleted,
  }) => JournalPrompt(
    id: id,
    text: text ?? this.text,
    position: position ?? this.position,
    updatedAt: updatedAt ?? this.updatedAt,
    deleted: deleted ?? this.deleted,
  );

  JournalPrompt deletion(int at) => JournalPrompt(
    id: id,
    text: '',
    position: 0,
    updatedAt: at,
    deleted: true,
  );

  Map<String, dynamic> toJson() => {
    'id': id,
    'text': text,
    'position': position,
    'updated_at': updatedAt,
    'deleted': deleted,
  };

  static JournalPrompt fromJson(Map<String, dynamic> json) => JournalPrompt(
    id: json['id'] as String,
    text: json['text'] as String? ?? '',
    position: json['position'] as int? ?? 0,
    updatedAt: json['updated_at'] as int,
    deleted: json['deleted'] as bool? ?? false,
  );
}

class MoodBucket {
  const MoodBucket({
    required this.mood,
    required this.entryCount,
    required this.daysCount,
    this.averageScore,
  });

  final JournalMood mood;
  final int entryCount;
  final int daysCount;
  final double? averageScore;
}

class MoodStats {
  const MoodStats({
    required this.days,
    required this.totalEntries,
    required this.moodCounts,
    required this.byMood,
  });

  final int days;
  final int totalEntries;
  final Map<JournalMood, int> moodCounts;
  final List<MoodBucket> byMood;
}

final _random = Random.secure();

/// A random (version 4) UUID, used as the id of records created on the phone.
String newId() {
  final bytes = List<int>.generate(16, (_) => _random.nextInt(256));
  bytes[6] = (bytes[6] & 0x0f) | 0x40;
  bytes[8] = (bytes[8] & 0x3f) | 0x80;
  final hex = bytes.map((b) => b.toRadixString(16).padLeft(2, '0')).join();
  return '${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-'
      '${hex.substring(16, 20)}-${hex.substring(20)}';
}
