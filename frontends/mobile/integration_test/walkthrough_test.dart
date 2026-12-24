/// Walks through every screen on a real phone and measures how long each
/// frame took, per action and per theme. Profile builds only (debug builds
/// are many times slower and say nothing about smoothness):
///
/// ```powershell
/// cd frontends\mobile
/// $env:HP_WALK_NAME = 'before'
/// flutter drive --profile -d <device id> --driver=test_driver/perf_driver.dart --target=integration_test/walkthrough_test.dart
/// ```
///
/// Results: `build/perf/<HP_WALK_NAME>.json`, plus one `HP_WALK` line per
/// action in the console. A frame is janky when building or drawing it took
/// longer than one frame at the screen's rate (11.1 ms at 90 Hz), as in
/// `lib/ui/frame_stats.dart`. `--dart-define=HP_THEMES=light,glass` runs a
/// subset of themes, `--dart-define=HP_PARTS=today,journal` a subset of tabs
/// (`sync` = the rounds a signed-in phone runs, against a fake server in
/// this process; `HP_PARTS=calibrate` only times the speed test).
///
/// Before the walk, `calibrate` times a fixed piece of the app's own work
/// (`cpu_bench_ms`, the median of 5 runs) and a tick's database write
/// (`write_ms`), so a phone slowed down by `tool/weak_phone.ps1` can be
/// compared with the plain phone.
///
/// It uses its own database file (`walkthrough.db`), so a copy of the app
/// someone uses on that phone keeps its data, and fake reminders, so no
/// permission dialog stops it.
library;

import 'dart:convert';
import 'dart:io';
import 'dart:ui' show FramePhase, FrameTiming, PlatformDispatcher;

import 'package:flutter/material.dart'; // ignore: deprecated_member_use
import 'package:flutter/rendering.dart';
import 'package:flutter/scheduler.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:habits/app_controller.dart';
import 'package:habits/core/dates.dart';
import 'package:habits/data/api_client.dart';
import 'package:habits/data/app_lock.dart';
import 'package:habits/data/backup.dart';
import 'package:habits/data/backup_files.dart';
import 'package:habits/data/local_db.dart';
import 'package:habits/data/reminders.dart';
import 'package:habits/data/repository.dart';
import 'package:habits/data/system_channel.dart';
import 'package:habits/main.dart' as app;
import 'package:habits/ui/account_screens.dart';
import 'package:habits/ui/frame_stats.dart';
import 'package:habits/ui/habit_detail_screen.dart';
import 'package:habits/ui/hp_controls.dart';
import 'package:habits/ui/hp_icons.dart';
import 'package:habits/ui/hp_slide_pager.dart';
import 'package:habits/ui/hp_theme.dart';
import 'package:habits/ui/today_carousel.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:integration_test/integration_test.dart';
import 'package:timezone/data/latest.dart' as tzdata;
import 'package:timezone/timezone.dart' as tz;

import 'sample_data.dart';

const _themeNames = String.fromEnvironment(
  'HP_THEMES',
  defaultValue: 'light,dark,black,glass',
);

/// Which tabs to walk after signing in as a guest (`--dart-define=
/// HP_PARTS=today` for a quick check); all five by default.
const _parts = String.fromEnvironment(
  'HP_PARTS',
  defaultValue: 'today,sync,tiles,journal,stats,settings',
);

/// `--dart-define=HP_ONLY=today_scroll,today_week_swipe` runs only the
/// named actions (the others are skipped), for quick experiments.
const _only = String.fromEnvironment('HP_ONLY');

/// `--dart-define=HP_TRACE=today_week_swipe` also records a timeline of the
/// named actions (with each widget's build, layout and paint), saved by the
/// driver as `build/perf/<HP_WALK_NAME>-<action>.timeline.json`. Needs
/// `flutter drive --no-dds` (the app connects to its own VM service).
const _trace = String.fromEnvironment('HP_TRACE');

void main() {
  final binding = IntegrationTestWidgetsFlutterBinding.ensureInitialized();
  binding.framePolicy = LiveTestWidgetsFlutterBindingFramePolicy.fullyLive;

  testWidgets('walk through every screen', (tester) async {
    final folder = await SystemChannel.filesDir();
    final file = File('$folder/walkthrough.db');
    for (final suffix in const ['', '-wal', '-shm', '-journal']) {
      final f = File('${file.path}$suffix');
      if (f.existsSync()) f.deleteSync();
    }
    final reminders = Reminders(platform: _QuietReminders());
    await reminders.init();
    final controller = AppController(
      repository: Repository(LocalDb.open(file.path)),
      // Only the walk's `sync` part sets a token: with none, nothing is sent.
      api: ApiClient(client: _WalkServer().client),
      reminders: reminders,
      authenticator: _YesAuthenticator(),
    );
    await controller.start();
    await tester.pumpWidget(app.HabitsApp(controller: controller));
    await tester.pump(const Duration(seconds: 1));

    final walk = _Walk(tester, binding, controller);
    await walk.calibrate();
    final themes = [
      for (final name in _themeNames.split(','))
        if (name.trim().isNotEmpty) HpThemeId.parse(name.trim()),
    ];
    for (final theme in themes) {
      if (_parts.trim() == 'calibrate') break;
      if (controller.isGuest) await controller.deleteGuestData();
      controller.repository.db.setMeta(AppController.welcomeSeenKey, null);
      controller.repository.db.setMeta('user_email', null);
      walk.theme = theme.name;
      controller.selectTheme(theme);
      await walk.idle(600);
      await walk.signedOut();
      await walk.guest();
    }
    controller.sync.stop();
    binding.reportData = {
      ...?binding.reportData,
      'hz': walk.effectiveHz,
      'display_hz': walk.displayHz,
      'screen_px': [
        tester.view.physicalSize.width,
        tester.view.physicalSize.height,
      ],
      ...walk.bench,
      'actions': walk.results,
    };
  }, timeout: const Timeout(Duration(minutes: 40)));
}

