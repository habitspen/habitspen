// Renders the app as three kinds of people see it, for redesign work:
//
//   1-new-user   a fresh install: welcome, log in, sign up, then an empty
//                guest app, the first editors, and the first day with habits
//   2-two-weeks  an account two weeks in: 2 routines, 6 habits, a few
//                journal entries, short streaks
//   3-one-year   an account 13 months in: 5 routines, 16 habits (4 archived),
//                3 journals, ~250 entries, long streaks, every theme
//
// Not part of the normal test run; start it explicitly:
//
//   flutter test tool/persona_screenshots_test.dart --dart-define=SHOTS_DIR=<folder>
//
// Without SHOTS_DIR the images go to build/personas. The clock is pinned to
// Wednesday 16 December 2026 so every run gives the same pictures.
import 'dart:convert';
import 'dart:io';
import 'dart:math';
import 'dart:ui' as ui;

import 'package:flutter/material.dart'; // ignore: deprecated_member_use
import 'package:flutter/rendering.dart';
import 'package:flutter/services.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:habits/app_controller.dart';
import 'package:habits/core/dates.dart';
import 'package:habits/core/models.dart';
import 'package:habits/data/api_client.dart';
import 'package:habits/data/app_lock.dart';
import 'package:habits/data/local_db.dart';
import 'package:habits/data/reminders.dart';
import 'package:habits/data/repository.dart';
import 'package:habits/main.dart';
import 'package:habits/ui/account_screens.dart';
import 'package:habits/ui/hp_theme.dart';
import 'package:habits/ui/stats_screen.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:timezone/data/latest_all.dart' as tzdata;
import 'package:timezone/timezone.dart' as tz;

const _out = String.fromEnvironment(
  'SHOTS_DIR',
  defaultValue: 'build/personas',
);

/// A Pixel 7: 1080 x 2400 pixels.
const _size = Size(1080, 2400);
const _ratio = 2.625;

class _Auth implements Authenticator {
  @override
  Future<bool> available() async => true;

  @override
  Future<AuthOutcome> authenticate(String reason) async =>
      AuthOutcome.cancelled;
}

class _FakeReminders implements ReminderPlatform {
  @override
  Future<bool> init({void Function(String? payload)? onNotificationTap}) async {
    tzdata.initializeTimeZones();
    tz.setLocalLocation(tz.UTC);
    return true;
  }

  @override
  Future<String> localTimezoneName() async => 'UTC';
  @override
  Future<String?> launchNotificationPayload() async => null;
  @override
  Future<bool> areNotificationsEnabled() async => true;
  @override
  Future<bool> canScheduleExactNotifications() async => true;
  @override
  Future<bool> requestNotificationsPermission() async => true;
  @override
  Future<void> openAppNotificationSettings() async {}
  @override
  Future<void> requestExactAlarmsPermission() async {}
  @override
  Future<void> ensureChannel(ReminderChannelSpec channel) async {}
  @override
  Future<List<String>> existingChannelIds() async => const [];
  @override
  Future<void> deleteChannel(String channelId) async {}
  @override
  Future<List<PendingReminder>> pendingNotificationRequests() async => const [];
  @override
  Future<void> cancel(int id) async {}
  @override
  Future<void> cancelAll() async {}
  @override
  Future<void> scheduleWeekly(
    PlannedReminder item, {
    required bool exact,
    required tz.TZDateTime scheduledDate,
  }) async {}
}

