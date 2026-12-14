import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:habits/core/dates.dart';
import 'package:habits/core/models.dart';
import 'package:habits/data/api_client.dart';
import 'package:habits/data/local_db.dart';
import 'package:habits/data/repository.dart';
import 'package:habits/data/sync_service.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';

const _dbId = '11111111-1111-4111-8111-111111111111';

Map<String, dynamic> _reply({
  int cursor = 0,
  bool more = false,
  String database = _dbId,
  Map<String, List<Map<String, dynamic>>> changes = const {},
  List<Map<String, dynamic>> rejected = const [],
  String? restart,
}) => {
  'cursor': cursor,
  'more': more,
  'database': {'id': database, 'after_restore': 'resend'},
  'changes': {
    'categories': changes['categories'] ?? [],
    'habits': changes['habits'] ?? [],
    'entries': changes['entries'] ?? [],
    'day_notes': changes['day_notes'] ?? [],
    'journal_prompts': changes['journal_prompts'] ?? [],
    'journal_entries': changes['journal_entries'] ?? [],
  },
  'rejected': rejected,
  'restart': restart,
};

void main() {
  test('uploads and downloads journal_entries & journal_prompts', () async {
    final requests = <Map<String, dynamic>>[];
    final db = LocalDb.inMemory()..setMeta('database_id', _dbId);
    final repo = Repository(db);
    final api = ApiClient(
      client: MockClient((request) async {
        final body = jsonDecode(request.body) as Map<String, dynamic>;
        requests.add(body);
        return http.Response(
          jsonEncode(
            _reply(
              cursor: 7,
              changes: {
                'journal_prompts': [
                  {
                    'id': 'p-remote',
                    'text': 'What worked today?',
                    'position': 0,
                    'updated_at': 500,
                    'deleted': false,
                  },
                ],
                'journal_entries': [
                  {
                    'id': 'j-remote',
                    'day': '2026-11-18',
                    'entry_at': 1700000000000,
                    'body': 'Remote **AI** reflection',
                    'mood': 'good',
                    'tags': ['focus'],
                    'habit_id': null,
                    'category_id': null,
                    'prompt_text': '',
                    'source_label': 'Claude',
                    'updated_at': 501,
                    'deleted': false,
                  },
                ],
              },
            ),
          ),
          200,
          headers: {'content-type': 'application/json'},
        );
      }),
    )..token = 'token';
    final sync = SyncService(
      repository: repo,
      api: api,
      onUnauthorized: (_) {},
    );

    final localPrompt = repo.addJournalPrompt('Morning check-in');
    final localEntry = repo.addJournalEntry(
      day: '2026-11-18',
      body: 'Local note',
      mood: JournalMood.great,
      tags: ['#Energy', 'work'],
    );

    expect(await sync.sync(), isTrue);
    expect(repo.pendingChanges, 0);

    final sentPrompts = requests.single['changes']['journal_prompts'] as List;
    final sentEntries = requests.single['changes']['journal_entries'] as List;
    expect(sentPrompts.single['id'], localPrompt.id);
    expect(sentEntries.single['id'], localEntry.id);
    expect(sentEntries.single['tags'], ['energy', 'work']);

    expect(repo.journalPrompts.map((p) => p.id), contains('p-remote'));
    final remoteEntry = repo.journalEntries.firstWhere(
      (j) => j.id == 'j-remote',
    );
    expect(remoteEntry.sourceLabel, 'Claude');
    expect(remoteEntry.mood, JournalMood.good);
    sync.dispose();
  });

  test('settles rejected journal rows and handles purged fresh start', () async {
    var round = 0;
    final db = LocalDb.inMemory()..setMeta('database_id', _dbId);
    final repo = Repository(db);
    final api = ApiClient(
      client: MockClient((request) async {
        round++;
        if (round == 1) {
          return http.Response(
            jsonEncode(
              _reply(
                cursor: 1,
                rejected: [
                  {
                    'table': 'journal_entries',
                    'index': 0,
                    'reason': 'future_day',
                    'message': 'That day is in the future',
                    'server': null,
                  },
                ],
              ),
            ),
            200,
            headers: {'content-type': 'application/json'},
          );
        }
        return http.Response(
          jsonEncode(_reply(cursor: 2, restart: round == 2 ? 'purged' : null)),
          200,
          headers: {'content-type': 'application/json'},
        );
      }),
    )..token = 'token';
    final sync = SyncService(
      repository: repo,
      api: api,
      onUnauthorized: (_) {},
    );

    repo.addJournalEntry(day: '2099-01-01', body: 'Too far ahead');
    expect(await sync.sync(), isTrue);
    expect(repo.journalEntries, isEmpty);
    expect(sync.rejectedNote, isNotNull);

    // Confirm a prompt, then simulate purged restart removing unreturned rows.
    final p = repo.addJournalPrompt('Temp');
    db.markUploaded(db.dirtyRows());
    expect(await sync.sync(), isTrue);
    expect(repo.db.journalPrompt(p.id), isNull);
    sync.dispose();
  });

  test('deleting habit or routine unlinks journal entries without deleting them (J1)', () {
    final repo = Repository(LocalDb.inMemory());
    final cat = repo.addCategory('Morning');
    final habit = repo.addHabit(
      name: 'Run',
      kind: HabitKind.check,
      weight: 2,
      weekdays: 127,
      startDate: '2026-11-01',
      categoryIds: [cat.id],
    );
    final jHabit = repo.addJournalEntry(
      day: '2026-11-18',
      body: 'Ran 5k',
      habitId: habit.id,
    );
    final jCat = repo.addJournalEntry(
      day: '2026-11-18',
      body: 'Smooth morning',
      categoryId: cat.id,
    );

    repo.deleteHabit(habit);
    repo.deleteCategory(cat);

    final afterHabit = repo.db.journalEntry(jHabit.id)!;
    final afterCat = repo.db.journalEntry(jCat.id)!;
    expect(afterHabit.deleted, isFalse);
    expect(afterHabit.habitId, isNull);
    expect(afterCat.deleted, isFalse);
    expect(afterCat.categoryId, isNull);
  });

  test(
    'moodStats uses latest mood per completed day and excludes today (J5)',
    () {
      final realClock = clock;
      clock = () => DateTime(2026, 11, 20, 12);
      addTearDown(() => clock = realClock);

      final repo = Repository(LocalDb.inMemory());
      final habit = repo.addHabit(
        name: 'Read',
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: '2026-11-10',
      );
      // Day 18: 100% score, two mood entries -> latest (great) wins.
      repo.logEntry(habit, '2026-11-18', 100);
      repo.addJournalEntry(
        day: '2026-11-18',
        entryAt: 1000,
        body: 'Morning',
        mood: JournalMood.low,
      );
      repo.addJournalEntry(
        day: '2026-11-18',
        entryAt: 2000,
        body: 'Evening',
        mood: JournalMood.great,
      );
      // Today (20th): counted in distribution, excluded from averageScore.
      repo.logEntry(habit, '2026-11-20', 100);
      repo.addJournalEntry(
        day: '2026-11-20',
        entryAt: 3000,
        body: 'Today rough',
        mood: JournalMood.rough,
      );

      final stats = repo.moodStats(30, today: '2026-11-20');
      expect(stats.totalEntries, 3);
      expect(stats.moodCounts[JournalMood.low], 1);
      expect(stats.moodCounts[JournalMood.great], 1);
      expect(stats.moodCounts[JournalMood.rough], 1);

      final great = stats.byMood.firstWhere((b) => b.mood == JournalMood.great);
      final low = stats.byMood.firstWhere((b) => b.mood == JournalMood.low);
      final rough = stats.byMood.firstWhere((b) => b.mood == JournalMood.rough);
      expect(great.daysCount, 1);
      expect(great.averageScore, 100.0);
      expect(low.daysCount, 0);
      expect(low.averageScore, isNull);
      expect(rough.daysCount, 0);
      expect(rough.averageScore, isNull);
    },
  );
}