class _Walk {
  _Walk(this.tester, this.binding, this.controller);

  final WidgetTester tester;
  final IntegrationTestWidgetsFlutterBinding binding;
  final AppController controller;
  final results = <String, Object?>{};
  final bench = <String, Object?>{};
  final _allVsyncStarts = <int>[];
  String theme = 'light';

  double get displayHz {
    final views = PlatformDispatcher.instance.views;
    final rate = views.isEmpty ? 60.0 : views.first.display.refreshRate;
    return rate.isFinite && rate >= 30 ? rate : 60.0;
  }

  double get effectiveHz => effectiveRefreshRate(_allVsyncStarts, displayHz);

  Repository get repo => controller.repository;

  Size get screen => tester.view.physicalSize / tester.view.devicePixelRatio;

  Future<void> idle(int ms) => binding.delayed(Duration(milliseconds: ms));

  static final _onlySet = _only.isEmpty
      ? const <String>{}
      : _only
            .split(',')
            .map((s) => s.trim())
            .where((s) => s.isNotEmpty)
            .toSet();

  bool wants(String name) => _onlySet.isEmpty || _onlySet.contains(name);

  bool wantsAny(Iterable<String> names) =>
      _onlySet.isEmpty || names.any(_onlySet.contains);

  Finder verticalScrollable({Finder? of}) {
    final base = find.byWidgetPredicate(
      (w) => w is Scrollable && w.axisDirection == AxisDirection.down,
    );
    return of == null ? base : find.descendant(of: of, matching: base);
  }

  Future<void> jumpScrollTop({Finder? of}) async {
    final f = verticalScrollable(of: of);
    if (f.evaluate().isEmpty) return;
    final pos = tester.state<ScrollableState>(f.first).position;
    if (pos.hasContentDimensions && pos.pixels > 0) {
      pos.jumpTo(0);
      await idle(250);
    }
  }

  bool isCompleteToday(String id) {
    final items = repo.dayView(todayString()).items;
    for (final item in items) {
      if (item.habit.id == id) return (item.entry?.value ?? 0) >= 100;
    }
    return false;
  }

  int? activeRoutineIndex(int count) {
    int? best;
    var bestWidth = 0.0;
    for (var i = 0; i < count; i++) {
      final dot = find.byKey(ValueKey('hp-routine-dot-$i'));
      if (dot.evaluate().isEmpty) continue;
      final w = tester.getSize(dot.first).width;
      if (w > bestWidth) {
        bestWidth = w;
        best = i;
      }
    }
    return bestWidth >= 18.0 ? best : null;
  }

  /// Runs a continuous multi-tab drag across all 5 tabs using overlapping
  /// two-finger relays so finger coordinates stay on-screen and the relay
  /// exercises landing directly on nested pagers (such as Tiles).
  Future<void> relaySwipeTabs({required bool forward}) async {
    final w = screen.width;
    final topPad = tester.view.padding.top / tester.view.devicePixelRatio;
    final startX = forward ? w * 0.88 : w * 0.12;
    const relays = 5;
    const stepsPerRelay = 20;
    final stepDx = (forward ? -1 : 1) * (w * 0.042);

    TestGesture? current;
    try {
      for (var r = 0; r < relays; r++) {
        final y = (r == 0 || r.isEven) ? topPad + 36.0 : screen.height * 0.44;
        final next = await tester.startGesture(Offset(startX, y));
        await idle(16);
        if (current != null) {
          await current.up();
          await idle(16);
        }
        current = next;
        for (var s = 0; s < stepsPerRelay; s++) {
          await current.moveBy(Offset(stepDx, 0));
          await idle(16);
        }
      }
      if (current != null) {
        await current.up();
        current = null;
      }
    } finally {
      if (current != null) {
        await current.cancel();
      }
    }
    await idle(900);
  }

  /// Runs [action] while collecting frame timings; only frames the app asks
  /// for are drawn meanwhile (the test's own pumps just wait).
  Future<void> measure(String name, Future<void> Function() action) async {
    if (!wants(name)) return;
    await idle(400);
    final frames = <FrameTiming>[];
    void add(List<FrameTiming> timings) => frames.addAll(timings);
    SchedulerBinding.instance.addTimingsCallback(add);
    binding.framePolicy =
        LiveTestWidgetsFlutterBindingFramePolicy.benchmarkLive;
    String? problem;
    try {
      if (_trace.split(',').contains(name)) {
        debugProfileBuildsEnabled = true;
        debugProfileLayoutsEnabled = true;
        debugProfilePaintsEnabled = true;
        try {
          await binding.traceAction(
            action,
            streams: const ['Dart', 'Embedder', 'GC'],
            reportKey: 'timeline_$theme/$name',
          );
        } finally {
          debugProfileBuildsEnabled = false;
          debugProfileLayoutsEnabled = false;
          debugProfilePaintsEnabled = false;
        }
      } else {
        await action();
      }
    } catch (error) {
      problem = '$error'.split('\n').first;
    } finally {
      binding.framePolicy = LiveTestWidgetsFlutterBindingFramePolicy.fullyLive;
      // Frame timings arrive in batches; wait for the last ones.
      await idle(700);
      SchedulerBinding.instance.removeTimingsCallback(add);
    }
    final thrown = tester.takeException();
    if (thrown != null) problem ??= '$thrown'.split('\n').first;
    final summary = _summarize(frames, problem);
    results['$theme/$name'] = summary;
    // ignore: avoid_print
    print('HP_WALK $theme/$name ${_line(summary)}');
  }

