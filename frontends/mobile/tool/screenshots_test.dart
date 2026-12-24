// Renders every screen with sample data to PNG files, to look at the design
// without a phone (and for store screenshots). Not part of the normal test
// run; start it explicitly:
//
//   flutter test tool/screenshots_test.dart --dart-define=SHOTS_DIR=<folder>
//
// Without SHOTS_DIR the images go to build/screenshots.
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
import 'package:habits/data/system_channel.dart';
import 'package:habits/core/dates.dart';
import 'package:habits/core/models.dart';
import 'package:habits/data/api_client.dart';
import 'package:habits/data/app_lock.dart';
import 'package:habits/data/backup.dart';
import 'package:habits/data/backup_files.dart';
import 'package:habits/data/local_db.dart';
import 'package:habits/data/reminders.dart';
import 'package:habits/data/repository.dart';
import 'package:habits/main.dart';
import 'package:habits/ui/account_screens.dart';
import 'package:habits/ui/home_shell.dart';
import 'package:habits/ui/hp_controls.dart';
import 'package:habits/ui/hp_icons.dart';
import 'package:habits/ui/hp_theme.dart';
import 'package:habits/ui/lock_screen.dart';
import 'package:habits/ui/stats_screen.dart';
import 'package:habits/ui/welcome_back_screen.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:timezone/data/latest_all.dart' as tzdata;
import 'package:timezone/timezone.dart' as tz;

const _out = String.fromEnvironment(
  'SHOTS_DIR',
  defaultValue: 'build/screenshots',
);

/// A Pixel 7: 1080 x 2400 pixels (~411 logical px wide, close to 390 px canvas).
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

http.Client _server() => MockClient((request) async {
  http.Response json(String body, [int status = 200]) => http.Response(
    body,
    status,
    headers: {'content-type': 'application/json'},
  );
  final nowMs = DateTime.now().millisecondsSinceEpoch;
  switch (request.url.path) {
    case '/api/auth/features':
      return json('{"signup":true,"email":true}');
    case '/api/auth/login':
      return json(
        '{"user":{"id":1,"email":"me@example.com","display_name":"Sharjeel"},'
        '"session_id":"s1","token":"token"}',
      );
    case '/api/habits' || '/api/categories' || '/api/journal/prompts':
      return json('[]');
    case '/api/journals':
      return json(
        '[{"id":"j-main","name":"Journal","is_main":true,"updated_at":0}]',
      );
    case '/api/journal':
      return json('{"items":[],"total":0,"has_more":false,"tags":[]}');
    case '/api/auth/logout':
      return http.Response('', 204);
    case '/api/auth/me':
      return json(
        '{"id":1,"email":"me@example.com","display_name":"Sharjeel",'
        '"sign_in_emails":true}',
      );
    case '/api/auth/password/code':
      final code = (jsonDecode(request.body) as Map)['code'];
      return code == '123456'
          ? json('{"token":"secret","email":"sam@example.com"}')
          : json(
              '{"detail":"That code isn\'t right, or it ran out. 4 tries '
              'left.","code":"code_wrong"}',
              400,
            );
    case '/api/auth/signup':
      return json(
        '{"detail":"Check your email: we sent you a link to confirm your '
        'address."}',
        202,
      );
    case '/api/auth/password/forgot':
      return json(
        '{"detail":"If that address has an account, we sent it a 6-digit '
        'code to choose a new password. Check your email."}',
        202,
      );
    case '/api/sync':
      return json(
        '{"cursor":1,"more":false,"database":{"id":"11111111-1111-4111-8111-111111111111","after_restore":"resend"},'
        '"changes":{"categories":[],"habits":[],"entries":[],"day_notes":[],"journal_prompts":[],"journal_entries":[]},"rejected":[]}',
      );
    case '/api/auth/sessions':
      return json(
        '[{"id":"s1","device_name":"Pixel 7","platform":"android","ip":"",'
        '"created_at":0,"last_used_at":$nowMs,'
        '"current":true},{"id":"s2","device_name":"Chrome on Windows",'
        '"platform":"web","ip":"","created_at":0,"last_used_at":'
        '${nowMs - 3600000},"current":false}]',
      );
    case '/api/auth/activity':
      final items = [
        {
          'id': 10,
          'at': nowMs - 10 * 60000,
          'kind': 'sign_in',
          'title': 'Signed in',
          'device': 'Pixel 7',
          'platform': 'android',
          'ip': '198.51.100.14',
          'count': 1,
          'current': true,
        },
        {
          'id': 9,
          'at': nowMs - 4 * 3600000,
          'kind': 'sign_in_failed',
          'title': '2 failed sign-ins',
          'device': 'Chrome on Windows',
          'platform': 'web',
          'ip': '203.0.113.42',
          'count': 2,
          'current': false,
        },
        {
          'id': 8,
          'at': nowMs - 26 * 3600000,
          'kind': 'sign_in',
          'title': 'Signed in',
          'device': 'Chrome on Windows',
          'platform': 'web',
          'ip': '198.51.100.14',
          'count': 1,
          'current': false,
        },
        {
          'id': 7,
          'at': nowMs - 72 * 3600000,
          'kind': 'password_changed',
          'title': 'Password changed',
          'device': 'Pixel 7',
          'platform': 'android',
          'ip': '198.51.100.14',
          'count': 1,
          'current': false,
        },
        {
          'id': 6,
          'at': nowMs - 120 * 3600000,
          'kind': 'sign_in',
          'title': 'Signed in',
          'device': 'Firefox on Linux',
          'platform': 'web',
          'ip': '198.51.100.8',
          'count': 1,
          'current': false,
        },
        {
          'id': 5,
          'at': nowMs - 190 * 3600000,
          'kind': 'sign_out_other',
          'title': 'Signed out other devices',
          'device': 'Pixel 7',
          'platform': 'android',
          'ip': '198.51.100.14',
          'count': 1,
          'current': false,
        },
      ];
      return json(jsonEncode({'items': items, 'more': false}));
    case '/api/mcp/connections':
      return json(
        jsonEncode({
          'server_url': 'https://web.habitspen.com/mcp',
          'max_connections': 20,
          'connections': [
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
                'can_write_journal': false,
                'can_archive_habits': false,
              },
              'created_at': nowMs - 2 * 86400000,
              'last_used_at': nowMs - 5 * 60000,
              'last_ip': '198.51.100.14',
              'expires_at': nowMs + 3600000,
            },
            {
              'id': 'mcp-2',
              'kind': 'key',
              'name': 'Cursor Desktop',
              'client_id': null,
              'token_prefix': 'hp_pat_9z',
              'permissions': {
                'can_log_habits': true,
                'can_write_habits': true,
                'can_read_journal': false,
                'can_write_journal': false,
                'can_archive_habits': false,
              },
              'created_at': nowMs - 7 * 86400000,
              'last_used_at': null,
              'last_ip': '',
              'expires_at': null,
            },
          ],
        }),
      );
  }
  throw http.ClientException('offline');
});

Future<AppController> _controller({
  bool signedIn = true,
  void Function(Repository) fill = _fill,
}) async {
  final reminders = Reminders(platform: _FakeReminders());
  await reminders.init();
  final controller = AppController(
    repository: Repository(LocalDb.inMemory()),
    api: ApiClient(client: _server())..baseUrl = 'https://web.habitspen.com',
    reminders: reminders,
    authenticator: _Auth(),
  );
  if (signedIn) {
    final db = controller.repository.db;
    db.setMeta('server_url', 'https://web.habitspen.com');
    db.setMeta('user_email', 'me@example.com');
    db.setMeta('user_name', 'Sharjeel');
    controller.api.token = 'token';
    controller.signedIn = true;
    controller.repository.onLocalChange = null;
    fill(controller.repository);
    // Mark seeded data uploaded so Stats' Synced button shows "Synced".
    db.markUploaded(db.dirtyRows());
  }
  return controller;
}

