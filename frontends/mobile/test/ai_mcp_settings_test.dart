import 'dart:convert';

import 'package:flutter/material.dart'; // ignore: deprecated_member_use
import 'package:flutter/services.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:habits/app_controller.dart';
import 'package:habits/core/dates.dart';
import 'package:habits/data/api_client.dart';
import 'package:habits/data/local_db.dart';
import 'package:habits/data/reminders.dart';
import 'package:habits/data/repository.dart';
import 'package:habits/ui/activity.dart';
import 'package:habits/ui/hp_icons.dart';
import 'package:habits/ui/settings_screen.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';

AppController _makeController(http.Client client) {
  final controller = AppController(
    repository: Repository(LocalDb.inMemory()),
    api: ApiClient(client: client)..baseUrl = 'https://web.habitspen.com',
    reminders: Reminders(),
  );
  controller.repository.db.setMeta('server_url', 'https://web.habitspen.com');
  controller.repository.db.setMeta('user_email', 'me@example.com');
  controller.repository.db.setMeta('user_name', 'Sharjeel');
  controller.api.token = 'tok';
  controller.signedIn = true;
  controller.repository.onLocalChange = null;
  return controller;
}

Map<String, dynamic> _connJson({
  String id = 'conn-1',
  String name = 'Claude Desktop',
  bool writeJournal = false,
  bool paused = false,
}) => {
  'id': id,
  'kind': 'key',
  'name': name,
  'client_id': null,
  'token_prefix': 'hp_pat_ab',
  'permissions': {
    'can_log_habits': true,
    'can_write_habits': true,
    'can_read_journal': false,
    'can_write_journal': writeJournal,
    'can_archive_habits': false,
  },
  'created_at': DateTime(2026, 12, 1, 10, 0).millisecondsSinceEpoch,
  'last_used_at': null,
  'last_ip': '',
  'expires_at': null,
  'paused': paused,
};