  Map<String, Object?> _summarize(List<FrameTiming> frames, String? problem) {
    final vsyncs = [
      for (final f in frames) f.timestampInMicroseconds(FramePhase.vsyncStart),
    ];
    _allVsyncStarts.addAll(vsyncs);
    final hz = effectiveRefreshRate(
      vsyncs.length >= 10 ? vsyncs : _allVsyncStarts,
      displayHz,
    );
    final budget = frameBudgetMicros(hz);
    final build = [for (final f in frames) f.buildDuration.inMicroseconds]
      ..sort();
    final raster = [for (final f in frames) f.rasterDuration.inMicroseconds]
      ..sort();
    var janky = 0;
    for (final f in frames) {
      if (f.buildDuration.inMicroseconds > budget ||
          f.rasterDuration.inMicroseconds > budget) {
        janky++;
      }
    }
    double at(List<int> sorted, double q) =>
        sorted.isEmpty ? 0 : sorted[((sorted.length - 1) * q).round()] / 1000;
    return {
      'frames': frames.length,
      'janky': janky,
      'build_p50': at(build, 0.5),
      'build_p90': at(build, 0.9),
      'build_p99': at(build, 0.99),
      'build_max': at(build, 1),
      'raster_p50': at(raster, 0.5),
      'raster_p90': at(raster, 0.9),
      'raster_p99': at(raster, 0.99),
      'raster_max': at(raster, 1),
      'problem': ?problem,
    };
  }

  String _line(Map<String, Object?> s) {
    String ms(Object? v) => (v as double).toStringAsFixed(1);
    return 'frames ${s['frames']} janky ${s['janky']} | '
        'build p50 ${ms(s['build_p50'])} p90 ${ms(s['build_p90'])} '
        'max ${ms(s['build_max'])} | raster p50 ${ms(s['raster_p50'])} '
        'p90 ${ms(s['raster_p90'])} max ${ms(s['raster_max'])}'
        '${s['problem'] != null ? ' | PROBLEM ${s['problem']}' : ''}';
  }

  // ---------------------------------------------------------------- moves

  Future<void> tap(Finder finder, {int wait = 700}) async {
    await tester.tap(finder.first, warnIfMissed: false);
    await idle(wait);
  }

  Future<void> tapKey(String key, {int wait = 700}) =>
      tap(find.byKey(ValueKey(key)), wait: wait);

  /// A finger flick up (positive [dy] scrolls towards the end) from the
  /// middle of the screen, then the scroll coasting to a stop.
  Future<void> flick(double dy, {Offset? from, int wait = 1400}) async {
    final start = from ?? Offset(screen.width / 2, screen.height * 0.55);
    await tester.timedDragFrom(
      start,
      Offset(0, -dy),
      const Duration(milliseconds: 220),
    );
    await idle(wait);
  }

  Future<void> swipeSideways(Finder finder, double dx) async {
    final centre = tester.getCenter(finder.first);
    await tester.timedDragFrom(
      centre,
      Offset(dx, 0),
      const Duration(milliseconds: 260),
    );
    await idle(900);
  }

  NavigatorState get _root =>
      tester.state<NavigatorState>(find.byType(Navigator).first);

  Future<void> back({int wait = 800}) async {
    await _root.maybePop();
    await idle(wait);
  }

  Future<void> tab(String name) => tapKey('hp-nav-$name', wait: 900);

  /// Closes every page and sheet and shows Today.
  Future<void> home() async {
    _root.popUntil((route) => route.isFirst);
    await idle(600);
    if (find.byKey(const ValueKey('hp-nav-today')).evaluate().isNotEmpty) {
      await tab('today');
    }
  }

  /// The Stats and habit-page calendars' month arrows.
  Finder monthArrow(String label) => find.byWidgetPredicate(
    (w) =>
        (w is HpPress && w.semanticLabel == label) ||
        (w is HpCircleButton && w.semanticLabel == label),
  );

  /// Tiles' Habits | Routines switch.
  Finder pane(String label) => find.descendant(
    of: find.byWidgetPredicate((w) => w is HpSegmented),
    matching: find.text(label),
  );

  String habitId(String name) =>
      repo.habits.firstWhere((h) => h.name == name).id;

  // ---------------------------------------------------------------- calibrate

  /// Times a fixed piece of the app's own work on the sample data: what a
  /// fresh start computes for Today and Stats (every logged value read from
  /// SQLite, each habit's figures, 90 days of scores, streaks). The median
  /// of 5 runs is `cpu_bench_ms`. Then times 20 ticks' database writes
  /// (`write_ms`, median), which wait for the phone's storage.
  Future<void> calibrate() async {
    final path = '${await SystemChannel.filesDir()}/calibrate.db';
    for (final suffix in const ['', '-wal', '-shm', '-journal']) {
      final f = File('$path$suffix');
      if (f.existsSync()) f.deleteSync();
    }
    final db = LocalDb.open(path);
    fillSampleGuest(db, seed: 11);
    final today = todayString();
    final runs = <int>[];
    for (var i = 0; i < 5; i++) {
      final sw = Stopwatch()..start();
      final fresh = Repository(db);
      fresh.habitStats(today);
      fresh.scores(addDays(today, -89), today);
      for (var d = 0; d < 7; d++) {
        fresh.dayView(addDays(today, -d));
      }
      runs.add(sw.elapsedMicroseconds);
      await idle(200);
    }
    final repo = Repository(db);
    final habit = repo.habits.first;
    final writes = <int>[];
    for (var i = 0; i < 20; i++) {
      final sw = Stopwatch()..start();
      repo.logEntry(habit, today, i.isEven ? 100 : 0);
      writes.add(sw.elapsedMicroseconds);
      await idle(50);
    }
    db.close();
    int median(List<int> v) => (v..sort())[v.length ~/ 2];
    bench['cpu_bench_ms'] = median(runs) / 1000;
    bench['write_ms'] = median(writes) / 1000;
    bench['write_max_ms'] = writes.reduce((a, b) => a > b ? a : b) / 1000;
    // ignore: avoid_print
    print(
      'HP_WALK calibrate cpu_bench_ms ${bench['cpu_bench_ms']} '
      'write_ms ${bench['write_ms']} write_max_ms ${bench['write_max_ms']}',
    );
  }

