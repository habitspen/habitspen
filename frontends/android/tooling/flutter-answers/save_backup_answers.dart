// What today's app makes of backup files, and of numbers written as text. See pubspec.yaml.
import 'dart:convert';
import 'dart:math';

import 'package:flutter_test/flutter_test.dart';
import 'package:habits/core/dates.dart';
import 'package:habits/core/models.dart';
import 'package:habits/data/backup.dart';
import 'package:habits/data/csv_export.dart';
import 'package:habits/data/local_db.dart';

import 'answers.dart';

/// The moment every case is read and written at.
final _now = DateTime.utc(2026, 12, 24, 9, 30);

const _changed = 1790000000000;

/// The main journal today's app makes for a file without one.
const _madeJournal = '00000000-0000-4000-8000-0000000000aa';

String _id(int n) => '00000000-0000-4000-8000-${n.toString().padLeft(12, '0')}';

final _routine = _id(1),
    _group = _id(2),
    _check = _id(3),
    _percent = _id(4),
    _avoid = _id(5),
    _journal = _id(6),
    _other = _id(7),
    _entry = _id(8),
    _second = _id(9),
    _prompt = _id(10);

typedef _Row = Map<String, Object?>;

_Row _routineRow([_Row more = const {}]) => {
  'id': _routine,
  'name': 'Morning',
  'color': 'sky',
  'position': 1,
  'start_time': '07:00',
  'end_time': '09:30',
  'icon': '',
  'weekdays': 31,
  'sound': 'soft_bell',
  'vibration': 'heartbeat',
  'updated_at': _changed,
  ...more,
};

_Row _groupRow([_Row more = const {}]) => {
  'id': _group,
  'name': 'Health',
  'position': 2,
  'updated_at': _changed,
  ...more,
};

_Row _habitRow(String id, String kind, [_Row more = const {}]) => {
  'id': id,
  'name': 'Habit $kind',
  'description': '',
  'kind': kind,
  'weight': 2,
  'category_ids': <String>[],
  'group_id': null,
  'schedule': [
    {'start': '2026-01-05', 'weekdays': 127},
  ],
  'reminder_time': null,
  'color': 'green',
  'icon': '',
  'tile_size': 'compact',
  'position': 0,
  'start_date': '2026-01-05',
  'archived_on': null,
  'updated_at': _changed,
  ...more,
};

_Row _logRow(String habit, String day, int value, [_Row more = const {}]) => {
  'habit_id': habit,
  'day': day,
  'value': value,
  'note': '',
  'updated_at': _changed,
  ...more,
};

_Row _noteRow(String day, String note) => {
  'day': day,
  'note': note,
  'updated_at': _changed,
};

_Row _journalRow(String id, String name, {bool main = false, int position = 0}) => {
  'id': id,
  'name': name,
  'color': main ? 'orange' : 'violet',
  'is_main': main,
  'position': position,
  'updated_at': _changed,
};

_Row _entryRow(String id, [_Row more = const {}]) => {
  'id': id,
  'journal_id': _journal,
  'day': '2026-12-20',
  'entry_at': 1797700000000,
  'title': 'A title',
  'body': 'Some **words** #focus',
  'mood': 'good',
  'tags': ['focus'],
  'habit_id': null,
  'category_id': null,
  'prompt_text': '',
  'source_label': '',
  'updated_at': _changed,
  ...more,
};

_Row _file(Map<String, Object?> tables, {Object? version = 2}) => {
  'format': 'habits-pen-backup',
  'version': version,
  ...tables,
};

_Row _everything() => _file({
  'categories': [_routineRow()],
  'groups': [_groupRow()],
  'habits': [
    _habitRow(_check, 'check', {
      'category_ids': [_routine],
      'group_id': _group,
      'reminder_time': '21:15',
    }),
    _habitRow(_percent, 'percent', {
      'position': 1,
      'weight': 3,
      'tile_size': 'wide',
      'schedule': [
        {'start': '2026-01-05', 'weekdays': 127},
        {'start': '2026-06-01', 'weekdays': 21},
      ],
    }),
    _habitRow(_avoid, 'avoid', {'position': 2, 'archived_on': '2026-11-30'}),
  ],
  'entries': [
    _logRow(_check, '2026-12-22', 100, {'note': 'done'}),
    _logRow(_percent, '2026-12-23', 40),
    _logRow(_percent, '2026-12-22', 70),
    _logRow(_avoid, '2026-11-01', 0, {'note': 'slipped'}),
  ],
  'day_notes': [_noteRow('2026-12-23', 'A quiet day')],
  'journals': [
    _journalRow(_journal, 'Journal', main: true),
    _journalRow(_other, 'Work', position: 1),
  ],
  'journal_entries': [
    _entryRow(_entry, {'habit_id': _check}),
    _entryRow(_second, {
      'journal_id': _other,
      'category_id': _routine,
      'day': '2026-12-23',
      'title': '',
      'mood': null,
      'prompt_text': 'What went well?',
      'source_label': 'Day One',
    }),
  ],
  'journal_prompts': [
    {'id': _prompt, 'text': 'What went well?', 'position': 0, 'updated_at': _changed},
  ],
});