/// The server, as far as these screens need it. [veteran] adds a second
/// device, a longer activity list and two AI connections.
http.Client _server({required bool veteran, required String name}) =>
    MockClient((request) async {
      http.Response json(Object body, [int status = 200]) => http.Response(
        body is String ? body : jsonEncode(body),
        status,
        headers: {'content-type': 'application/json'},
      );
      final nowMs = clock().millisecondsSinceEpoch;
      const hour = 3600000;
      switch (request.url.path) {
        case '/api/auth/features':
          return json('{"signup":true,"email":true}');
        case '/api/habits' || '/api/categories' || '/api/journal/prompts':
          return json('[]');
        case '/api/journals':
          return json(
            '[{"id":"j-main","name":"Journal","is_main":true,"updated_at":0}]',
          );
        case '/api/journal':
          return json('{"items":[],"total":0,"has_more":false,"tags":[]}');
        case '/api/auth/me':
          return json({
            'id': 1,
            'email': '${name.toLowerCase()}@example.com',
            'display_name': name,
            'sign_in_emails': true,
          });
        case '/api/auth/signup':
          return json({
            'detail':
                'Check your email: we sent you a link to confirm your address.',
          }, 202);
        case '/api/sync':
          return json(
            '{"cursor":1,"more":false,"database":{"id":"11111111-1111-4111-8111-111111111111","after_restore":"resend"},'
            '"changes":{"categories":[],"habits":[],"entries":[],"day_notes":[],"journal_prompts":[],"journal_entries":[]},"rejected":[]}',
          );
        case '/api/auth/sessions':
          return json([
            {
              'id': 's1',
              'device_name': 'Galaxy A15',
              'platform': 'android',
              'ip': '',
              'created_at': 0,
              'last_used_at': nowMs,
              'current': true,
            },
            if (veteran)
              {
                'id': 's2',
                'device_name': 'Chrome on Windows',
                'platform': 'web',
                'ip': '',
                'created_at': 0,
                'last_used_at': nowMs - 5 * hour,
                'current': false,
              },
          ]);
        case '/api/auth/activity':
          Map<String, Object?> item(
            int id,
            int ago,
            String kind,
            String title,
            String device,
            String platform,
          ) => {
            'id': id,
            'at': nowMs - ago * hour,
            'kind': kind,
            'title': title,
            'device': device,
            'platform': platform,
            'ip': '198.51.100.14',
            'count': 1,
            'current': id == 10,
          };
          return json({
            'items': [
              item(10, 0, 'sign_in', 'Signed in', 'Galaxy A15', 'android'),
              if (veteran) ...[
                item(9, 30, 'sign_in', 'Signed in', 'Chrome on Windows', 'web'),
                item(
                  8,
                  200,
                  'export',
                  'Exported your data',
                  'Chrome on Windows',
                  'web',
                ),
                item(
                  7,
                  400,
                  'password_changed',
                  'Password changed',
                  'Galaxy A15',
                  'android',
                ),
              ],
            ],
            'more': false,
          });
        case '/api/mcp/connections':
          return json({
            'server_url': 'https://web.habitspen.com/mcp',
            'max_connections': 20,
            'connections': [
              if (veteran) ...[
                {
                  'id': 'mcp-1',
                  'kind': 'oauth',
                  'name': 'Claude',
                  'client_id': 'hp_client_1',
                  'token_prefix': 'hp_mcp_a1',
                  'permissions': {
                    'can_log_habits': true,
                    'can_write_habits': true,
                    'can_read_journal': true,
                    'can_write_journal': true,
                    'can_archive_habits': false,
                  },
                  'created_at': nowMs - 90 * 24 * hour,
                  'last_used_at': nowMs - 2 * hour,
                  'last_ip': '198.51.100.14',
                  'expires_at': nowMs + hour,
                },
                {
                  'id': 'mcp-2',
                  'kind': 'key',
                  'name': 'Cursor Desktop',
                  'client_id': null,
                  'token_prefix': 'hp_pat_9z',
                  'permissions': {
                    'can_log_habits': true,
                    'can_write_habits': false,
                    'can_read_journal': false,
                    'can_write_journal': false,
                    'can_archive_habits': false,
                  },
                  'created_at': nowMs - 40 * 24 * hour,
                  'last_used_at': nowMs - 6 * 24 * hour,
                  'last_ip': '',
                  'expires_at': null,
                },
              ],
            ],
          });
      }
      throw http.ClientException('offline');
    });

Future<AppController> _controller({
  String? name,
  bool veteran = false,
  void Function(Repository)? fill,
}) async {
  final reminders = Reminders(platform: _FakeReminders());
  await reminders.init();
  final controller = AppController(
    repository: Repository(LocalDb.inMemory()),
    api: ApiClient(
      client: _server(veteran: veteran, name: name ?? 'Guest'),
    )..baseUrl = 'https://web.habitspen.com',
    reminders: reminders,
    authenticator: _Auth(),
  );
  if (name != null) {
    final db = controller.repository.db;
    db.setMeta('server_url', 'https://web.habitspen.com');
    db.setMeta('user_email', '${name.toLowerCase()}@example.com');
    db.setMeta('user_name', name);
    controller.api.token = 'token';
    controller.signedIn = true;
    controller.repository.onLocalChange = null;
    db.putJournal(
      const Journal(
        id: 'j-main',
        name: 'Journal',
        color: 'orange',
        isMain: true,
        updatedAt: 1,
      ),
      dirty: false,
      known: true,
    );
    fill?.call(controller.repository);
    db.markUploaded(db.dirtyRows());
    controller.sync.lastSyncedAt = clock().subtract(const Duration(minutes: 3));
  }
  return controller;
}

int _at(String day, int hour, int minute) {
  final d = DateTime.parse(day);
  return DateTime(d.year, d.month, d.day, hour, minute).millisecondsSinceEpoch;
}