  // ---------------------------------------------------------------- sync

  /// What a signed-in phone does that a guest doesn't: sync rounds against
  /// a server (a fake one in this process, answering at once, so only the
  /// phone's own work is timed). The first round uploads the whole sample
  /// (unmeasured, like a guest's data moving into a new account); then a
  /// tick and the round that follows it 0.8 s later, and an empty round
  /// (the one-a-minute check).
  Future<void> syncRounds() async {
    final api = controller.api;
    api.token = 'walk';
    try {
      await controller.sync.sync();
      await idle(1500);
      final name = sampleOpenToday.first;
      await tester.scrollUntilVisible(
        find.byKey(ValueKey('hp-check-${habitId(name)}')),
        200,
        scrollable: find.byType(Scrollable).first,
      );
      await idle(600);
      await measure('sync_tick_and_round', () async {
        final check = find.byKey(ValueKey('hp-check-${habitId(name)}'));
        await tap(check, wait: 2500);
        await tester.scrollUntilVisible(
          check,
          250,
          scrollable: verticalScrollable().first,
        );
        await idle(200);
        await tap(check, wait: 2500);
      });
      await measure('sync_empty_round', () async {
        for (var i = 0; i < 3; i++) {
          await controller.sync.sync();
          await idle(900);
        }
      });
    } finally {
      api.token = null;
    }
  }

  // ---------------------------------------------------------------- signed out

  Future<void> signedOut() async {
    if (controller.isGuest) {
      await controller.deleteGuestData();
      repo.db.setMeta(AppController.welcomeSeenKey, null);
      repo.db.setMeta('user_email', null);
    }
    await idle(900);
    if (wantsAny(const [
      'welcome_to_login',
      'login_mode_switch',
      'login_typing',
      'forgot_password_open_close',
    ])) {
      if (find
          .byKey(const ValueKey('hp-welcome-login'))
          .evaluate()
          .isNotEmpty) {
        if (wants('welcome_to_login')) {
          await measure('welcome_to_login', () async {
            await tapKey('hp-welcome-login', wait: 900);
          });
        } else {
          await tapKey('hp-welcome-login', wait: 900);
        }
      }
      await measure('login_mode_switch', () async {
        for (var i = 0; i < 2; i++) {
          await tap(find.text('Sign up'), wait: 900);
          await tap(find.text('Log in'), wait: 900);
        }
      });
      await measure('login_typing', () async {
        final email = find.descendant(
          of: find.widgetWithText(HpAuthField, 'Email'),
          matching: find.byType(TextField),
        );
        await tap(email, wait: 900);
        for (final text in ['m', 'me@', 'me@exam', 'me@example.com']) {
          tester.testTextInput.updateEditingValue(
            TextEditingValue(
              text: text,
              selection: TextSelection.collapsed(offset: text.length),
            ),
          );
          await idle(150);
        }
        final password = find.descendant(
          of: find.byType(HpPasswordField),
          matching: find.byType(TextField),
        );
        await tap(password, wait: 600);
        for (final text in ['s', 'sec', 'secret12']) {
          tester.testTextInput.updateEditingValue(
            TextEditingValue(
              text: text,
              selection: TextSelection.collapsed(offset: text.length),
            ),
          );
          await idle(150);
        }
        final eye = find.ancestor(
          of: find.byType(HpEyeIcon),
          matching: find.byType(HpPress),
        );
        await tap(eye, wait: 500);
        await tap(eye, wait: 500);
        FocusManager.instance.primaryFocus?.unfocus();
        await idle(900);
      });
      await measure('forgot_password_open_close', () async {
        await tap(find.text('Forgot password?'), wait: 900);
        await back(wait: 900);
      });
    }
    // Return to Welcome so we can start without an account from there.
    while (_root.canPop() &&
        find.byKey(const ValueKey('hp-welcome-guest')).evaluate().isEmpty) {
      await back(wait: 900);
    }
    // Start without an account, then fill the phone.
    if (find.byKey(const ValueKey('hp-welcome-guest')).evaluate().isNotEmpty) {
      if (wants('welcome_to_today')) {
        await measure('welcome_to_today', () async {
          await tapKey('hp-welcome-guest', wait: 1200);
          if (!controller.isGuest ||
              find.byKey(const ValueKey('hp-nav-today')).evaluate().isEmpty) {
            throw StateError('welcome_to_today did not reach Today');
          }
        });
      } else {
        await tapKey('hp-welcome-guest', wait: 1200);
      }
    } else if (find
        .byKey(const ValueKey('hp-login-guest'))
        .evaluate()
        .isNotEmpty) {
      await tester.ensureVisible(find.byKey(const ValueKey('hp-login-guest')));
      await idle(300);
      await tapKey('hp-login-guest', wait: 1200);
    }
    if (!controller.isGuest) controller.startGuest();
    fillSampleGuest(repo.db);
    repo.notifyRemoteChange();
    await idle(1500);
  }

  // ---------------------------------------------------------------- the app