/// One habit, one log and one journal entry with [short] in every name and [text] in the rest.
_Row _texts(String short, String text) => _file({
  'categories': [_routineRow({'name': 'R$short'})],
  'groups': [_groupRow({'name': 'G$short'})],
  'habits': [
    _habitRow(_check, 'check', {
      'name': 'H$short',
      'description': text,
      'category_ids': [_routine],
      'group_id': _group,
    }),
  ],
  'entries': [_logRow(_check, '2026-12-22', 100, {'note': text})],
  'day_notes': [_noteRow('2026-12-23', text)],
  'journals': [_journalRow(_journal, 'J$short', main: true)],
  'journal_entries': [
    _entryRow(_entry, {'title': 'T$short', 'body': 'B$text', 'source_label': short}),
  ],
});

/// Names that start the way a spreadsheet formula would.
_Row _formulas() => _file({
  'habits': [
    for (final (i, start) in ['=', '+', '-', '@', '\t', '\r', '\n', "'", ' '].indexed)
      _habitRow(_id(100 + i), 'check', {'name': 'x$i', 'position': i}),
  ],
  'entries': [
    for (final (i, start) in ['=', '+', '-', '@', '\t', '\r', '\n', "'", ' '].indexed)
      _logRow(_id(100 + i), '2026-12-22', 100, {'note': '${start}1+1'}),
  ],
  'journals': [_journalRow(_journal, '=Journal', main: true)],
  'journal_entries': [
    _entryRow(_entry, {'title': '', 'body': '=SUM(A1), "quoted"\nsecond line', 'tags': []}),
  ],
});

/// The oldest shape: version 1, only what a row must have.
_Row _oldest() => _file({
  'categories': [
    {'id': _routine, 'name': 'Morning', 'updated_at': _changed},
  ],
  'habits': [
    {
      'id': _check,
      'name': 'Read',
      'kind': 'check',
      'category_id': _routine,
      'schedule': [
        {'start': '2026-01-05', 'weekdays': 127},
      ],
      'start_date': '2026-01-05',
      'updated_at': _changed,
    },
  ],
  'entries': [
    {'habit_id': _check, 'day': '2026-12-22', 'value': 100, 'updated_at': _changed},
  ],
}, version: 1);

/// What a reader tidies rather than refuses.
_Row _untidy() => _file({
  'categories': [
    _routineRow({'start_time': null, 'end_time': '10:00', 'name': '  Morning  '}),
    {'id': _id(20), 'name': 'gone', 'deleted': true},
  ],
  'habits': [
    _habitRow(_check, 'check', {
      'name': '  Read  ',
      'group_id': _group,
      'category_id': _routine,
      'schedule': [
        {'start': '2026-06-01', 'weekdays': 21},
        {'start': '2026-01-05', 'weekdays': 127},
        {'start': '2026-06-01', 'weekdays': 3},
      ],
      'something_new': {'deep': [1, 2.5, true, null]},
    }),
  ],
  'entries': [
    _logRow(_check, '2026-12-25', 100),
    {'habit_id': 'not even an id', 'deleted': true},
  ],
  'journals': [_journalRow(_journal, ' Journal ', main: true)],
  'journal_entries': [
    _entryRow(_entry, {
      'journal_id': null,
      'title': '  spaced  ',
      'body': '  kept as it is  ',
      'tags': ['#Focus', ' focus ', 'Work'],
    }),
  ],
  'devices': [
    {'name': 'phone'},
  ],
  'something_else': 1,
});