/// Three months of realistic history matching the Habits Pen sample account:
/// Morning / Midday / Evening routines with reminder sounds & vibrations,
/// custom icons, compact & wide tiles, archived habit, streaks, notes, and
/// perfect days earlier this week so gold crowns appear.
void _fill(Repository repo) {
  final today = todayString();
  final random = Random(7);
  final morning = repo.addCategory(
    'Morning',
    color: 'orange',
    startTime: '06:30',
    endTime: '08:00',
    icon: 'sunrise',
    weekdays: everyDay,
    sound: 'sunrise',
    vibration: 'heartbeat',
  );
  final midday = repo.addCategory(
    'Midday reset',
    color: 'aqua',
    startTime: '13:00',
    endTime: '17:00',
    icon: 'sun',
    weekdays: 0x1F,
    sound: 'chime',
    vibration: 'pulse',
  );
  final evening = repo.addCategory(
    'Wind down',
    color: 'violet',
    startTime: '21:00',
    endTime: '22:30',
    icon: 'moon',
    weekdays: everyDay,
    sound: 'soft_bell',
    vibration: 'long_wave',
  );

  Habit add(
    String name,
    HabitKind kind,
    String color, {
    int weight = 2,
    String icon = '',
    String tileSize = 'compact',
    List<HabitCategory> routines = const [],
    String description = '',
    int weekdays = everyDay,
    String? reminderTime,
  }) => repo.addHabit(
    name: name,
    kind: kind,
    weight: weight,
    weekdays: weekdays,
    startDate: addDays(today, -100),
    color: color,
    icon: icon,
    tileSize: tileSize,
    categoryIds: [for (final r in routines) r.id],
    description: description,
    reminderTime: reminderTime,
  );

  final run = add(
    'Morning run',
    HabitKind.check,
    'orange',
    weight: 3,
    icon: 'run',
    tileSize: 'wide',
    routines: [morning],
    reminderTime: '06:45',
  );
  final water = add(
    'Drink water',
    HabitKind.check,
    'aqua',
    weight: 1,
    icon: 'water',
    routines: [morning, midday],
  );
  final meditate = add(
    'Meditate',
    HabitKind.check,
    'violet',
    icon: 'calm',
    routines: [morning],
  );
  final read = add(
    'Read 20 pages',
    HabitKind.percent,
    'blue',
    icon: 'book',
    tileSize: 'compact',
    routines: [evening],
    description: 'Non-fiction before bed',
  );
  final sugar = add(
    'No sugar',
    HabitKind.avoid,
    'green',
    icon: 'shield',
    routines: [midday],
    description: 'Fruit is fine',
  );
  final phone = add(
    'No phone after 11',
    HabitKind.avoid,
    'magenta',
    icon: 'phone',
    routines: [evening],
  );
  final journal = add(
    'Evening journal',
    HabitKind.check,
    'yellow',
    weight: 1,
    icon: 'pen',
  );
  repo.archiveHabit(journal, addDays(today, -12));

  final habits = [run, water, meditate, read, sugar, phone];
  for (var ago = 100; ago >= 1; ago--) {
    final day = addDays(today, -ago);
    final steadiness = 0.58 + 0.36 * (1 - ago / 100);
    for (final habit in habits) {
      if (random.nextDouble() > steadiness + (ago < 15 ? 0.08 : 0)) {
        if (habit.kind == HabitKind.avoid && random.nextBool()) {
          repo.logEntry(habit, day, 0);
        }
        continue;
      }
      final value = habit.kind == HabitKind.percent
          ? [40, 60, 80, 100, 100][random.nextInt(5)]
          : 100;
      repo.logEntry(habit, day, value);
    }
  }
  // Make yesterday and 2 days ago exact 100% perfect days for crowns & streak!
  for (final ago in [1, 2]) {
    final day = addDays(today, -ago);
    for (final h in habits) {
      repo.logEntry(h, day, 100);
    }
  }
  // Strong unbroken streak on Morning run.
  for (var ago = 14; ago >= 1; ago--) {
    repo.logEntry(run, addDays(today, -ago), 100);
  }
  repo.logEntry(run, addDays(today, -3), 100, note: 'New route by the river.');
  repo.logEntry(run, addDays(today, -7), 100, note: '5 km easy pace.');
  repo.logEntry(read, addDays(today, -2), 100, note: 'Finished part two.');

  // Today, in progress (~65%).
  repo.logEntry(run, today, 100);
  repo.logEntry(water, today, 100);
  repo.logEntry(read, today, 60);
  repo.logEntry(sugar, today, 100);

  // Journals & Journal entries + custom prompt for Journal, Habit Detail, and Stats Mood.
  const mainJ = Journal(
    id: 'j-main',
    name: 'Journal',
    color: 'orange',
    isMain: true,
    updatedAt: 1,
  );
  const workJ = Journal(
    id: 'j-work',
    name: 'Work',
    color: 'blue',
    isMain: false,
    position: 1,
    updatedAt: 1,
  );
  repo.db.putJournal(mainJ, dirty: false, known: true);
  repo.db.putJournal(workJ, dirty: false, known: true);
  repo.addJournalPrompt('What gave you energy today?');
  repo.addJournalEntry(
    day: today,
    journalId: mainJ.id,
    entryAt: DateTime.now()
        .subtract(const Duration(hours: 2))
        .millisecondsSinceEpoch,
    title: 'River run',
    body: '**Strong morning run** by the river. #fitness\n- Kept a steady pace\n- Felt clear-headed after',
    mood: JournalMood.great,
    tags: const ['fitness', 'morning'],
    habitId: run.id,
    promptText:
        'When did your energy feel highest today, and what were you doing?',
  );
  repo.db.putJournalEntry(
    JournalEntry(
      id: 'sample-ai-entry',
      day: addDays(today, -1),
      journalId: workJ.id,
      entryAt: DateTime.now()
          .subtract(const Duration(days: 1, hours: 3))
          .millisecondsSinceEpoch,
      title: 'Reading before bed',
      body: 'Completed all habits yesterday. *Reading before bed* helped wind down. #reading',
      mood: JournalMood.good,
      tags: const ['evening', 'reading'],
      habitId: read.id,
      sourceLabel: 'Claude',
      updatedAt: DateTime.now().millisecondsSinceEpoch,
    ),
    dirty: false,
    known: true,
  );
  repo.addJournalEntry(
    day: addDays(today, -2),
    journalId: mainJ.id,
    entryAt: DateTime.now()
        .subtract(const Duration(days: 2, hours: 4))
        .millisecondsSinceEpoch,
    title: 'Afternoon reset',
    body: 'Afternoon slump after lunch, took a short walk to reset. #energy',
    mood: JournalMood.okay,
    tags: const ['energy'],
    categoryId: midday.id,
  );
}

/// A guest's first days: two routines, four habits and a journal entry.
void _fillGuest(Repository repo) {
  final today = todayString();
  final morning = repo.addCategory(
    'Morning',
    color: 'orange',
    startTime: '07:00',
    weekdays: everyDay,
  );
  repo.addCategory('Evening', color: 'violet', startTime: '21:00');
  final read = repo.addHabit(
    name: 'Read 10 pages',
    kind: HabitKind.check,
    weight: 2,
    weekdays: everyDay,
    startDate: addDays(today, -6),
    icon: 'book',
    color: 'orange',
    categoryId: morning.id,
  );
  final water = repo.addHabit(
    name: 'Drink water',
    kind: HabitKind.percent,
    weight: 1,
    weekdays: everyDay,
    startDate: addDays(today, -6),
    icon: 'water',
    color: 'sky',
    categoryId: morning.id,
  );
  repo.addHabit(
    name: 'Stretch',
    kind: HabitKind.check,
    weight: 1,
    weekdays: everyDay,
    startDate: addDays(today, -6),
    icon: 'calm',
    color: 'green',
  );
  repo.addHabit(
    name: 'No phone in bed',
    kind: HabitKind.avoid,
    weight: 2,
    weekdays: everyDay,
    startDate: addDays(today, -6),
    icon: 'moon',
    color: 'violet',
  );
  for (var i = 1; i < 6; i++) {
    repo.logEntry(read, addDays(today, -i), 100);
    repo.logEntry(water, addDays(today, -i), 60 + i * 5);
  }
  repo.logEntry(read, today, 100);
  repo.addJournalEntry(
    day: today,
    body: 'First week without an account. Mornings are getting easier.',
    mood: JournalMood.good,
  );
}

/// A backup file holding [habits] active habits.
List<int> _backupWith(int habits) {
  final repo = Repository(LocalDb.inMemory());
  repo.ensureMainJournal();
  for (var i = 0; i < habits; i++) {
    repo.addHabit(
      name: 'Habit ${i + 1}',
      kind: HabitKind.check,
      weight: 2,
      weekdays: everyDay,
      startDate: todayString(),
    );
  }
  return utf8.encode(encodeBackup(buildBackup(repo.db)));
}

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

Future<void> _shot(
  WidgetTester tester,
  String name, {
  bool settle = true,
}) async {
  if (settle) await tester.pumpAndSettle();
  await tester.runAsync(() async {
    final boundary =
        _boundary.currentContext!.findRenderObject()! as RenderRepaintBoundary;
    final image = await boundary.toImage(pixelRatio: _ratio);
    final data = await image.toByteData(format: ui.ImageByteFormat.png);
    final file = File('$_out/$name.png')..createSync(recursive: true);
    file.writeAsBytesSync(data!.buffer.asUint8List());
  });
}

/// Shows the app on a small phone (360 x 640 dp) with text at [textScale],
/// or the usual Pixel 7 size; [launchIntro] plays the cold-start animation.
Future<void> _showSized(
  WidgetTester tester,
  AppController controller, {
  required bool small,
  double textScale = 1.0,
  bool launchIntro = false,
  bool settle = true,
}) async {
  tester.view.physicalSize = small ? const Size(720, 1280) : _size;
  tester.view.devicePixelRatio = small ? 2.0 : _ratio;
  final pad = small
      ? const FakeViewPadding(top: 48, bottom: 32)
      : const FakeViewPadding(top: 118, bottom: 63);
  tester.view.padding = pad;
  tester.view.viewPadding = pad;
  tester.platformDispatcher.textScaleFactorTestValue = textScale;
  addTearDown(tester.view.reset);
  addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);
  addTearDown(controller.sync.stop);
  await tester.pumpWidget(
    RepaintBoundary(
      key: _boundary,
      child: HabitsApp(
        key: UniqueKey(),
        controller: controller,
        launchIntro: launchIntro,
      ),
    ),
  );
  if (settle) await tester.pumpAndSettle();
}

/// The screen as a picture at [scale] of its logical size.
Future<ui.Image> _grab(WidgetTester tester, double scale) async {
  late ui.Image image;
  await tester.runAsync(() async {
    final boundary =
        _boundary.currentContext!.findRenderObject()! as RenderRepaintBoundary;
    image = await boundary.toImage(pixelRatio: scale);
  });
  return image;
}

/// [frames] side by side, 4 to a picture: `<name>-1.png`, `<name>-2.png`...
Future<void> _strips(
  WidgetTester tester,
  String name,
  List<ui.Image> frames,
) async {
  await tester.runAsync(() async {
    for (var start = 0, n = 1; start < frames.length; start += 4, n++) {
      final part = frames.skip(start).take(4).toList();
      const gap = 12.0;
      final w = part.first.width.toDouble();
      final h = part.first.height.toDouble();
      final recorder = ui.PictureRecorder();
      final canvas = Canvas(recorder)
        ..drawColor(const Color(0xFF808080), BlendMode.src);
      for (final (i, f) in part.indexed) {
        canvas.drawImage(f, Offset(i * (w + gap), 0), Paint());
      }
      final width = (part.length * (w + gap) - gap).round();
      final image = await recorder.endRecording().toImage(width, h.round());
      final data = await image.toByteData(format: ui.ImageByteFormat.png);
      File('$_out/$name-$n.png')
        ..createSync(recursive: true)
        ..writeAsBytesSync(data!.buffer.asUint8List());
      image.dispose();
    }
    for (final f in frames) {
      f.dispose();
    }
  });
}