/// Logs [habit] on every due day from its start to yesterday. [rate] is the
/// chance of success on a day [ago] days back (steadier as time goes on).
void _history(
  Repository repo,
  Random random,
  Habit habit, {
  required int days,
  required double Function(int ago) rate,
  String? until,
}) {
  final today = todayString();
  for (var ago = days; ago >= 1; ago--) {
    final day = addDays(today, -ago);
    if (until != null && day.compareTo(until) >= 0) break;
    final weekday = DateTime.parse(day).weekday - 1;
    if (habit.schedule.last.weekdays & (1 << weekday) == 0) continue;
    if (random.nextDouble() < rate(ago)) {
      final value = habit.kind == HabitKind.percent
          ? [50, 70, 80, 100, 100, 100][random.nextInt(6)]
          : 100;
      repo.logEntry(habit, day, value);
    } else if (habit.kind == HabitKind.avoid && random.nextDouble() < 0.6) {
      repo.logEntry(habit, day, 0); // a slip
    }
  }
}

// ------------------------------------------------------------ two weeks in

/// Aisha, 15 days in: two routines, six habits, getting steadier, four
/// journal entries and two notes. Today (Wed) is just under way.
void _fillTwoWeeks(Repository repo) {
  final today = todayString();
  final random = Random(14);
  final start = addDays(today, -15);
  final morning = repo.addCategory(
    'Morning',
    color: 'orange',
    startTime: '07:00',
    endTime: '08:00',
    icon: 'sunrise',
    weekdays: everyDay,
    sound: 'sunrise',
  );
  final evening = repo.addCategory(
    'Evening',
    color: 'violet',
    startTime: '21:30',
    endTime: '22:30',
    icon: 'moon',
    weekdays: everyDay,
    sound: 'soft_bell',
  );
  Habit add(
    String name,
    HabitKind kind,
    String color,
    String icon, {
    int weight = 2,
    List<HabitCategory> routines = const [],
    String tile = 'compact',
    int weekdays = everyDay,
    String? reminder,
  }) => repo.addHabit(
    name: name,
    kind: kind,
    weight: weight,
    weekdays: weekdays,
    startDate: start,
    color: color,
    icon: icon,
    tileSize: tile,
    categoryIds: [for (final r in routines) r.id],
    reminderTime: reminder,
  );

  final water = add(
    'Drink a glass of water',
    HabitKind.check,
    'aqua',
    'water',
    weight: 1,
    routines: [morning],
  );
  final stretch = add(
    'Stretch 10 min',
    HabitKind.check,
    'green',
    'walk',
    routines: [morning],
    tile: 'wide',
  );
  final read = add(
    'Read 15 pages',
    HabitKind.percent,
    'blue',
    'book',
    routines: [evening],
  );
  final phone = add(
    'No phone in bed',
    HabitKind.avoid,
    'magenta',
    'phone',
    weight: 3,
    routines: [evening],
  );
  final walk = add(
    'Evening walk',
    HabitKind.check,
    'yellow',
    'run',
    weekdays: 0x15 | 0x40,
    reminder: '18:30',
  ); // Mon, Wed, Fri, Sun
  final pray = add(
    'Fajr on time',
    HabitKind.check,
    'violet',
    'prayer',
    weight: 3,
    routines: [morning],
  );

  for (final h in [water, stretch, read, phone, walk, pray]) {
    _history(
      repo,
      random,
      h,
      days: 15,
      rate: (ago) => 0.55 + 0.35 * (1 - ago / 15),
    );
  }
  // A clean last three days for a small streak and crowns.
  for (final ago in [1, 2]) {
    for (final h in [water, stretch, read, phone, pray]) {
      repo.logEntry(h, addDays(today, -ago), 100);
    }
  }
  repo.logEntry(stretch, addDays(today, -4), 100, note: 'Hamstrings tight.');
  repo.logEntry(read, addDays(today, -1), 100, note: 'Atomic Habits, ch. 4');
  // Today so far: the morning half done.
  repo.logEntry(water, today, 100);
  repo.logEntry(pray, today, 100);

  final mainId = repo.mainJournal!.id;
  void entry(
    int ago,
    int h,
    String body,
    JournalMood mood, {
    List<String> tags = const [],
    String? habitId,
    String prompt = '',
  }) => repo.addJournalEntry(
    day: addDays(today, -ago),
    journalId: mainId,
    entryAt: _at(addDays(today, -ago), h, 10),
    body: body,
    mood: mood,
    tags: tags,
    habitId: habitId,
    promptText: prompt,
  );
  entry(
    14,
    22,
    'Day one. Picked six small things instead of twenty big ones.',
    JournalMood.good,
    tags: ['start'],
  );
  entry(
    9,
    21,
    'Skipped the walk, it rained all evening. Read instead.',
    JournalMood.okay,
    habitId: walk.id,
  );
  entry(
    5,
    22,
    'Phone stayed in the kitchen last night and I **actually slept**. #sleep',
    JournalMood.great,
    tags: ['sleep'],
    habitId: phone.id,
  );
  entry(
    1,
    22,
    'Two perfect days in a row. Small wins.',
    JournalMood.good,
    prompt: 'What are you proud of today?',
  );
}

// ------------------------------------------------------------ one year in