/// Files today's app refuses, one rule each.
Map<String, Object> _refused() {
  _Row habit([_Row more = const {}]) => _file({
    'habits': [_habitRow(_check, 'check', more)],
  });
  _Row log(String day, Object value, [_Row more = const {}]) => _file({
    'habits': [_habitRow(_check, 'check')],
    'entries': [
      {..._logRow(_check, day, 0, more), 'value': value},
    ],
  });
  _Row journal([_Row more = const {}]) => _file({
    'journals': [_journalRow(_journal, 'Journal', main: true)],
    'journal_entries': [_entryRow(_entry, more)],
  });
  return {
    'not json': 'habits',
    'cut short': '{"format":"habits-pen-backup","version":2',
    'a list': '[]',
    'another format': {'format': 'other', 'version': 2},
    'no format': {'version': 2},
    'a newer version': _file({}, version: 3),
    'version as text': _file({}, version: '2'),
    'version with a point': '{"format":"habits-pen-backup","version":2.0}',
    'a table that is not a list': _file({'habits': {}}),
    'a row that is not a map': _file({'habits': [1]}),
    'deleted that is not a flag': habit({'deleted': 'no'}),
    'an id in capitals': habit({'id': _check.toUpperCase().replaceAll('0', 'A')}),
    'a percent on a check habit': log('2026-12-22', 50),
    'a value with a point': log('2026-12-22', 100.0),
    'a value above 100': log('2026-12-22', 101),
    'a day after tomorrow': log('2026-12-26', 100),
    'a day that does not exist': log('2026-02-30', 100),
    'a day before 2000': log('1999-12-31', 100),
    'a change before 2020': habit({'updated_at': 1000}),
    'a change too far ahead': habit({'updated_at': 1900000000000}),
    'a log of no habit': _file({'entries': [_logRow(_check, '2026-12-22', 100)]}),
    'the same habit twice': _file({
      'habits': [_habitRow(_check, 'check'), _habitRow(_check, 'check')],
    }),
    'two main journals': _file({
      'journals': [
        _journalRow(_journal, 'a', main: true),
        _journalRow(_other, 'b', main: true),
      ],
    }),
    'no main journal': _file({'journals': [_journalRow(_journal, 'a')]}),
    'an unknown routine': habit({'category_ids': [_routine]}),
    'no schedule': habit({'schedule': null}),
    'an empty schedule': habit({'schedule': []}),
    'no weekday': habit({
      'schedule': [
        {'start': '2026-01-05', 'weekdays': 0},
      ],
    }),
    'an unknown color': habit({'color': 'beige'}),
    'an unknown icon': habit({'icon': 'nothing-like-it'}),
    'an unknown kind': habit({'kind': 'count'}),
    'a name too long': habit({'name': '\u{1F600}' * 101}),
    'a name of spaces': habit({'name': '   '}),
    'a zero character': habit({'name': 'a\u0000b'}),
    'a weight of 4': habit({'weight': 4}),
    'archived before it began': habit({'archived_on': '2026-01-04'}),
    'a time of 24:00': habit({'reminder_time': '24:00'}),
    'a habit and a routine': _file({
      'categories': [_routineRow()],
      'habits': [_habitRow(_check, 'check')],
      'journals': [_journalRow(_journal, 'Journal', main: true)],
      'journal_entries': [
        _entryRow(_entry, {'habit_id': _check, 'category_id': _routine}),
      ],
    }),
    'an unknown journal': journal({'journal_id': _other}),
    'an unknown habit of an entry': journal({'habit_id': _check}),
    'no body': journal({'body': null}),
    'a blank body': journal({'body': ' \n '}),
    'a tag with a space': journal({'tags': ['two words']}),
    'too many tags': journal({'tags': [for (var i = 0; i < 51; i++) 't$i']}),
    'an unknown mood': journal({'mood': 'fine'}),
    'a title too long': journal({'title': 'x' * 121}),
  };
}

String _text(Object file) =>
    file is String ? file : const JsonEncoder.withIndent(' ').convert(file);

/// Restores [file] into a fresh guest database, as the app does.
LocalDb _restored(String file) {
  final contents = readBackup(utf8.encode(file), now: _now);
  final db = LocalDb.inMemory()
    ..replaceAllData(
      categories: contents.categories,
      groups: contents.groups,
      habits: contents.habits,
      entries: contents.entries,
      dayNotes: contents.dayNotes,
      journals: contents.journals,
      journalEntries: contents.journalEntries,
      journalPrompts: contents.journalPrompts,
    );
  if (db.mainJournal() == null) {
    db.putJournal(
      Journal(
        id: _madeJournal,
        name: 'Journal',
        color: 'orange',
        isMain: true,
        updatedAt: _now.millisecondsSinceEpoch,
      ),
      dirty: true,
    );
  }
  return db;
}

Map<String, Object> _written(LocalDb db) => {
  'written': encodeBackup(buildBackup(db)),
  'habitsCsv': utf8.decode(buildHabitsCsvBytes(db), allowMalformed: true),
  'journalCsv': utf8.decode(buildJournalCsvBytes(db), allowMalformed: true),
};

