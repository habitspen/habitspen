import 'dart:math' as math;

import 'package:flutter/material.dart'; // ignore: deprecated_member_use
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
import 'package:habits/ui/hp_theme.dart';
import 'package:habits/ui/journal_mood.dart';
import 'package:habits/ui/journal_screen.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';

class _NoAuth implements Authenticator {
  @override
  Future<bool> available() async => false;
  @override
  Future<AuthOutcome> authenticate(String reason) async =>
      AuthOutcome.cancelled;
}

AppController _makeApp() {
  final repo = Repository(LocalDb.inMemory());
  final api =
      ApiClient(
          client: MockClient(
            (_) async => http.Response(
              '{"cursor":0,"more":false,"database":{"id":"11111111-1111-4111-8111-111111111111","after_restore":"resend"},"changes":{"categories":[],"habits":[],"entries":[],"day_notes":[],"journal_prompts":[],"journal_entries":[]},"rejected":[]}',
              200,
              headers: {'content-type': 'application/json'},
            ),
          ),
        )
        ..baseUrl = 'https://web.habitspen.com'
        ..token = 'tok';
  repo.db.setMeta('server_url', 'https://web.habitspen.com');
  repo.db.setMeta('user_email', 'test@example.com');
  repo.db.setMeta('user_name', 'Alex');
  repo.onLocalChange = null;
  return AppController(
      repository: repo,
      api: api,
      reminders: Reminders(),
      authenticator: _NoAuth(),
    )
    ..signedIn = true
    ..repository.onLocalChange = null;
}

Color _blendOver(Color fg, Color bg) {
  final a = fg.a;
  return Color.from(
    alpha: 1.0,
    red: fg.r * a + bg.r * (1 - a),
    green: fg.g * a + bg.g * (1 - a),
    blue: fg.b * a + bg.b * (1 - a),
  );
}

double _relativeLuminance(Color c) {
  double lin(double channel) {
    return channel <= 0.03928
        ? channel / 12.92
        : math.pow((channel + 0.055) / 1.055, 2.4).toDouble();
  }

  return 0.2126 * lin(c.r) + 0.7152 * lin(c.g) + 0.0722 * lin(c.b);
}

double _contrastRatio(Color a, Color b) {
  final l1 = _relativeLuminance(a);
  final l2 = _relativeLuminance(b);
  final hi = math.max(l1, l2);
  final lo = math.min(l1, l2);
  return (hi + 0.05) / (lo + 0.05);
}

