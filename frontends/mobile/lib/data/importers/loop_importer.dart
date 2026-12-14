/// Loop Habit Tracker CSV & ZIP importer.
library;

import '../../core/dates.dart';
import '../../core/models.dart';
import '../backup.dart';
import 'csv_importer.dart';

final _isoDay = RegExp(r'^\d{4}-\d{2}-\d{2}$');

(String label, BackupContents contents, List<String> warnings) parseLoopCsv(
  String checkmarksText, [
  String? habitsMetaText,
]) {
  final checkRows = parseCsvRows(checkmarksText);
  if (checkRows.length < 2) {
    throw const BackupRefused('Loop Checkmarks.csv has no rows.');
  }
  final headers = [for (final h in checkRows[0]) h.trim()];
  if (headers.isEmpty || headers[0].toLowerCase() != 'date') {
    throw const BackupRefused(
      'This does not look like a Loop Checkmarks.csv file.',
    );
  }

  final metaByName = <String, ({String description, HabitKind kind})>{};
  if (habitsMetaText != null) {
    final metaRows = parseCsvRows(habitsMetaText);
    if (metaRows.length >= 2) {
      final mh = [for (final h in metaRows[0]) h.trim().toLowerCase()];
      final iName = mh.indexOf('name');
      final iQuestion = mh.indexOf('question');
      final iDesc = mh.indexOf('description');
      final iType = mh.indexOf('type');
      for (var r = 1; r < metaRows.length; r++) {
        final line = metaRows[r];
        if (iName < 0 || iName >= line.length) continue;
        final name = line[iName].trim();
        if (name.isEmpty) continue;
        final desc =
            (iDesc >= 0 && iDesc < line.length && line[iDesc].trim().isNotEmpty)
            ? line[iDesc].trim()
            : (iQuestion >= 0 && iQuestion < line.length
                  ? line[iQuestion].trim()
                  : '');
        final rawType = iType >= 0 && iType < line.length
            ? line[iType].trim().toLowerCase()
            : '';
        final kind = (rawType == '1' || rawType == 'numerical')
            ? HabitKind.percent
            : HabitKind.check;
        metaByName[name] = (
          description: desc.length > 2000 ? desc.substring(0, 2000) : desc,
          kind: kind,
        );
      }
    }
  }

  final habitNames = [
    for (final h in headers.skip(1))
      if (h.isNotEmpty) h,
  ];
  if (habitNames.isEmpty) {
    throw const BackupRefused('No habits found in Loop export.');
  }

  final now = clock().millisecondsSinceEpoch;
  final habitIds = [for (var i = 0; i < habitNames.length; i++) newId()];
  final earliestByHabit = <String, String>{};
  final entries = <Entry>[];

  for (var r = 1; r < checkRows.length; r++) {
    final line = checkRows[r];
    if (line.isEmpty) continue;
    final day = line[0].trim();
    if (!_isoDay.hasMatch(day)) continue;
    for (var c = 0; c < habitNames.length; c++) {
      if (c + 1 >= line.length) continue;
      final raw = line[c + 1].trim();
      if (raw.isEmpty) continue;
      final numVal = num.tryParse(raw);
      if (numVal == null || !numVal.isFinite || numVal < 0) continue;
      final hid = habitIds[c];
      final prev = earliestByHabit[hid];
      if (prev == null || day.compareTo(prev) < 0) {
        earliestByHabit[hid] = day;
      }
      final meta = metaByName[habitNames[c]];
      final isPercent = meta?.kind == HabitKind.percent;
      final val = isPercent
          ? numVal.round().clamp(0, 100)
          : (numVal > 0 ? 100 : 0);
      entries.add(Entry(habitId: hid, day: day, value: val, updatedAt: now));
    }
  }

  final fallbackStart = todayString();
  final habits = <Habit>[];
  for (var c = 0; c < habitNames.length; c++) {
    final name = habitNames[c];
    final hid = habitIds[c];
    final meta = metaByName[name];
    final startDate = earliestByHabit[hid] ?? fallbackStart;
    habits.add(
      Habit(
        id: hid,
        name: name.length > 100 ? name.substring(0, 100) : name,
        description: meta?.description ?? '',
        kind: meta?.kind ?? HabitKind.check,
        schedule: [Segment(startDate, 127)],
        startDate: startDate,
        position: c,
        updatedAt: now,
      ),
    );
  }

  return (
    'Loop Habit Tracker',
    BackupContents(
      categories: const [],
      habits: habits,
      entries: entries,
      dayNotes: const [],
      journals: const [],
      journalEntries: const [],
      journalPrompts: const [],
    ),
    const <String>[],
  );
}
