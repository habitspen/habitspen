/// RFC 4180 CSV parser and Habits/Journal CSV importers.
library;

import '../backup.dart';
import '../repository.dart' show maxJournalBodyLength;
import '../../core/dates.dart';
import '../../core/models.dart';

List<List<String>> parseCsvRows(String input) {
  final text = input.startsWith('\uFEFF') ? input.substring(1) : input;
  final rows = <List<String>>[];
  var row = <String>[];
  var field = StringBuffer();
  var inQuotes = false;

  for (var i = 0; i < text.length; i++) {
    final ch = text[i];
    if (inQuotes) {
      if (ch == '"') {
        if (i + 1 < text.length && text[i + 1] == '"') {
          field.write('"');
          i++;
        } else {
          inQuotes = false;
        }
      } else {
        field.write(ch);
      }
      continue;
    }
    if (ch == '"') {
      inQuotes = true;
    } else if (ch == ',') {
      row.add(field.toString());
      field = StringBuffer();
    } else if (ch == '\r') {
      if (i + 1 < text.length && text[i + 1] == '\n') i++;
      row.add(field.toString());
      rows.add(row);
      row = <String>[];
      field = StringBuffer();
    } else if (ch == '\n') {
      row.add(field.toString());
      rows.add(row);
      row = <String>[];
      field = StringBuffer();
    } else {
      field.write(ch);
    }
  }
  if (field.isNotEmpty || row.isNotEmpty) {
    row.add(field.toString());
    rows.add(row);
  }
  return [
    for (final r in rows)
      if (r.any((c) => c.trim().isNotEmpty)) r,
  ];
}

final _isoDay = RegExp(r'^\d{4}-\d{2}-\d{2}$');
const _validKinds = {'check', 'percent', 'avoid'};
const _validMoods = {'great', 'good', 'okay', 'low', 'rough'};
final _tagPattern = RegExp(r'^[a-z0-9][a-z0-9_-]{0,29}$');

int _parseHabitValue(String raw, HabitKind kind) {
  final s = raw.trim().toLowerCase();
  if (s == 'yes' || s == 'true' || s == 'done' || s == 'clean') return 100;
  if (s == 'no' || s == 'false' || s == 'skip' || s == 'slip') return 0;
  final numVal = num.tryParse(s);
  if (numVal == null || !numVal.isFinite) return 0;
  final clamped = numVal.round().clamp(0, 100);
  if (kind == HabitKind.percent) return clamped;
  return clamped > 0 ? 100 : 0;
}

(String label, BackupContents contents, List<String> warnings) parseCsvImport(
  String text,
) {
  final rows = parseCsvRows(text);
  if (rows.length < 2) {
    throw const BackupRefused('This CSV file has no data rows.');
  }
  final headers = [for (final h in rows[0]) h.trim().toLowerCase()];
  if (headers.contains('body') && headers.contains('date')) {
    return _parseJournalCsv(rows, headers);
  }
  if (headers.contains('habit') && headers.contains('date')) {
    return _parseHabitsCsv(rows, headers);
  }
  throw const BackupRefused(
    'Unrecognized CSV columns. Expected habits CSV (date,habit,routine,kind,value,note) or journal CSV (date,journal,title,body,mood,tags).',
  );
}