  Future<void> guest() async {
    final parts = _parts.split(',').map((p) => p.trim()).toSet();
    await home();
    if (parts.contains('today') &&
        wantsAny(const [
          'today_scroll',
          'today_week_strip',
          'today_month_calendar',
          'today_week_swipe',
          'today_month_swipe',
          'today_month_pick',
          'today_carousel',
          'today_create_menu',
          'today_new_habit_form',
          'today_new_routine_form',
          'today_tick_split_move',
          'today_tick_to_perfect_day',
          'today_untick',
          'today_edit_layout',
          'habit_detail_open_close',
          'habit_detail_calendar_swipe',
          'habit_page_open_scroll_close',
        ])) {
      await today();
      await home();
    }
    if (parts.contains('sync') &&
        wantsAny(const ['sync_tick_and_round', 'sync_empty_round'])) {
      await syncRounds();
      await home();
    }
    await measure('tab_switch_all', () async {
      for (final name in ['tiles', 'journal', 'stats', 'settings', 'today']) {
        await tab(name);
      }
    });
    if (wants('multi_tab_swipe')) {
      await home();
      await jumpScrollTop();
      await measure('multi_tab_swipe', () async {
        await relaySwipeTabs(forward: true);
        if (find.text('Settings.').evaluate().isEmpty) {
          throw StateError('multi_tab_swipe forward did not reach Settings');
        }
        await relaySwipeTabs(forward: false);
        if (find.byKey(const ValueKey('hp-week-strip')).evaluate().isEmpty) {
          throw StateError('multi_tab_swipe back did not return to Today');
        }
      });
      await home();
    }
    if (parts.contains('tiles') &&
        wantsAny(const [
          'tiles_scroll',
          'tiles_routines_pane',
          'habit_form_open_close',
          'tiles_edit_habit_sheet',
          'new_habit_open_close',
          'routine_sheet_open_close',
          'tiles_edit_routine_sheet',
        ])) {
      await tiles();
      await home();
    }
    if (parts.contains('journal') &&
        wantsAny(const [
          'journal_scroll_year',
          'journal_jump_bottom',
          'journal_jump_top',
          'journal_jump_bottom_top',
          'journal_search_typing',
          'journal_entry_open_close',
          'journal_composer_open_close',
          'journal_filter_sheet',
        ])) {
      await journal();
      await home();
    }
    if (parts.contains('stats') &&
        wantsAny(const [
          'stats_scroll',
          'stats_calendar_months',
          'stats_calendar_swipe',
        ])) {
      await stats();
      await home();
    }
    if (parts.contains('settings') &&
        wantsAny(const [
          'settings_scroll',
          'settings_account',
          'settings_appearance',
          'settings_notifications',
          'settings_privacy_security',
          'settings_data_sync',
          'settings_ai_mcp',
          'settings_about',
          'import_sheet_open_close',
        ])) {
      await settings();
      await home();
    }
  }