/// Bilal, 13 months in: 5 routines, 12 active and 4 archived habits, three
/// journals with ~250 entries, own prompts, long streaks. Wednesday evening.
void _fillOneYear(Repository repo) {
  final today = todayString();
  final random = Random(365);
  const days = 400;

  final morning = repo.addCategory(
    'Morning',
    color: 'orange',
    startTime: '06:00',
    endTime: '07:30',
    icon: 'sunrise',
    weekdays: everyDay,
    sound: 'sunrise',
    vibration: 'heartbeat',
  );
  final work = repo.addCategory(
    'Deep work',
    color: 'blue',
    startTime: '09:30',
    endTime: '12:30',
    icon: 'sun',
    weekdays: 0x1F,
    sound: 'chime',
    vibration: 'pulse',
  );
  final gym = repo.addCategory(
    'Gym',
    color: 'red',
    startTime: '17:30',
    endTime: '18:45',
    icon: 'clock',
    weekdays: 0x15,
    sound: 'marimba',
    vibration: 'rapid',
  );
  final evening = repo.addCategory(
    'Wind down',
    color: 'violet',
    startTime: '21:30',
    endTime: '22:45',
    icon: 'moon',
    weekdays: everyDay,
    sound: 'soft_bell',
    vibration: 'long_wave',
  );
  repo.addCategory('Weekend', color: 'green', icon: 'sun', weekdays: 0x60);

  Habit add(
    String name,
    HabitKind kind,
    String color,
    String icon,
    int ago, {
    int weight = 2,
    List<HabitCategory> routines = const [],
    String tile = 'compact',
    int weekdays = everyDay,
    String description = '',
    String? reminder,
  }) => repo.addHabit(
    name: name,
    kind: kind,
    weight: weight,
    weekdays: weekdays,
    startDate: addDays(today, -ago),
    color: color,
    icon: icon,
    tileSize: tile,
    categoryIds: [for (final r in routines) r.id],
    description: description,
    reminderTime: reminder,
  );

  // Habits that lasted the whole year.
  final fajr = add(
    'Fajr on time',
    HabitKind.check,
    'violet',
    'prayer',
    days,
    weight: 3,
    routines: [morning],
    tile: 'wide',
  );
  final water = add(
    '2 L of water',
    HabitKind.percent,
    'aqua',
    'water',
    days,
    weight: 1,
    routines: [morning, work],
  );
  final read = add(
    'Read 20 pages',
    HabitKind.percent,
    'blue',
    'book',
    days,
    routines: [evening],
    description: 'Non-fiction before bed',
  );
  final noSugar = add(
    'No sugar',
    HabitKind.avoid,
    'green',
    'shield',
    days,
    routines: [work],
    description: 'Fruit is fine',
  );
  // Picked up along the way.
  final lift = add(
    'Lift weights',
    HabitKind.check,
    'red',
    'dumbbell',
    300,
    weight: 3,
    routines: [gym],
    weekdays: 0x15,
    tile: 'wide',
  );
  final deep = add(
    '2 h focused work',
    HabitKind.percent,
    'blue',
    'laptop',
    280,
    weight: 3,
    routines: [work],
    weekdays: 0x1F,
  );
  final journal = add(
    'Journal',
    HabitKind.check,
    'yellow',
    'pencil',
    260,
    routines: [evening],
  );
  final screens = add(
    'No screens after 10',
    HabitKind.avoid,
    'magenta',
    'phone',
    220,
    routines: [evening],
  );
  final budget = add(
    'Log spending',
    HabitKind.check,
    'gray',
    'wallet',
    180,
    weight: 1,
    reminder: '20:00',
  );
  final vitamins = add(
    'Vitamins',
    HabitKind.check,
    'orange',
    'pill',
    150,
    weight: 1,
    routines: [morning],
  );
  final walk = add(
    '10k steps',
    HabitKind.percent,
    'green',
    'walk',
    120,
    routines: [],
  );
  final clean = add(
    'Tidy the flat',
    HabitKind.check,
    'aqua',
    'broom',
    90,
    weekdays: 0x60,
    description: 'Saturday & Sunday',
  );

  // Tried and stopped: archived, history kept.
  final coffee = add(
    'No coffee after 2 pm',
    HabitKind.avoid,
    'yellow',
    'coffee',
    days,
  );
  final guitar = add(
    'Guitar practice',
    HabitKind.check,
    'magenta',
    'music',
    340,
    weekdays: 0x2A,
  );
  final course = add(
    'Spanish lesson',
    HabitKind.check,
    'orange',
    'graduation',
    250,
  );
  final run = add(
    'Morning run',
    HabitKind.check,
    'red',
    'run',
    days,
    routines: [morning],
  );

  double steady(int ago) => 0.5 + 0.42 * (1 - ago / days);
  for (final h in [
    fajr,
    water,
    read,
    noSugar,
    lift,
    deep,
    journal,
    screens,
    budget,
    vitamins,
    walk,
    clean,
  ]) {
    final age = DateTime.parse(today)
        .difference(DateTime.parse(h.schedule.first.start))
        .inDays;
    _history(repo, random, h, days: age, rate: steady);
  }
  final archivedOn = {
    coffee: addDays(today, -200),
    guitar: addDays(today, -150),
    course: addDays(today, -60),
    run: addDays(today, -120),
  };
  archivedOn.forEach((h, until) {
    final age = DateTime.parse(today)
        .difference(DateTime.parse(h.schedule.first.start))
        .inDays;
    _history(repo, random, h, days: age, rate: (_) => 0.5, until: until);
  });
  // A long unbroken streak on Fajr and a recent perfect run of days.
  for (var ago = 87; ago >= 1; ago--) {
    repo.logEntry(fajr, addDays(today, -ago), 100);
  }
  for (final ago in [1, 2, 3]) {
    final day = addDays(today, -ago);
    for (final h in [
      water,
      read,
      noSugar,
      journal,
      screens,
      budget,
      vitamins,
      walk,
    ]) {
      repo.logEntry(h, day, 100);
    }
    if (DateTime.parse(day).weekday <= 5) repo.logEntry(deep, day, 100);
    if (const [1, 3, 5].contains(DateTime.parse(day).weekday)) {
      repo.logEntry(lift, day, 100);
    }
  }
  repo.logEntry(lift, addDays(today, -2), 100, note: 'Deadlift PR: 140 kg');
  repo.logEntry(read, addDays(today, -3), 100, note: 'Finished "Deep Work".');
  repo.logEntry(fajr, addDays(today, -30), 100, note: '60 days in a row!');
  repo.setDayNote(addDays(today, -1), 'Long day, but kept everything.');
  // Today: most of the day done, the evening still to go.
  for (final h in [fajr, vitamins, noSugar, budget]) {
    repo.logEntry(h, today, 100);
  }
  repo.logEntry(water, today, 80);
  repo.logEntry(deep, today, 100);
  repo.logEntry(walk, today, 60);
  repo.logEntry(lift, today, 100);
  for (final h in archivedOn.keys) {
    repo.archiveHabit(h, archivedOn[h]!);
  }

  // Journals, prompts and a year of entries.
  final mainId = repo.mainJournal!.id;
  final workJ = repo.addJournal('Work', color: 'blue');
  final thanks = repo.addJournal('Gratitude', color: 'green');
  repo.addJournalPrompt('What did I avoid today, and why?');
  repo.addJournalPrompt('One thing I learned at work');
  const notes = [
    ('Good session at the gym, felt strong.', JournalMood.great, ['gym']),
    ('Slept badly. Kept the basics anyway.', JournalMood.low, ['sleep']),
    ('Quiet day. Read on the balcony.', JournalMood.good, ['reading']),
    (
      'Too much screen time tonight. Tomorrow phone goes in the drawer.',
      JournalMood.okay,
      ['screens'],
    ),
    (
      'Family dinner, skipped the gym. Worth it.',
      JournalMood.great,
      ['family'],
    ),
    (
      'Stressful deadline. **Breathing** helped.',
      JournalMood.rough,
      ['work', 'stress'],
    ),
  ];
  const workNotes = [
    'Shipped the release. Deep-work blocks made the difference.',
    'Meetings ate the morning. Block 9:30-12:30 again tomorrow.',
    'Mentored a new teammate. Good questions.',
  ];
  const thanksNotes = [
    'Grateful for a long walk with my brother.',
    'Grateful for rain after a hot week.',
    'Grateful for a quiet morning before everyone woke up.',
  ];
  for (var ago = days - 10; ago >= 1; ago--) {
    final day = addDays(today, -ago);
    final roll = random.nextDouble();
    if (roll < 0.42) {
      final n = notes[random.nextInt(notes.length)];
      repo.addJournalEntry(
        day: day,
        journalId: mainId,
        entryAt: _at(day, 22, random.nextInt(50)),
        body: n.$1,
        mood: n.$2,
        tags: n.$3,
        habitId: n.$3.contains('gym')
            ? lift.id
            : n.$3.contains('reading')
            ? read.id
            : null,
        categoryId: n.$3.contains('screens') ? evening.id : null,
      );
    } else if (roll < 0.55 && ago < 280) {
      repo.addJournalEntry(
        day: day,
        journalId: workJ.id,
        entryAt: _at(day, 18, random.nextInt(50)),
        body: workNotes[random.nextInt(workNotes.length)],
        mood: JournalMood.good,
        tags: const ['work'],
        promptText: 'One thing I learned at work',
      );
    } else if (roll < 0.66) {
      repo.addJournalEntry(
        day: day,
        journalId: thanks.id,
        entryAt: _at(day, 7, random.nextInt(50)),
        body: thanksNotes[random.nextInt(thanksNotes.length)],
        mood: JournalMood.great,
        tags: const ['gratitude'],
      );
    }
  }
  repo.db.putJournalEntry(
    JournalEntry(
      id: 'ai-entry',
      day: today,
      journalId: mainId,
      entryAt: _at(today, 19, 5),
      title: 'Gym, logged by Claude',
      body: 'Logged *Lift weights* after the session: squats 5x5 at 110 kg.',
      mood: JournalMood.great,
      tags: const ['gym'],
      habitId: lift.id,
      sourceLabel: 'Claude',
      updatedAt: _at(today, 19, 5),
    ),
    dirty: false,
    known: true,
  );
}