Object _case(String name, Object file) {
  final text = _text(file);
  printOnFailure(name);
  final db = _restored(text);
  final answers = _written(db);
  db.close();
  return {'name': name, 'file': text, ...answers};
}

/// Records deleted on the phone while others still name them: what writing leaves out.
Object _deadLinks() {
  final text = _text(_everything());
  final db = _restored(text);
  db.putCategory(
    HabitCategory.fromJson({...db.categories().first.toJson(), 'deleted': true}),
    dirty: true,
  );
  db.putGroup(
    HabitGroup.fromJson({...db.groups().first.toJson(), 'deleted': true}),
    dirty: true,
  );
  db.putHabit(
    Habit.fromJson({
      ...db.habits().firstWhere((h) => h.id == _check).toJson(),
      'deleted': true,
    }),
    dirty: true,
  );
  db.putJournal(
    Journal.fromJson({
      ...db.journals().firstWhere((j) => j.id == _other).toJson(),
      'deleted': true,
    }),
    dirty: true,
  );
  final answers = _written(db);
  db.close();
  return {
    'name': 'dead links',
    'file': text,
    'deleted': {
      'categories': [_routine],
      'habit_groups': [_group],
      'habits': [_check],
      'journals': [_other],
    },
    ...answers,
  };
}

Object _refusal(String name, Object file) {
  final text = _text(file);
  try {
    readBackup(utf8.encode(text), now: _now);
  } on BackupRefused catch (refused) {
    return {'name': name, 'file': text, 'refused': refused.message};
  }
  throw StateError('Not refused: $name');
}

Object _number(String text) {
  final value = num.tryParse(text);
  return {
    'text': text,
    'value': value?.toDouble().toString(),
    'rounded': value != null && value.isFinite && value.abs() < 1e15
        ? value.round().toString()
        : null,
  };
}

String _randomNumber(Random random) {
  const pieces = [
    '0', '0', '1', '2', '5', '9', '.', 'e', 'E', '+', '-', 'x', 'X', 'a', 'f', //
    '_', ' ', ',', 'Infinity', 'NaN',
  ];
  return [
    for (var i = random.nextInt(8); i >= 0; i--) pieces[random.nextInt(pieces.length)],
  ].join();
}

void main() {
  clock = () => _now;

  test('backup files', () {
    saveAnswers('backup.json', {
      'files': [
        _case('empty', _file({})),
        _case('one of everything', _everything()),
        _case(
          'awkward text',
          _texts(
            ' \u{1F600} "q", a/b \\ \n \t\u007f\u2028\u0645\u0631 e\u0301 ',
            ' \u{1F600} "quoted", a/b \\ \n \r\n \t \u0001\u001f\u007f\u2028\u2029'
            ' \u0645\u0631\u062d\u0628\u0627 e\u0301 ',
          ),
        ),
        _case('half a surrogate pair', _texts('a\ud800b', 'a\ud800b\udc00c')),
        _case('formulas in cells', _formulas()),
        _case('the oldest file', _oldest()),
        _case('untidy but fine', _untidy()),
        _deadLinks(),
      ],
      'refused': [
        for (final refusal in _refused().entries) _refusal(refusal.key, refusal.value),
      ],
    });
  });

  test('numbers written as text', () {
    final random = Random(24);
    const chosen = [
      '0x10', '-0x10', '+0x1F', '0X1a', '1e2', '+5', '5.', '.5', ' 5 ', '00012', //
      '00.5', '007e2', '-.5', '+.5e-3', '5.e2', 'Infinity', '+Infinity', //
      '-Infinity', 'NaN', '+NaN', '-NaN', 'infinity', 'nan', '1_000', '1,5', //
      '1.5f', '0x1p3', '\u0665', 'e5', '.', '+', '-', '5e', '5e+', '0x', '++5', //
      '1 2', '0b1', '0o7', '1.2.3', '', ' ', '99999999999999999999', //
      '9223372036854775807', '9223372036854775808', '-9223372036854775808', //
      '0xffffffffffffffff', '0x10000000000000000', '0x7fffffffffffffff', //
      '1e999999999', '-1e999999999', '1e-999999999', '\u00a05\u3000', //
      '\u00855\ufeff', '\u200b5', '0.5', '1.5', '2.5', '99.5', '100.5', '-0.4', //
      '-0.5', '-2.5', '0.49999999999999994', '4503599627370495.5', '-0', '100',
    ];
    saveAnswers('dart-numbers.json', {
      'numbers': [
        for (final text in chosen) _number(text),
        for (var i = 0; i < 1500; i++) _number(_randomNumber(random)),
      ],
    });
  });
}