  Future<void> today() async {
    await measure('today_scroll', () async {
      await flick(700);
      await flick(700);
      await flick(-700);
      await flick(-700);
    });
    await jumpScrollTop();
    await measure('today_week_strip', () async {
      final strip = find.byKey(const ValueKey('hp-week-strip'));
      final rect = tester.getRect(strip.first);
      await tester.tapAt(rect.centerLeft + Offset(rect.width / 14, 0));
      await idle(900);
      await tapKey('hp-today-jump-pill', wait: 900);
    });
    await measure('today_month_calendar', () async {
      await tapKey('hp-today-cal-toggle', wait: 900);
      await tapKey('hp-today-cal-toggle', wait: 900);
    });
    // Swipes the week strip back three weeks and forward one, then Today.
    await measure('today_week_swipe', () async {
      final strip = find.byKey(const ValueKey('hp-week-strip'));
      await swipeSideways(strip, 220);
      await swipeSideways(strip, 220);
      await swipeSideways(strip, -220);
      await swipeSideways(strip, 220);
      await swipeSideways(strip, 220);
      await tapKey('hp-today-jump-pill', wait: 1000);
    });
    // Opens the month calendar, swipes two months back and one forward,
    // uses both arrows, and closes it.
    await measure('today_month_swipe', () async {
      await tapKey('hp-today-cal-toggle', wait: 900);
      final rect = tester.getRect(
        find.byKey(const ValueKey('hp-month-calendar')).first,
      );
      final from = Offset(rect.center.dx, rect.top + rect.height * 0.62);
      Future<void> swipeAt(double dx) async {
        await tester.timedDragFrom(
          from,
          Offset(dx, 0),
          const Duration(milliseconds: 260),
        );
        await idle(900);
      }

      await swipeAt(220);
      await swipeAt(220);
      await swipeAt(-220);
      await tapKey('hp-cal-prev', wait: 800);
      await tapKey('hp-cal-next', wait: 800);
      await tapKey('hp-today-cal-toggle', wait: 900);
    });
    // Opens the calendar, picks a day last week, goes back to today, and
    // leaves the calendar closed (older builds closed it on the pick).
    await measure('today_month_pick', () async {
      await tapKey('hp-today-cal-toggle', wait: 900);
      final lastWeek = addDays(todayString(), -7);
      await tapKey('hp-cal-day-$lastWeek', wait: 1000);
      await tapKey('hp-today-jump-pill', wait: 1000);
      if (find
          .byKey(const ValueKey('hp-month-calendar'))
          .evaluate()
          .isNotEmpty) {
        await tapKey('hp-today-cal-toggle', wait: 900);
      }
    });
    if (wants('today_carousel')) {
      await jumpScrollTop();
      if (find
          .byKey(const ValueKey('hp-routine-dot-2'))
          .evaluate()
          .isNotEmpty) {
        await tapKey('hp-routine-dot-2', wait: 700);
      }
      await measure('today_carousel', () async {
        final carousel = find.byKey(const ValueKey('hp-routine-carousel'));
        await swipeSideways(carousel, -260);
        await swipeSideways(carousel, -260);
        await swipeSideways(carousel, 260);
        await swipeSideways(carousel, 260);
      });
    }
    await measure('today_create_menu', () async {
      await tapKey('hp-today-fab', wait: 900);
      await tapKey('hp-create-scrim', wait: 900);
    });
    // Create › New habit and Create › New routine: open each form from the
    // + button, scroll it to the end and back, and close it.
    for (final (name, key) in const [
      ('today_new_habit_form', 'hp-create-habit'),
      ('today_new_routine_form', 'hp-create-routine'),
    ]) {
      await measure(name, () async {
        await tapKey('hp-today-fab', wait: 900);
        await tapKey(key, wait: 1100);
        for (final dy in const [500.0, 500.0, -500.0, -500.0]) {
          await flick(dy, wait: 900);
        }
        await back(wait: 1000);
      });
      await home();
    }
    // Tick an incomplete habit moving it into Completed, then scroll far down
    // and back up to verify the routine carousel stays on its active routine.
    if (wants('today_tick_split_move')) {
      await jumpScrollTop();
      final carouselWidget = tester.widget<TodayRoutineCarousel>(
        find.byType(TodayRoutineCarousel).first,
      );
      final routineCount = carouselWidget.routines.length;
      final defaultIdx = carouselWidget.currentIndex;
      var targetIdx = (defaultIdx != null && defaultIdx > 0)
          ? defaultIdx
          : (routineCount > 3 ? 3 : (routineCount > 1 ? 1 : 0));
      if (activeRoutineIndex(routineCount) != targetIdx &&
          find
              .byKey(ValueKey('hp-routine-dot-$targetIdx'))
              .evaluate()
              .isNotEmpty) {
        await tapKey('hp-routine-dot-$targetIdx', wait: 800);
      }
      targetIdx = activeRoutineIndex(routineCount) ?? targetIdx;
      final id = habitId(sampleOpenToday.first);
      final check = find.byKey(ValueKey('hp-check-$id'));
      await tester.scrollUntilVisible(
        check,
        220,
        scrollable: verticalScrollable().first,
      );
      await idle(300);
      await measure('today_tick_split_move', () async {
        if (find
            .byKey(const ValueKey('hp-habits-section-incomplete'))
            .evaluate()
            .isEmpty) {
          throw StateError('Incomplete section missing before tick');
        }
        await tap(check, wait: 700);
        if (!isCompleteToday(id)) {
          throw StateError('Ticked habit did not complete');
        }
        for (var i = 0; i < 3; i++) {
          await flick(800, wait: 700);
        }
        for (var i = 0; i < 4; i++) {
          await flick(-900, wait: 700);
        }
        await jumpScrollTop();
        final afterIdx = activeRoutineIndex(routineCount);
        if (afterIdx != targetIdx) {
          throw StateError(
            'Routine carousel jumped from $targetIdx to $afterIdx after scroll',
          );
        }
      });
      // Restore the habit to incomplete so later steps still start open.
      if (isCompleteToday(id)) {
        await tester.scrollUntilVisible(
          check,
          250,
          scrollable: verticalScrollable().first,
        );
        await idle(200);
        await tap(check, wait: 600);
        await jumpScrollTop();
      }
    }
    // Scroll the open habits into view, then tick them: the last one makes
    // a perfect day (celebration).
    await measure('today_tick_to_perfect_day', () async {
      for (final name in sampleOpenToday) {
        final check = find.byKey(ValueKey('hp-check-${habitId(name)}'));
        await tester.scrollUntilVisible(
          check,
          200,
          scrollable: verticalScrollable().first,
        );
        await idle(300);
        await tap(check, wait: 700);
      }
      await idle(3000);
    });
    await measure('today_untick', () async {
      await jumpScrollTop();
      for (final name in sampleOpenToday) {
        final check = find.byKey(ValueKey('hp-check-${habitId(name)}'));
        await tester.scrollUntilVisible(
          check,
          250,
          scrollable: verticalScrollable().first,
        );
        await idle(200);
        await tap(check, wait: 700);
        await jumpScrollTop();
      }
    });
    await home();
    await measure('today_edit_layout', () async {
      await tester.scrollUntilVisible(
        find.byKey(const ValueKey('hp-edit-layout-btn')),
        300,
        scrollable: find.byType(Scrollable).first,
      );
      await idle(300);
      await tapKey('hp-edit-layout-btn', wait: 900);
      await flick(500);
      await flick(-500);
      // The top button hides while editing; the floating Done ends it.
      await tapKey('hp-edit-layout-done', wait: 900);
    });
    await home();
    await jumpScrollTop();
    if (wants('habit_detail_open_close')) {
      final tile = find.byKey(
        ValueKey('hp-tile-body-${habitId('Morning run')}'),
      );
      await tester.scrollUntilVisible(
        tile,
        250,
        scrollable: verticalScrollable().first,
      );
      await idle(400);
      await measure('habit_detail_open_close', () async {
        await tap(tile, wait: 1000);
        if (find.byType(HabitDetailScreen).evaluate().isEmpty) {
          throw StateError('HabitDetailScreen did not open');
        }
        await back(wait: 1000);
      });
    }
    if (wants('habit_detail_calendar_swipe')) {
      final tile = find.byKey(
        ValueKey('hp-tile-body-${habitId('Morning run')}'),
      );
      await tester.scrollUntilVisible(
        tile,
        250,
        scrollable: verticalScrollable().first,
      );
      await idle(200);
      await tap(tile, wait: 1000);
      final pager = find.descendant(
        of: find.byType(HabitDetailScreen),
        matching: find.byWidgetPredicate((w) => w is HpSlidePager),
      );
      await tester.scrollUntilVisible(
        pager.first,
        250,
        scrollable: verticalScrollable(of: find.byType(HabitDetailScreen))
            .first,
      );
      await idle(500);
      await measure('habit_detail_calendar_swipe', () async {
        final rect = tester.getRect(pager.first);
        final from = rect.center;
        for (final dx in const [220.0, 220.0, -220.0, -220.0]) {
          await tester.timedDragFrom(
            from,
            Offset(dx, 0),
            const Duration(milliseconds: 260),
          );
          await idle(900);
        }
      });
      await back(wait: 900);
    }
    if (wants('habit_page_open_scroll_close')) {
      await jumpScrollTop();
      final tile = find.byKey(
        ValueKey('hp-tile-body-${habitId('Morning run')}'),
      );
      await tester.scrollUntilVisible(
        tile,
        250,
        scrollable: verticalScrollable().first,
      );
      await idle(300);
      await measure('habit_page_open_scroll_close', () async {
        await tap(tile, wait: 1000);
        // The month calendar sits below the charts: the list builds it only
        // once it scrolls near.
        await tester.scrollUntilVisible(
          monthArrow('Previous month').first,
          250,
          scrollable: verticalScrollable(of: find.byType(HabitDetailScreen))
              .first,
        );
        await idle(400);
        await tap(monthArrow('Previous month'), wait: 600);
        await tap(monthArrow('Previous month'), wait: 600);
        await flick(-700);
        await back(wait: 1000);
      });
    }
  }