// ------------------------------------------------------------ rendering

Future<void> _loadFonts() async {
  Future<ByteData> bytes(String path) async =>
      ByteData.sublistView(File(path).readAsBytesSync());

  final outfit = FontLoader(HpFonts.display);
  for (final weight in ['Light', 'Regular', 'Medium', 'SemiBold']) {
    outfit.addFont(bytes('assets/fonts/Outfit-$weight.ttf'));
  }
  await outfit.load();
  final urbanist = FontLoader(HpFonts.body);
  for (final weight in ['Regular', 'Medium', 'SemiBold', 'Bold']) {
    urbanist.addFont(bytes('assets/fonts/Urbanist-$weight.ttf'));
  }
  await urbanist.load();
  final root =
      Platform.environment['FLUTTER_ROOT'] ??
      File(Platform.resolvedExecutable).parent.parent.parent.parent.parent.path;
  final icons = FontLoader('MaterialIcons');
  icons.addFont(
    bytes('$root/bin/cache/artifacts/material_fonts/MaterialIcons-Regular.otf'),
  );
  await icons.load();
}

final _boundary = GlobalKey();

Future<void> _show(WidgetTester tester, AppController controller) async {
  tester.view.physicalSize = _size;
  tester.view.devicePixelRatio = _ratio;
  tester.view.padding = const FakeViewPadding(top: 118, bottom: 63);
  tester.view.viewPadding = const FakeViewPadding(top: 118, bottom: 63);
  addTearDown(tester.view.reset);
  addTearDown(controller.sync.stop);
  await tester.pumpWidget(
    RepaintBoundary(
      key: _boundary,
      child: HabitsApp(key: UniqueKey(), controller: controller),
    ),
  );
  await tester.pumpAndSettle();
}