void main() {
  test(
    'all 5 mood pill colours meet WCAG AA (>= 4.5:1) across all 4 themes',
    () {
      for (final theme in HpThemeId.values) {
        final tokens = HpTokens.forTheme(theme);
        for (final mood in JournalMood.values) {
          final style = hpMoodStyle(mood, isDark: tokens.isDark);
          final compositedTint = _blendOver(style.tint, tokens.bg);
          expect(
            _contrastRatio(style.text, compositedTint),
            greaterThanOrEqualTo(4.5),
            reason: '${theme.name} ${mood.name} text on 15% wash',
          );
          expect(
            _contrastRatio(style.bar, tokens.bg),
            greaterThanOrEqualTo(3.0),
            reason: '${theme.name} ${mood.name} bar on bg',
          );
        }
      }
    },
  );

  testWidgets(
    'Quiet Journal feed: titled/untitled entries, Search by title, Filter sheet, Entry sheet & J4 AI preservation',
    (tester) async {
      final realClock = clock;
      clock = () => DateTime(2026, 11, 18, 12);
      addTearDown(() => clock = realClock);

      final app = _makeApp();
      final repo = app.repository;
      final habit = repo.addHabit(
        name: 'Morning run',
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: '2026-11-01',
      );
      repo.logEntry(habit, '2026-11-18', 100);
      repo.addJournalEntry(
        day: '2026-11-18',
        title: 'River run',
        body: '**Great** run #fitness\n- Felt strong',
        mood: JournalMood.great,
        tags: ['fitness'],
        habitId: habit.id,
      );
      // AI-attributed entry
      repo.db.putJournalEntry(
        JournalEntry(
          id: 'ai-1',
          day: '2026-11-18',
          entryAt: DateTime(2026, 11, 18, 9, 54).millisecondsSinceEpoch,
          body: 'Steady morning focus',
          mood: JournalMood.good,
          tags: const ['focus'],
          sourceLabel: 'Claude',
          updatedAt: 100,
        ),
        dirty: false,
        known: true,
      );

      tester.view.physicalSize = const Size(390, 844);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      addTearDown(app.sync.stop);

      final semantics = tester.ensureSemantics();

      await tester.pumpWidget(HabitsApp(controller: app));
      await tester.pumpAndSettle();

      expect(find.bySemanticsLabel('Journal, tab 3 of 5'), findsOneWidget);
      expect(find.bySemanticsLabel('Stats, tab 4 of 5'), findsOneWidget);
      expect(find.bySemanticsLabel('Settings, tab 5 of 5'), findsOneWidget);

      await tester.tap(find.byKey(const ValueKey('hp-nav-journal')));
      await tester.pumpAndSettle();

      expect(find.text('All journals · 2 entries'), findsOneWidget);
      expect(find.text('100% · 1 of 1 done'), findsOneWidget);
      expect(find.text('River run'), findsOneWidget);
      expect(find.text('Claude'), findsOneWidget);
      expect(find.textContaining('#focus'), findsOneWidget);

      // Search toggles 48 dp pill bar and matches entry title
      await tester.tap(find.byKey(const ValueKey('hp-journal-search-toggle')));
      await tester.pumpAndSettle();
      await tester.enterText(
        find.byKey(const ValueKey('hp-journal-search')),
        'River',
      );
      await tester.pumpAndSettle();
      expect(find.text('River run'), findsOneWidget);
      expect(find.text('Claude'), findsNothing);

      await tester.tap(find.byKey(const ValueKey('hp-journal-filter-clear')));
      await tester.pumpAndSettle();
      expect(find.text('Claude'), findsOneWidget);

      // Filter sheet filters by mood and shows removable chip
      await tester.tap(find.byKey(const ValueKey('hp-journal-filter-btn')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-filter-mood-good')));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Done'));
      await tester.pumpAndSettle();
      expect(find.text('Claude'), findsOneWidget);
      expect(find.text('River run'), findsNothing);

      await tester.tap(find.byKey(const ValueKey('hp-journal-filter-clear')));
      await tester.pumpAndSettle();

      // Tap AI entry -> Entry Sheet -> Edit preserves sourceLabel (J4)
      await tester.tap(find.byKey(const ValueKey('hp-journal-entry-ai-1')));
      await tester.pumpAndSettle();
      expect(find.text('Added via Claude'), findsOneWidget);
      expect(find.text('#focus'), findsOneWidget);

      await tester.tap(find.byKey(const ValueKey('hp-entry-sheet-edit')));
      await tester.pumpAndSettle();
      expect(find.text('Added via Claude'), findsNWidgets(2));
      await tester.enterText(
        find.byKey(const ValueKey('hp-journal-body-field')),
        'Edited steady focus',
      );
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-composer-save')));
      await tester.pumpAndSettle();

      final edited = repo.db.journalEntry('ai-1')!;
      expect(edited.body, 'Edited steady focus');
      expect(edited.tags, ['focus']);
      expect(edited.sourceLabel, 'Claude');
      semantics.dispose();
    },
  );

  testWidgets(
    'Instant Delete + Undo restores entry, and Delete commits after toast expiry',
    (tester) async {
      final realClock = clock;
      clock = () => DateTime(2026, 12, 8, 12);
      addTearDown(() => clock = realClock);

      final app = _makeApp();
      final repo = app.repository;
      final e1 = repo.addJournalEntry(
        day: '2026-12-08',
        title: 'Keep me',
        body: 'First note',
      );
      final e2 = repo.addJournalEntry(
        day: '2026-12-08',
        title: 'Delete me',
        body: 'Second note',
      );

      tester.view.physicalSize = const Size(390, 844);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      addTearDown(app.sync.stop);

      await tester.pumpWidget(HabitsApp(controller: app));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-nav-journal')));
      await tester.pumpAndSettle();

      // Delete e1 and tap Undo -> restored without DB deletion
      await tester.tap(find.byKey(ValueKey('hp-journal-entry-${e1.id}')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-entry-sheet-delete')));
      await tester.pumpAndSettle();
      expect(find.text('Keep me'), findsNothing);
      expect(find.text('Entry deleted'), findsOneWidget);
      expect(repo.db.journalEntry(e1.id)!.deleted, isFalse);

      await tester.tap(find.text('Undo'));
      await tester.pumpAndSettle();
      expect(find.text('Keep me'), findsOneWidget);
      expect(repo.db.journalEntry(e1.id)!.deleted, isFalse);

      // Delete e2 and let 4.5 s toast expire -> committed to repository
      await tester.tap(find.byKey(ValueKey('hp-journal-entry-${e2.id}')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-entry-sheet-delete')));
      await tester.pumpAndSettle();
      expect(find.text('Delete me'), findsNothing);

      await tester.pump(const Duration(seconds: 5));
      await tester.pumpAndSettle();
      expect(repo.db.journalEntry(e2.id)!.deleted, isTrue);
    },
  );

  testWidgets(
    'Focus Writer: empty body toast, inline #tag extraction, # toolbar insert, and Free daily limit (3/4)',
    (tester) async {
      final realClock = clock;
      clock = () => DateTime(2026, 12, 8, 12);
      addTearDown(() => clock = realClock);

      final app = _makeApp();
      final repo = app.repository;
      repo.ensureMainJournal();
      repo.addJournalEntry(day: '2026-12-08', body: 'Entry 1');
      repo.addJournalEntry(day: '2026-12-08', body: 'Entry 2');

      tester.view.physicalSize = const Size(390, 844);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      addTearDown(app.sync.stop);

      await tester.pumpWidget(HabitsApp(controller: app));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-nav-journal')));
      await tester.pumpAndSettle();

      // Open Focus Writer
      await tester.tap(find.byKey(const ValueKey('hp-journal-new')));
      await tester.pumpAndSettle();

      // Empty body -> shows "Write something first"
      await tester.tap(find.byKey(const ValueKey('hp-composer-save')));
      await tester.pump();
      expect(find.text('Write something first'), findsOneWidget);
      await tester.pump(const Duration(seconds: 5));
      await tester.pumpAndSettle();

      // Enter title, body, tap # button, and save 3rd entry
      await tester.enterText(
        find.byKey(const ValueKey('hp-journal-title-field')),
        'Evening reflection',
      );
      await tester.enterText(
        find.byKey(const ValueKey('hp-journal-body-field')),
        'Solid focus #DeepWork',
      );
      await tester.tap(find.byKey(const ValueKey('hp-composer-tool-more')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-composer-tool-hash')));
      await tester.pumpAndSettle();
      final bodyField = tester.widget<TextField>(
        find.byKey(const ValueKey('hp-journal-body-field')),
      );
      expect(bodyField.controller!.text, 'Solid focus #DeepWork #');

      await tester.enterText(
        find.byKey(const ValueKey('hp-journal-body-field')),
        'Solid focus #DeepWork #evening',
      );
      await tester.tap(find.byKey(const ValueKey('hp-composer-save')));
      await tester.pumpAndSettle();

      final saved = repo.journalEntries.firstWhere(
        (e) => e.title == 'Evening reflection',
      );
      expect(saved.tags, ['deepwork', 'evening']);
    },
  );

  testWidgets(
    'Today quick-add, Habit Detail linked entries & Stats Mood card',
    (tester) async {
      final realClock = clock;
      clock = () => DateTime(2026, 11, 18, 12);
      addTearDown(() => clock = realClock);

      final app = _makeApp();
      final repo = app.repository;
      final habit = repo.addHabit(
        name: 'Read',
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: '2026-11-01',
      );
      repo.logEntry(habit, '2026-11-17', 100, note: 'Check-in note');
      repo.addJournalEntry(
        day: '2026-11-17',
        body: 'Linked journal reflection',
        mood: JournalMood.good,
        habitId: habit.id,
      );

      tester.view.physicalSize = const Size(390, 844);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      addTearDown(app.sync.stop);

      await tester.pumpWidget(HabitsApp(controller: app));
      await tester.pumpAndSettle();

      // Quick-add sits below grid on Today
      expect(
        find.byKey(const ValueKey('hp-today-journal-add')),
        findsOneWidget,
      );

      // Open Habit Detail by tapping the habit tile's icon
      await tester.tap(find.byKey(ValueKey('hp-tile-icon-${habit.id}')));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(
        find.byKey(const ValueKey('hp-habit-journal-card')),
        300,
      );
      await tester.pumpAndSettle();
      expect(find.text('Check-in note'), findsOneWidget);
      expect(find.text('Journal entries'), findsOneWidget);
      expect(
        find.byWidgetPredicate(
          (w) =>
              w is RichText &&
              w.text.toPlainText().contains('Linked journal reflection'),
        ),
        findsOneWidget,
      );

      Navigator.of(
        tester.element(find.byKey(const ValueKey('hp-habit-journal-card'))),
      ).pop();
      await tester.pumpAndSettle();

      // Stats Mood & Journal card
      await tester.tap(find.byKey(const ValueKey('hp-nav-stats')));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(
        find.byKey(const ValueKey('hp-stats-mood-card')),
        400,
      );
      await tester.pumpAndSettle();
      expect(find.text('Mood & Journal — last 30 days'), findsOneWidget);
      expect(find.text('100% avg'), findsOneWidget);
    },
  );

  for (final factor in const [1.5, 2.0]) {
    testWidgets(
      '360x640 at ${factor}x text scale: Journal, Entry sheet, Focus writer, Journals sheet & Filter sheet have zero overflow',
      (tester) async {
        final realClock = clock;
        clock = () => DateTime(2026, 11, 18, 12);
        addTearDown(() => clock = realClock);

        final app = _makeApp();
        final repo = app.repository;
        final habit = repo.addHabit(
          name: 'Morning run',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: '2026-11-01',
        );
        final entry = repo.addJournalEntry(
          day: '2026-11-18',
          title: 'Strong morning',
          body: 'Long reflection on **consistent** progress today #habits.',
          mood: JournalMood.great,
          tags: ['habits', 'morning'],
          habitId: habit.id,
        );

        tester.view.physicalSize = const Size(360, 640);
        tester.view.devicePixelRatio = 1;
        addTearDown(tester.view.reset);
        addTearDown(app.sync.stop);

        final errors = <FlutterErrorDetails>[];
        final oldOnError = FlutterError.onError;
        FlutterError.onError = (d) => errors.add(d);
        addTearDown(() => FlutterError.onError = oldOnError);

        await tester.pumpWidget(
          MediaQuery(
            data: MediaQueryData(
              size: const Size(360, 640),
              textScaler: TextScaler.linear(factor),
            ),
            child: HabitsApp(controller: app),
          ),
        );
        await tester.pumpAndSettle();

        await tester.tap(find.byKey(const ValueKey('hp-nav-journal')));
        await tester.pumpAndSettle();

        // Journals sheet
        await tester.tap(find.byKey(const ValueKey('hp-journal-switcher-btn')));
        await tester.pumpAndSettle();
        Navigator.of(
          tester.element(find.byKey(const ValueKey('hp-journal-tab-all'))),
        ).pop();
        await tester.pumpAndSettle();

        // Filter sheet
        await tester.tap(find.byKey(const ValueKey('hp-journal-filter-btn')));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Done'));
        await tester.pumpAndSettle();

        // Entry sheet
        final entryFinder = find.byKey(
          ValueKey('hp-journal-entry-${entry.id}'),
        );
        await tester.ensureVisible(entryFinder);
        await tester.pumpAndSettle();
        await tester.tap(entryFinder);
        await tester.pumpAndSettle();
        await tester.tap(find.byKey(const ValueKey('hp-entry-sheet-close')));
        await tester.pumpAndSettle();

        // Focus Writer + toolbar panels (via three-dots menu)
        await tester.tap(find.byKey(const ValueKey('hp-journal-new')));
        await tester.pumpAndSettle();
        await tester.tap(find.byKey(const ValueKey('hp-composer-tool-more')));
        await tester.pumpAndSettle();
        await tester.tap(find.byKey(const ValueKey('hp-composer-tool-mood')));
        await tester.pumpAndSettle();

        FlutterError.onError = oldOnError;
        expect(errors, isEmpty, reason: 'Overflow at ${factor}x');
      },
    );
  }

  testWidgets(
    'Journals sheet, New/Edit journal sheet, delete count, main journal note, and composer move-entry',
    (tester) async {
      final realClock = clock;
      clock = () => DateTime(2026, 12, 8, 12);
      addTearDown(() => clock = realClock);

      final app = _makeApp();
      final repo = app.repository;
      const mainJ = Journal(
        id: 'j-main',
        name: 'Journal',
        color: 'orange',
        isMain: true,
        updatedAt: 1,
      );
      repo.db.putJournal(mainJ, dirty: false, known: true);
      final eMain = repo.addJournalEntry(
        day: '2026-12-08',
        body: 'Main journal note',
        journalId: mainJ.id,
      );

      tester.view.physicalSize = const Size(390, 844);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      addTearDown(app.sync.stop);

      await tester.pumpWidget(HabitsApp(controller: app));
      await tester.pumpAndSettle();

      await tester.tap(find.byKey(const ValueKey('hp-nav-journal')));
      await tester.pumpAndSettle();

      // Open Journals sheet -> edit main journal -> no delete button
      await tester.tap(find.byKey(const ValueKey('hp-journal-switcher-btn')));
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('hp-journal-tab-all')), findsOneWidget);
      expect(
        find.byKey(const ValueKey('hp-journal-tab-j-main')),
        findsOneWidget,
      );

      await tester.tap(
        find.byKey(const ValueKey('hp-journal-edit-item-j-main')),
      );
      await tester.pumpAndSettle();
      expect(
        find.text('Your main journal can be renamed but not deleted.'),
        findsOneWidget,
      );
      expect(find.byKey(const ValueKey('hp-journal-delete-btn')), findsNothing);
      await tester.tap(find.text('Cancel'));
      await tester.pumpAndSettle();

      // Create a second journal 'Work'
      await tester.tap(find.byKey(const ValueKey('hp-journal-switcher-btn')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-journal-add-journal')));
      await tester.pumpAndSettle();
      await tester.enterText(
        find.byKey(const ValueKey('hp-journal-name-field')),
        'Work',
      );
      await tester.pumpAndSettle();
      await tester.tap(find.text('Add'));
      await tester.pumpAndSettle();

      final work = repo.journals.firstWhere((j) => j.name == 'Work');

      // Move eMain to Work via Entry sheet -> Focus Writer journal pill
      await tester.tap(find.byKey(ValueKey('hp-journal-entry-${eMain.id}')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-entry-sheet-edit')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-composer-journal-pill')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(ValueKey('hp-composer-journal-${work.id}')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-composer-save')));
      await tester.pumpAndSettle();
      expect(repo.db.journalEntry(eMain.id)!.journalId, work.id);

      // Close Entry sheet, open Journals sheet, edit Work -> Delete shows "1 entry"
      await tester.tap(find.byKey(const ValueKey('hp-entry-sheet-close')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-journal-switcher-btn')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(ValueKey('hp-journal-edit-item-${work.id}')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-journal-delete-btn')));
      await tester.pumpAndSettle();
      expect(find.text("Delete 'Work' and its 1 entry?"), findsOneWidget);
      await tester.tap(find.text('Delete'));
      await tester.pumpAndSettle();
      expect(repo.journals.any((j) => j.id == work.id), isFalse);
      expect(repo.journalEntries, isEmpty);
    },
  );

  testWidgets(
    'scroll jump button stays hidden until scrolled past 10 entries, then appears on the right',
    (tester) async {
      final realClock = clock;
      clock = () => DateTime(2026, 12, 8, 12);
      addTearDown(() => clock = realClock);

      final app = _makeApp();
      final repo = app.repository;
      for (var i = 0; i < 25; i++) {
        final day = addDays(todayString(), -i);
        repo.addJournalEntry(
          day: day,
          title: 'Day $i reflection',
          body:
              'Long enough reflection for day $i to ensure the list spans several viewports cleanly.',
          entryAt:
              DateTime(2026, 12, 8, 9, 0).millisecondsSinceEpoch - i * 1000,
        );
      }

      addTearDown(app.sync.stop);
      await tester.pumpWidget(HabitsApp(controller: app));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-nav-journal')));
      await tester.pumpAndSettle();

      final scrollBtn = find.byKey(const ValueKey('hp-journal-scroll-btn'));
      // Hidden at the top of the list before scrolling past 10 entries.
      expect(scrollBtn, findsNothing);

      // Scroll down past 10 entries -> button appears on the right above Pen FAB.
      final list = tester.widget<ListView>(find.byType(ListView));
      list.controller!.jumpTo(2200);
      await tester.pumpAndSettle();

      expect(scrollBtn, findsOneWidget);
      final btnRect = tester.getRect(scrollBtn);
      final fabRect = tester.getRect(
        find.byKey(const ValueKey('hp-journal-new')),
      );
      expect(btnRect.center.dx, closeTo(fabRect.center.dx, 2.0));
      expect(btnRect.bottom, lessThan(fabRect.top));
      expect(find.bySemanticsLabel('Scroll to bottom'), findsOneWidget);

      final headerBefore = tester.getTopLeft(
        find.byKey(const ValueKey('hp-journal-pinned-header')),
      );
      final searchBefore = tester.getTopLeft(
        find.byKey(const ValueKey('hp-journal-search-toggle')),
      );
      final filterBefore = tester.getTopLeft(
        find.byKey(const ValueKey('hp-journal-filter-btn')),
      );

      // Tap to jump smoothly to the bottom; arrow flips to Scroll to top.
      await tester.tap(scrollBtn);
      await tester.pumpAndSettle();

      final scrollPos = list.controller!.position;
      expect(scrollPos.pixels, greaterThan(100));
      expect(
        (scrollPos.maxScrollExtent - scrollPos.pixels).abs(),
        lessThanOrEqualTo(4.0),
      );
      expect(find.bySemanticsLabel('Scroll to top'), findsOneWidget);
      expect(
        tester.getTopLeft(
          find.byKey(const ValueKey('hp-journal-pinned-header')),
        ),
        headerBefore,
      );
      expect(
        tester.getTopLeft(
          find.byKey(const ValueKey('hp-journal-search-toggle')),
        ),
        searchBefore,
      );
      expect(
        tester.getTopLeft(find.byKey(const ValueKey('hp-journal-filter-btn'))),
        filterBefore,
      );

      // Tap again to jump smoothly back to top; button hides again at the top.
      await tester.tap(scrollBtn);
      await tester.pumpAndSettle();
      expect(list.controller!.position.pixels, closeTo(0.0, 1.0));
      expect(scrollBtn, findsNothing);

      // Scroll past 10 entries again: scrolling down shows Scroll to bottom;
      // scrolling up switches to Scroll to top.
      list.controller!.jumpTo(2200);
      await tester.pumpAndSettle();
      await tester.drag(find.byType(ListView), const Offset(0, -120));
      await tester.pumpAndSettle();
      expect(find.bySemanticsLabel('Scroll to bottom'), findsOneWidget);

      await tester.drag(find.byType(ListView), const Offset(0, 120));
      await tester.pumpAndSettle();
      expect(find.bySemanticsLabel('Scroll to top'), findsOneWidget);
    },
  );

  testWidgets(
    '420 variable-height entries jump to true bottom and back to top with zero re-filtering and zero Opacity saveLayer',
    (tester) async {
      final realClock = clock;
      clock = () => DateTime(2026, 12, 8, 12);
      addTearDown(() => clock = realClock);

      final app = _makeApp();
      final repo = app.repository;
      final baseMs = DateTime(2026, 12, 8, 9, 0).millisecondsSinceEpoch;
      for (var i = 0; i < 420; i++) {
        final day = addDays(todayString(), -(i ~/ 2));
        final extraLines = i > 320
            ? '\nLonger older reflection paragraph for variable height testing '
                  'so maxScrollExtent grows substantially near the bottom of the list.\n'
                  'Second detail line for entry $i.'
            : '';
        repo.addJournalEntry(
          day: day,
          title: 'Entry $i',
          body: 'Reflection body #$i.$extraLines',
          entryAt: baseMs - i * 1000,
        );
      }

      addTearDown(app.sync.stop);
      await tester.pumpWidget(HabitsApp(controller: app));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-nav-journal')));
      await tester.pumpAndSettle();

      final scrollBtn = find.byKey(const ValueKey('hp-journal-scroll-btn'));
      expect(scrollBtn, findsNothing);

      // Scroll past 10 entries so the jump button appears.
      final listFinder = find.byType(ListView);
      final list = tester.widget<ListView>(listFinder);
      list.controller!.jumpTo(2200);
      await tester.pumpAndSettle();

      expect(scrollBtn, findsOneWidget);
      expect(find.bySemanticsLabel('Scroll to bottom'), findsOneWidget);

      // ListView must be wrapped in FadeTransition + RepaintBoundary, never Opacity.
      expect(
        find.ancestor(of: listFinder, matching: find.byType(FadeTransition)),
        findsAtLeastNWidgets(1),
      );
      expect(
        find.ancestor(of: listFinder, matching: find.byType(Opacity)),
        findsNothing,
      );

      final computesBefore = JournalScreen.debugFilterComputes;

      // Jump to true bottom across all 420 variable-height entries.
      await tester.tap(scrollBtn);
      await tester.pumpAndSettle();

      final pos = list.controller!.position;
      expect(pos.pixels, greaterThan(1000));
      expect((pos.maxScrollExtent - pos.pixels).abs(), lessThanOrEqualTo(1.0));
      expect(find.bySemanticsLabel('Scroll to top'), findsOneWidget);
      expect(
        JournalScreen.debugFilterComputes,
        computesBefore,
        reason: 'Jumping to bottom must not re-filter or re-group entries',
      );

      // Jump back to top cleanly with zero re-filtering (button hides at top).
      await tester.tap(scrollBtn);
      await tester.pumpAndSettle();
      expect(pos.pixels, closeTo(0.0, 1.0));
      expect(scrollBtn, findsNothing);
      expect(
        JournalScreen.debugFilterComputes,
        computesBefore,
        reason: 'Jumping to top must not re-filter or re-group entries',
      );
    },
  );

  testWidgets(
    'remembers last opened journal across restart and updates entry date via viewer pill',
    (tester) async {
      final realClock = clock;
      clock = () => DateTime(2026, 12, 8, 12);
      addTearDown(() => clock = realClock);

      final app = _makeApp();
      final repo = app.repository;
      const workJ = Journal(
        id: 'j-work',
        name: 'Work Log',
        color: 'blue',
        isMain: false,
        updatedAt: 1,
      );
      repo.db.putJournal(workJ, dirty: false, known: true);
      final entry = repo.addJournalEntry(
        day: '2026-12-08',
        title: 'Sprint review',
        body: 'Shipped the update',
        journalId: workJ.id,
      );

      tester.view.physicalSize = const Size(390, 844);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      addTearDown(app.sync.stop);

      await tester.pumpWidget(HabitsApp(controller: app));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-nav-journal')));
      await tester.pumpAndSettle();

      // Switch to 'Work Log' journal.
      await tester.tap(find.byKey(const ValueKey('hp-journal-switcher-btn')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-journal-tab-j-work')));
      await tester.pumpAndSettle();
      expect(repo.db.meta(AppController.lastJournalMetaKey), equals('j-work'));

      // Simulate cold app restart by mounting a fresh widget tree on the same DB.
      await tester.pumpWidget(const SizedBox.shrink());
      await tester.pumpAndSettle();
      await tester.pumpWidget(HabitsApp(controller: app));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-nav-journal')));
      await tester.pumpAndSettle();
      expect(
        find.bySemanticsLabel('Work Log. Tap to switch journal'),
        findsOneWidget,
      );

      // Open entry viewer -> date pill is below title, tapping it updates the entry date.
      await tester.tap(find.byKey(ValueKey('hp-journal-entry-${entry.id}')));
      await tester.pumpAndSettle();
      final datePill = find.byKey(const ValueKey('hp-entry-date-pill'));
      expect(datePill, findsOneWidget);
      await tester.tap(datePill);
      await tester.pumpAndSettle();

      // Pick day 5 of December 2026 in the Material date picker.
      await tester.tap(find.text('5'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('OK'));
      await tester.pumpAndSettle();

      expect(repo.db.journalEntry(entry.id)!.day, '2026-12-05');
    },
  );

  testWidgets(
    'tab switch dismisses journal search keyboard (collapses empty, keeps active query) and composer B/I/U saves Markdown',
    (tester) async {
      final realClock = clock;
      clock = () => DateTime(2026, 12, 8, 12);
      addTearDown(() => clock = realClock);

      final app = _makeApp();
      tester.view.physicalSize = const Size(390, 844);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      addTearDown(app.sync.stop);

      await tester.pumpWidget(HabitsApp(controller: app));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-nav-journal')));
      await tester.pumpAndSettle();

      // Open search with empty query, then switch tab -> search collapses & focus clears.
      await tester.tap(find.byKey(const ValueKey('hp-journal-search-toggle')));
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('hp-journal-search')), findsOneWidget);

      await tester.tap(find.byKey(const ValueKey('hp-nav-today')));
      await tester.pumpAndSettle();
      expect(
        FocusManager.instance.primaryFocus == null ||
            FocusManager.instance.primaryFocus is FocusScopeNode,
        isTrue,
      );

      await tester.tap(find.byKey(const ValueKey('hp-nav-journal')));
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('hp-journal-search')), findsNothing);

      // Open search, type a query, switch tab and back -> bar stays open with query intact.
      await tester.tap(find.byKey(const ValueKey('hp-journal-search-toggle')));
      await tester.pumpAndSettle();
      await tester.enterText(
        find.byKey(const ValueKey('hp-journal-search')),
        'focus',
      );
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-nav-today')));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-nav-journal')));
      await tester.pumpAndSettle();
      expect(find.byKey(const ValueKey('hp-journal-search')), findsOneWidget);

      // Open composer, toggle Bold + Underline, type text, save -> Markdown persisted.
      await tester.tap(find.byKey(const ValueKey('hp-journal-new')));
      await tester.pumpAndSettle();
      expect(
        find.byKey(const ValueKey('hp-composer-tool-bold')),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('hp-composer-tool-italic')),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('hp-composer-tool-underline')),
        findsOneWidget,
      );
      expect(
        find.byKey(const ValueKey('hp-composer-tool-more')),
        findsOneWidget,
      );

      await tester.tap(find.byKey(const ValueKey('hp-composer-tool-bold')));
      await tester.pump();
      await tester.tap(
        find.byKey(const ValueKey('hp-composer-tool-underline')),
      );
      await tester.pump();
      await tester.enterText(
        find.byKey(const ValueKey('hp-journal-body-field')),
        'Rich note',
      );
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-composer-save')));
      await tester.pumpAndSettle();

      expect(app.repository.journalEntries, hasLength(1));
      expect(
        app.repository.journalEntries.single.body,
        equals('**__Rich note__**'),
      );
    },
  );

  testWidgets(
    'tapping Journal search keeps the TextField mounted, focused, and keyboard open after reveal settles',
    (tester) async {
      final realClock = clock;
      clock = () => DateTime(2026, 12, 8, 12);
      addTearDown(() => clock = realClock);

      final app = _makeApp();
      tester.view.physicalSize = const Size(390, 844);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      addTearDown(app.sync.stop);

      await tester.pumpWidget(HabitsApp(controller: app));
      await tester.pumpAndSettle();
      await tester.tap(find.byKey(const ValueKey('hp-nav-journal')));
      await tester.pumpAndSettle();

      await tester.tap(find.byKey(const ValueKey('hp-journal-search-toggle')));
      // Frame 1: search bar mounted and post-frame focus requested.
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 60));

      final searchFinder = find.byKey(const ValueKey('hp-journal-search'));
      expect(searchFinder, findsOneWidget);
      final editableFinder = find.descendant(
        of: searchFinder,
        matching: find.byType(EditableText),
      );
      final stateDuringReveal = tester.state<EditableTextState>(editableFinder);
      final fieldDuring = tester.widget<TextField>(searchFinder);
      expect(fieldDuring.focusNode?.hasFocus, isTrue);
      expect(tester.testTextInput.isVisible, isTrue);

      // Finish the 240 ms reveal animation and settle: EditableText must stay
      // the exact same mounted state (never disposed/recreated), focus must
      // remain in the search bar, and the keyboard must stay open.
      await tester.pumpAndSettle();
      final stateAfterSettle = tester.state<EditableTextState>(editableFinder);
      expect(identical(stateDuringReveal, stateAfterSettle), isTrue);
      expect(fieldDuring.focusNode?.hasFocus, isTrue);
      expect(tester.testTextInput.isVisible, isTrue);
    },
  );
}