  Future<void> tiles() async {
    await tab('tiles');
    await measure('tiles_scroll', () async {
      await flick(700);
      await flick(-700);
    });
    await measure('tiles_routines_pane', () async {
      await tap(pane('Routines'), wait: 900);
      await flick(400);
      await flick(-400);
      await tap(pane('Habits'), wait: 900);
    });
    await measure('habit_form_open_close', () async {
      await tapKey('hp-habit-row-${habitId('Meditate')}', wait: 1000);
      await back(wait: 1000);
    });
    if (wants('tiles_edit_habit_sheet')) {
      await jumpScrollTop();
      await measure('tiles_edit_habit_sheet', () async {
        await tapKey('hp-habit-row-${habitId('Meditate')}', wait: 1100);
        for (final dy in const [500.0, 500.0, -500.0, -500.0]) {
          await flick(dy, wait: 900);
        }
        await back(wait: 1000);
      });
    }
    await measure('new_habit_open_close', () async {
      await tapKey('hp-tiles-add', wait: 1000);
      await back(wait: 1000);
    });
    await measure('routine_sheet_open_close', () async {
      await tap(pane('Routines'), wait: 900);
      final routine = repo.categories.first;
      await tapKey('hp-routine-row-${routine.id}', wait: 1000);
      await back(wait: 1000);
      await tap(pane('Habits'), wait: 900);
    });
    if (wants('tiles_edit_routine_sheet')) {
      await tap(pane('Routines'), wait: 900);
      final routine = repo.categories.first;
      await measure('tiles_edit_routine_sheet', () async {
        await tapKey('hp-routine-row-${routine.id}', wait: 1100);
        for (final dy in const [500.0, 500.0, -500.0, -500.0]) {
          await flick(dy, wait: 900);
        }
        await back(wait: 1000);
      });
      await tap(pane('Habits'), wait: 900);
    }
  }

  Future<void> journal() async {
    await tab('journal');
    await measure('journal_scroll_year', () async {
      for (var i = 0; i < 6; i++) {
        await flick(900, wait: 900);
      }
      for (var i = 0; i < 6; i++) {
        await flick(-900, wait: 900);
      }
    });
    await measure('journal_jump_bottom', () async {
      await jumpScrollTop();
      await tapKey('hp-journal-scroll-btn', wait: 1800);
    });
    await measure('journal_jump_top', () async {
      await tapKey('hp-journal-scroll-btn', wait: 1600);
    });
    if (wants('journal_jump_bottom_top')) {
      await jumpScrollTop();
      await idle(400);
      await measure('journal_jump_bottom_top', () async {
        final btn = find.byKey(const ValueKey('hp-journal-scroll-btn'));
        if (btn.evaluate().isEmpty) {
          throw StateError('Journal jump button missing');
        }
        await tap(btn, wait: 2000);
        final posBottom = tester
            .state<ScrollableState>(verticalScrollable().first)
            .position;
        if (posBottom.maxScrollExtent < 2000 ||
            (posBottom.maxScrollExtent - posBottom.pixels).abs() > 24) {
          throw StateError(
            'Journal did not reach bottom: '
            '${posBottom.pixels.toStringAsFixed(0)} / '
            '${posBottom.maxScrollExtent.toStringAsFixed(0)}',
          );
        }
        final labelBottom = tester.widget<HpPress>(btn.first).semanticLabel;
        if (labelBottom != 'Scroll to top') {
          throw StateError('Expected Scroll to top label, got $labelBottom');
        }
        await tap(btn, wait: 1800);
        final posTop = tester
            .state<ScrollableState>(verticalScrollable().first)
            .position;
        if (posTop.pixels > 4.0) {
          throw StateError(
            'Journal did not return to top: ${posTop.pixels.toStringAsFixed(0)}',
          );
        }
        final labelTop = tester.widget<HpPress>(btn.first).semanticLabel;
        if (labelTop != 'Scroll to bottom') {
          throw StateError('Expected Scroll to bottom label, got $labelTop');
        }
      });
    }
    await measure('journal_search_typing', () async {
      await tapKey('hp-journal-search-toggle', wait: 900);
      final field = find.byKey(const ValueKey('hp-journal-search'));
      await tap(field, wait: 600);
      for (final text in ['r', 'ru', 'run', 'run ', 'river']) {
        tester.testTextInput.updateEditingValue(
          TextEditingValue(
            text: text,
            selection: TextSelection.collapsed(offset: text.length),
          ),
        );
        await idle(250);
      }
      tester.testTextInput.updateEditingValue(TextEditingValue.empty);
      await idle(400);
      FocusManager.instance.primaryFocus?.unfocus();
      await tapKey('hp-journal-search-toggle', wait: 900);
    });
    await measure('journal_entry_open_close', () async {
      await tap(
        find.byWidgetPredicate(
          (w) =>
              w.key is ValueKey<String> &&
              (w.key! as ValueKey<String>).value.startsWith(
                'hp-journal-entry-',
              ),
        ),
        wait: 1000,
      );
      await back(wait: 1000);
    });
    await measure('journal_composer_open_close', () async {
      await tapKey('hp-journal-new', wait: 1000);
      FocusManager.instance.primaryFocus?.unfocus();
      await idle(400);
      await tapKey('hp-composer-cancel', wait: 1000);
      if (find
          .byKey(const ValueKey('hp-discard-confirm'))
          .evaluate()
          .isNotEmpty) {
        await tapKey('hp-discard-confirm', wait: 900);
      }
    });
    await measure('journal_filter_sheet', () async {
      await tapKey('hp-journal-filter-btn', wait: 1000);
      await back(wait: 1000);
    });
  }