(String, BackupContents, List<String>) _parseHabitsCsv(
  List<List<String>> rows,
  List<String> headers,
) {
  final iDate = headers.indexOf('date');
  final iHabit = headers.indexOf('habit');
  final iRoutine = headers.indexOf('routine');
  final iKind = headers.indexOf('kind');
  final iValue = headers.indexOf('value');
  final iNote = headers.indexOf('note');
  final now = clock().millisecondsSinceEpoch;

  final routineIds = <String, String>{};
  final categories = <HabitCategory>[];
  final habitIds = <String, String>{};
  final habitsMap = <String, Habit>{};
  final entries = <Entry>[];
  final entryKeys = <String>{};
  final warnings = <String>[];

  for (var r = 1; r < rows.length; r++) {
    final line = rows[r];
    final day = (iDate < line.length ? line[iDate] : '').trim();
    final habitName = (iHabit < line.length ? line[iHabit] : '').trim();
    if (!_isoDay.hasMatch(day) || habitName.isEmpty) {
      warnings.add('Skipped row ${r + 1}: invalid date or habit name.');
      continue;
    }

    final routineName = iRoutine >= 0 && iRoutine < line.length
        ? line[iRoutine].trim()
        : '';
    String? catId;
    if (routineName.isNotEmpty) {
      catId = routineIds[routineName];
      if (catId == null) {
        catId = newId();
        routineIds[routineName] = catId;
        categories.add(
          HabitCategory(
            id: catId,
            name: routineName.length > 60
                ? routineName.substring(0, 60)
                : routineName,
            position: categories.length,
            updatedAt: now,
          ),
        );
      }
    }

    final rawKind = iKind >= 0 && iKind < line.length
        ? line[iKind].trim().toLowerCase()
        : 'check';
    final kind = HabitKind.parse(
      _validKinds.contains(rawKind) ? rawKind : 'check',
    );

    var hid = habitIds[habitName];
    if (hid == null) {
      hid = newId();
      habitIds[habitName] = hid;
      habitsMap[hid] = Habit(
        id: hid,
        name: habitName.length > 100 ? habitName.substring(0, 100) : habitName,
        kind: kind,
        categoryId: catId,
        categoryIds: catId == null ? const [] : [catId],
        schedule: [Segment(day, 127)],
        startDate: day,
        position: habitsMap.length,
        updatedAt: now,
      );
    } else {
      final prev = habitsMap[hid]!;
      if (day.compareTo(prev.startDate) < 0) {
        habitsMap[hid] = prev.copyWith(
          startDate: day,
          schedule: [Segment(day, 127)],
        );
      }
    }

    final effectiveKind = habitsMap[hid]!.kind;
    final rawVal = iValue >= 0 && iValue < line.length ? line[iValue] : '100';
    final val = _parseHabitValue(rawVal, effectiveKind);
    final note = iNote >= 0 && iNote < line.length ? line[iNote].trim() : '';
    final key = '$hid:$day';
    if (entryKeys.add(key)) {
      entries.add(
        Entry(
          habitId: hid,
          day: day,
          value: val,
          note: note.length > 5000 ? note.substring(0, 5000) : note,
          updatedAt: now,
        ),
      );
    }
  }

  if (habitsMap.isEmpty) {
    throw const BackupRefused('No valid habit rows found in this CSV file.');
  }

  return (
    'Habits CSV',
    BackupContents(
      categories: categories,
      habits: habitsMap.values.toList(),
      entries: entries,
      dayNotes: const [],
      journals: const [],
      journalEntries: const [],
      journalPrompts: const [],
    ),
    warnings,
  );
}

(String, BackupContents, List<String>) _parseJournalCsv(
  List<List<String>> rows,
  List<String> headers,
) {
  final iDate = headers.indexOf('date');
  final iJournal = headers.indexOf('journal');
  final iTitle = headers.indexOf('title');
  final iBody = headers.indexOf('body');
  final iMood = headers.indexOf('mood');
  final iTags = headers.indexOf('tags');
  final now = clock().millisecondsSinceEpoch;

  final journalIds = <String, String>{};
  final journals = <Journal>[];
  final entries = <JournalEntry>[];
  final warnings = <String>[];

  for (var r = 1; r < rows.length; r++) {
    final line = rows[r];
    final day = (iDate < line.length ? line[iDate] : '').trim();
    final body = (iBody < line.length ? line[iBody] : '').trim();
    if (!_isoDay.hasMatch(day) || body.isEmpty) {
      warnings.add('Skipped row ${r + 1}: invalid date or empty body.');
      continue;
    }

    final jName = iJournal >= 0 && iJournal < line.length
        ? line[iJournal].trim()
        : 'Journal';
    String? jid;
    if (jName.isNotEmpty && jName.toLowerCase() != 'journal') {
      jid = journalIds[jName];
      if (jid == null) {
        jid = newId();
        journalIds[jName] = jid;
        journals.add(
          Journal(
            id: jid,
            name: jName.length > 40 ? jName.substring(0, 40) : jName,
            isMain: false,
            position: journals.length + 1,
            updatedAt: now,
          ),
        );
      }
    }

    final title = iTitle >= 0 && iTitle < line.length
        ? line[iTitle].trim()
        : '';
    final rawMood = iMood >= 0 && iMood < line.length
        ? line[iMood].trim().toLowerCase()
        : '';
    final mood = _validMoods.contains(rawMood)
        ? JournalMood.parse(rawMood)
        : null;
    final rawTags = iTags >= 0 && iTags < line.length ? line[iTags] : '';
    final tags = <String>[];
    for (final part in rawTags.split(RegExp(r'[,\s]+'))) {
      var tag = part.trim().toLowerCase();
      if (tag.startsWith('#')) tag = tag.substring(1);
      if (_tagPattern.hasMatch(tag) && !tags.contains(tag)) {
        tags.add(tag);
      }
    }

    final parsedDate = DateTime.tryParse('${day}T12:00:00Z');
    entries.add(
      JournalEntry(
        id: newId(),
        journalId: jid,
        day: day,
        entryAt: parsedDate?.millisecondsSinceEpoch ?? now,
        title: title.length > 120 ? title.substring(0, 120) : title,
        body: body.length > maxJournalBodyLength
            ? body.substring(0, maxJournalBodyLength)
            : body,
        mood: mood,
        tags: tags,
        updatedAt: now,
      ),
    );
  }

  if (entries.isEmpty) {
    throw const BackupRefused('No valid journal rows found in this CSV file.');
  }

  return (
    'Journal CSV',
    BackupContents(
      categories: const [],
      habits: const [],
      entries: const [],
      dayNotes: const [],
      journals: journals,
      journalEntries: entries,
      journalPrompts: const [],
    ),
    warnings,
  );
}