/// The open editor sheet from top to bottom, a screen at a time.
Future<void> _sheetStrips(
  WidgetTester tester,
  String name,
  double scale,
) async {
  final position = tester
      .state<ScrollableState>(
        find
            .descendant(
              of: find.byKey(const ValueKey('hp-bottom-sheet')),
              matching: find.byType(Scrollable),
            )
            .first,
      )
      .position;
  position.jumpTo(0);
  await tester.pumpAndSettle();
  final frames = <ui.Image>[await _grab(tester, scale)];
  for (var i = 0; i < 11 && position.pixels < position.maxScrollExtent; i++) {
    position.jumpTo(
      min(
        position.pixels + position.viewportDimension * 0.8,
        position.maxScrollExtent,
      ),
    );
    await tester.pumpAndSettle();
    frames.add(await _grab(tester, scale));
  }
  position.jumpTo(0);
  await tester.pumpAndSettle();
  await _strips(tester, name, frames);
}

Future<void> _openMore(WidgetTester tester) async {
  final more = find.byKey(const ValueKey('hp-more-options'));
  await tester.scrollUntilVisible(
    more,
    200,
    scrollable: find
        .descendant(
          of: find.byKey(const ValueKey('hp-bottom-sheet')),
          matching: find.byType(Scrollable),
        )
        .first,
  );
  await tester.ensureVisible(more);
  await tester.pumpAndSettle();
  await tester.tap(more);
  await tester.pumpAndSettle();
}

/// The button itself under [key] (a key on a row's outer box can sit
/// beside a left-aligned button).
Finder tappable(String key) => find
    .descendant(
      of: find.byKey(ValueKey(key)),
      matching: find.byType(HpPress),
      matchRoot: true,
    )
    .first;