  Future<void> stats() async {
    await tab('stats');
    await measure('stats_scroll', () async {
      await flick(800);
      await flick(800);
      await flick(-800);
      await flick(-800);
    });
    await measure('stats_calendar_months', () async {
      // The arrow's label is on the button and on its press area: take one.
      final prev = monthArrow('Previous month').first;
      await tester.scrollUntilVisible(
        prev,
        250,
        scrollable: find.byType(Scrollable).first,
      );
      await idle(400);
      await tap(prev, wait: 600);
      await tap(prev, wait: 600);
      await tap(monthArrow('Next month'), wait: 600);
      await tap(monthArrow('Next month'), wait: 600);
    });
    // Swipes the calendar's days two months back and two forward.
    if (wants('stats_calendar_swipe')) {
      final pager = find.byWidgetPredicate((w) => w is HpSlidePager);
      await tester.scrollUntilVisible(
        pager.first,
        250,
        scrollable: verticalScrollable().first,
      );
      await idle(500);
      await measure('stats_calendar_swipe', () async {
        final from = tester.getRect(pager.first).center;
        for (final dx in const [220.0, 220.0, -220.0, -220.0]) {
          await tester.timedDragFrom(
            from,
            Offset(dx, 0),
            const Duration(milliseconds: 260),
          );
          await idle(900);
        }
      });
    }
  }

  Future<void> settings() async {
    await tab('settings');
    await measure('settings_scroll', () async {
      await flick(600);
      await flick(-600);
    });
    const groups = [
      'Account',
      'Appearance',
      'Notifications',
      'Privacy & security',
      'Data & sync',
      'AI & MCP',
      'About',
    ];
    for (final group in groups) {
      await measure(
        'settings_${group.toLowerCase().replaceAll(RegExp('[^a-z]+'), '_')}',
        () async {
          final target = group == 'Account'
              ? find.byKey(const ValueKey('hp-settings-profile-card'))
              : find.text(group);
          await tester.scrollUntilVisible(
            target,
            200,
            scrollable: find.byType(Scrollable).first,
          );
          await idle(300);
          await tap(target, wait: 1000);
          await flick(600);
          await flick(-600);
          await back(wait: 1000);
        },
      );
    }
    await measure('import_sheet_open_close', () async {
      final data = find.text('Data & sync');
      await tester.scrollUntilVisible(
        data,
        200,
        scrollable: find.byType(Scrollable).first,
      );
      await tap(data, wait: 1000);
      final import = find.text('Import data (JSON, CSV, Loop)');
      await tester.scrollUntilVisible(
        import,
        200,
        scrollable: find.byType(Scrollable).last,
      );
      await idle(300);
      // Android's file picker would open on top of the app and stay there:
      // hand the import a backup of this phone's own data instead, so its
      // preview sheet opens.
      BackupFiles.testHandler = (method, _) async =>
          utf8.encode(encodeBackup(buildBackup(controller.repository.db)));
      await tap(import, wait: 1200);
      BackupFiles.testHandler = null;
      await back(wait: 900);
      await back(wait: 1000);
    });
  }
}

/// A sync server in this process that takes every upload and has nothing
/// new to send, answering at once.
class _WalkServer {
  static const databaseId = '33333333-3333-4333-8333-333333333333';
  var _cursor = 0;

  http.Client get client => MockClient((request) async {
    if (!request.url.path.endsWith('/api/sync')) {
      return http.Response('{"detail":"Not in the walk-through."}', 404);
    }
    _cursor++;
    return http.Response(
      jsonEncode({
        'database': {'id': databaseId},
        'cursor': _cursor,
        'changes': {
          for (final table in const [
            'categories',
            'habits',
            'entries',
            'day_notes',
            'journals',
            'journal_prompts',
            'journal_entries',
          ])
            table: const [],
        },
        'more': false,
        'rejected': const [],
      }),
      200,
      headers: {'content-type': 'application/json'},
    );
  });
}

class _YesAuthenticator implements Authenticator {
  @override
  Future<bool> available() async => true;

  @override
  Future<AuthOutcome> authenticate(String reason) async => AuthOutcome.success;
}

/// Reminders that schedule nothing and never ask for a permission.
class _QuietReminders implements ReminderPlatform {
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
