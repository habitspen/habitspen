/// CSV export helpers for Android (both signed-in and guest modes).
library;

import 'dart:convert';
import 'dart:typed_data';

import '../core/dates.dart';
import 'local_db.dart';

String _escapeCell(String value) {
  var safe = value;
  if (safe.isNotEmpty &&
      (safe.startsWith('=') ||
          safe.startsWith('+') ||
          safe.startsWith('-') ||
          safe.startsWith('@') ||
          safe.startsWith('\t') ||
          safe.startsWith('\r') ||
          safe.startsWith('\n'))) {
    safe = "'$safe";
  }
  if (safe.contains(',') ||
      safe.contains('"') ||
      safe.contains('\n') ||
      safe.contains('\r')) {
    return '"${safe.replaceAll('"', '""')}"';
  }
  return safe;
}

String _csvLine(List<String> cells) => cells.map(_escapeCell).join(',');

/// Builds UTF-8 with BOM bytes for Habits CSV
/// (`date,habit,routine,kind,value,note,group`).
Uint8List buildHabitsCsvBytes(LocalDb db) {
  final categories = {for (final c in db.categories()) c.id: c.name};
  final groups = {for (final g in db.groups()) g.id: g.name};
  final habits = {for (final h in db.habits()) h.id: h};
  final entries = db.allEntries();
  entries.sort((a, b) {
    final byDay = a.day.compareTo(b.day);
    return byDay != 0 ? byDay : a.habitId.compareTo(b.habitId);
  });

  final lines = <String>['date,habit,routine,kind,value,note,group'];
  for (final entry in entries) {
    final habit = habits[entry.habitId];
    if (habit == null) continue;
    final routineNames = habit.effectiveCategoryIds
        .map((id) => categories[id])
        .whereType<String>()
        .join('; ');
    lines.add(
      _csvLine([
        entry.day,
        habit.name,
        routineNames,
        habit.kind.name,
        '${entry.value}',
        entry.note,
        groups[habit.groupId] ?? '',
      ]),
    );
  }
  return Uint8List.fromList(utf8.encode('\uFEFF${lines.join('\r\n')}\r\n'));
}

/// Builds UTF-8 with BOM bytes for Journal CSV (`date,journal,title,body,mood,tags`).
Uint8List buildJournalCsvBytes(LocalDb db) {
  final journals = {for (final j in db.journals()) j.id: j.name};
  final entries = db.journalEntries();
  entries.sort((a, b) {
    final byDay = b.day.compareTo(a.day);
    return byDay != 0 ? byDay : b.entryAt.compareTo(a.entryAt);
  });

  final lines = <String>['date,journal,title,body,mood,tags'];
  for (final entry in entries) {
    final journalName =
        (entry.journalId != null ? journals[entry.journalId] : null) ??
        'Journal';
    lines.add(
      _csvLine([
        entry.day,
        journalName,
        entry.title,
        entry.body,
        entry.mood?.name ?? '',
        entry.tags.join(', '),
      ]),
    );
  }
  return Uint8List.fromList(utf8.encode('\uFEFF${lines.join('\r\n')}\r\n'));
}

String habitsCsvFileName() => 'habits-pen-entries-${todayString()}.csv';
String journalCsvFileName() => 'habits-pen-journal-${todayString()}.csv';