/// The Samsung Galaxy A01 (owner's small, slow test phone, 18 Dec 2026):
/// 720 x 1520 px at 320 dpi = 360 x 760 dp, 24 dp status bar, 48 dp nav bar.
Future<void> _showA01(WidgetTester tester, AppController controller) async {
  tester.view.physicalSize = const Size(720, 1520);
  tester.view.devicePixelRatio = 2.0;
  const pad = FakeViewPadding(top: 48, bottom: 96);
  tester.view.padding = pad;
  tester.view.viewPadding = pad;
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

Future<void> _tab(WidgetTester tester, String label) async {
  await tester.tap(find.byKey(ValueKey('hp-nav-${label.toLowerCase()}')));
  await tester.pumpAndSettle();
}

Future<void> _typeHp(WidgetTester tester, String label, String text) {
  return tester.enterText(
    find.descendant(
      of: find.widgetWithText(HpAuthField, label),
      matching: find.byType(TextField),
    ),
    text,
  );
}

void main() {
  setUpAll(_loadFonts);
  // ignore: invalid_use_of_visible_for_testing_member
  setUp(() => FlutterSecureStorage.setMockInitialValues({}));

  testWidgets('today, grid, edit layout & update required', (tester) async {
    final now = DateTime.now();
    clock = () => DateTime(now.year, now.month, now.day, 11, 50);
    addTearDown(() => clock = DateTime.now);

    await _show(tester, await _controller());
    await _shot(tester, '01-today');

    await tester.drag(find.byType(ListView).first, const Offset(0, -640));
    await _shot(tester, '02-today-grid');

    await tester.drag(find.byType(ListView).first, const Offset(0, -420));
    await _shot(tester, '02c-today-grid-lower');

    await tester.drag(find.byType(ListView).first, const Offset(0, 420));
    await tester.pumpAndSettle();
    await Scrollable.ensureVisible(
      tester.element(find.text('Edit layout')),
      alignment: 0.2,
    );
    await tester.pumpAndSettle();
    await tester.tap(find.text('Edit layout'));
    await _shot(tester, '02b-today-edit-layout');

    final outdated = (await _controller())..sync.outdated = true;
    await _show(tester, outdated);
    await _shot(tester, '01b-today-update-required');
  });

  testWidgets('Prompt 08 Today 4 themes & interactive states', (tester) async {
    clock = () => DateTime(2026, 12, 8, 12, 30); // Tue Dec 8, 12:30
    addTearDown(() => clock = DateTime.now);

    for (final theme in HpThemeId.values) {
      final ctrl = await _controller();
      ctrl.selectTheme(theme);
      await _show(tester, ctrl);
      await _shot(tester, '20-today-top-${theme.name}');

      await tester.drag(find.byType(ListView).first, const Offset(0, -340));
      await _shot(tester, '20-today-habits-${theme.name}');
    }

    // Light interactive states matching reference PNGs:
    final lightCtrl = await _controller();
    lightCtrl.selectTheme(HpThemeId.light);
    await _show(tester, lightCtrl);

    // 1. Open Month Calendar
    await tester.tap(find.byKey(const ValueKey('hp-today-cal-toggle')));
    await _shot(tester, '20-today-calendar-light');
    await tester.tap(find.byKey(const ValueKey('hp-today-cal-toggle')));
    await tester.pumpAndSettle();

    // 2. Open Routine Snap Card (swipe/dot to Wind down on page 2, matching reference)
    await tester.tap(find.byKey(const ValueKey('hp-routine-dot-2')));
    await tester.pumpAndSettle();
    final eveningId = lightCtrl.repository.categories
        .firstWhere((c) => c.name == 'Wind down')
        .id;
    await tester.tap(find.byKey(ValueKey('hp-routine-header-$eveningId')));
    await _shot(tester, '20-today-routine-open-light');
    await tester.tap(find.byKey(ValueKey('hp-routine-header-$eveningId')));
    await tester.pumpAndSettle();

    // 3. Edit Layout mode
    await tester.drag(find.byType(ListView).first, const Offset(0, -280));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const ValueKey('hp-edit-layout-btn')));
    await _shot(tester, '20-today-edit-layout-light');
    // The top button hides while editing; the floating Done ends it.
    await tester.tap(find.byKey(const ValueKey('hp-edit-layout-done')));
    await tester.pumpAndSettle();

    // 4. Create FAB + blurred scrim + 2-row menu
    await tester.tap(find.byKey(const ValueKey('hp-today-fab')));
    await _shot(tester, '20-today-create-menu-light');
  });

  testWidgets('Today polish (12 Dec): Current, routine icons, tick, flame, '
      '% bar in 4 themes', (tester) async {
    clock = () => DateTime(2026, 12, 8, 12, 30); // Tue Dec 8, 12:30
    addTearDown(() => clock = DateTime.now);

    for (final theme in HpThemeId.values) {
      final ctrl = await _controller();
      ctrl.selectTheme(theme);
      final repo = ctrl.repository;
      final today = todayString();
      await _show(tester, ctrl);
      final light = theme == HpThemeId.light;

      // Current: tinted while another card is centred, then the slide.
      await _shot(tester, '23-current-before-${theme.name}');
      await tester.tap(find.byKey(const ValueKey('hp-routine-current')));
      await tester.pump();
      if (light) {
        await tester.pump(const Duration(milliseconds: 180));
        await _shot(tester, '23-current-sliding-light', settle: false);
      }
      await _shot(tester, '23-current-rest-${theme.name}');

      // The current routine opened: arrow turned over, rows with icons.
      final current = repo.categories.firstWhere(
        (c) => c.name == 'Midday reset',
      );
      await tester.tap(find.byKey(ValueKey('hp-routine-header-${current.id}')));
      if (light) {
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 120));
        await _shot(tester, '23-routine-opening-light', settle: false);
      }
      await _shot(tester, '23-routine-open-icons-${theme.name}');
      if (light) {
        await tester.tap(
          find.byKey(ValueKey('hp-routine-header-${current.id}')),
        );
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 110));
        await _shot(tester, '23-routine-closing-light', settle: false);
        await tester.pumpAndSettle();
        await tester.tap(
          find.byKey(ValueKey('hp-routine-header-${current.id}')),
        );
        await tester.pumpAndSettle();
      }

      // Tick a habit inside the open card: fill, halo, count roll.
      final rowHabit = repo.habits.firstWhere(
        (h) =>
            h.kind == HabitKind.check &&
            h.effectiveCategoryIds.contains(current.id) &&
            (repo.db.entry(h.id, today)?.value ?? 0) < 100,
        orElse: () => repo.habits.firstWhere(
          (h) => h.effectiveCategoryIds.contains(current.id),
        ),
      );
      final row = find.byKey(
        ValueKey('hp-routine-row-${current.id}-${rowHabit.id}'),
      );
      if ((repo.db.entry(rowHabit.id, today)?.value ?? 0) >= 100) {
        // Already done: un-tick it first (and catch the fill shrinking).
        await tester.tap(row);
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 110));
        if (light) {
          await _shot(tester, '23-row-untick-110ms-light', settle: false);
        }
        await tester.pumpAndSettle();
      }
      await tester.tap(row);
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 120));
      await _shot(tester, '23-row-tick-120ms-${theme.name}', settle: false);
      await tester.pump(const Duration(milliseconds: 180));
      await _shot(tester, '23-row-tick-300ms-${theme.name}', settle: false);
      await _shot(tester, '23-row-tick-rest-${theme.name}');

      // A tile tick: the streak rolls and the flame lights.
      await tester.drag(find.byType(ListView).first, const Offset(0, -420));
      await tester.pumpAndSettle();
      final tileHabit = repo.habits.firstWhere(
        (h) =>
            h.kind == HabitKind.check &&
            (repo.db.entry(h.id, today)?.value ?? 0) < 100 &&
            find.byKey(ValueKey('hp-check-${h.id}')).evaluate().isNotEmpty,
        orElse: () => repo.habits.firstWhere(
          (h) => find.byKey(ValueKey('hp-check-${h.id}')).evaluate().isNotEmpty,
        ),
      );
      await Scrollable.ensureVisible(
        tester.element(find.byKey(ValueKey('hp-check-${tileHabit.id}'))),
        alignment: 0.4,
      );
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(ValueKey('hp-check-${tileHabit.id}')));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 140));
      await _shot(tester, '23-tile-tick-140ms-${theme.name}', settle: false);
      await tester.pump(const Duration(milliseconds: 160));
      await _shot(tester, '23-tile-tick-300ms-${theme.name}', settle: false);
      await _shot(tester, '23-tile-tick-rest-${theme.name}');

      // The % bar mid-drag (fill between steps) and at rest.
      final pctHabit = repo.habits.firstWhere(
        (h) => h.kind == HabitKind.percent,
      );
      final bar = find.byKey(ValueKey('hp-percent-bar-${pctHabit.id}'));
      await Scrollable.ensureVisible(tester.element(bar), alignment: 0.5);
      await tester.pumpAndSettle();
      final rect = tester.getRect(bar);
      final gesture = await tester.startGesture(
        Offset(rect.left + rect.width * 0.15, rect.center.dy),
      );
      for (var i = 1; i <= 6; i++) {
        await gesture.moveTo(
          Offset(rect.left + rect.width * (0.15 + 0.08 * i), rect.center.dy),
        );
        await tester.pump(const Duration(milliseconds: 16));
      }
      await tester.pump(const Duration(milliseconds: 120));
      await _shot(tester, '23-percent-drag-${theme.name}', settle: false);
      await gesture.up();
      await _shot(tester, '23-percent-rest-${theme.name}');
    }
  });

  testWidgets('tab switch mid-flight in 4 themes', (tester) async {
    clock = () => DateTime(2026, 12, 8, 12, 30); // Tue Dec 8, 12:30
    addTearDown(() => clock = DateTime.now);

    for (final theme in HpThemeId.values) {
      final ctrl = await _controller();
      ctrl.selectTheme(theme);
      await _show(tester, ctrl);
      await _tab(tester, 'Tiles');
      // Tiles to Stats: the cover (the page canvas) fading off Stats as it
      // drifts in from the right.
      await tester.tap(find.byKey(const ValueKey('hp-nav-stats')));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 40));
      await _shot(tester, '22-tab-switch-40ms-${theme.name}', settle: false);
      await tester.pump(const Duration(milliseconds: 60));
      await _shot(tester, '22-tab-switch-100ms-${theme.name}', settle: false);
      await _shot(tester, '22-tab-switch-rest-${theme.name}');
    }
  });

  testWidgets('Steady 60 fps & lightweight effects in 4 themes', (
    tester,
  ) async {
    clock = () => DateTime(2026, 12, 8, 12, 30); // Tue Dec 8, 12:30
    addTearDown(() => clock = DateTime.now);
    SystemChannel.testHandler = (method, _) async => null;
    addTearDown(() => SystemChannel.testHandler = null);

    for (final theme in HpThemeId.values) {
      final ctrl = await _controller();
      ctrl.selectTheme(theme);
      await _show(tester, ctrl);
      final n = theme.name;
      await _shot(tester, '50-lighter-today-$n');

      // Habits under the tab bar: the strip above it has no blur.
      await tester.drag(find.byType(ListView).first, const Offset(0, -340));
      await _shot(tester, '50-lighter-habits-$n');

      // A sheet: Glass gets a crisp solid dark fill.
      await tester.tap(find.byKey(const ValueKey('hp-today-fab')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-create-habit')));
      await tester.pumpAndSettle();
      await _shot(tester, '50-lighter-new-habit-$n');
      await tester.tap(find.text('Cancel').last);
      await tester.pumpAndSettle();

      await _tab(tester, 'Settings');
      await tester.tap(find.text('Appearance'));
      await tester.pumpAndSettle();
      await tester.drag(find.byType(ListView).last, const Offset(0, -900));
      await tester.pumpAndSettle();
      await _shot(tester, '50-lighter-appearance-$n');
    }
  });

  testWidgets('sliding calendars, tab headers & Create (16 Dec) in 4 themes', (
    tester,
  ) async {
    clock = () => DateTime(2026, 12, 16, 12, 30); // Wed Dec 16, 12:30
    addTearDown(() => clock = DateTime.now);

    Future<TestGesture> hold(Finder from, Offset by) async {
      final g = await tester.startGesture(tester.getCenter(from));
      for (var i = 0; i < 8; i++) {
        await g.moveBy(by / 8);
        await tester.pump(const Duration(milliseconds: 16));
      }
      return g;
    }

    for (final theme in HpThemeId.values) {
      final ctrl = await _controller();
      ctrl.selectTheme(theme);
      await _show(tester, ctrl);
      final n = theme.name;

      // The week strip half-way to last week.
      var g = await hold(
        find.byKey(const ValueKey('hp-week-strip')),
        const Offset(170, 0),
      );
      await _shot(tester, '24-week-swipe-$n', settle: false);
      await g.up();
      await tester.pumpAndSettle();

      // The Today pill sliding this week back in.
      await tester.tap(find.byKey(const ValueKey('hp-today-jump-pill')));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 150));
      await _shot(tester, '24-week-today-glide-$n', settle: false);
      await tester.pumpAndSettle();

      // The month calendar mid-swipe, then after picking a day.
      await tester.tap(find.byKey(const ValueKey('hp-today-cal-toggle')));
      await tester.pumpAndSettle();
      g = await hold(
        find.byKey(const ValueKey('cal-grid-2026-12')),
        const Offset(150, 0),
      );
      await _shot(tester, '24-month-swipe-$n', settle: false);
      await g.up();
      await tester.pumpAndSettle();
      if (find.byKey(const ValueKey('cal-grid-2026-11')).evaluate().isEmpty) {
        await tester.tap(find.byKey(const ValueKey('hp-cal-prev')));
        await tester.pumpAndSettle();
      }
      await tester.tap(find.byKey(const ValueKey('hp-cal-day-2026-11-18')));
      await _shot(tester, '24-month-picked-$n');
      await tester.tap(find.byKey(const ValueKey('hp-today-jump-pill')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-today-cal-toggle')));
      await tester.pumpAndSettle();

      // The Create menu part-way open and open.
      await tester.tap(find.byKey(const ValueKey('hp-today-fab')));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 110));
      await _shot(tester, '24-create-110ms-$n', settle: false);
      await _shot(tester, '24-create-open-$n');
      await tester.tap(
        find.byKey(const ValueKey('hp-create-scrim')),
        warnIfMissed: false,
      );
      await tester.pumpAndSettle();

      // Every tab's title, level with Today's month name.
      await _shot(tester, '24-header-today-$n');
      for (final tab in ['Tiles', 'Journal', 'Stats', 'Settings']) {
        await _tab(tester, tab);
        await _shot(tester, '24-header-${tab.toLowerCase()}-$n');
      }

      // The Stats calendar mid-swipe.
      await _tab(tester, 'Stats');
      final day = find.byKey(const ValueKey('hp-stats-day-2026-12-10'));
      await tester.ensureVisible(day);
      await tester.pumpAndSettle();
      g = await hold(day, const Offset(150, 0));
      await _shot(tester, '24-stats-swipe-$n', settle: false);
      await g.up();
      await tester.pumpAndSettle();
    }
  });

  testWidgets('100% celebration mid-flight and rest state', (tester) async {
    final now = DateTime.now();
    clock = () => DateTime(now.year, now.month, now.day, 11, 50);
    addTearDown(() => clock = DateTime.now);

    final controller = await _controller();
    final repo = controller.repository;
    final today = todayString();
    // Complete everything except Meditate so ticking it crosses into 100%.
    for (final item in repo.dayView(today).items) {
      if (item.habit.name == 'Meditate') {
        repo.clearEntry(item.habit, today);
      } else {
        repo.logEntry(item.habit, today, 100);
      }
    }
    await _show(tester, controller);
    await tester.drag(find.byType(ListView).first, const Offset(0, -480));
    await tester.pumpAndSettle();

    final semantics = tester.ensureSemantics();
    await tester.tap(find.bySemanticsLabel('Meditate, not done').first);
    await tester.pump();
    // The celebration plays in the summary banner under the week strip
    // (bug-fix prompt 07): back to the top to watch it.
    tester
        .state<ScrollableState>(find.byType(Scrollable).first)
        .position
        .jumpTo(0);
    await tester.pump(const Duration(milliseconds: 680));
    await _shot(tester, '03-celebrate-mid', settle: false);

    await tester.pumpAndSettle();
    await _shot(tester, '03b-celebrate-rest');
    semantics.dispose();
  });

  testWidgets('habit page & stats', (tester) async {
    await _show(tester, await _controller());
    await _tab(tester, 'Stats');
    await _shot(tester, '08-stats');
    await tester.drag(find.byType(ListView).first, const Offset(0, -760));
    await _shot(tester, '09-stats-lower');

    await tester.drag(find.byType(ListView).first, const Offset(0, -320));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Morning run'));
    await tester.pumpAndSettle();
    await _shot(tester, '04-habit-page');
    await tester.drag(find.byType(ListView).first, const Offset(0, -760));
    await _shot(tester, '05-habit-page-lower');
  });

  testWidgets('habits, routines & editor sheets', (tester) async {
    final now = DateTime.now();
    clock = () => DateTime(now.year, now.month, now.day, 11, 50);
    addTearDown(() => clock = DateTime.now);

    await _show(tester, await _controller());
    await _tab(tester, 'Tiles');
    await _shot(tester, '06-habits');

    // Edit habit sheet (top & lower)
    await tester.tap(find.text('Morning run').first);
    await tester.pumpAndSettle();
    await _shot(tester, '07-edit-habit');
    await tester.drag(find.byType(ListView).last, const Offset(0, -640));
    await _shot(tester, '07-edit-habit-lower');
    await tester.tap(find.text('Cancel'));
    await tester.pumpAndSettle();

    // Routines tab & Edit routine sheet (top & Sound/Vibration)
    await tester.tap(find.text('Routines'));
    await tester.pumpAndSettle();
    await _shot(tester, '06b-routines');

    await tester.tap(find.text('Morning').first);
    await tester.pumpAndSettle();
    await _shot(tester, '07b-edit-routine');
    await tester.drag(find.byType(ListView).last, const Offset(0, -780));
    await _shot(tester, '07c-edit-routine-lower');
  });

  testWidgets('editors, icon picker & launch intro (16 Dec) in 4 themes', (
    tester,
  ) async {
    clock = () => DateTime(2026, 12, 8, 12, 30);
    addTearDown(() => clock = DateTime.now);

    // The intro's first, middle and late frames (it's white in every theme).
    for (final small in [false, true]) {
      final ctrl = await _controller();
      ctrl.selectTheme(HpThemeId.dark);
      await _showSized(
        tester,
        ctrl,
        small: small,
        launchIntro: true,
        settle: false,
      );
      final scale = small ? 1.0 : 1.05;
      final frames = <ui.Image>[];
      var at = 0;
      // After the intro's 260 ms hold (hpLaunchIntroHold).
      for (final ms in [0, 520, 760, 960]) {
        await tester.pump(Duration(milliseconds: ms - at));
        at = ms;
        frames.add(await _grab(tester, scale));
      }
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('hp-launch-intro')), findsNothing);
      await _strips(tester, '40-intro-${small ? 'small' : 'phone'}', frames);
    }

    for (final small in [true, false]) {
      for (final theme in HpThemeId.values) {
        final ctrl = await _controller();
        ctrl.selectTheme(theme);
        await _showSized(
          tester,
          ctrl,
          small: small,
          textScale: small ? 2.0 : 1.0,
        );
        final tag = '${small ? 'small2x' : 'phone'}-${theme.name}';
        final scale = small ? 1.0 : 1.05;

        // New habit from Today's + menu: as it opens, then with More options.
        await tester.tap(find.byKey(const ValueKey('hp-today-fab')));
        await tester.pumpAndSettle();
        await tester.tap(find.byKey(const ValueKey('hp-create-habit')));
        await tester.pumpAndSettle();
        await _sheetStrips(tester, '41-new-habit-$tag', scale);
        await _openMore(tester);
        await _sheetStrips(tester, '42-new-habit-more-$tag', scale);

        // Names on long-press: a first-row icon and one further down, in
        // another group.
        final bubbles = <ui.Image>[];
        final first = find.byKey(const ValueKey('hp-icon-sun'));
        await tester.scrollUntilVisible(
          find.byKey(const ValueKey('hp-icon-grid')),
          200,
          scrollable: find
              .descendant(
                of: find.byKey(const ValueKey('hp-bottom-sheet')),
                matching: find.byType(Scrollable),
              )
              .first,
        );
        await tester.ensureVisible(find.byKey(const ValueKey('hp-icon-grid')));
        await tester.pumpAndSettle();
        await tester.longPress(first);
        await tester.pump(const Duration(milliseconds: 200));
        bubbles.add(await _grab(tester, scale));
        await tester.pump(const Duration(seconds: 2));
        await tester.ensureVisible(
          find.byKey(const ValueKey('hp-icon-group-3')),
        );
        await tester.pumpAndSettle();
        await tester.tap(find.byKey(const ValueKey('hp-icon-group-3')));
        await tester.pumpAndSettle();
        final group3 = hpHabitIconGroups[3].icons;
        final lower = find.byKey(
          ValueKey('hp-icon-${group3[min(group3.length - 1, 8)].key}'),
        );
        await tester.longPress(lower);
        await tester.pump(const Duration(milliseconds: 200));
        bubbles.add(await _grab(tester, scale));
        await tester.pump(const Duration(seconds: 2));
        await _strips(tester, '43-icon-names-$tag', bubbles);
        await tester.tap(find.text('Cancel'));
        await tester.pumpAndSettle();

        // New routine: as it opens, then with More options.
        await tester.tap(find.byKey(const ValueKey('hp-today-fab')));
        await tester.pumpAndSettle();
        await tester.tap(find.byKey(const ValueKey('hp-create-routine')));
        await tester.pumpAndSettle();
        await _sheetStrips(tester, '44-new-routine-$tag', scale);
        await _openMore(tester);
        await _sheetStrips(tester, '45-new-routine-more-$tag', scale);
        await tester.tap(find.text('Cancel'));
        await tester.pumpAndSettle();
      }
    }
  });

  testWidgets('Prompt 09 Tiles, Timeline, Editors & Habit Detail 4 themes', (
    tester,
  ) async {
    clock = () => DateTime(2026, 12, 8, 12, 30);
    addTearDown(() => clock = DateTime.now);

    for (final theme in HpThemeId.values) {
      final ctrl = await _controller();
      ctrl.selectTheme(theme);
      await _show(tester, ctrl);
      await _tab(tester, 'Tiles');
      await _shot(tester, '21-tiles-habits-${theme.name}');

      // Scroll to Today's timeline
      await tester.drag(find.byType(ListView).first, const Offset(0, -480));
      await _shot(tester, '21-tiles-timeline-${theme.name}');

      // Scroll back up and switch to Routines
      await tester.drag(find.byType(ListView).first, const Offset(0, 480));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Routines'));
      await _shot(tester, '21-tiles-routines-${theme.name}');

      // Open Routine editor (shows Snap Card preview, End time switch + stepper, Icon picker)
      await tester.tap(find.text('Morning').first);
      await tester.pumpAndSettle();
      await _shot(tester, '21-editor-routine-${theme.name}');
      await tester.tap(find.text('Cancel'));
      await tester.pumpAndSettle();

      // Switch back to Habits and open Habit editor
      await tester.tap(find.text('Habits'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Morning run').first);
      await tester.pumpAndSettle();
      await _shot(tester, '21-editor-habit-${theme.name}');
      await tester.tap(find.text('Cancel'));
      await tester.pumpAndSettle();

      // Open Habit Detail from Today
      await _tab(tester, 'Today');
      await tester.drag(find.byType(ListView).first, const Offset(0, -320));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Morning run').first);
      await tester.pumpAndSettle();
      await _shot(tester, '21-habit-detail-${theme.name}');
    }
  });

  testWidgets('settings & every group page', (tester) async {
    await _show(tester, await _controller());
    await _tab(tester, 'Settings');
    await _shot(tester, '10-settings');

    for (final (label, shot) in const [
      ('Account', '10a-settings-account'),
      ('Appearance', '10b-settings-appearance'),
      ('Notifications', '10c-settings-notifications'),
      ('Privacy & security', '10d-settings-privacy'),
      ('Data & sync', '10e-settings-data'),
      ('AI & MCP', '10h-settings-ai'),
      ('About', '10f-settings-about'),
    ]) {
      // Account opens from the profile card (bug-fix prompt 09 removed the
      // duplicate Account row beneath it).
      await tester.tap(
        label == 'Account'
            ? find.byKey(const ValueKey('hp-settings-profile-card'))
            : find.text(label),
      );
      await tester.pumpAndSettle();
      await _shot(tester, shot);
      if (label == 'Privacy & security') {
        await tester.drag(find.byType(ListView).last, const Offset(0, -760));
        await tester.pumpAndSettle();
        await _shot(tester, '10d-settings-privacy-lower');
        await tester.ensureVisible(find.text('Show all activity'));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Show all activity'));
        await tester.pumpAndSettle();
        await _shot(tester, '10g-activity-sheet');
        await tester.tap(find.text('Done'));
        await tester.pumpAndSettle();
        await tester.drag(find.byType(ListView).last, const Offset(0, 900));
        await tester.pumpAndSettle();
      }
      await tester.pageBack();
      await tester.pumpAndSettle();
    }
  });

  testWidgets('auth screens & lock screen', (tester) async {
    await _show(tester, await _controller(signedIn: false));
    await _shot(tester, '12a-welcome');
    await tester.tap(find.byKey(const ValueKey('hp-welcome-login')));
    await tester.pumpAndSettle();
    await _shot(tester, '12-login');
    // The password dots beside the email's letters, hidden and shown.
    await _typeHp(tester, 'Email', 'sharjeel@example.com');
    await _typeHp(tester, 'Password', 'river-run-2026');
    FocusManager.instance.primaryFocus?.unfocus();
    await _shot(tester, '12c-login-typed');
    await tester.tap(
      find.ancestor(of: find.byType(HpEyeIcon), matching: find.byType(HpPress)),
    );
    await _shot(tester, '12d-login-shown');

    await tester.pumpWidget(
      RepaintBoundary(
        key: _boundary,
        child: MaterialApp(
          debugShowCheckedModeBanner: false,
          theme: hpLightTheme,
          home: WelcomeBackScreen(displayName: 'Sharjeel', onDone: () {}),
        ),
      ),
    );
    await tester.pump(const Duration(milliseconds: 650));
    await _shot(tester, '12b-welcome-back', settle: false);
    await tester.pumpAndSettle();

    await _show(tester, await _controller(signedIn: false));
    await tester.tap(find.byKey(const ValueKey('hp-welcome-login')));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Sign up').first);
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 150));
    await _shot(tester, '14b-signup-motion-blur', settle: false);
    await tester.pumpAndSettle();
    await _shot(tester, '14-signup');

    await _typeHp(tester, 'Name (optional)', 'Sam');
    await _typeHp(tester, 'Email', 'sam@example.com');
    await _typeHp(tester, 'Password', 'a good password');
    await tester.tap(find.widgetWithText(HpMainButton, 'Create account'));
    await _shot(tester, '15-signup-sent');

    await tester.tap(find.text('Back to log in'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Forgot password?'));
    await tester.pumpAndSettle();
    await _shot(tester, '16-forgot-password');

    await _typeHp(tester, 'Email', 'sam@example.com');
    await tester.tap(find.widgetWithText(HpMainButton, 'Send reset code'));
    await tester.pumpAndSettle();
    await _shot(tester, '16a-reset-code');

    final box = find.byKey(const ValueKey('reset-code'));
    await tester.enterText(box, '123');
    await tester.pumpAndSettle();
    await tester.enterText(box, '1234');
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 70));
    await _shot(tester, '16b-reset-code-motion-blur', settle: false);
    await tester.pumpAndSettle();

    await tester.enterText(box, '654321');
    await tester.pump(const Duration(milliseconds: 200));
    await tester.pump(const Duration(milliseconds: 350));
    await tester.pump(const Duration(milliseconds: 300));
    await _shot(tester, '16c-reset-code-failed', settle: false);
    await tester.pump(const Duration(seconds: 2));
    await tester.pumpAndSettle();

    await tester.enterText(box, '123456');
    await tester.pump(const Duration(milliseconds: 200));
    await tester.pump(const Duration(milliseconds: 420));
    await tester.pump(const Duration(milliseconds: 300));
    await _shot(tester, '16e-reset-code-accept', settle: false);
    await tester.pump(const Duration(seconds: 2));
    await tester.pumpAndSettle();
    await _shot(tester, '16f-new-password');

    final locked = (await _controller())..locked = true;
    await _show(tester, locked);
    await _shot(tester, '13-locked');
  });

  testWidgets('guest mode: settings, backup file & create account', (
    tester,
  ) async {
    addTearDown(() => BackupFiles.testHandler = null);
    final guest = await _controller(signedIn: false);
    await _show(tester, guest);
    await tester.tap(find.byKey(const ValueKey('hp-welcome-guest')));
    await tester.pumpAndSettle();
    _fillGuest(guest.repository);
    await tester.pumpAndSettle();
    await _shot(tester, '18-guest-today');

    await _tab(tester, 'Settings');
    await _shot(tester, '18a-guest-settings');
    for (final (label, shot) in const [
      ('Account', '18b-guest-account'),
      ('Privacy & security', '18d-guest-privacy'),
      ('AI & MCP', '18f-guest-ai'),
    ]) {
      await tester.tap(
        label == 'Account'
            ? find.byKey(const ValueKey('hp-settings-profile-card'))
            : find.text(label),
      );
      await tester.pumpAndSettle();
      await _shot(tester, shot);
      await tester.pageBack();
      await tester.pumpAndSettle();
    }

    await tester.tap(find.text('Data & sync'));
    await tester.pumpAndSettle();
    await _shot(tester, '18e-guest-data');

    BackupFiles.testHandler = (method, _) async => _backupWith(513);
    await tester.tap(tappable('hp-backup-restore'));
    await tester.pumpAndSettle();
    await _shot(tester, '18h-guest-backup-refused');

    BackupFiles.testHandler = (method, _) async => _backupWith(5);
    await tester.tap(tappable('hp-backup-restore'));
    await tester.pumpAndSettle();
    await _shot(tester, '18g-guest-restore-question');
    await tester.tap(find.byKey(const ValueKey('hp-backup-restore-cancel')));
    await tester.pumpAndSettle();

    await tester.ensureVisible(tappable('hp-guest-delete'));
    await tester.pumpAndSettle();
    await tester.tap(tappable('hp-guest-delete'));
    await tester.pumpAndSettle();
    await _shot(tester, '18i-guest-delete-question');
    await tester.tap(find.byKey(const ValueKey('hp-guest-delete-cancel')));
    await tester.pumpAndSettle();

    await tester.ensureVisible(tappable('hp-guest-create-account'));
    await tester.pumpAndSettle();
    await tester.tap(tappable('hp-guest-create-account'));
    await tester.pumpAndSettle();
    await _shot(tester, '18j-create-account');

    await _typeHp(tester, 'Name (optional)', 'Sam');
    await _typeHp(tester, 'Email', 'sam@example.com');
    await _typeHp(tester, 'Password', 'a good password');
    await tester.tap(find.widgetWithText(HpMainButton, 'Create account'));
    await _shot(tester, '18k-create-account-sent');
    await tester.tap(find.text('Back to log in'));
    await tester.pumpAndSettle();
    await _shot(tester, '18l-create-account-login');

    await tester.pumpWidget(
      RepaintBoundary(
        key: _boundary,
        child: MaterialApp(
          debugShowCheckedModeBanner: false,
          theme: hpLightTheme,
          home: WelcomeBackScreen(
            displayName: 'Sam',
            moving: true,
            onDone: () {},
          ),
        ),
      ),
    );
    await tester.pump(const Duration(milliseconds: 650));
    await _shot(tester, '18m-moving-data', settle: false);
    await tester.pumpAndSettle();
  });

  testWidgets('guest mode: log in to an existing account', (tester) async {
    final guest = await _controller(signedIn: false);
    await _show(tester, guest);
    await tester.tap(find.byKey(const ValueKey('hp-welcome-guest')));
    await tester.pumpAndSettle();
    _fillGuest(guest.repository);
    await tester.pumpAndSettle();
    await _tab(tester, 'Settings');
    await tester.tap(tappable('hp-guest-log-in'));
    await tester.pumpAndSettle();
    await _shot(tester, '18n-guest-log-in');

    await _typeHp(tester, 'Email', 'me@example.com');
    await _typeHp(tester, 'Password', 'a good password');
    await tester.tap(find.widgetWithText(HpMainButton, 'Log in'));
    await tester.pumpAndSettle();
    await _shot(tester, '18o-guest-bring-data');
    await tester.tap(tappable('hp-guest-choice-replace'));
    await tester.pumpAndSettle();
    await _shot(tester, '18p-guest-remove-data');
    await tester.tap(tappable('hp-guest-choice-back'));
    await tester.pumpAndSettle();
    await tester.tap(tappable('hp-guest-choice-cancel'));
    await tester.pumpAndSettle();
  });

  testWidgets('journal tab & composer', (tester) async {
    final now = DateTime.now();
    clock = () => DateTime(now.year, now.month, now.day, 11, 50);
    addTearDown(() => clock = DateTime.now);

    await _show(tester, await _controller());
    await _tab(tester, 'Journal');
    await _shot(tester, '11-journal');

    await tester.tap(find.byKey(const ValueKey('hp-journal-switcher-btn')));
    await tester.pumpAndSettle();
    await _shot(tester, '11c-journal-switcher');

    await tester.tap(find.byKey(const ValueKey('hp-journal-edit-item-j-work')));
    await tester.pumpAndSettle();
    await _shot(tester, '11d-journal-editor');
    await tester.tap(find.text('Cancel'));
    await tester.pumpAndSettle();

    await tester.tap(find.byKey(const ValueKey('hp-journal-new')));
    await tester.pumpAndSettle();
    await _shot(tester, '11b-journal-composer');
  });

  testWidgets(
    'Prompt 10 Journal 4 themes, Entry Sheet, Focus Writer & Journals Sheet',
    (tester) async {
      clock = () => DateTime(2026, 12, 8, 12, 30);
      addTearDown(() => clock = DateTime.now);

      for (final theme in HpThemeId.values) {
        final ctrl = await _controller();
        ctrl.selectTheme(theme);
        await _show(tester, ctrl);
        await _tab(tester, 'Journal');
        await _shot(tester, '22-journal-${theme.name}');

        // Journals sheet
        await tester.tap(find.byKey(const ValueKey('hp-journal-switcher-btn')));
        await _shot(tester, '22-journal-journals-sheet-${theme.name}');
        await tester.tap(find.byKey(const ValueKey('hp-journal-tab-all')));
        await tester.pumpAndSettle();

        // Entry sheet (AI-attributed entry with title, mood, link, #tag, AI source)
        await tester.tap(
          find.byKey(const ValueKey('hp-journal-entry-sample-ai-entry')),
        );
        await _shot(tester, '22-journal-entry-sheet-${theme.name}');
        await tester.tap(find.byKey(const ValueKey('hp-entry-sheet-close')));
        await tester.pumpAndSettle();

        // Focus writer composer (Free shows "1 of 3 today" counter)
        await tester.tap(find.byKey(const ValueKey('hp-journal-new')));
        await _shot(tester, '22-journal-composer-${theme.name}');
        await tester.tap(find.byKey(const ValueKey('hp-composer-cancel')));
        await tester.pumpAndSettle();
      }
    },
  );

  testWidgets(
    'Prompt 11 Stats, Settings, Appearance, Welcome, Login & Lock 4 themes',
    (tester) async {
      clock = () => DateTime(2026, 12, 8, 12, 30);
      addTearDown(() => clock = DateTime.now);

      for (final theme in HpThemeId.values) {
        final ctrl = await _controller();
        ctrl.selectTheme(theme);
        await _show(tester, ctrl);

        // Stats (top + scrolled lower section with Trends, Completion & Mood)
        await _tab(tester, 'Stats');
        await _shot(tester, '23-stats-${theme.name}');
        final statsScroll = find
            .descendant(
              of: find.byType(StatsScreen),
              matching: find.byType(Scrollable),
            )
            .first;
        await tester.drag(statsScroll, const Offset(0, -640));
        await tester.pumpAndSettle();
        await _shot(tester, '23-stats-lower-${theme.name}');

        // Settings index (Profile card + 8-row grouped card)
        await _tab(tester, 'Settings');
        await _shot(tester, '23-settings-${theme.name}');

        // Settings › Appearance (2×2 theme grid + Motion and feel)
        await tester.tap(
          find.byKey(const ValueKey('hp-settings-row-appearance')),
        );
        await tester.pumpAndSettle();
        await _shot(tester, '23-appearance-${theme.name}');
        await tester.pageBack();
        await tester.pumpAndSettle();

        // Theme-aware Welcome & Login screens
        final signedOut = await _controller(signedIn: false);
        signedOut.repository.db.setMeta(AppController.themeMetaKey, theme.name);
        await _show(tester, signedOut);
        await _shot(tester, '23-welcome-${theme.name}');
        await tester.tap(find.byKey(const ValueKey('hp-welcome-login')));
        await tester.pumpAndSettle();
        await _shot(tester, '23-login-${theme.name}');
      }

      // LockScreen in Liquid Glass (opaque backdrop hiding underlying content)
      final lockedCtrl = await _controller();
      lockedCtrl.selectTheme(HpThemeId.glass);
      tester.view.physicalSize = _size;
      tester.view.devicePixelRatio = _ratio;
      addTearDown(tester.view.reset);
      await tester.pumpWidget(
        RepaintBoundary(
          key: _boundary,
          child: AppScope(
            controller: lockedCtrl,
            child: MaterialApp(
              debugShowCheckedModeBanner: false,
              theme: hpThemeData(HpThemeId.glass),
              home: LockScreen(controller: lockedCtrl),
            ),
          ),
        ),
      );
      await _shot(tester, '23-lock-glass');
    },
  );

  testWidgets('4-theme foundation: bottom bar, blur strip & shared controls', (
    tester,
  ) async {
    tester.view.physicalSize = _size;
    tester.view.devicePixelRatio = _ratio;
    addTearDown(tester.view.reset);

    for (final themeId in HpThemeId.values) {
      final controller = await _controller();
      controller.selectTheme(themeId);
      controller.sync.outdated = true;

      await tester.pumpWidget(
        RepaintBoundary(
          key: _boundary,
          child: AppScope(
            controller: controller,
            child: MaterialApp(
              key: ValueKey('shot-${themeId.name}'),
              debugShowCheckedModeBanner: false,
              theme: hpThemeData(themeId),
              builder: (context, child) =>
                  HpBackdrop(child: child ?? const SizedBox.shrink()),
              home: _FoundationShowcase(themeId: themeId),
            ),
          ),
        ),
      );
      await _shot(tester, '19-foundation-${themeId.name}');

      if (themeId == HpThemeId.light) {
        await tester.tap(find.bySemanticsLabel('Show undo toast'));
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 350));
        await _shot(tester, '19-foundation-toast-light', settle: false);
      }
    }
  });

  testWidgets(
    'Step 4 visual audit: Glass Edit layout, Journal >20 jump & 360x640 2.0x Welcome',
    (tester) async {
      clock = () => DateTime(2026, 12, 8, 12, 30);
      addTearDown(() => clock = DateTime.now);

      // 1. Today Edit layout in Liquid Glass (verify >=96% opaque resize badge)
      final glassCtrl = await _controller();
      glassCtrl.selectTheme(HpThemeId.glass);
      await _show(tester, glassCtrl);
      await tester.drag(find.byType(Scrollable).first, const Offset(0, -180));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-edit-layout-btn')));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 200));
      await tester.pump(const Duration(milliseconds: 300));
      await _shot(tester, '20-today-edit-layout-glass', settle: false);
      await tester.tap(find.byKey(const ValueKey('hp-edit-layout-done')));
      await tester.pumpAndSettle();

      // 2. Journal with 25 entries in Light & Liquid Glass (single right-side jump button above Pen FAB)
      for (final theme in const [HpThemeId.light, HpThemeId.glass]) {
        final ctrl = await _controller();
        ctrl.selectTheme(theme);
        final mainJ = ctrl.repository.journals.first;
        for (var i = 0; i < 22; i++) {
          ctrl.repository.addJournalEntry(
            day: '2026-12-0${(i % 5) + 1}',
            title: 'Reflection ${i + 1}',
            body: 'Steady progress note #${i + 1} for visual audit.',
            journalId: mainJ.id,
          );
        }
        await _show(tester, ctrl);
        await _tab(tester, 'Journal');
        await tester.pumpAndSettle();
        await _shot(tester, '22-journal-jump-${theme.name}');
      }

      // 3. Welcome screen at 360x640 @ 2.0x text scale in Light & Liquid Glass (zero scroll/clip)
      for (final theme in const [HpThemeId.light, HpThemeId.glass]) {
        final signedOut = await _controller(signedIn: false);
        signedOut.repository.db.setMeta(AppController.themeMetaKey, theme.name);
        await signedOut.start();
        tester.view.physicalSize = const Size(360 * 3, 640 * 3);
        tester.view.devicePixelRatio = 3.0;
        tester.platformDispatcher.textScaleFactorTestValue = 2.0;
        addTearDown(() {
          tester.platformDispatcher.clearTextScaleFactorTestValue();
          tester.view.reset();
        });
        await tester.pumpWidget(
          RepaintBoundary(
            key: _boundary,
            child: HabitsApp(
              key: ValueKey('welcome-2x-${theme.name}'),
              controller: signedOut,
            ),
          ),
        );
        await tester.pump(const Duration(milliseconds: 300));
        await _shot(tester, '23-welcome-small2x-${theme.name}', settle: false);
      }
    },
  );

  testWidgets('groups on Tiles, Today & the editor (19 Dec) in 4 themes', (
    tester,
  ) async {
    clock = () => DateTime(2026, 12, 8, 12, 30);
    addTearDown(() => clock = DateTime.now);

    void grouped(Repository repo) {
      _fill(repo);
      HabitGroup put(String name, List<String> habits) => repo.addGroup(
        name,
        habitIds: [
          for (final h in repo.habits)
            if (habits.contains(h.name)) h.id,
        ],
      );
      put('Health', ['Morning run', 'Drink water', 'No sugar']);
      put('Mind', ['Meditate', 'Read 20 pages', 'Evening journal']);
      put('Later', const []);
    }

    for (final theme in HpThemeId.values) {
      final ctrl = await _controller(fill: grouped);
      ctrl.selectTheme(theme);
      await _show(tester, ctrl);
      final tag = theme.name;
      await _shot(tester, '70-groups-today-$tag');

      await _tab(tester, 'Tiles');
      await _shot(tester, '71-groups-tiles-$tag');
      await tester.tap(find.byKey(const ValueKey('hp-group-toggle')));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Morning run').first);
      await tester.tap(find.text('Drink water').first);
      await _shot(tester, '72-groups-select-$tag');
      await tester.tap(find.byKey(const ValueKey('hp-group-move')));
      await _shot(tester, '73-groups-move-sheet-$tag');
      await tester.tap(find.byKey(const ValueKey('hp-move-new-group')));
      await tester.pumpAndSettle();
      await tester.enterText(
        find.byKey(const ValueKey('hp-group-name')),
        'Completed',
      );
      await tester.pump();
      await tester.tap(find.text('Create'));
      await _shot(tester, '74-groups-name-sheet-$tag');
      await tester.tap(find.text('Cancel').last);
      await tester.pumpAndSettle();
      final later = ctrl.repository.groups.firstWhere((g) => g.name == 'Later');
      await tester.ensureVisible(
        find.byKey(ValueKey('hp-group-edit-${later.id}')),
      );
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(ValueKey('hp-group-edit-${later.id}')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-group-delete')));
      await _shot(tester, '75-groups-delete-$tag');
      await tester.tap(find.text('Keep it'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Cancel').last);
      await tester.pumpAndSettle();
      await tester.ensureVisible(find.byKey(const ValueKey('hp-group-toggle')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-group-toggle')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-reorder-toggle')));
      await _shot(tester, '76-groups-reorder-$tag');
      await tester.tap(find.byKey(const ValueKey('hp-reorder-toggle')));
      await tester.pumpAndSettle();

      if (theme == HpThemeId.light || theme == HpThemeId.black) {
        await tester.tap(find.text('Meditate').first);
        await tester.pumpAndSettle();
        await _openMore(tester);
        await tester.ensureVisible(
          find.byKey(const ValueKey('hp-habit-group-new')),
        );
        await tester.pumpAndSettle();
        await _shot(tester, '77-groups-editor-$tag');
        await tester.tap(find.text('Cancel'));
        await tester.pumpAndSettle();

        await _tab(tester, 'Today');
        final mind = ctrl.repository.groups.firstWhere((g) => g.name == 'Mind');
        await tester.ensureVisible(
          find.byKey(ValueKey('hp-today-group-${mind.id}')),
        );
        await tester.pumpAndSettle();
        await tester.tap(find.byKey(ValueKey('hp-today-group-${mind.id}')));
        await _shot(tester, '78-groups-today-folded-$tag');
        await Scrollable.ensureVisible(
          tester.element(find.text('Edit layout')),
          alignment: 0.2,
        );
        await tester.pumpAndSettle();
        await tester.tap(find.text('Edit layout'));
        await _shot(tester, '79-groups-today-edit-$tag');
      }
      expect(tester.takeException(), isNull);
    }
  });

  testWidgets('A01 small phone (360 x 760): screens & editors', (tester) async {
    clock = () => DateTime(2026, 12, 8, 12, 30);
    addTearDown(() => clock = DateTime.now);

    for (final theme in [HpThemeId.light, HpThemeId.glass]) {
      final ctrl = await _controller();
      ctrl.selectTheme(theme);
      await _showA01(tester, ctrl);
      final tag = 'a01-${theme.name}';
      const scale = 2.0;

      final screens = <ui.Image>[await _grab(tester, scale)];
      await tester.drag(find.byType(Scrollable).first, const Offset(0, -600));
      await tester.pumpAndSettle();
      screens.add(await _grab(tester, scale));
      await tester.drag(find.byType(Scrollable).first, const Offset(0, -3000));
      await tester.pumpAndSettle();
      screens.add(await _grab(tester, scale));
      await tester.drag(find.byType(Scrollable).first, const Offset(0, 4000));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-today-cal-toggle')));
      await tester.pumpAndSettle();
      screens.add(await _grab(tester, scale));
      await tester.tap(find.byKey(const ValueKey('hp-today-cal-toggle')));
      await tester.pumpAndSettle();
      for (final t in ['Tiles', 'Journal', 'Stats', 'Settings']) {
        await _tab(tester, t);
        screens.add(await _grab(tester, scale));
      }
      await _tab(tester, 'Tiles');
      await tester.tap(find.text('Routines'));
      await tester.pumpAndSettle();
      screens.add(await _grab(tester, scale));
      await _strips(tester, '60-screens-$tag', screens);

      await _tab(tester, 'Today');
      await tester.tap(find.byKey(const ValueKey('hp-today-fab')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-create-habit')));
      await tester.pumpAndSettle();
      await _openMore(tester);
      await _sheetStrips(tester, '61-new-habit-$tag', scale);
      await tester.tap(find.text('Cancel'));
      await tester.pumpAndSettle();

      await tester.tap(find.byKey(const ValueKey('hp-today-fab')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-create-routine')));
      await tester.pumpAndSettle();
      await _openMore(tester);
      await _sheetStrips(tester, '62-new-routine-$tag', scale);
      await tester.tap(find.text('Cancel'));
      await tester.pumpAndSettle();
      expect(tester.takeException(), isNull);
    }
  });
}

class _FoundationShowcase extends StatelessWidget {
  const _FoundationShowcase({required this.themeId});

  final HpThemeId themeId;

  @override
  Widget build(BuildContext context) {
    final tokens = context.hp;
    return HpBottomBarScope(
      child: Builder(
        builder: (inner) => Scaffold(
          backgroundColor: Colors.transparent,
          body: Stack(
            children: [
              Positioned.fill(
                child: SafeArea(
                  bottom: false,
                  child: ListView(
                    padding: const EdgeInsets.fromLTRB(16, 12, 16, 128),
                    children: [
                      // Today-style header row: title + calendar + score ring.
                      Row(
                        crossAxisAlignment: CrossAxisAlignment.center,
                        children: [
                          Expanded(
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                const HpPageTitle('Today'),
                                const SizedBox(height: 2),
                                Text(
                                  '${themeId.label} · ${themeId.subtitle}',
                                  style: HpType.body(
                                    14,
                                    weight: FontWeight.w500,
                                    color: tokens.mute,
                                  ),
                                ),
                              ],
                            ),
                          ),
                          HpCircleButton(
                            icon: HpIconName.calendarMonth,
                            size: 44,
                            semanticLabel: 'Calendar',
                            onTap: () {},
                          ),
                          const SizedBox(width: 10),
                          const HpScoreRing(score: 75),
                        ],
                      ),
                      const SizedBox(height: 18),

                      // Shared button family matching button-lab.html.
                      Wrap(
                        spacing: 8,
                        runSpacing: 8,
                        crossAxisAlignment: WrapCrossAlignment.center,
                        children: [
                          HpSurfaceButton(
                            icon: HpIconName.layout,
                            label: 'Edit layout',
                            onTap: () {},
                          ),
                          HpRaisedButton(
                            icon: HpIconName.check,
                            iconActive: true,
                            label: 'Done',
                            onTap: () {},
                          ),
                          HpPillButton(
                            label: 'Today',
                            variant: HpPillVariant.reversed,
                            semanticLabel: 'Show undo toast',
                            onTap: () => showHpToast(
                              inner,
                              'Habit archived',
                              actionLabel: 'Undo',
                              onAction: () {},
                            ),
                          ),
                          HpPillButton(
                            label: 'Import',
                            variant: HpPillVariant.accent,
                            onTap: () {},
                          ),
                          HpCircleButton(
                            icon: HpIconName.cl,
                            size: 40,
                            nudge: HpCircleNudge.left,
                            semanticLabel: 'Previous',
                            onTap: () {},
                          ),
                          HpCircleButton(
                            icon: HpIconName.cr,
                            size: 40,
                            nudge: HpCircleNudge.right,
                            semanticLabel: 'Next',
                            onTap: () {},
                          ),
                        ],
                      ),
                      const SizedBox(height: 16),

                      // Switches & sliding segmented control.
                      Container(
                        padding: const EdgeInsets.all(14),
                        decoration: BoxDecoration(
                          color: tokens.card,
                          borderRadius: BorderRadius.circular(22),
                          border: Border.all(color: tokens.hairBorder),
                        ),
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Row(
                              children: [
                                Expanded(
                                  child: Text(
                                    'Controls & Segmented',
                                    style: HpType.body(
                                      15,
                                      weight: FontWeight.w700,
                                      color: tokens.ink,
                                    ),
                                  ),
                                ),
                                HpSwitch(value: true, onChanged: (_) {}),
                                HpSwitch(value: false, onChanged: (_) {}),
                              ],
                            ),
                            const SizedBox(height: 10),
                            HpSegmented<String>(
                              value: 'check',
                              options: const [
                                HpSegmentOption(
                                  value: 'check',
                                  child: Text('Check'),
                                ),
                                HpSegmentOption(
                                  value: 'percent',
                                  child: Text('Percent'),
                                ),
                                HpSegmentOption(
                                  value: 'avoid',
                                  child: Text('Avoid'),
                                ),
                              ],
                              onChanged: (_) {},
                            ),
                          ],
                        ),
                      ),
                      const SizedBox(height: 16),

                      // Role-based icons & dual-tone 9-colour palette preview.
                      Container(
                        padding: const EdgeInsets.all(14),
                        decoration: BoxDecoration(
                          color: tokens.card,
                          borderRadius: BorderRadius.circular(22),
                          border: Border.all(color: tokens.hairBorder),
                        ),
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              'Role Icons (Active) & 9-Colour Palette',
                              style: HpType.body(
                                15,
                                weight: FontWeight.w700,
                                color: tokens.ink,
                              ),
                            ),
                            const SizedBox(height: 12),
                            Wrap(
                              spacing: 12,
                              runSpacing: 10,
                              children: [
                                for (final item in const [
                                  (HpIconName.sunrise, 'orange'),
                                  (HpIconName.sun, 'aqua'),
                                  (HpIconName.moon, 'violet'),
                                  (HpIconName.clock, 'gray'),
                                  (HpIconName.heart, 'magenta'),
                                  (HpIconName.water, 'aqua'),
                                  (HpIconName.run, 'orange'),
                                  (HpIconName.book, 'blue'),
                                  (HpIconName.leaf, 'green'),
                                  (HpIconName.calm, 'violet'),
                                  (HpIconName.code, 'blue'),
                                  (HpIconName.flame, 'red'),
                                ])
                                  HpIcon(
                                    item.$1,
                                    size: 24,
                                    active: true,
                                    color: hpHabitColor(
                                      item.$2,
                                      tokens.isDark,
                                    ).color,
                                    accentColor: hpHabitColor(
                                      item.$2,
                                      tokens.isDark,
                                    ).color,
                                  ),
                              ],
                            ),
                            const SizedBox(height: 12),
                            Row(
                              mainAxisAlignment: MainAxisAlignment.spaceBetween,
                              children: [
                                for (final p in hpPalette)
                                  Container(
                                    width: 28,
                                    height: 28,
                                    decoration: BoxDecoration(
                                      color: hpHabitColor(
                                        p.key,
                                        tokens.isDark,
                                      ).color,
                                      shape: BoxShape.circle,
                                    ),
                                  ),
                              ],
                            ),
                          ],
                        ),
                      ),
                      const SizedBox(height: 16),

                      // Update required banner & lower cards sitting behind the blur strip.
                      const HpUpdateRequiredCard(),
                      const SizedBox(height: 14),
                      Row(
                        children: [
                          for (final pair in const [
                            ('Morning run', 'orange'),
                            ('Read 20 pages', 'blue'),
                          ])
                            Expanded(
                              child: Container(
                                margin: EdgeInsets.only(
                                  right: pair.$2 == 'orange' ? 10 : 0,
                                ),
                                height: 120,
                                padding: const EdgeInsets.all(14),
                                decoration: BoxDecoration(
                                  color: hpHabitColor(pair.$2, tokens.isDark)
                                      .color
                                      .withValues(
                                        alpha: tokens.isDark ? 0.25 : 0.16,
                                      ),
                                  borderRadius: BorderRadius.circular(22),
                                  border: Border.all(color: tokens.hairBorder),
                                ),
                                child: Text(
                                  pair.$1,
                                  style: HpType.display(
                                    17,
                                    weight: FontWeight.w600,
                                    color: tokens.ink,
                                  ),
                                ),
                              ),
                            ),
                        ],
                      ),
                    ],
                  ),
                ),
              ),
              const Positioned(
                left: 0,
                right: 0,
                bottom: 0,
                child: IgnorePointer(child: HpBottomBarBlurStrip()),
              ),
              Positioned(
                left: 0,
                right: 0,
                bottom: 0,
                child: HpBottomBar(selected: 0, onSelect: (_) {}),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