Future<void> _shot(WidgetTester tester, String name) async {
  await tester.pumpAndSettle();
  await tester.runAsync(() async {
    final boundary =
        _boundary.currentContext!.findRenderObject()! as RenderRepaintBoundary;
    final image = await boundary.toImage(pixelRatio: _ratio);
    final data = await image.toByteData(format: ui.ImageByteFormat.png);
    File('$_out/$name.png')
      ..createSync(recursive: true)
      ..writeAsBytesSync(data!.buffer.asUint8List());
  });
}

Future<void> _tap(WidgetTester tester, Finder finder) async {
  await tester.ensureVisible(finder.first);
  await tester.pumpAndSettle();
  await tester.tap(finder.first);
  await tester.pumpAndSettle();
}

Future<void> _key(WidgetTester tester, String key) =>
    _tap(tester, find.byKey(ValueKey(key)));

Future<void> _tab(WidgetTester tester, String label) =>
    _key(tester, 'hp-nav-${label.toLowerCase()}');

Future<void> _scroll(WidgetTester tester, double by, {Finder? on}) async {
  await tester.drag(on ?? find.byType(Scrollable).first, Offset(0, -by));
  await tester.pumpAndSettle();
}

/// Android's Back.
Future<void> _back(WidgetTester tester) async {
  // ignore: invalid_use_of_protected_member, invalid_use_of_visible_for_testing_member
  await tester.binding.handlePopRoute();
  await tester.pumpAndSettle();
}

Future<void> _type(WidgetTester tester, String label, String text) =>
    tester.enterText(
      find.descendant(
        of: find.widgetWithText(HpAuthField, label),
        matching: find.byType(TextField),
      ),
      text,
    );

