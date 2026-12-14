/// Unified importer for Habits Pen JSON, CSV, and Loop Habit Tracker exports.
library;

import 'dart:convert';
import 'dart:typed_data';

import '../../core/dates.dart';
import '../../core/models.dart';
import '../backup.dart';
import 'csv_importer.dart';
import 'loop_importer.dart';
import 'zip_reader.dart';

enum ImportMode { merge, replace }

class ImportPreview {
  const ImportPreview({
    required this.sourceLabel,
    required this.contents,
    this.warnings = const [],
  });

  final String sourceLabel;
  final BackupContents contents;
  final List<String> warnings;
}

/// Parses bytes from `.json`, `.csv`, or `.zip` into an [ImportPreview].
ImportPreview parseImportBytes(Uint8List bytes) {
  // ZIP magic bytes: PK\x03\x04 or PK\x05\x06
  if (bytes.length >= 4 &&
      bytes[0] == 0x50 &&
      bytes[1] == 0x4B &&
      (bytes[2] == 0x03 || bytes[2] == 0x05)) {
    final entries = readZipEntries(bytes);
    String? checkmarks;
    String? habitsMeta;
    for (final entry in entries.entries) {
      final lower = entry.key.toLowerCase();
      if (lower.endsWith('checkmarks.csv')) {
        checkmarks = utf8.decode(entry.value, allowMalformed: true);
      } else if (lower.endsWith('habits.csv')) {
        habitsMeta = utf8.decode(entry.value, allowMalformed: true);
      }
    }
    if (checkmarks == null) {
      throw const BackupRefused(
        'This ZIP archive does not contain Loop Checkmarks.csv.',
      );
    }
    final (label, contents, warnings) = parseLoopCsv(checkmarks, habitsMeta);
    return ImportPreview(
      sourceLabel: label,
      contents: contents,
      warnings: warnings,
    );
  }

  final text = utf8.decode(bytes);
  final trimmed = text.trimLeft();
  if (trimmed.startsWith('{')) {
    final contents = readBackup(bytes);
    return ImportPreview(
      sourceLabel: 'Habits Pen JSON',
      contents: _remapIds(contents),
    );
  }

  final firstLine = trimmed.split(RegExp(r'\r?\n')).first.toLowerCase();
  if (firstLine.startsWith('date,') &&
      !firstLine.contains('habit,') &&
      !firstLine.contains('body')) {
    final (label, contents, warnings) = parseLoopCsv(text);
    return ImportPreview(
      sourceLabel: label,
      contents: contents,
      warnings: warnings,
    );
  }

  final (label, contents, warnings) = parseCsvImport(text);
  return ImportPreview(
    sourceLabel: label,
    contents: contents,
    warnings: warnings,
  );
}

/// Remaps every UUID in [contents] to a fresh UUID while preserving internal links.
BackupContents _remapIds(BackupContents contents) {
  final now = clock().millisecondsSinceEpoch;
  final catMap = <String, String>{};
  final habitMap = <String, String>{};
  final journalMap = <String, String>{};

  final categories = <HabitCategory>[
    for (final c in contents.categories)
      (() {
        final nid = newId();
        catMap[c.id] = nid;
        return HabitCategory(
          id: nid,
          name: c.name,
          color: c.color,
          position: c.position,
          startTime: c.startTime,
          endTime: c.endTime,
          icon: c.icon,
          weekdays: c.weekdays,
          sound: c.sound,
          vibration: c.vibration,
          updatedAt: now,
        );
      })(),
  ];

  final habits = <Habit>[
    for (final h in contents.habits)
      (() {
        final nid = newId();
        habitMap[h.id] = nid;
        final cids = [
          for (final cid in h.effectiveCategoryIds)
            if (catMap.containsKey(cid)) catMap[cid]!,
        ];
        return Habit(
          id: nid,
          categoryId: cids.isEmpty ? null : cids.first,
          categoryIds: cids,
          name: h.name,
          description: h.description,
          kind: h.kind,
          weight: h.weight,
          schedule: h.schedule,
          reminderTime: h.reminderTime,
          color: h.color,
          icon: h.icon,
          tileSize: h.tileSize,
          position: h.position,
          startDate: h.startDate,
          archivedOn: h.archivedOn,
          updatedAt: now,
        );
      })(),
  ];

  final entries = <Entry>[
    for (final e in contents.entries)
      if (habitMap.containsKey(e.habitId))
        Entry(
          habitId: habitMap[e.habitId]!,
          day: e.day,
          value: e.value,
          note: e.note,
          updatedAt: now,
        ),
  ];

  final dayNotes = <DayNote>[
    for (final n in contents.dayNotes)
      DayNote(day: n.day, note: n.note, updatedAt: now),
  ];

  final journals = <Journal>[
    for (final j in contents.journals)
      (() {
        final nid = newId();
        journalMap[j.id] = nid;
        return Journal(
          id: nid,
          name: j.name,
          color: j.color,
          isMain: j.isMain,
          position: j.position,
          updatedAt: now,
        );
      })(),
  ];

  final journalEntries = <JournalEntry>[
    for (final je in contents.journalEntries)
      JournalEntry(
        id: newId(),
        journalId: je.journalId == null ? null : journalMap[je.journalId],
        day: je.day,
        entryAt: je.entryAt,
        title: je.title,
        body: je.body,
        mood: je.mood,
        tags: je.tags,
        habitId: je.habitId == null ? null : habitMap[je.habitId],
        categoryId: je.categoryId == null ? null : catMap[je.categoryId],
        promptText: je.promptText,
        sourceLabel: je.sourceLabel,
        updatedAt: now,
      ),
  ];

  final prompts = <JournalPrompt>[
    for (final p in contents.journalPrompts)
      JournalPrompt(
        id: newId(),
        text: p.text,
        position: p.position,
        updatedAt: now,
      ),
  ];

  return BackupContents(
    categories: categories,
    habits: habits,
    entries: entries,
    dayNotes: dayNotes,
    journals: journals,
    journalEntries: journalEntries,
    journalPrompts: prompts,
  );
}