void main() {
  setUp(() => FlutterSecureStorage.setMockInitialValues({}));

  test(
    'SettingsGroup matches Web order and activityIcon maps all 4 MCP kinds',
    () {
      expect(SettingsGroup.values.map((g) => g.title).toList(), [
        'Account',
        'Appearance',
        'Notifications',
        'Privacy & security',
        'Data & sync',
        'AI & MCP',
        'About',
      ]);
      expect(activityIcon('mcp_connected'), HpIconName.ai);
      expect(activityIcon('mcp_key_created'), HpIconName.key);
      expect(activityIcon('mcp_permissions_changed'), HpIconName.settings);
      expect(activityIcon('mcp_revoked'), HpIconName.shieldAlert);
      expect(activityIcon('something_new'), HpIconName.history);
    },
  );

  testWidgets(
    'AI & MCP renders server URL, quick setup tabs, key creation, live toggle + rollback, and revoke',
    (tester) async {
      final now = DateTime(2026, 12, 3, 12, 0);
      final prevClock = clock;
      clock = () => now;
      addTearDown(() => clock = prevClock);

      var clipboardText = '';
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(SystemChannels.platform, (call) async {
            if (call.method == 'Clipboard.setData') {
              clipboardText = (call.arguments as Map)['text'] as String;
            }
            return null;
          });
      addTearDown(
        () => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
            .setMockMethodCallHandler(SystemChannels.platform, null),
      );

      var patchAttempts = 0;
      var revoked = false;
      final client = MockClient((request) async {
        http.Response json(Object body, [int status = 200]) => http.Response(
          jsonEncode(body),
          status,
          headers: {'content-type': 'application/json'},
        );
        if (request.url.path == '/api/mcp/connections' &&
            request.method == 'GET') {
          return json({
            'server_url': 'https://web.habitspen.com/mcp',
            'max_connections': 20,
            'connections': revoked ? [] : [_connJson()],
          });
        }
        if (request.url.path == '/api/mcp/keys' && request.method == 'POST') {
          return json({
            'connection': _connJson(id: 'conn-2', name: 'New Key'),
            'secret': 'hp_pat_secret_once_999',
          }, 201);
        }
        if (request.url.path == '/api/mcp/connections/conn-1' &&
            request.method == 'PATCH') {
          patchAttempts++;
          if (patchAttempts == 1) {
            return json({'detail': 'Temporary error'}, 500);
          }
          return json(_connJson(writeJournal: true));
        }
        if (request.url.path == '/api/mcp/connections/conn-1' &&
            request.method == 'DELETE') {
          revoked = true;
          return http.Response('', 204);
        }
        return json({'detail': 'Not found'}, 404);
      });

      final app = _makeController(client);
      addTearDown(app.sync.stop);

      await tester.pumpWidget(
        AppScope(
          controller: app,
          child: const MaterialApp(
            home: SettingsGroupScreen(group: SettingsGroup.ai),
          ),
        ),
      );
      await tester.pumpAndSettle();

      expect(find.text('https://web.habitspen.com/mcp'), findsOneWidget);
      expect(find.text('Claude Desktop'), findsOneWidget);
      expect(find.text('Always on'), findsOneWidget);
      expect(find.text('Permanent deletion is never allowed.'), findsOneWidget);

      await tester.tap(find.text('Copy URL'));
      await tester.pumpAndSettle();
      expect(clipboardText, 'https://web.habitspen.com/mcp');

      // Switch setup guide to Cursor
      await tester.tap(find.text('Cursor'));
      await tester.pumpAndSettle();
      expect(find.textContaining('Cursor Settings'), findsOneWidget);

      // Toggle Write journal entries ON: first fails & rolls back, second succeeds
      final writeJournalSwitch = find.bySemanticsLabel('Write journal entries');
      await tester.ensureVisible(writeJournalSwitch);
      await tester.pumpAndSettle();
      await tester.tap(writeJournalSwitch);
      await tester.pumpAndSettle();
      expect(patchAttempts, 1);
      expect(find.text('Temporary error'), findsOneWidget);

      await tester.tap(writeJournalSwitch);
      await tester.pumpAndSettle();
      expect(patchAttempts, 2);

      // Create a new access key and verify secret is shown once
      final newKeyBtn = find.text('New access key');
      await tester.ensureVisible(newKeyBtn);
      await tester.pumpAndSettle();
      await tester.tap(newKeyBtn);
      await tester.pumpAndSettle();

      await tester.enterText(find.byType(TextField), 'New Key');
      await tester.pumpAndSettle();
      await tester.drag(find.byType(ListView).last, const Offset(0, -400));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Create key'));
      await tester.pumpAndSettle();
      expect(find.text('hp_pat_secret_once_999'), findsOneWidget);
      expect(
        find.textContaining("won’t be able to see it again"),
        findsOneWidget,
      );
      await tester.ensureVisible(find.text('Done'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Done'));
      await tester.pumpAndSettle();
      expect(find.text('New Key'), findsOneWidget);

      // Revoke conn-1 with confirmation dialog (conn-2 'New Key' was prepended first)
      final revokeBtn = find.text('Revoke').last;
      await tester.ensureVisible(revokeBtn);
      await tester.pumpAndSettle();
      await tester.tap(revokeBtn);
      await tester.pumpAndSettle();
      expect(find.text('Revoke Claude Desktop?'), findsOneWidget);
      await tester.tap(find.text('Revoke access'));
      await tester.pumpAndSettle();
      expect(revoked, isTrue);
    },
  );

  testWidgets(
    '401 on AI & MCP routes through AppController.handleUnauthorized',
    (tester) async {
      final client = MockClient((request) async {
        return http.Response(
          jsonEncode({'detail': 'Signed out'}),
          401,
          headers: {'content-type': 'application/json'},
        );
      });
      final app = _makeController(client);
      addTearDown(app.sync.stop);

      await tester.pumpWidget(
        AppScope(
          controller: app,
          child: const MaterialApp(
            home: SettingsGroupScreen(group: SettingsGroup.ai),
          ),
        ),
      );
      await tester.pumpAndSettle();

      expect(app.signedIn, isFalse);
    },
  );

  testWidgets(
    '360x640 at 1.5x and 2.0x text scale has zero RenderFlex overflow',
    (tester) async {
      for (final scale in [1.5, 2.0]) {
        tester.view.physicalSize = const Size(360, 640);
        tester.view.devicePixelRatio = 1.0;
        addTearDown(tester.view.reset);

        final client = MockClient((request) async {
          return http.Response(
            jsonEncode({
              'server_url': 'https://web.habitspen.com/mcp',
              'max_connections': 20,
              'connections': [_connJson()],
            }),
            200,
            headers: {'content-type': 'application/json'},
          );
        });
        final app = _makeController(client);
        addTearDown(app.sync.stop);

        final errors = <FlutterErrorDetails>[];
        final oldOnError = FlutterError.onError;
        FlutterError.onError = (details) => errors.add(details);
        addTearDown(() => FlutterError.onError = oldOnError);

        await tester.pumpWidget(
          MediaQuery(
            data: MediaQueryData(
              size: const Size(360, 640),
              textScaler: TextScaler.linear(scale),
            ),
            child: AppScope(
              controller: app,
              child: const MaterialApp(
                home: SettingsGroupScreen(group: SettingsGroup.ai),
              ),
            ),
          ),
        );
        await tester.pumpAndSettle();

        // Scroll through the entire AI & MCP page
        final scrollable = find.byType(Scrollable).first;
        for (var i = 0; i < 6; i++) {
          await tester.drag(scrollable, const Offset(0, -350));
          await tester.pumpAndSettle();
        }

        expect(
          errors,
          isEmpty,
          reason: 'Overflow or layout error at ${scale}x',
        );
      }
    },
  );
}