/// Today, Tiles, a habit page, Journal, Stats and Settings, as one person
/// with data sees them. [dir] is the folder, [habit] the habit page to open,
/// [routine] the routine card to open on Today.
Future<void> _tour(
  WidgetTester tester,
  AppController ctrl,
  String dir,
  String habit,
  String routine,
) async {
  final repo = ctrl.repository;
  await _show(tester, ctrl);
  await _shot(tester, '$dir/01-today-top');
  await _scroll(tester, 560);
  await _shot(tester, '$dir/02-today-habits');
  await _scroll(tester, 700);
  await _shot(tester, '$dir/03-today-bottom');
  await _scroll(tester, -3000);

  await _key(tester, 'hp-routine-current');
  final open = repo.categories.firstWhere((c) => c.name == routine);
  await _key(tester, 'hp-routine-header-${open.id}');
  await _scroll(tester, -3000);
  await _shot(tester, '$dir/04-today-routine-open');
  await _key(tester, 'hp-routine-header-${open.id}');
  await _scroll(tester, -3000);
  await _key(tester, 'hp-today-cal-toggle');
  await _shot(tester, '$dir/05-today-month-calendar');
  await _key(tester, 'hp-today-cal-toggle');
  await _key(tester, 'hp-today-fab');
  await _shot(tester, '$dir/06-create-menu');
  await tester.tap(
    find.byKey(const ValueKey('hp-create-scrim')),
    warnIfMissed: false,
  );
  await tester.pumpAndSettle();

  await _tab(tester, 'Tiles');
  await _shot(tester, '$dir/07-tiles-habits');
  await _scroll(tester, 900);
  await _shot(tester, '$dir/08-tiles-habits-lower');
  await _scroll(tester, -3000);
  await _tap(tester, find.text('Routines'));
  await _shot(tester, '$dir/09-tiles-routines');
  await _tap(tester, find.text('Habits'));
  await _tap(tester, find.text(habit));
  await _shot(tester, '$dir/10-habit-editor');
  await _scroll(tester, 700, on: find.byType(Scrollable).last);
  await _shot(tester, '$dir/11-habit-editor-lower');
  await _tap(tester, find.text('Cancel'));

  await _tab(tester, 'Today');
  await _scroll(tester, 560);
  await _tap(tester, find.text(habit));
  await _shot(tester, '$dir/12-habit-page');
  await _scroll(tester, 760);
  await _shot(tester, '$dir/13-habit-page-lower');
  await _back(tester);

  await _tab(tester, 'Journal');
  await _shot(tester, '$dir/14-journal');
  await _scroll(tester, 900);
  await _shot(tester, '$dir/15-journal-lower');
  await _scroll(tester, -3000);
  await _key(tester, 'hp-journal-switcher-btn');
  await _shot(tester, '$dir/16-journal-switcher');
  await tester.tapAt(const Offset(200, 120));
  await tester.pumpAndSettle();
  await _key(tester, 'hp-journal-new');
  await _shot(tester, '$dir/17-journal-composer');
  await _key(tester, 'hp-composer-cancel');

  await _tab(tester, 'Stats');
  await _shot(tester, '$dir/18-stats');
  final stats = find
      .descendant(
        of: find.byType(StatsScreen),
        matching: find.byType(Scrollable),
      )
      .first;
  await _scroll(tester, 700, on: stats);
  await _shot(tester, '$dir/19-stats-trends');
  await _scroll(tester, 900, on: stats);
  await _shot(tester, '$dir/20-stats-by-habit');
  await _scroll(tester, 900, on: stats);
  await _shot(tester, '$dir/21-stats-mood');

  await _tab(tester, 'Settings');
  await _shot(tester, '$dir/22-settings');
  for (final (row, shot) in const [
    ('appearance', '23-settings-appearance'),
    ('notifications', '24-settings-notifications'),
    ('privacy', '25-settings-privacy'),
    ('data', '26-settings-data'),
    ('ai', '27-settings-ai'),
  ]) {
    await _key(tester, 'hp-settings-row-$row');
    await _shot(tester, '$dir/$shot');
    await _back(tester);
  }
}

void main() {
  setUpAll(_loadFonts);
  // ignore: invalid_use_of_visible_for_testing_member
  setUp(() => FlutterSecureStorage.setMockInitialValues({}));

  void pin(int hour, int minute) {
    clock = () => DateTime(2026, 12, 16, hour, minute);
    addTearDown(() => clock = DateTime.now);
  }

  testWidgets('1 new user: welcome, log in, sign up', (tester) async {
    pin(9, 5);
    const dir = '1-new-user';
    await _show(tester, await _controller());
    // Capture the deterministic 100% "Perfect day" frame on the welcome preview.
    await _key(tester, 'hp-check-welcome-demo-read');
    await tester.pump(const Duration(milliseconds: 950));
    await _shot(tester, '$dir/01-welcome');
    await _key(tester, 'hp-welcome-login');
    await _shot(tester, '$dir/02-log-in');
    await _tap(tester, find.text('Sign up'));
    await _shot(tester, '$dir/03-sign-up');
    await _type(tester, 'Name (optional)', 'Sara');
    await _type(tester, 'Email', 'sara@example.com');
    await _type(tester, 'Password', 'a good password');
    await _tap(tester, find.widgetWithText(HpMainButton, 'Create account'));
    await _shot(tester, '$dir/04-sign-up-check-email');
  });

  testWidgets('1 new user: empty guest app & first editors', (tester) async {
    pin(9, 5);
    const dir = '1-new-user';
    final guest = await _controller();
    await _show(tester, guest);
    await _key(tester, 'hp-welcome-guest');
    await _shot(tester, '$dir/05-today-empty');
    await _key(tester, 'hp-today-fab');
    await _shot(tester, '$dir/06-create-menu');
    await _key(tester, 'hp-create-habit');
    await _shot(tester, '$dir/07-new-habit');
    await _scroll(tester, 700, on: find.byType(Scrollable).last);
    await _shot(tester, '$dir/08-new-habit-lower');
    await _tap(tester, find.text('Cancel'));
    await _key(tester, 'hp-today-fab');
    await _key(tester, 'hp-create-routine');
    await _shot(tester, '$dir/09-new-routine');
    await _tap(tester, find.text('Cancel'));

    for (final (tab, shot) in const [
      ('Tiles', '10-tiles-empty'),
      ('Journal', '11-journal-empty'),
      ('Stats', '12-stats-empty'),
      ('Settings', '13-settings-guest'),
    ]) {
      await _tab(tester, tab);
      await _shot(tester, '$dir/$shot');
    }
    await _key(tester, 'hp-settings-profile-card');
    await _shot(tester, '$dir/14-settings-guest-account');
    await _back(tester);
    await _key(tester, 'hp-settings-row-data');
    await _shot(tester, '$dir/15-settings-guest-data');
    await _back(tester);
    await _key(tester, 'hp-settings-row-appearance');
    await _shot(tester, '$dir/16-settings-appearance');
    await _back(tester);

    // The same person a few minutes later: three habits, one ticked.
    final repo = guest.repository;
    final today = todayString();
    final morning = repo.addCategory(
      'Morning',
      color: 'orange',
      startTime: '07:00',
      icon: 'sunrise',
      weekdays: everyDay,
    );
    final water = repo.addHabit(
      name: 'Drink water',
      kind: HabitKind.check,
      weight: 1,
      weekdays: everyDay,
      startDate: today,
      icon: 'water',
      color: 'aqua',
      categoryIds: [morning.id],
    );
    repo.addHabit(
      name: 'Read 10 pages',
      kind: HabitKind.percent,
      weight: 2,
      weekdays: everyDay,
      startDate: today,
      icon: 'book',
      color: 'blue',
    );
    repo.addHabit(
      name: 'No phone in bed',
      kind: HabitKind.avoid,
      weight: 2,
      weekdays: everyDay,
      startDate: today,
      icon: 'phone',
      color: 'magenta',
    );
    repo.logEntry(water, today, 100);
    await tester.pumpAndSettle();
    await _tab(tester, 'Today');
    await _shot(tester, '$dir/17-today-first-habits');
    await _scroll(tester, 560);
    await _shot(tester, '$dir/18-today-first-habits-lower');
    await _tab(tester, 'Stats');
    await _shot(tester, '$dir/19-stats-day-one');
  });

  testWidgets('2 two weeks in', (tester) async {
    pin(7, 40);
    final ctrl = await _controller(name: 'Aisha', fill: _fillTwoWeeks);
    await _tour(tester, ctrl, '2-two-weeks', 'Stretch 10 min', 'Morning');
  });

  testWidgets('3 one year in', (tester) async {
    pin(20, 50);
    final ctrl = await _controller(
      name: 'Bilal',
      veteran: true,
      fill: _fillOneYear,
    );
    await _tour(tester, ctrl, '3-one-year', 'Fajr on time', 'Wind down');
  });

  testWidgets('3 one year in: archived habits, journal search & themes', (
    tester,
  ) async {
    pin(20, 50);
    const dir = '3-one-year';
    for (final theme in HpThemeId.values) {
      final ctrl = await _controller(
        name: 'Bilal',
        veteran: true,
        fill: _fillOneYear,
      );
      ctrl.selectTheme(theme);
      await _show(tester, ctrl);
      await _shot(tester, '$dir/30-theme-${theme.name}-today');
      if (theme != HpThemeId.light) continue;
      await _tab(tester, 'Tiles');
      await tester.scrollUntilVisible(find.textContaining('Archived'), 500);
      await _tap(tester, find.textContaining('Archived'));
      await tester.ensureVisible(find.textContaining('Archived'));
      await tester.pumpAndSettle();
      await _shot(tester, '$dir/28-tiles-archived');
      await _tab(tester, 'Journal');
      await _key(tester, 'hp-journal-search-toggle');
      await tester.enterText(
        find.descendant(
          of: find.byKey(const ValueKey('hp-journal-search')),
          matching: find.byType(TextField),
          matchRoot: true,
        ),
        'gym',
      );
      await tester.pumpAndSettle();
      FocusManager.instance.primaryFocus?.unfocus();
      await _shot(tester, '$dir/29-journal-search');
    }
  });
}
