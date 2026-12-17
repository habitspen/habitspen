// The screens, driven the way a person would use them. The server is a fake
// that answers in memory, and the database is in memory too.
import 'dart:async';
import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart' show PlatformException;
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:habits/app_controller.dart';
import 'package:habits/core/dates.dart';
import 'package:habits/core/models.dart';
import 'package:habits/data/api_client.dart';
import 'package:habits/data/app_lock.dart';
import 'package:habits/data/backup.dart';
import 'package:habits/data/backup_files.dart';
import 'package:habits/data/local_db.dart';
import 'package:habits/data/reminders.dart';
import 'package:habits/data/repository.dart';
import 'package:habits/data/system_channel.dart';
import 'package:habits/main.dart';
import 'package:habits/ui/account_screens.dart';
import 'package:habits/ui/home_shell.dart';
import 'package:habits/ui/hp_controls.dart';
import 'package:habits/ui/hp_theme.dart';
import 'package:habits/ui/links.dart';
import 'package:habits/ui/login_screen.dart';
import 'package:habits/ui/settings_screen.dart';
import 'package:habits/ui/stats_charts.dart';
import 'package:habits/ui/today_celebration.dart';
import 'package:habits/ui/today_view.dart';
import 'package:habits/ui/today_habit_grid.dart';
import 'package:habits/ui/today_week_header.dart';
import 'package:habits/ui/welcome_back_screen.dart';
import 'package:habits/ui/welcome_screen.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:timezone/timezone.dart' as tz;

const email = 'me@example.com';

/// A stand-in server. [online] false makes every request fail like a dead connection.
class FakeServer {
  bool online = true;

  /// Answers like a server that no longer serves this app version.
  bool outdated = false;

  /// The account's address isn't confirmed yet: the right password gets 403.
  bool unverified = false;

  /// The account was deleted (here or on another device).
  bool deleted = false;

  /// This device's session was signed out (another device, a password reset).
  bool revoked = false;

  /// Whether the server lets people sign up.
  bool signupOpen = true;

  /// Sign-up with an address that already has a confirmed account.
  bool emailTaken = false;

  /// How many habits the account holds already: a guest adding its data
  /// checks first that it fits (GET /api/habits).
  int accountHabits = 0;

  /// The emailed password reset code, and the wrong tries left on it.
  String resetCode = '123456';
  int codeTries = 5;

  /// The account's display name and switch for new sign-in emails.
  String displayName = 'Me';
  bool signInEmails = false;

  /// The account's Recent activity, newest first, as the server sends it.
  List<Map<String, dynamic>> activity = [
    for (var i = 0; i < 8; i++)
      {
        'id': 100 - i,
        'at':
            DateTime(
              DateTime.now().year,
              11,
              19,
              14,
              5,
            ).millisecondsSinceEpoch -
            i * 3600000,
        'kind': i == 1 ? 'sign_in_failed' : 'sign_in',
        'title': i == 1 ? '3 failed sign-ins' : 'Signed in',
        'device': i == 1 ? 'Chrome on Windows' : 'Android phone',
        'platform': i == 1 ? 'web' : 'android',
        'ip': '203.0.113.${i + 1}',
        'count': i == 1 ? 3 : 1,
        'current': i == 0,
      },
  ];
  final requests = <String>[];

  /// The last body sent to each path.
  final bodies = <String, Map<String, dynamic>>{};

  http.Client get client => MockClient((request) async {
    requests.add('${request.method} ${request.url.path}');
    if (!online) throw http.ClientException('no connection');
    http.Response json(Object body, [int status = 200]) => http.Response(
      jsonEncode(body),
      status,
      headers: {'content-type': 'application/json'},
    );
    if (outdated) {
      return json({
        'detail': 'Update required. Install the latest version of Habits Pen to keep syncing.',
        'code': 'app_outdated',
      }, 426);
    }

    final body = request.body.isEmpty
        ? const <String, dynamic>{}
        : jsonDecode(request.body) as Map<String, dynamic>;
    bodies[request.url.path] = body;
    // The account routes used before signing in.
    const public = {
      '/api/auth/login',
      '/api/auth/features',
      '/api/auth/signup',
      '/api/auth/verify/resend',
      '/api/auth/password/forgot',
      '/api/auth/password/code',
      '/api/auth/password/reset',
    };
    if (!public.contains(request.url.path)) {
      if (deleted) {
        return json({
          'detail': 'This account was deleted, so its data was removed from the server.',
          'code': 'account_deleted',
        }, 401);
      }
      if (revoked) return json({'detail': 'Not signed in'}, 401);
    }

    switch (request.url.path) {
      case '/api/auth/login':
        if (body['password'] != 'right') {
          return json({'detail': 'Incorrect email or password'}, 401);
        }
        if (unverified) {
          return json({
            'detail':
                'Confirm your email address first: open the link we sent you '
                "when you signed up. Can't find it? Send a new one.",
            'code': 'email_unverified',
          }, 403);
        }
        revoked = false;
        return json({
          'user': {'id': 1, 'email': body['email'], 'display_name': 'Me'},
          'session_id': 's1',
          'token': 'token-1',
        });
      case '/api/auth/features':
        return json({'signup': signupOpen, 'email': true});
      case '/api/auth/signup':
        if (emailTaken) {
          return json({
            'detail': 'An account with this email already exists.',
            'code': 'email_taken',
          }, 409);
        }
        return json({
          'detail':
              'Check your email: we sent you a link to confirm your address.',
        }, 202);
      case '/api/auth/verify/resend':
        return json({
          'detail':
              'If that address is waiting to be confirmed, we sent it a new '
              'link. Check your email.',
        }, 202);
      case '/api/auth/password/forgot':
        codeTries = 5;
        return json({
          'detail':
              'If that address has an account, we sent it a 6-digit code to '
              'choose a new password. Check your email.',
        }, 202);
      case '/api/auth/password/code':
        if (codeTries <= 0) {
          return json({
            'detail': 'This code was tried too many times. Ask for a new code.',
            'code': 'code_gone',
          }, 410);
        }
        if (body['code'] != resetCode) {
          codeTries--;
          return json({
            'detail':
                "That code isn't right, or it ran out. $codeTries tries left.",
            'code': 'code_wrong',
          }, 400);
        }
        return json({'token': 'reset-secret', 'email': body['email']});
      case '/api/auth/password/reset':
        if (body['token'] != 'reset-secret') {
          return json({
            'detail':
                'This link has expired or was already used. Ask for a new one.',
            'code': 'link_gone',
          }, 410);
        }
        if (body['new_password'] == 'me@example.com') {
          return json({
            'detail': "Don't use your email address as your password.",
            'code': 'weak_password',
          }, 422);
        }
        return http.Response('', 204);
      case '/api/auth/me':
        if (request.method == 'PATCH') {
          signInEmails = body['sign_in_emails'] as bool? ?? signInEmails;
          displayName = body['display_name'] as String? ?? displayName;
        }
        return json({
          'id': 1,
          'email': email,
          'display_name': displayName,
          'sign_in_emails': signInEmails,
        });
      case '/api/auth/email':
        if (body['password'] != 'right') {
          return json({'detail': 'Password is incorrect'}, 400);
        }
        return json({
          'detail':
              'Check the new address: we sent it a link to confirm the change. '
              'Until then, your account keeps using its current address.',
        }, 202);
      case '/api/auth/password':
        if (body['current_password'] != 'right') {
          return json({'detail': 'Current password is incorrect'}, 400);
        }
        return http.Response('', 204);
      case '/api/auth/delete':
        if (body['password'] != 'right') {
          return json({'detail': 'Password is incorrect'}, 400);
        }
        deleted = true;
        return http.Response('', 204);
      case '/api/sync':
        return json({
          'cursor': 1,
          'more': false,
          'database': {
            'id': '11111111-1111-4111-8111-111111111111',
            'after_restore': 'resend',
          },
          'changes': {
            'categories': [],
            'habits': [],
            'entries': [],
            'day_notes': [],
          },
          'rejected': [],
        });
      case '/api/auth/sessions':
        return json([
          {
            'id': 's1',
            'device_name': 'Android phone',
            'platform': 'android',
            'ip': '',
            'created_at': 0,
            'last_used_at': DateTime.now().millisecondsSinceEpoch,
            'current': true, //
          },
          {
            'id': 's2',
            'device_name': 'Chrome on Windows',
            'platform': 'web',
            'ip': '',
            'created_at': 0,
            'last_used_at': DateTime.now().millisecondsSinceEpoch,
            'current': false, //
          },
        ]);
      case '/api/auth/logout':
        return http.Response('', 204);
      case '/api/habits':
        return json([
          for (var i = 0; i < accountHabits; i++)
            {'id': 'h$i', 'name': 'H$i', 'archived_on': null},
        ]);
      case '/api/categories' || '/api/journal/prompts':
        return json([]);
      case '/api/journals':
        return json([
          {'id': 'j-main', 'name': 'Journal', 'is_main': true, 'updated_at': 0},
        ]);
      case '/api/journal':
        return json({'items': [], 'total': 0, 'has_more': false, 'tags': []});
      case '/api/auth/activity':
        final offset = int.parse(request.url.queryParameters['offset'] ?? '0');
        final limit = int.parse(request.url.queryParameters['limit'] ?? '20');
        final page = activity.skip(offset).take(limit).toList();
        return json({
          'items': page,
          'more': offset + page.length < activity.length,
        });
    }
    return json({'detail': 'Not found'}, 404);
  });
}

late FakeServer server;

/// Stands in for the phone's fingerprint prompt. Each prompt takes the next
/// queued outcome, or succeeds when none is queued.
class FakeAuthenticator implements Authenticator {
  bool isAvailable = true;
  final outcomes = <AuthOutcome>[];
  int prompts = 0;

  @override
  Future<bool> available() async => isAvailable;

  @override
  Future<AuthOutcome> authenticate(String reason) async {
    prompts++;
    return outcomes.isEmpty ? AuthOutcome.success : outcomes.removeAt(0);
  }
}

class _CompleterAuthenticator implements Authenticator {
  _CompleterAuthenticator(this.firstOutcome);

  final Completer<AuthOutcome> firstOutcome;
  bool _usedFirst = false;

  @override
  Future<bool> available() async => true;

  @override
  Future<AuthOutcome> authenticate(String reason) {
    if (!_usedFirst) {
      _usedFirst = true;
      return firstOutcome.future;
    }
    return Future.value(AuthOutcome.cancelled);
  }
}

late FakeAuthenticator auth;

/// Sends the app to the background and brings it back, the way Android does.
Future<void> leaveAndReturn(WidgetTester tester) async {
  for (final state in const [
    AppLifecycleState.inactive,
    AppLifecycleState.hidden,
    AppLifecycleState.paused,
    AppLifecycleState.hidden,
    AppLifecycleState.inactive,
    AppLifecycleState.resumed,
  ]) {
    tester.binding.handleAppLifecycleStateChanged(state);
  }
  await tester.pumpAndSettle();
}

/// An app instance. With [signedIn] it starts on the home screen without
/// touching the network (and without background timers).
AppController makeController({bool signedIn = true}) {
  server = FakeServer();
  auth = FakeAuthenticator();
  final controller = AppController(
    repository: Repository(LocalDb.inMemory()),
    api: ApiClient(client: server.client)..baseUrl = 'https://habits.test',
    reminders: Reminders(),
    authenticator: auth,
  );
  if (signedIn) {
    controller.repository.db.setMeta('server_url', 'https://habits.test');
    controller.repository.db.setMeta('user_email', email);
    controller.repository.db.setMeta('user_name', 'Me');
    controller.api.token = 'token-1';
    controller.signedIn = true;
    // Uploading after each change is the sync service's job; not under test here.
    controller.repository.onLocalChange = null;
  }
  return controller;
}

/// The real browser opener, put back after tests that fake it.
final _realOpenInBrowser = openInBrowser;

/// Shows the app. A signed-out phone opens on the welcome screen; unless
/// [stayOnWelcome], "Log in / Sign up" is tapped so the test starts on the
/// login screen, as it did before guest mode.
Future<void> pumpApp(
  WidgetTester tester,
  AppController controller, {
  bool stayOnWelcome = false,
}) async {
  // Tall enough that whole screens are laid out without scrolling.
  tester.view.physicalSize = const Size(480, 3200);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  addTearDown(controller.sync.stop);
  await tester.pumpWidget(HabitsApp(controller: controller));
  await tester.pumpAndSettle();
  final welcome = find.byKey(const ValueKey('hp-welcome-login'));
  if (!stayOnWelcome && welcome.evaluate().isNotEmpty) {
    await tester.tap(welcome);
    await tester.pumpAndSettle();
  }
}

Future<void> openTab(WidgetTester tester, String label) async {
  final key = label.toLowerCase() == 'habits' ? 'tiles' : label.toLowerCase();
  await tester.tap(find.byKey(ValueKey('hp-nav-$key')));
  await tester.pumpAndSettle();
}

Future<void> typeField(WidgetTester tester, String label, String text) {
  final hpField = find.widgetWithText(HpAuthField, label);
  if (hpField.evaluate().isNotEmpty) {
    return tester.enterText(
      find.descendant(of: hpField, matching: find.byType(TextField)),
      text,
    );
  }
  final pwField = find.widgetWithText(HpPasswordField, label);
  if (pwField.evaluate().isNotEmpty) {
    return tester.enterText(
      find.descendant(of: pwField, matching: find.byType(TextField)),
      text,
    );
  }
  return tester.enterText(find.widgetWithText(TextField, label), text);
}

/// Unfolds an editor's "More options" (description, importance, routines and
/// reminder of a habit; end time, ring days, sound and vibration of a routine).
Future<void> openMoreOptions(WidgetTester tester) async {
  final more = find.byKey(const ValueKey('hp-more-options'));
  await tester.ensureVisible(more);
  await tester.pumpAndSettle();
  await tester.tap(more);
  await tester.pumpAndSettle();
}

Finder findHpSwitch(String semanticLabel) => find.byWidgetPredicate(
  (w) => w is HpSwitch && w.semanticLabel == semanticLabel,
);

/// Opens one of Settings' groups (its own page) from the Settings tab.
Future<void> openSettings(WidgetTester tester, String group) async {
  await openTab(tester, 'Settings');
  if (group == 'Account') {
    await tester.tap(find.byKey(const ValueKey('hp-settings-profile-card')));
  } else {
    await tester.tap(find.text(group));
  }
  await tester.pumpAndSettle();
}

void main() {
  final today = todayString();

  // The session token normally lives in Android's encrypted storage.
  setUp(() => FlutterSecureStorage.setMockInitialValues({}));

  group('signing in', () {
    testWidgets(
      'a wrong password shows the server message and stays on the login screen',
      (tester) async {
        final controller = makeController(signedIn: false);
        await pumpApp(tester, controller);
        expect(find.text('Welcome back.'), findsOneWidget);

        await typeField(tester, 'Email', email);
        await typeField(tester, 'Password', 'wrong');
        await tester.tap(find.widgetWithText(HpMainButton, 'Log in'));
        await tester.pumpAndSettle();

        expect(find.text('Incorrect email or password'), findsOneWidget);
        expect(controller.signedIn, isFalse);
      },
    );

    testWidgets('missing details are caught before contacting the server', (
      tester,
    ) async {
      await pumpApp(tester, makeController(signedIn: false));
      await tester.tap(find.widgetWithText(HpMainButton, 'Log in'));
      await tester.pumpAndSettle();
      expect(find.text('Enter your email and password.'), findsOneWidget);
      // Only the question of what the server offers (sign-up, emailed links).
      expect(server.requests, ['GET /api/auth/features']);
    });

    testWidgets('no connection is reported plainly', (tester) async {
      await pumpApp(tester, makeController(signedIn: false));
      server.online = false;
      await typeField(tester, 'Email', email);
      await typeField(tester, 'Password', 'right');
      await tester.tap(find.widgetWithText(HpMainButton, 'Log in'));
      await tester.pumpAndSettle();
      expect(find.textContaining("Can't reach the server"), findsOneWidget);
    });

    testWidgets('the right password opens the app and starts syncing', (
      tester,
    ) async {
      final controller = makeController(signedIn: false);
      await pumpApp(tester, controller);
      await typeField(tester, 'Email', email);
      await typeField(tester, 'Password', 'right');
      await tester.tap(find.widgetWithText(HpMainButton, 'Log in'));
      await tester.pumpAndSettle();

      expect(controller.signedIn, isTrue);
      expect(find.byType(HpBottomBar), findsOneWidget);
      expect(find.text('No habits yet — add your first habit'), findsOneWidget);
      expect(
        server.requests,
        containsAll(['POST /api/auth/login', 'POST /api/sync']),
      );
      expect(controller.repository.db.meta('user_email'), email);
      // Signing in starts the once-a-minute sync; stop it before the test ends.
      controller.sync.stop();
    });
  });

  group('accounts', () {
    Future<void> type(WidgetTester tester, String label, String text) =>
        typeField(tester, label, text);

    testWidgets('signing up sends a confirmation link, then back to log in', (
      tester,
    ) async {
      await pumpApp(tester, makeController(signedIn: false));
      expect(find.text('Create new account'), findsNothing);
      await tester.tap(find.text('Sign up'));
      await tester.pumpAndSettle();
      expect(find.text('Start fresh.'), findsOneWidget);

      await type(tester, 'Name (optional)', 'Sam');
      await type(tester, 'Email', 'sam@example.com');
      await type(tester, 'Password', 'sams password');
      await tester.tap(find.widgetWithText(HpMainButton, 'Create account'));
      await tester.pumpAndSettle();
      expect(server.requests, contains('POST /api/auth/signup'));
      expect(find.text('Check your email.'), findsOneWidget);
      expect(find.textContaining('sam@example.com'), findsOneWidget);
      expect(find.text('Send it again in 60s'), findsOneWidget);

      await tester.pump(const Duration(seconds: 61));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Send it again'));
      await tester.pumpAndSettle();
      expect(find.textContaining('we sent it a new link'), findsOneWidget);

      await tester.tap(find.text('Back to log in'));
      await tester.pumpAndSettle();
      expect(find.text('Welcome back.'), findsOneWidget);
      expect(find.text('sam@example.com'), findsOneWidget); // ready to log in
    });

    testWidgets(
      'signing up with an existing email offers log in and password reset',
      (tester) async {
        final controller = makeController(signedIn: false);
        server.emailTaken = true;
        await pumpApp(tester, controller);
        await tester.tap(find.text('Sign up'));
        await tester.pumpAndSettle();

        await type(tester, 'Email', 'taken@example.com');
        await type(tester, 'Password', 'a fine password');
        await tester.tap(find.widgetWithText(HpMainButton, 'Create account'));
        await tester.pumpAndSettle();

        expect(
          find.text('An account with this email already exists.'),
          findsOneWidget,
        );
        expect(find.widgetWithText(HpInlineAction, 'Log in'), findsOneWidget);
        expect(
          find.widgetWithText(HpInlineAction, 'Forgot password?'),
          findsOneWidget,
        );

        await tester.tap(
          find.widgetWithText(HpInlineAction, 'Forgot password?'),
        );
        await tester.pumpAndSettle();
        expect(find.text('Forgot password?'), findsOneWidget);
        expect(find.text('taken@example.com'), findsOneWidget);

        // Back to sign-up, then inline "Log in" switches to Log in with email prefilled.
        await tester.pageBack();
        await tester.pumpAndSettle();
        await tester.tap(find.widgetWithText(HpInlineAction, 'Log in'));
        await tester.pumpAndSettle();
        expect(find.text('Welcome back.'), findsOneWidget);
        expect(find.text('taken@example.com'), findsOneWidget);
      },
    );

    testWidgets('sign-up links to the server\'s terms and privacy policy', (
      tester,
    ) async {
      final opened = <Uri>[];
      openInBrowser = (url) async {
        opened.add(url);
        return true;
      };
      addTearDown(() => openInBrowser = _realOpenInBrowser);
      final controller = makeController(signedIn: false);
      await pumpApp(tester, controller);
      await tester.tap(find.text('Sign up'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Privacy Policy'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Terms'));
      await tester.pumpAndSettle();
      expect(opened, [
        Uri.parse('${controller.serverUrl}/privacy'),
        Uri.parse('${controller.serverUrl}/terms'),
      ]);
    });

    testWidgets('sign-up is offered only where the server allows it', (
      tester,
    ) async {
      final controller = makeController(signedIn: false);
      server.signupOpen = false;
      await pumpApp(tester, controller);
      expect(find.text('Create new account'), findsNothing);
      expect(find.text('Sign up'), findsNothing);
      expect(find.text('Forgot password?'), findsOneWidget);
    });

    testWidgets('an unconfirmed address says so and offers a new link', (
      tester,
    ) async {
      final controller = makeController(signedIn: false);
      server.unverified = true;
      await pumpApp(tester, controller);
      await type(tester, 'Email', email);
      await type(tester, 'Password', 'right');
      await tester.tap(find.widgetWithText(HpMainButton, 'Log in'));
      await tester.pumpAndSettle();
      expect(find.textContaining('Confirm your email address first'), findsOne);
      expect(controller.signedIn, isFalse);

      await tester.tap(find.text('Send a new link'));
      await tester.pumpAndSettle();
      expect(server.requests, contains('POST /api/auth/verify/resend'));
      expect(find.textContaining('we sent it a new link'), findsOneWidget);
    });

    testWidgets(
      'forgot password: a 6-digit code, then a new password, then log in',
      (tester) async {
        await pumpApp(tester, makeController(signedIn: false));
        await type(tester, 'Email', email);
        await tester.tap(find.text('Forgot password?'));
        await tester.pumpAndSettle();
        expect(find.text('Forgot password?'), findsOneWidget);
        expect(find.text(email), findsOneWidget); // carried over
        await tester.tap(find.widgetWithText(HpMainButton, 'Send reset code'));
        await tester.pumpAndSettle();
        expect(server.requests, contains('POST /api/auth/password/forgot'));
        expect(find.text('Enter the code.'), findsOneWidget);
        expect(
          find.textContaining('we sent it a 6-digit code'),
          findsOneWidget,
        );
        expect(find.text('Resend in 60s'), findsOneWidget);

        // A wrong code: FAILED, then the reason with the tries left.
        final box = find.byKey(const ValueKey('reset-code'));
        await tester.enterText(box, '654321');
        await tester.pump(const Duration(milliseconds: 200));
        await tester.pump(const Duration(milliseconds: 300));
        expect(find.text('F'), findsOneWidget);
        await tester.pump(const Duration(seconds: 2));
        await tester.pumpAndSettle();
        expect(find.textContaining('4 tries left'), findsOneWidget);

        // The right one: ACCEPT, then the new password.
        await tester.enterText(box, '123456');
        await tester.pump(const Duration(milliseconds: 200));
        await tester.pump(const Duration(milliseconds: 400));
        expect(find.text('A'), findsWidgets);
        await tester.pump(const Duration(seconds: 2));
        await tester.pumpAndSettle();
        expect(find.text('Choose a new password.'), findsOneWidget);
        expect(server.requests, contains('POST /api/auth/password/code'));

        // A password the server refuses (the email address); the same code
        // still counts.
        await type(tester, 'New password', 'me@example.com');
        await type(tester, 'Repeat new password', 'me@example.com');
        await tester.tap(find.widgetWithText(HpMainButton, 'Set new password'));
        await tester.pumpAndSettle();
        expect(find.textContaining('your email address'), findsOneWidget);
        await type(tester, 'New password', 'a brand new password');
        await type(tester, 'Repeat new password', 'a brand new password');
        await tester.tap(find.widgetWithText(HpMainButton, 'Set new password'));
        await tester.pumpAndSettle();
        expect(find.text('Password changed.'), findsOneWidget);

        await tester.tap(find.widgetWithText(HpMainButton, 'Log in'));
        await tester.pumpAndSettle();
        expect(find.text('Welcome back.'), findsOneWidget); // back to log-in
      },
    );

    testWidgets('a code tried too often says to ask for a new one', (
      tester,
    ) async {
      server.codeTries = 0;
      await pumpApp(tester, makeController(signedIn: false));
      await tester.tap(find.text('Forgot password?'));
      await tester.pumpAndSettle();
      await type(tester, 'Email', email);
      await tester.tap(find.widgetWithText(HpMainButton, 'Send reset code'));
      await tester.pumpAndSettle();
      server.codeTries = 0;
      await tester.enterText(
        find.byKey(const ValueKey('reset-code')),
        '111111',
      );
      await tester.pump(const Duration(milliseconds: 200));
      await tester.pumpAndSettle();
      expect(find.textContaining('tried too many times'), findsOneWidget);
      expect(find.text('F'), findsNothing); // no FAILED for this
      // After the wait, a new code can be asked for.
      await tester.pump(const Duration(seconds: 61));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Resend code'));
      await tester.pumpAndSettle();
      expect(find.text('A fresh 6-digit code was sent.'), findsOneWidget);
    });

    testWidgets('a deleted account is removed from the phone when it syncs', (
      tester,
    ) async {
      final controller = makeController();
      controller.repository.addCategory('Health');
      await pumpApp(tester, controller);
      server.deleted = true;
      await controller.sync.sync();
      await tester.pumpAndSettle();

      expect(controller.signedIn, isFalse);
      expect(find.text(AppController.accountDeletedNotice), findsOneWidget);
      expect(controller.repository.categories, isEmpty);
      expect(controller.repository.pendingChanges, 0);
      expect(controller.repository.db.meta('user_email'), isNull);
    });

    testWidgets('a device that was only signed out keeps its changes', (
      tester,
    ) async {
      final controller = makeController();
      controller.repository.addCategory('Health');
      await pumpApp(tester, controller);
      server.revoked = true;
      await controller.sync.sync();
      await tester.pumpAndSettle();

      expect(controller.signedIn, isFalse);
      expect(
        find.text('You were signed out. Log in again to keep syncing.'),
        findsOneWidget,
      );
      expect(controller.repository.pendingChanges, 1);
    });

    testWidgets('logging in with a changed email keeps the unsynced changes', (
      tester,
    ) async {
      final controller = makeController();
      controller.repository.db.setMeta('user_id', '1');
      controller.repository.addCategory('Health');
      await pumpApp(tester, controller);
      server.revoked = true; // e.g. a password reset signed it out
      await controller.sync.sync();
      await tester.pumpAndSettle();

      // The same account (id 1), now with another address.
      server.requests.clear();
      await type(tester, 'Email', 'me.new@example.com');
      await type(tester, 'Password', 'right');
      await tester.tap(find.widgetWithText(HpMainButton, 'Log in'));
      await tester.pump();
      expect(controller.signedIn, isTrue);
      expect(controller.repository.categories.map((c) => c.name), ['Health']);
      expect(controller.email, 'me.new@example.com');
      controller.sync.stop();
    });

    testWidgets('Settings shows Recent activity, and all of it on its page', (
      tester,
    ) async {
      final controller = makeController();
      await pumpApp(tester, controller);
      await openSettings(tester, 'Privacy & security');
      expect(find.text('Recent activity'), findsOneWidget);
      // The newest five, each with its date (always with the month) and place.
      expect(find.text('Signed in · this device'), findsOneWidget);
      expect(find.text('3 failed sign-ins'), findsOneWidget);
      expect(find.text('Signed in'), findsNWidgets(3));
      expect(
        find.text('Nov 19, 13:05 · Chrome on Windows · 203.0.113.2'),
        findsOneWidget,
      );
      expect(server.requests, contains('GET /api/auth/activity'));

      await tester.tap(find.text('Show all activity'));
      await tester.pumpAndSettle();
      expect(find.text('Done'), findsOneWidget);
      expect(find.textContaining('Signed in'), findsAtLeastNWidgets(7));
      expect(find.text('Show older'), findsNothing); // all eight fit one page
    });

    testWidgets('Recent activity says so when the phone is offline', (
      tester,
    ) async {
      final controller = makeController();
      server.online = false;
      await pumpApp(tester, controller);
      await openSettings(tester, 'Privacy & security');
      expect(
        find.text('Connect to the internet to see your recent activity.'),
        findsOneWidget,
      );
    });

    testWidgets('new sign-in emails are off until switched on in Settings', (
      tester,
    ) async {
      final controller = makeController();
      await pumpApp(tester, controller);
      await openSettings(tester, 'Privacy & security');
      final sw = findHpSwitch('Email me about new sign-ins');
      expect(tester.widget<HpSwitch>(sw).value, isFalse);
      expect(server.requests, contains('GET /api/auth/me'));
      await tester.tap(sw);
      await tester.pumpAndSettle();
      expect(server.requests, contains('PATCH /api/auth/me'));
      expect(server.signInEmails, isTrue);
      expect(controller.signInEmails, isTrue);
      expect(tester.widget<HpSwitch>(sw).value, isTrue);
    });

    testWidgets('deleting the account in Settings asks for the password', (
      tester,
    ) async {
      final controller = makeController();
      controller.repository.addCategory('Health');
      await pumpApp(tester, controller);
      await openSettings(tester, 'Account');
      await tester.tap(find.text('Delete account'));
      await tester.pumpAndSettle();
      expect(find.text('Delete your account?'), findsOneWidget);

      await type(tester, 'Enter your password to confirm', 'wrong');
      await tester.pumpAndSettle();
      await tester.tap(find.text('Delete my account'));
      await tester.pumpAndSettle();
      expect(find.text('Password is incorrect'), findsOneWidget);
      expect(controller.signedIn, isTrue);

      await type(tester, 'Enter your password to confirm', 'right');
      await tester.pumpAndSettle();
      await tester.tap(find.text('Delete my account'));
      await tester.pumpAndSettle();
      expect(controller.signedIn, isFalse);
      expect(find.text('Your account was deleted.'), findsOneWidget);
      expect(controller.repository.categories, isEmpty);
    });

    testWidgets('changing the email sends a link to the new address', (
      tester,
    ) async {
      await pumpApp(tester, makeController());
      await openSettings(tester, 'Account');
      await tester.tap(find.text('Change email'));
      await tester.pumpAndSettle();
      await type(tester, 'New email', 'me.new@example.com');
      await type(tester, 'Password', 'right');
      await tester.pumpAndSettle();
      await tester.tap(find.text('Send the link'));
      await tester.pumpAndSettle();
      expect(server.requests, contains('POST /api/auth/email'));
      expect(find.text('Check your new inbox'), findsOneWidget);
      expect(find.textContaining('me.new@example.com'), findsOneWidget);
      await tester.tap(find.text('Done'));
      await tester.pumpAndSettle();
      expect(find.text('Change email'), findsOneWidget); // back in Settings
    });

    testWidgets('the password can be changed from the phone too', (
      tester,
    ) async {
      await pumpApp(tester, makeController());
      await openSettings(tester, 'Account');
      await tester.tap(find.text('Change password'));
      await tester.pumpAndSettle();
      await type(tester, 'Current password', 'right');
      await type(tester, 'New password', 'a new password');
      await type(tester, 'Repeat new password', 'another one');
      await tester.pumpAndSettle();
      expect(find.text("The passwords don't match."), findsOneWidget);
      expect(server.requests, isNot(contains('POST /api/auth/password')));

      await type(tester, 'Repeat new password', 'a new password');
      await tester.pumpAndSettle();
      await tester.tap(find.text('Change password').last);
      await tester.pumpAndSettle();
      expect(find.textContaining('Password changed'), findsOneWidget);
    });
  });

  group('today', () {
    testWidgets('a tick rebuilds only the ticked tile (weak phones)', (
      tester,
    ) async {
      final controller = makeController();
      final repo = controller.repository;
      final read = repo.addHabit(
        name: 'Read',
        kind: HabitKind.check,
        weight: 1,
        weekdays: 127,
        startDate: today,
      );
      final walk = repo.addHabit(
        name: 'Walk',
        kind: HabitKind.check,
        weight: 1,
        weekdays: 127,
        startDate: today,
      );
      await pumpApp(tester, controller);
      TodayHabitTileCard card(String id) =>
          tester.widget(find.byKey(ValueKey('hp-tile-$id')));
      final walkBefore = card(walk.id);
      final readBefore = card(read.id);

      await tester.tap(find.bySemanticsLabel('Read, not done').first);
      await tester.pumpAndSettle();
      expect(identical(card(walk.id), walkBefore), isTrue);
      expect(identical(card(read.id), readBefore), isFalse);
      expect(card(read.id).tile.complete, isTrue);

      // The habit's own edit still reaches its tile.
      repo.saveHabit(
        repo.habits
            .firstWhere((h) => h.id == walk.id)
            .copyWith(name: 'Long walk'),
      );
      await tester.pumpAndSettle();
      expect(card(walk.id).tile.name, 'Long walk');
    });

    testWidgets(
      'logging habits updates the daily score and triggers celebration',
      (tester) async {
        final controller = makeController();
        final repo = controller.repository;
        final category = repo.addCategory('Morning');
        repo.addHabit(
          name: 'Read',
          kind: HabitKind.check,
          weight: 3,
          weekdays: 127,
          startDate: today,
          categoryId: category.id,
        );
        repo.addHabit(
          name: 'No sugar',
          kind: HabitKind.avoid,
          weight: 2,
          weekdays: 127,
          startDate: today,
        );
        final semantics = tester.ensureSemantics();
        await pumpApp(tester, controller);

        expect(find.text('${shortMonthName(today)}.'), findsOneWidget);
        expect(find.text('Morning'), findsOneWidget); // routine Snap Card
        expect(
          tester
              .widget<Text>(find.byKey(const ValueKey('hp-score-ring-value')))
              .data,
          '0',
        );

        await tester.tap(find.bySemanticsLabel('Read, not done').first);
        await tester.pumpAndSettle();
        expect(
          tester
              .widget<Text>(find.byKey(const ValueKey('hp-score-ring-value')))
              .data,
          '60',
        ); // 3 of 5 weight points

        await tester.tap(find.bySemanticsLabel('No sugar, stayed clean').first);
        await tester.pumpAndSettle();
        expect(
          tester
              .widget<Text>(find.byKey(const ValueKey('hp-score-ring-value')))
              .data,
          '100',
        );
        expect(find.byType(HpScoreRingCelebration), findsOneWidget);
        expect(
          find.byKey(const ValueKey('hp-celebration-art-1')),
          findsOneWidget,
        );

        await tester.tap(find.bySemanticsLabel('No sugar, slipped').first);
        await tester.pumpAndSettle();
        expect(
          tester
              .widget<Text>(find.byKey(const ValueKey('hp-score-ring-value')))
              .data,
          '60',
        );

        // Un-checking goes back to "not logged".
        await tester.tap(find.bySemanticsLabel('Read, done').first);
        await tester.pumpAndSettle();
        expect(
          tester
              .widget<Text>(find.byKey(const ValueKey('hp-score-ring-value')))
              .data,
          '0',
        );
        expect(repo.dayView(today).logged, 1);
        semantics.dispose();
      },
    );

    testWidgets(
      'a habit opens its own page from Today and Open day returns to it',
      (tester) async {
        final controller = makeController();
        final repo = controller.repository;
        final read = repo.addHabit(
          name: 'Read',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: addDays(today, -3),
        );
        for (var ago = 1; ago <= 3; ago++) {
          repo.logEntry(read, addDays(today, -ago), 100);
        }
        repo.logEntry(read, addDays(today, -2), 100, note: 'Chapter four');
        await pumpApp(tester, controller);

        await tester.tap(find.text('Read'));
        await tester.pumpAndSettle();
        expect(find.text('Current streak'), findsOneWidget);
        expect(find.text('Chapter four'), findsOneWidget);
        expect(find.text('Last 30 days'), findsOneWidget);
        expect(find.text('Today'), findsOneWidget); // contextual Back pill

        // Tapping a note picks that day here (Prompt 08, D3: no dead end on
        // Today, where notes don't show); Open day then goes to Today.
        final twoDaysAgo = addDays(today, -2);
        await tester.tap(find.text('Chapter four'));
        await tester.pumpAndSettle();
        expect(find.text('Current streak'), findsOneWidget);
        expect(find.text('“Chapter four”'), findsOneWidget);
        expect(find.text('Edit note'), findsOneWidget);
        await tester.tap(find.text('Open day'));
        await tester.pumpAndSettle();
        expect(find.text('Current streak'), findsNothing);
        expect(
          tester
              .widget<TodayWeekHeader>(find.byType(TodayWeekHeader))
              .selectedDay,
          twoDaysAgo,
        );
      },
    );

    testWidgets('a percentage habit is set with its fill bar in 5% steps', (
      tester,
    ) async {
      final controller = makeController();
      final repo = controller.repository;
      final study = repo.addHabit(
        name: 'Study',
        kind: HabitKind.percent,
        weight: 2,
        weekdays: 127,
        startDate: today,
      );
      await pumpApp(tester, controller);

      await tester.tap(
        find.byKey(ValueKey('hp-percent-bar-${study.id}')),
      ); // the middle of the track
      await tester.pumpAndSettle();
      expect(repo.dayView(today).items.single.entry!.value, 50);
      expect(
        tester
            .widget<Text>(find.byKey(const ValueKey('hp-score-ring-value')))
            .data,
        '50',
      );
    });

    testWidgets('earlier weeks can be opened and edited, and Today returns', (
      tester,
    ) async {
      final controller = makeController();
      final repo = controller.repository;
      final lastWeekSameDay = addDays(today, -7);
      repo.addHabit(
        name: 'Read',
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: lastWeekSameDay,
      );
      final semantics = tester.ensureSemantics();
      await pumpApp(tester, controller);

      // Swipe right on week strip to move back 1 week.
      await tester.drag(
        find.byKey(const ValueKey('hp-week-strip')),
        const Offset(180, 0),
      );
      await tester.pumpAndSettle();
      expect(
        tester
            .widget<TodayWeekHeader>(find.byType(TodayWeekHeader))
            .selectedDay,
        lastWeekSameDay,
      );

      await tester.tap(find.bySemanticsLabel('Read, not done').first);
      await tester.pumpAndSettle();
      expect(repo.dayView(lastWeekSameDay).score, 100.0);
      expect(repo.dayView(today).score, 0.0);

      await tester.tap(find.bySemanticsLabel('Back to today'));
      await tester.pumpAndSettle();
      expect(
        tester
            .widget<TodayWeekHeader>(find.byType(TodayWeekHeader))
            .selectedDay,
        today,
      );
      semantics.dispose();
    });

    testWidgets('shows what to do when there are no habits', (tester) async {
      await pumpApp(tester, makeController());
      expect(find.text('No habits yet — add your first habit'), findsOneWidget);
      expect(find.text('New habit'), findsOneWidget);
    });

    testWidgets('a habit that is not due today is not listed', (tester) async {
      final controller = makeController();
      final notToday = 127 ^ (1 << weekdayIndex(today));
      controller.repository.addHabit(
        name: 'Gym',
        kind: HabitKind.check,
        weight: 2,
        weekdays: notToday,
        startDate: today,
      );
      await pumpApp(tester, controller);
      expect(find.text('Gym'), findsNothing);
      expect(find.text('Rest day — nothing scheduled'), findsOneWidget);
      // Score ring shows '–' on a day with nothing due.
      expect(
        tester
            .widget<Text>(find.byKey(const ValueKey('hp-score-ring-value')))
            .data,
        '–',
      );
    });
  });

  group('habits', () {
    testWidgets('create, edit, archive with Undo, restore and delete a habit', (
      tester,
    ) async {
      final controller = makeController();
      final repo = controller.repository;
      final semantics = tester.ensureSemantics();
      await pumpApp(tester, controller);
      await openTab(tester, 'Habits');
      expect(find.text('No habits yet'), findsOneWidget);

      // Create via bottom sheet.
      await tester.tap(find.text('New habit'));
      await tester.pumpAndSettle();
      // Add is disabled until a name is entered.
      await tester.tap(find.text('Add'));
      await tester.pumpAndSettle();
      expect(repo.habits, isEmpty);

      // Name, not the Description box under it (Prompt 08).
      final nameBox = find.byKey(const ValueKey('hp-habit-name'));
      await tester.enterText(nameBox, 'Meditate');
      await tester.tap(find.text('Percentage'));
      await tester.tap(find.text('Weekdays'));
      await tester.pumpAndSettle();
      await openMoreOptions(tester);
      await tester.ensureVisible(find.text('High'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('High'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Add'));
      await tester.pumpAndSettle();

      final created = repo.habits.single;
      expect(
        (created.name, created.kind, created.weight, created.currentWeekdays),
        ('Meditate', HabitKind.percent, 3, 31),
      );
      expect(find.text('Weekdays · Percentage'), findsOneWidget);

      // Tapping a habit row opens the Edit habit bottom sheet directly.
      await tester.tap(find.text('Meditate'));
      await tester.pumpAndSettle();
      expect(find.text('Edit habit'), findsOneWidget);
      expect(
        find.text('Can’t be changed. Make a new habit instead.'),
        findsOneWidget,
      );
      await tester.tap(find.text('View history & stats'));
      await tester.pumpAndSettle();
      expect(find.text('Meditate.'), findsOneWidget);

      // Edit from the habit page: change name and add Saturday.
      await tester.tap(find.text('Edit'));
      await tester.pumpAndSettle();
      await tester.enterText(nameBox, 'Meditate 10 min');
      await tester.tap(find.bySemanticsLabel('Saturday, off'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Save'));
      await tester.pumpAndSettle();
      expect(repo.habits.single.name, 'Meditate 10 min');
      expect(repo.habits.single.currentWeekdays, 63);
      expect(find.text('Meditate 10 min.'), findsOneWidget);

      // Archive via the editor, Undo restores it, then archive & restore from Habits.
      await tester.tap(find.text('Edit'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Archive habit'));
      await tester.pumpAndSettle();
      expect(repo.habits.single.archived, isTrue);
      expect(find.text('Undo'), findsOneWidget);
      await tester.tap(find.text('Undo'));
      await tester.pumpAndSettle();
      expect(repo.habits.single.archived, isFalse);

      await tester.tap(find.text('Edit'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Archive habit'));
      await tester.pumpAndSettle();
      expect(repo.habits.single.archived, isTrue);
      await tester.pageBack();
      await tester.pumpAndSettle();
      await tester.tap(find.text('Archived · 1'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Restore'));
      await tester.pumpAndSettle();
      expect(repo.habits.single.archived, isFalse);

      // Delete asks with the confirm card, then removes the habit.
      await tester.tap(find.text('Meditate 10 min'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Delete habit'));
      await tester.pumpAndSettle();
      expect(find.text('Delete Meditate 10 min?'), findsOneWidget);
      await tester.tap(find.text('Delete habit').last);
      await tester.pumpAndSettle();
      expect(repo.habits, isEmpty);
      expect(find.text('No habits yet'), findsOneWidget);
      semantics.dispose();
    });

    testWidgets('routines can be added, edited with reminders and deleted', (
      tester,
    ) async {
      final controller = makeController();
      final repo = controller.repository;
      final semantics = tester.ensureSemantics();
      await pumpApp(tester, controller);
      await openTab(tester, 'Habits');
      await tester.tap(find.text('Routines'));
      await tester.pumpAndSettle();

      await tester.tap(find.text('New routine'));
      await tester.pumpAndSettle();
      await tester.enterText(find.byType(TextField), 'Morning');
      await tester.tap(find.bySemanticsLabel('Green'));
      await tester.pumpAndSettle();
      await openMoreOptions(tester);
      for (final label in const ['Weekdays', 'Sunrise', 'Heartbeat']) {
        await tester.ensureVisible(find.text(label));
        await tester.pumpAndSettle();
        await tester.tap(find.text(label));
        await tester.pumpAndSettle();
      }
      await tester.tap(find.text('Add'));
      await tester.pumpAndSettle();

      final made = repo.categories.single;
      expect(
        (
          made.name,
          made.color,
          made.startTime,
          made.weekdays,
          made.sound,
          made.vibration,
        ),
        ('Morning', 'green', '19:00', 31, 'sunrise', 'heartbeat'),
      );
      expect(find.text('Morning'), findsOneWidget);
      expect(
        find.text('7:00 PM · 0 habits · Won’t ring without habits'),
        findsOneWidget,
      );
      expect(find.text('Sunrise · Heartbeat'), findsNothing);

      // Edit: turn off Start time -> Rings on, Sound and Vibration hide.
      await tester.tap(find.text('Morning'));
      await tester.pumpAndSettle();
      await tester.enterText(find.byType(TextField), 'Evening');
      await tester.tap(findHpSwitch('Start time'));
      await tester.pumpAndSettle();
      expect(find.text('Rings on'), findsNothing);
      expect(find.text('Sound'), findsNothing);
      expect(find.text('Vibration'), findsNothing);
      await tester.tap(find.bySemanticsLabel('Gray'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Save'));
      await tester.pumpAndSettle();
      expect(find.text('Evening'), findsOneWidget);
      final edited = repo.categories.single;
      expect((edited.color, edited.startTime), ('gray', null));

      await tester.tap(find.text('Evening'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Delete routine'));
      await tester.pumpAndSettle();
      expect(find.text('Delete Evening?'), findsOneWidget);
      await tester.tap(find.text('Delete routine').last);
      await tester.pumpAndSettle();
      expect(repo.categories, isEmpty);
      semantics.dispose();
    });
  });

  group('today as a routine', () {
    testWidgets('routines run in time order in the carousel and start on Now', (
      tester,
    ) async {
      final realClock = clock;
      final now = realClock();
      clock = () => DateTime(now.year, now.month, now.day, 19, 30);
      addTearDown(() => clock = realClock);
      final controller = makeController();
      final repo = controller.repository;
      final today = todayString();
      Habit add(String name, HabitCategory category) => repo.addHabit(
        name: name,
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: addDays(today, -3),
        categoryId: category.id,
      );
      // Made out of order: the carousel sorts them by start time.
      final isha = repo.addCategory('Isha', startTime: '18:40');
      final fajr = repo.addCategory('Fajr', startTime: '05:20');
      final zohr = repo.addCategory('Zohr', startTime: '12:05');
      repo.logEntry(add('Fajr prayer', fajr), today, 100);
      add('Walk after lunch', zohr);
      add('Isha prayer', isha);

      final semantics = tester.ensureSemantics();
      await pumpApp(tester, controller);
      // Starts centred on the featured routine ("Isha", index 2 = 3rd of 3).
      expect(find.text('Isha'), findsOneWidget);
      expect(
        find.descendant(
          of: find.byKey(ValueKey('hp-routine-card-${isha.id}')),
          matching: find.text('1 left'),
        ),
        findsOneWidget,
      );

      // Switching via dots shows Zohr ("1 left") and Fajr ("Done").
      await tester.tap(find.byKey(const ValueKey('hp-routine-dot-1')));
      await tester.pumpAndSettle();
      expect(
        find.descendant(
          of: find.byKey(ValueKey('hp-routine-card-${zohr.id}')),
          matching: find.text('1 left'),
        ),
        findsOneWidget,
      );

      await tester.tap(find.byKey(const ValueKey('hp-routine-dot-0')));
      await tester.pumpAndSettle();
      expect(
        find.descendant(
          of: find.byKey(ValueKey('hp-routine-card-${fajr.id}')),
          matching: find.text('Done'),
        ),
        findsOneWidget,
      );
      semantics.dispose();
    });
  });

  group('stats', () {
    testWidgets('an empty account gets a hint instead of charts', (
      tester,
    ) async {
      await pumpApp(tester, makeController());
      await openTab(tester, 'Stats');
      expect(find.text('Nothing to show yet'), findsOneWidget);
    });

    testWidgets(
      'shows headline numbers, calendar, chart, sync button and habits',
      (tester) async {
        final controller = makeController();
        final repo = controller.repository;
        final read = repo.addHabit(
          name: 'Read',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: addDays(today, -9),
        );
        for (var daysAgo = 0; daysAgo <= 9; daysAgo++) {
          if (daysAgo != 4) repo.logEntry(read, addDays(today, -daysAgo), 100);
        }
        await pumpApp(tester, controller);
        await openTab(tester, 'Stats');

        expect(find.text('Stats.'), findsOneWidget);
        expect(find.text('Daily score — last 30 days'), findsOneWidget);
        expect(find.text('Completion by habit — last 30 days'), findsOneWidget);
        expect(find.text('1 of 1 done'), findsOneWidget); // today
        expect(find.text('86'), findsOneWidget); // 7-day avg: 6 of 7 full days
        expect(
          find.descendant(
            of: find.widgetWithText(HpStatTile, 'Longest streak'),
            matching: find.text('4'),
          ),
          findsOneWidget,
        ); // longest active streak
        expect(find.text('4-day streak · best 5'), findsOneWidget);
        expect(find.text('89'), findsOneWidget); // 30-day avg: 8 of 9 full days
        expect(find.text('90%'), findsOneWidget); // Read's 30-day completion

        await tester.tap(find.text('7 days'));
        await tester.pumpAndSettle();
        expect(find.text('Daily score — last 7 days'), findsOneWidget);
        expect(find.text('Completion by habit — last 7 days'), findsOneWidget);
        expect(find.text('86%'), findsOneWidget); // Read's 7-day completion

        // Out-of-place Synced pill was removed from Stats header (D6).
        expect(find.text('Sync'), findsNothing);
      },
    );
  });

  group('settings', () {
    testWidgets('shows the account, saves name and lists signed-in devices', (
      tester,
    ) async {
      final controller = makeController();
      await pumpApp(tester, controller);
      await openSettings(tester, 'Account');
      expect(find.text(email), findsOneWidget);
      expect(find.textContaining('Server ·'), findsNothing);

      // Display name can be edited and saved, and also cleared back to empty.
      await tester.enterText(find.byType(TextField), 'Sam');
      await tester.pumpAndSettle();
      await tester.tap(find.text('Save'));
      await tester.pumpAndSettle();
      expect(server.displayName, 'Sam');
      expect(controller.displayName, 'Sam');
      expect(find.text('Name saved'), findsOneWidget);

      await tester.enterText(find.byType(TextField), '');
      await tester.pumpAndSettle();
      await tester.tap(find.text('Save'));
      await tester.pumpAndSettle();
      expect(server.displayName, '');
      expect(controller.displayName, '');

      await tester.pageBack();
      await tester.pumpAndSettle();
      await tester.tap(find.text('Privacy & security'));
      await tester.pumpAndSettle();
      expect(find.text('Android phone · this device'), findsOneWidget);
      expect(find.text('Chrome on Windows'), findsOneWidget);
      expect(find.text('Sign out all other devices'), findsOneWidget);
      await tester.pageBack();
      await tester.pumpAndSettle();
      await tester.tap(find.text('Data & sync'));
      await tester.pumpAndSettle();
      expect(find.text('Nothing waiting to upload.'), findsOneWidget);
    });

    testWidgets('lists all seven groups, as the web does, each on its own '
        'page', (tester) async {
      await pumpApp(tester, makeController());
      await openTab(tester, 'Settings');
      const allGroups = [
        'Account',
        'Appearance',
        'Notifications',
        'Privacy & security',
        'Data & sync',
        'AI & MCP',
        'About',
      ];
      expect(SettingsGroup.values.map((g) => g.title), allGroups);
      // Profile card sits above the 8-row grouped card (matching Web & settings-light.png).
      expect(
        find.byKey(const ValueKey('hp-settings-profile-card')),
        findsOneWidget,
      );
      final tops = [
        tester
            .getTopLeft(find.byKey(const ValueKey('hp-settings-profile-card')))
            .dy,
        for (final name in allGroups) tester.getTopLeft(find.text(name)).dy,
      ];
      expect(tops, [...tops]..sort());
      // Profile card displays the account's email.
      expect(find.text(email), findsOneWidget);
      await tester.tap(find.text('Appearance'));
      await tester.pumpAndSettle();
      expect(find.textContaining('dark look'), findsNothing);
      await tester.pageBack();
      await tester.pumpAndSettle();
      await tester.tap(find.text('About'));
      await tester.pumpAndSettle();
      expect(
        find.text('Habits Pen for Android, version $shownVersion'),
        findsOneWidget,
      );
      expect(find.text('Open-source licences'), findsOneWidget);
      // A setting only the web has says where it is.
      await tester.pageBack();
      await tester.pumpAndSettle();
      await tester.tap(find.text('Data & sync'));
      await tester.pumpAndSettle();
      expect(find.text('Export everything (JSON)'), findsOneWidget);
    });

    testWidgets('the privacy policy opens in the browser', (tester) async {
      final opened = <Uri>[];
      var browser = true;
      openInBrowser = (url) async {
        opened.add(url);
        return browser;
      };
      addTearDown(() => openInBrowser = _realOpenInBrowser);
      await pumpApp(tester, makeController());
      await openSettings(tester, 'About');
      await tester.tap(find.text('Privacy policy'));
      await tester.pumpAndSettle();
      expect(opened, [Uri.parse('https://habits.test/privacy')]);

      // A phone without a browser is told where the policy is.
      browser = false;
      await tester.tap(find.text('Privacy policy'));
      await tester.pumpAndSettle();
      expect(
        find.text(
          "Couldn't open a browser. The policy is at https://habits.test/privacy",
        ),
        findsOneWidget,
      );
    });

    testWidgets('the device list explains itself when offline', (tester) async {
      final controller = makeController();
      await pumpApp(tester, controller);
      server.online = false;
      await openSettings(tester, 'Privacy & security');
      expect(
        find.text('Connect to the internet to see your devices.'),
        findsOneWidget,
      );

      server.online = true;
      // Sign-in emails card has its own Try again button above Signed-in devices.
      await tester.tap(find.text('Try again').at(1));
      await tester.pumpAndSettle();
      expect(find.text('Chrome on Windows'), findsOneWidget);
    });

    testWidgets('unsynced changes are counted, and syncing clears them', (
      tester,
    ) async {
      final controller = makeController();
      controller.repository.addHabit(
        name: 'Read',
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: today,
      );
      await pumpApp(tester, controller);
      await openSettings(tester, 'Data & sync');
      expect(find.text('1 change waiting to upload.'), findsOneWidget);

      await tester.tap(find.text('Sync now'));
      await tester.pumpAndSettle();
      expect(find.text('Nothing waiting to upload.'), findsOneWidget);
      expect(find.text('Synced just now.'), findsOneWidget);
    });

    testWidgets('an app too old for the server keeps working and says to '
        'update', (tester) async {
      final controller = makeController();
      server.outdated = true;
      final habit = controller.repository.addHabit(
        name: 'Read',
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: today,
      );
      await pumpApp(tester, controller);
      await controller.sync.sync();
      await tester.pumpAndSettle();
      expect(find.text('Update required'), findsOneWidget);
      expect(
        find.text('Install the latest version of Habits Pen to keep syncing.'),
        findsOneWidget,
      );
      // Logging still works; the change waits on the phone.
      controller.repository.logEntry(habit, today, 100);
      expect(controller.repository.pendingChanges, 2);

      await openSettings(tester, 'Data & sync');
      expect(
        find.text(
          'Update required. Install the latest version of Habits Pen to keep syncing.',
        ),
        findsWidgets,
      );

      // After the update the server answers again and the card goes.
      server.outdated = false;
      await tester.tap(find.text('Sync now'));
      await tester.pumpAndSettle();
      expect(controller.repository.pendingChanges, 0);
      await tester.pageBack();
      await tester.pumpAndSettle();
      // Let the "Synced just now" toast clear before tapping the bottom bar.
      await tester.pump(const Duration(seconds: 4));
      await tester.pumpAndSettle();
      await openTab(tester, 'Today');
      expect(find.text('Update required'), findsNothing);
    });

    testWidgets('Appearance remembers Celebrations, Motion and Haptics', (
      tester,
    ) async {
      final controller = makeController();
      await pumpApp(tester, controller);
      await openSettings(tester, 'Appearance');

      expect(controller.celebrationsEnabled, isTrue);
      expect(controller.reduceMotion, isFalse);
      expect(controller.hapticsEnabled, isTrue);

      await tester.tap(findHpSwitch('Celebrate perfect days'));
      await tester.tap(find.text('Reduce'));
      await tester.tap(findHpSwitch('Vibrate on ticks'));
      await tester.pumpAndSettle();

      expect(controller.celebrationsEnabled, isFalse);
      expect(controller.reduceMotion, isTrue);
      expect(controller.hapticsEnabled, isFalse);

      // Kept on this phone even after signing out.
      await controller.logout();
      expect(controller.repository.db.meta('celebrations'), 'off');
      expect(controller.repository.db.meta('reduce_motion'), 'on');
      expect(controller.repository.db.meta('haptics'), 'off');
    });

    testWidgets('High refresh rate: on by default, tells Android, kept', (
      tester,
    ) async {
      final calls = <(String, Object?)>[];
      SystemChannel.testHandler = (method, arguments) async {
        calls.add((method, arguments));
        return null;
      };
      addTearDown(() => SystemChannel.testHandler = null);
      final controller = makeController();
      await controller.start();
      expect(controller.highRefreshRate, isTrue);
      expect(calls, contains(('setHighRefreshRate', true)));

      await pumpApp(tester, controller);
      await openSettings(tester, 'Appearance');
      final toggle = findHpSwitch('High refresh rate');
      await tester.ensureVisible(toggle);
      await tester.pumpAndSettle();
      await tester.tap(toggle);
      await tester.pumpAndSettle();
      expect(controller.highRefreshRate, isFalse);
      expect(calls.last, ('setHighRefreshRate', false));

      // Kept on this phone even after signing out.
      await controller.logout();
      expect(controller.repository.db.meta('high_refresh'), 'off');
    });

    testWidgets('Lighter effects: on by default on a weaker phone, '
        'undone by the switch, 60 Hz, kept', (tester) async {
      final calls = <(String, Object?)>[];
      SystemChannel.testHandler = (method, arguments) async {
        calls.add((method, arguments));
        return null;
      };
      addTearDown(() => SystemChannel.testHandler = null);
      final controller = makeController();
      await controller.start();
      expect(controller.lighterEffects, isFalse);
      expect(controller.lighterEffectsUndecided, isTrue);

      // An A15 or faster: checked once, effects kept.
      controller.keepFullEffects();
      expect(controller.lighterEffects, isFalse);
      expect(controller.lighterEffectsUndecided, isFalse);
      controller.repository.db.setMeta('lighter_effects', null);

      // A phone weaker than an A15 (checkPhone).
      controller.autoLighterEffects();
      expect(controller.lighterEffects, isTrue);
      expect(controller.lighterEffectsAuto, isTrue);
      expect(calls.last, ('setSteadyRefreshRate', null));

      await pumpApp(tester, controller);
      // No live blur anywhere on Today.
      expect(
        find.byWidgetPredicate((w) => w is BackdropFilter && w.enabled),
        findsNothing,
      );
      await openSettings(tester, 'Appearance');
      final toggle = findHpSwitch('Lighter effects');
      await tester.ensureVisible(toggle);
      await tester.pumpAndSettle();
      expect(
        find.text('On by default on slower phones like this one.'),
        findsOneWidget,
      );
      expect(find.text('60 Hz while Lighter effects is on'), findsOneWidget);

      // The person turns it off: the app never turns it on again by itself.
      await tester.tap(toggle);
      await tester.pumpAndSettle();
      expect(controller.lighterEffects, isFalse);
      expect(controller.lighterEffectsUndecided, isFalse);
      expect(calls.last, ('setHighRefreshRate', true));
      expect(find.text('Smoother on slower phones.'), findsOneWidget);
      controller.autoLighterEffects();
      expect(controller.lighterEffects, isFalse);

      // Kept on this phone even after signing out.
      await controller.logout();
      expect(controller.repository.db.meta('lighter_effects'), 'off');
    });

    testWidgets('Notifications lists ringing routines and habit reminders', (
      tester,
    ) async {
      final controller = makeController();
      final repo = controller.repository;
      final morning = repo.addCategory(
        'Morning',
        startTime: '06:30',
        weekdays: 0x1F,
        sound: 'sunrise',
        vibration: 'heartbeat',
      );
      final untimed = repo.addCategory('Anytime');
      final muted = repo.addCategory('Quiet', startTime: '08:00', weekdays: 0);
      repo.addCategory('Empty', startTime: '09:00');
      repo.addHabit(
        name: 'Run',
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: today,
        reminderTime: '07:15',
        categoryIds: [morning.id, untimed.id, muted.id],
      );

      await pumpApp(tester, controller);
      await openSettings(tester, 'Notifications');

      expect(find.text('Morning'), findsOneWidget);
      expect(find.text('Routine · Sunrise · weekdays'), findsOneWidget);
      expect(find.text('Run'), findsOneWidget);
      expect(find.text('Habit reminder · every day'), findsOneWidget);
      // Untimed, muted (0 days), and empty routines stay out of What rings.
      expect(find.text('Anytime'), findsNothing);
      expect(find.text('Quiet'), findsNothing);
      expect(find.text('Empty'), findsNothing);

      await tester.tap(find.text('Change times on Habits'));
      await tester.pumpAndSettle();
      expect(find.text('Tiles.'), findsOneWidget);
    });

    testWidgets(
      'signing out asks first, then clears the phone and shows the welcome screen',
      (tester) async {
        final controller = makeController();
        controller.repository.addHabit(
          name: 'Read',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: today,
        );
        await pumpApp(tester, controller);
        await openSettings(tester, 'Account');

        await tester.tap(find.text('Sign out'));
        await tester.pumpAndSettle();
        expect(find.text('Sign out of this phone?'), findsOneWidget);
        expect(find.textContaining('1 change'), findsOneWidget);
        await tester.tap(find.text('Stay signed in'));
        await tester.pumpAndSettle();
        expect(controller.signedIn, isTrue);

        await tester.tap(find.text('Sign out'));
        await tester.pumpAndSettle();
        await tester.tap(find.text('Sign out').last);
        await tester.pumpAndSettle();

        expect(controller.signedIn, isFalse);
        expect(controller.isGuest, isFalse);
        expect(controller.showWelcome, isFalse);
        expect(find.byType(LoginScreen), findsOneWidget);
        expect(find.byType(WelcomeScreen), findsNothing);
        expect(find.byKey(const ValueKey('hp-login-guest')), findsOneWidget);
        expect(controller.repository.habits, isEmpty);
        expect(server.requests, contains('POST /api/auth/logout'));
      },
    );

    testWidgets(
      'welcome screen only shows on a fresh install; signing out always defaults to login/sign-up',
      (tester) async {
        // Fresh install: welcome screen appears.
        final fresh = makeController(signedIn: false);
        expect(fresh.showWelcome, isTrue);
        await pumpApp(tester, fresh, stayOnWelcome: true);
        expect(find.byType(WelcomeScreen), findsOneWidget);

        // Once the user signs in and later signs out, reopening the app shows
        // the login/sign-up page rather than the welcome screen.
        fresh.repository.db.setMeta('server_url', 'https://habits.test');
        await fresh.login('https://habits.test', 'me@example.com', 'right');
        fresh.dismissWelcomeBack();
        await tester.pumpAndSettle();
        expect(fresh.signedIn, isTrue);
        expect(fresh.repository.db.meta(AppController.welcomeSeenKey), '1');

        await fresh.logout();
        await tester.pumpAndSettle();
        expect(fresh.showWelcome, isFalse);
        expect(find.byType(LoginScreen), findsOneWidget);
        expect(find.byType(WelcomeScreen), findsNothing);
      },
    );
  });

  group('guest mode', () {
    tearDown(() => BackupFiles.testHandler = null);

    /// The button itself under [key] (a key on a row's outer box can sit
    /// beside a left-aligned button).
    Finder tappable(String key) => find
        .descendant(
          of: find.byKey(ValueKey(key)),
          matching: find.byType(HpPress),
          matchRoot: true,
        )
        .first;

    /// A fresh phone where "Start without an account" was tapped.
    Future<AppController> startAsGuest(WidgetTester tester) async {
      final controller = makeController(signedIn: false);
      controller.repository.db.setMeta('server_url', 'https://habits.test');
      await pumpApp(tester, controller, stayOnWelcome: true);
      await tester.tap(find.byKey(const ValueKey('hp-welcome-guest')));
      await tester.pumpAndSettle();
      return controller;
    }

    Habit addHabit(Repository repo, String name) => repo.addHabit(
      name: name,
      kind: HabitKind.check,
      weight: 2,
      weekdays: 127,
      startDate: today,
    );

    /// A backup file holding [habits] habits.
    List<int> backupWith(List<String> habits) {
      final other = Repository(LocalDb.inMemory());
      other.ensureMainJournal();
      for (var i = 0; i < habits.length; i++) {
        other.db.putHabit(
          Habit(
            id: newId(),
            name: habits[i],
            kind: HabitKind.check,
            schedule: [Segment(today, 127)],
            position: i,
            startDate: today,
            updatedAt: clock().millisecondsSinceEpoch,
          ),
          dirty: false,
        );
      }
      return utf8.encode(encodeBackup(buildBackup(other.db)));
    }

    testWidgets(
      'the welcome screen shows the live preview, entry buttons, and open-source footer',
      (tester) async {
        final controller = makeController(signedIn: false);
        await pumpApp(tester, controller, stayOnWelcome: true);
        final guest = find.byKey(const ValueKey('hp-welcome-guest'));
        final login = find.byKey(const ValueKey('hp-welcome-login'));
        expect(find.text('Start without an account'), findsOneWidget);
        expect(find.text('Log in or sign up'), findsOneWidget);
        expect(tester.getSize(guest).width, tester.getSize(login).width);
        expect(find.text('Free, no ads, open source.'), findsOneWidget);
        expect(server.requests, isEmpty);

        // "Log in or sign up" opens the usual screen, with a way back.
        await tester.tap(login);
        await tester.pumpAndSettle();
        expect(find.text('Welcome back.'), findsOneWidget);
        await tester.tap(find.bySemanticsLabel('Back'));
        await tester.pumpAndSettle();
        expect(guest, findsOneWidget);
      },
    );

    testWidgets(
      'starting without an account opens Today and never calls the server',
      (tester) async {
        final controller = await startAsGuest(tester);
        expect(controller.mode, AppMode.guest);
        expect(find.text('${shortMonthName(today)}.'), findsOneWidget);
        expect(controller.repository.db.mainJournal(), isNotNull);

        addHabit(controller.repository, 'Read');
        await tester.pump(const Duration(minutes: 2));
        await tester.pumpAndSettle();
        expect(find.text('Read'), findsWidgets);
        // Every Settings page a guest can open, and coming back to the app.
        for (final group in const [
          'Account',
          'Notifications',
          'Privacy & security',
          'Data & sync',
          'AI & MCP',
        ]) {
          await openSettings(tester, group);
          await tester.pageBack();
          await tester.pumpAndSettle();
        }
        await leaveAndReturn(tester);
        expect(controller.sync.lastSyncedAt, isNull);
        expect(server.requests, isEmpty);
        expect(
          find.text('You were signed out. Log in again to keep syncing.'),
          findsNothing,
        );
      },
    );

    testWidgets('a guest has full access and generous anti-abuse ceilings', (
      tester,
    ) async {
      final controller = await startAsGuest(tester);
      final repo = controller.repository;
      expect(repo.journals, hasLength(1));
      addHabit(repo, 'Habit 1');
      repo.addCategory('Routine 1');
      repo.addJournal('Second');
      repo.addJournalEntry(day: today, body: 'Entry 1');
      expect(repo.habits, hasLength(1));
      expect(repo.categories, hasLength(1));
      expect(repo.journals, hasLength(2));
      await tester.pump(const Duration(seconds: 1));
    });

    testWidgets('guest Settings: account, privacy, data and AI for a phone '
        'without an account', (tester) async {
      final controller = await startAsGuest(tester);
      addHabit(controller.repository, 'Read');
      await openTab(tester, 'Settings');
      expect(find.text('Guest on this phone'), findsOneWidget);
      expect(find.text('No account · this phone only'), findsOneWidget);
      expect(find.text('Backup file'), findsOneWidget);
      expect(find.text('Needs account'), findsOneWidget);

      // Log in | Create account, right in the top card.
      expect(find.byKey(const ValueKey('hp-guest-log-in')), findsOneWidget);
      expect(
        find.byKey(const ValueKey('hp-guest-create-account')),
        findsOneWidget,
      );

      await openSettings(tester, 'Account');
      expect(find.text('Guest on this phone'), findsOneWidget);
      expect(find.textContaining('kept on this phone only'), findsOneWidget);
      expect(
        find.textContaining('Log in to an account you already have'),
        findsOneWidget,
      );
      expect(find.text('Already have an account?'), findsNothing);
      expect(find.byKey(const ValueKey('hp-guest-log-in')), findsOneWidget);
      expect(find.text('Sign out'), findsNothing);
      expect(find.text('Delete account'), findsNothing);
      await tester.pageBack();
      await tester.pumpAndSettle();

      await tester.tap(find.text('Privacy & security'));
      await tester.pumpAndSettle();
      expect(find.text('Lock with fingerprint'), findsOneWidget);
      expect(
        find.text(
          'Signed-in devices, sign-in emails and recent activity belong to '
          'an account, so they are hidden while you use Habits Pen without '
          'one.',
        ),
        findsOneWidget,
      );
      expect(find.textContaining('Signed-in devices ·'), findsNothing);
      expect(find.text('Recent activity'.toUpperCase()), findsNothing);
      // The lock works as for an account.
      await tester.tap(findHpSwitch('Lock with fingerprint'));
      await tester.pumpAndSettle();
      expect(controller.lockEnabled, isTrue);
      await tester.pageBack();
      await tester.pumpAndSettle();

      await tester.tap(find.text('AI & MCP'));
      await tester.pumpAndSettle();
      expect(find.text('Needs an account.'), findsWidgets);
      await tester.pageBack();
      await tester.pumpAndSettle();

      await tester.tap(find.text('Data & sync'));
      await tester.pumpAndSettle();
      expect(find.text('Save a backup file'), findsOneWidget);
      expect(find.text('Restore from a backup file'), findsOneWidget);
      expect(
        find.text('Anyone with this file can read your habits and journal.'),
        findsOneWidget,
      );
      expect(find.text('Delete guest data'), findsWidgets);
      expect(find.text('Sync now'), findsNothing);
      // None of the guest Settings pages call the server.
      expect(server.requests, isEmpty);
    });

    testWidgets(
      'Create account signs up with the main journal and keeps the phone '
      'a guest until the new account logs in',
      (tester) async {
        final controller = await startAsGuest(tester);
        addHabit(controller.repository, 'Read');
        await openSettings(tester, 'Account');
        await tester.tap(tappable('hp-guest-create-account'));
        await tester.pumpAndSettle();
        expect(find.text('Create an account.'), findsOneWidget);
        expect(
          find.text('Free. Everything on this phone moves into it.'),
          findsOneWidget,
        );

        await typeField(tester, 'Email', 'new@example.com');
        await typeField(tester, 'Password', 'a long password');
        await tester.tap(find.widgetWithText(HpMainButton, 'Create account'));
        await tester.pumpAndSettle();
        expect(
          server.bodies['/api/auth/signup']!['main_journal_id'],
          controller.repository.db.mainJournal()!.id,
        );
        expect(find.text('Check your email.'), findsOneWidget);
        expect(controller.mode, AppMode.guest);
        expect(controller.pendingGuestEmail, 'new@example.com');
        expect(controller.repository.habits.single.name, 'Read');

        await tester.tap(find.widgetWithText(HpMainButton, 'Back to log in'));
        await tester.pumpAndSettle();
        expect(find.text('Log in to finish.'), findsOneWidget);
        expect(
          find.textContaining('Waiting for you to confirm'),
          findsOneWidget,
        );

        // Logging in to it moves the data: nothing is wiped.
        await typeField(tester, 'Password', 'right');
        await tester.tap(find.widgetWithText(HpMainButton, 'Log in'));
        final moving = find.text(WelcomeBackScreen.movingTitle);
        for (var i = 0; i < 20 && moving.evaluate().isEmpty; i++) {
          await tester.pump(const Duration(milliseconds: 50));
        }
        expect(controller.mode, AppMode.signedIn);
        expect(moving, findsOneWidget);
        expect(controller.repository.habits.single.name, 'Read');
        expect(controller.repository.db.meta(Repository.modeKey), isNull);
        // Past the guest's screens fading out, then past "Moving…".
        await tester.pump(const Duration(milliseconds: 400));
        await tester.pump(const Duration(seconds: 3));
        await tester.pumpAndSettle();
        expect(find.text('${shortMonthName(today)}.'), findsOneWidget);
        expect(controller.repository.habits.single.name, 'Read');
        // Signing in starts the once-a-minute sync; stop it before the end.
        controller.sync.stop();
      },
    );

    testWidgets(
      'signing up with an existing account: the exact sentence and a way '
      'to log in; offline or backing out keeps everything',
      (tester) async {
        final controller = await startAsGuest(tester);
        addHabit(controller.repository, 'Read');
        server.emailTaken = true;
        await openSettings(tester, 'Account');
        await tester.tap(tappable('hp-guest-create-account'));
        await tester.pumpAndSettle();
        await typeField(tester, 'Email', email);
        await typeField(tester, 'Password', 'a long password');
        await tester.tap(find.widgetWithText(HpMainButton, 'Create account'));
        await tester.pumpAndSettle();
        expect(
          find.text(
            'An account already exists on this email. Log in to it, or '
            'choose another.',
          ),
          findsOneWidget,
        );
        expect(controller.mode, AppMode.guest);
        expect(controller.pendingGuestEmail, isNull);
        expect(controller.repository.habits.single.name, 'Read');
        await tester.tap(find.widgetWithText(HpInlineAction, 'Log in'));
        await tester.pumpAndSettle();
        expect(find.text('Log in.'), findsOneWidget);
        expect(
          find.text('Your habits on this phone can come with you.'),
          findsOneWidget,
        );

        // Offline, or backing out: still a guest with everything.
        server.online = false;
        await tester.tap(find.text('Sign up').first);
        await tester.pumpAndSettle();
        await typeField(tester, 'Email', 'new@example.com');
        await typeField(tester, 'Password', 'a long password');
        await tester.tap(find.widgetWithText(HpMainButton, 'Create account'));
        await tester.pumpAndSettle();
        await tester.tap(find.bySemanticsLabel('Back'));
        await tester.pumpAndSettle();
        expect(controller.mode, AppMode.guest);
        expect(controller.repository.habits.single.name, 'Read');
      },
    );

    /// Opens Log in from guest Settings and logs in to [email]'s account
    /// (one this phone didn't create): the question about the phone's data.
    Future<AppController> logInAsGuest(WidgetTester tester) async {
      final controller = await startAsGuest(tester);
      addHabit(controller.repository, 'Read');
      await openTab(tester, 'Settings');
      await tester.tap(tappable('hp-guest-log-in'));
      await tester.pumpAndSettle();
      expect(find.text('Log in.'), findsOneWidget);
      await typeField(tester, 'Email', email);
      await typeField(tester, 'Password', 'right');
      await tester.tap(find.widgetWithText(HpMainButton, 'Log in'));
      await tester.pumpAndSettle();
      expect(find.text("Bring this phone's data?"), findsOneWidget);
      expect(
        find.text(
          'This phone has 1 habit. Add them to $email, or use only what is '
          'already in that account.',
        ),
        findsOneWidget,
      );
      expect(controller.mode, AppMode.guest);
      return controller;
    }

    Future<void> waitForSignIn(WidgetTester tester, AppController app) async {
      for (var i = 0; i < 40 && app.mode != AppMode.signedIn; i++) {
        await tester.pump(const Duration(milliseconds: 50));
      }
      expect(app.mode, AppMode.signedIn);
    }

    testWidgets(
      'Log in from guest Settings, then Add: the phone checks the account '
      'has room, and its data moves in',
      (tester) async {
        final controller = await logInAsGuest(tester);
        await tester.tap(tappable('hp-guest-choice-add'));
        await waitForSignIn(tester, controller);
        expect(
          server.requests,
          containsAll([
            'GET /api/habits',
            'GET /api/categories',
            'GET /api/journals',
            'GET /api/journal/prompts',
          ]),
        );
        expect(controller.repository.habits.single.name, 'Read');
        final moving = find.text(WelcomeBackScreen.movingTitle);
        for (var i = 0; i < 20 && moving.evaluate().isEmpty; i++) {
          await tester.pump(const Duration(milliseconds: 50));
        }
        expect(moving, findsOneWidget);
        await tester.pump(const Duration(milliseconds: 400));
        await tester.pump(const Duration(seconds: 3));
        await tester.pumpAndSettle();
        expect(find.text('${shortMonthName(today)}.'), findsOneWidget);
        expect(controller.repository.habits.single.name, 'Read');
        controller.sync.stop();
      },
    );

    testWidgets(
      "Add when the account is full: nothing moves, and the card says what "
      "doesn't fit",
      (tester) async {
        final controller = await logInAsGuest(tester);
        server.accountHabits = 1024;
        await tester.tap(tappable('hp-guest-choice-add'));
        await tester.pumpAndSettle();
        expect(
          find.text(
            'Your account has room for 0 more habits; this phone has 1. '
            'Nothing was moved.',
          ),
          findsOneWidget,
        );
        expect(controller.mode, AppMode.guest);
        expect(controller.api.token, isNull);
        expect(server.requests, isNot(contains('POST /api/sync')));

        // Cancel: the session just made ends; the phone is as it was.
        await tester.tap(tappable('hp-guest-choice-cancel'));
        await tester.pumpAndSettle();
        expect(server.requests.last, 'POST /api/auth/logout');
        expect(find.text("Bring this phone's data?"), findsNothing);
        expect(find.text('Log in.'), findsOneWidget);
        expect(controller.mode, AppMode.guest);
        expect(controller.repository.habits.single.name, 'Read');
      },
    );

    testWidgets(
      "Use only my account's data asks again, offers a backup file, then "
      "removes the phone's data",
      (tester) async {
        final controller = await logInAsGuest(tester);
        await tester.tap(tappable('hp-guest-choice-replace'));
        await tester.pumpAndSettle();
        expect(find.text("Remove this phone's data?"), findsOneWidget);
        expect(
          find.byKey(const ValueKey('hp-guest-choice-backup')),
          findsOneWidget,
        );
        // Back, then the same again.
        await tester.tap(tappable('hp-guest-choice-back'));
        await tester.pumpAndSettle();
        expect(find.text("Bring this phone's data?"), findsOneWidget);
        await tester.tap(tappable('hp-guest-choice-replace'));
        await tester.pumpAndSettle();

        await tester.tap(tappable('hp-guest-choice-replace-confirm'));
        await waitForSignIn(tester, controller);
        expect(controller.repository.habits, isEmpty);
        expect(controller.movingGuestData, isFalse);
        expect(server.requests, isNot(contains('GET /api/habits')));
        await tester.pump(const Duration(milliseconds: 400));
        await tester.pump(const Duration(seconds: 3));
        await tester.pumpAndSettle();
        expect(find.text("Bring this phone's data?"), findsNothing);
        controller.sync.stop();
      },
    );

    testWidgets('a guest with nothing on the phone simply logs in', (
      tester,
    ) async {
      final controller = await startAsGuest(tester);
      await openTab(tester, 'Settings');
      await tester.tap(tappable('hp-guest-log-in'));
      await tester.pumpAndSettle();
      await typeField(tester, 'Email', email);
      await typeField(tester, 'Password', 'right');
      await tester.tap(find.widgetWithText(HpMainButton, 'Log in'));
      await waitForSignIn(tester, controller);
      expect(find.text("Bring this phone's data?"), findsNothing);
      await tester.pump(const Duration(milliseconds: 400));
      await tester.pump(const Duration(seconds: 3));
      await tester.pumpAndSettle();
      controller.sync.stop();
    });

    testWidgets(
      'Delete guest data asks first, then goes back to the welcome screen',
      (tester) async {
        final controller = await startAsGuest(tester);
        addHabit(controller.repository, 'Read');
        await openSettings(tester, 'Data & sync');

        await tester.tap(tappable('hp-guest-delete'));
        await tester.pumpAndSettle();
        expect(find.text('Delete everything on this phone?'), findsOneWidget);
        expect(
          find.text('Save a backup file first if you may want it.'),
          findsOneWidget,
        );
        expect(
          find.byKey(const ValueKey('hp-guest-delete-backup')),
          findsOneWidget,
        );
        await tester.tap(find.byKey(const ValueKey('hp-guest-delete-cancel')));
        await tester.pumpAndSettle();
        expect(controller.mode, AppMode.guest);
        expect(controller.repository.habits, hasLength(1));

        await tester.tap(tappable('hp-guest-delete'));
        await tester.pumpAndSettle();
        await tester.tap(find.byKey(const ValueKey('hp-guest-delete-confirm')));
        await tester.pumpAndSettle();
        expect(controller.mode, AppMode.signedOut);
        expect(controller.repository.habits, isEmpty);
        expect(controller.showWelcome, isFalse);
        expect(find.byType(LoginScreen), findsOneWidget);
        expect(find.byType(WelcomeScreen), findsNothing);
        // Deleting guest data makes no account/sync call (LoginScreen only asks
        // public /api/auth/features once it opens).
        expect(
          server.requests.where((r) => r != 'GET /api/auth/features'),
          isEmpty,
        );
      },
    );

    testWidgets(
      'a backup saves, and a restore asks first; a refused file changes nothing',
      (tester) async {
        final controller = await startAsGuest(tester);
        addHabit(controller.repository, 'Mine');
        List<int>? picked;
        String? savedName;
        BackupFiles.testHandler = (method, arguments) async {
          if (method == 'save') {
            savedName = (arguments as Map)['name'] as String;
            return true;
          }
          return picked;
        };
        await openSettings(tester, 'Data & sync');

        await tester.tap(tappable('hp-backup-save'));
        await tester.pumpAndSettle();
        expect(savedName, 'habits-pen-backup-$today.json');
        expect(find.text('Backup file saved.'), findsOneWidget);
        await tester.pump(const Duration(seconds: 4));
        await tester.pumpAndSettle();

        // Corrupt: the words, no question, nothing changes.
        picked = utf8.encode('{"not": "a backup"}');
        await tester.tap(tappable('hp-backup-restore'));
        await tester.pumpAndSettle();
        expect(
          find.text("This file isn't a Habits Pen backup this app can read."),
          findsOneWidget,
        );
        expect(
          find.text('Replace everything on this phone with this backup?'),
          findsNothing,
        );

        // Over the ceilings: refused before the question.
        picked = backupWith([for (var i = 0; i < 513; i++) 'H$i']);
        await tester.tap(tappable('hp-backup-restore'));
        await tester.pumpAndSettle();
        expect(find.text(backupOverLimitMessage()), findsOneWidget);
        expect(
          find.text('Replace everything on this phone with this backup?'),
          findsNothing,
        );
        expect(controller.repository.habits.single.name, 'Mine');

        // A good file asks first; keeping changes nothing.
        picked = backupWith(['Theirs', 'Also theirs']);
        await tester.tap(tappable('hp-backup-restore'));
        await tester.pumpAndSettle();
        expect(
          find.text('Replace everything on this phone with this backup?'),
          findsOneWidget,
        );
        await tester.tap(
          find.byKey(const ValueKey('hp-backup-restore-cancel')),
        );
        await tester.pumpAndSettle();
        expect(controller.repository.habits.single.name, 'Mine');

        await tester.tap(tappable('hp-backup-restore'));
        await tester.pumpAndSettle();
        await tester.tap(
          find.byKey(const ValueKey('hp-backup-restore-confirm')),
        );
        await tester.pumpAndSettle();
        expect(controller.repository.habits.map((h) => h.name).toSet(), {
          'Theirs',
          'Also theirs',
        });
        expect(find.text('Backup restored.'), findsOneWidget);
        expect(server.requests, isEmpty);
      },
    );

    testWidgets(
      "a restore that fails says so, and that nothing changed; the picker's "
      'own problems get their own words',
      (tester) async {
        final controller = await startAsGuest(tester);
        addHabit(controller.repository, 'Mine');
        await openSettings(tester, 'Data & sync');

        // No picker on the phone, or a file the provider can't hand over:
        // not the file's fault.
        BackupFiles.testHandler = (method, _) async =>
            throw PlatformException(code: 'no_picker');
        await tester.tap(tappable('hp-backup-restore'));
        await tester.pumpAndSettle();
        expect(find.text(backupNoPickerMessage), findsOneWidget);
        BackupFiles.testHandler = (method, _) async =>
            throw PlatformException(code: 'read_failed');
        await tester.tap(tappable('hp-backup-restore'));
        await tester.pumpAndSettle();
        expect(find.text(backupReadFailedMessage), findsOneWidget);
        expect(find.text(backupUnreadableMessage), findsNothing);

        // The replace itself fails (here: the phone stopped being a
        // guest's while the question was open, so restoreBackup refuses).
        BackupFiles.testHandler = (method, _) async => backupWith(['Theirs']);
        await tester.tap(tappable('hp-backup-restore'));
        await tester.pumpAndSettle();
        controller.repository.db.setMeta(Repository.modeKey, null);
        await tester.tap(
          find.byKey(const ValueKey('hp-backup-restore-confirm')),
        );
        await tester.pumpAndSettle();
        expect(find.text(backupRestoreFailedMessage), findsOneWidget);
        expect(find.text('Backup restored.'), findsNothing);
        expect(controller.repository.habits.single.name, 'Mine');
      },
    );

    /// Every guest screen at the current text size: the welcome screen,
    /// Settings and each guest page, a refused backup's words, both
    /// questions, the log-in screen in both modes and the question about
    /// the phone's data after logging in.
    Future<void> walkThrough(
      WidgetTester tester,
      AppController controller,
      double factor,
    ) async {
      /// Scrolls the screen on top all the way down, laying out every part.
      Future<void> scrollDown() async {
        final vertical = find.byWidgetPredicate(
          (w) => w is Scrollable && w.axisDirection == AxisDirection.down,
        );
        if (vertical.evaluate().isEmpty) return;
        for (var i = 0; i < 6; i++) {
          await tester.drag(vertical.last, const Offset(0, -300));
          await tester.pumpAndSettle();
        }
      }

      Future<void> tapVisible(Finder finder) async {
        await tester.ensureVisible(finder);
        await tester.pumpAndSettle();
        await tester.tap(finder);
        await tester.pumpAndSettle();
      }

      await tester.pumpWidget(
        MediaQuery(
          data: MediaQueryData(
            size: const Size(360, 640),
            textScaler: TextScaler.linear(factor),
          ),
          child: HabitsApp(controller: controller),
        ),
      );
      await tester.pumpAndSettle();
      await scrollDown();
      await tapVisible(find.byKey(const ValueKey('hp-welcome-guest')));
      addHabit(controller.repository, 'A habit with a long name');

      await openTab(tester, 'Settings');
      await scrollDown();
      final shell = tester.element(find.byType(HomeShell));
      for (final group in const [
        SettingsGroup.account,
        SettingsGroup.privacy,
        SettingsGroup.ai,
        SettingsGroup.data,
      ]) {
        Navigator.of(shell).push(
          MaterialPageRoute<void>(
            builder: (_) => SettingsGroupScreen(group: group),
          ),
        );
        await tester.pumpAndSettle();
        await scrollDown();
        if (group != SettingsGroup.data) {
          Navigator.of(shell).pop();
          await tester.pumpAndSettle();
        }
      }

      // Data & sync with a refused file's words, then both questions.
      BackupFiles.testHandler = (method, _) async =>
          backupWith([for (var i = 0; i < 513; i++) 'H$i']);
      await tapVisible(tappable('hp-backup-restore'));
      expect(find.text(backupOverLimitMessage()), findsOneWidget);
      await scrollDown();
      BackupFiles.testHandler = (method, _) async => backupWith(['One']);
      await tapVisible(tappable('hp-backup-restore'));
      expect(
        find.text('Replace everything on this phone with this backup?'),
        findsOneWidget,
      );
      await tapVisible(find.byKey(const ValueKey('hp-backup-restore-cancel')));
      await tapVisible(tappable('hp-guest-delete'));
      expect(find.text('Delete everything on this phone?'), findsOneWidget);
      await tapVisible(find.byKey(const ValueKey('hp-guest-delete-cancel')));

      // Create account and Log in, then the question after logging in, in
      // both steps.
      await tapVisible(tappable('hp-guest-create-account'));
      expect(find.text('Create an account.'), findsOneWidget);
      await scrollDown();
      await tapVisible(find.text('Log in').first);
      expect(find.text('Log in.'), findsOneWidget);
      await scrollDown();
      await tester.enterText(find.byType(TextField).at(0), email);
      await tester.enterText(find.byType(TextField).last, 'right');
      await tapVisible(find.widgetWithText(HpMainButton, 'Log in'));
      expect(find.text("Bring this phone's data?"), findsOneWidget);
      await scrollDown();
      await tapVisible(tappable('hp-guest-choice-replace'));
      expect(find.text("Remove this phone's data?"), findsOneWidget);
      await scrollDown();
      await tapVisible(tappable('hp-guest-choice-back'));
      await tapVisible(tappable('hp-guest-choice-cancel'));
      expect(controller.mode, AppMode.guest);
    }

    for (final factor in const [1.5, 2.0]) {
      testWidgets(
        '360x640 at ${factor}x text: welcome, guest Settings, log-in, the '
        "phone's data question and backup screens fit",
        (tester) async {
          final controller = makeController(signedIn: false);
          addTearDown(controller.sync.stop);
          tester.view.physicalSize = const Size(360, 640);
          tester.view.devicePixelRatio = 1;
          addTearDown(tester.view.reset);
          final errors = <FlutterErrorDetails>[];
          final oldOnError = FlutterError.onError;
          FlutterError.onError = errors.add;
          try {
            await walkThrough(tester, controller, factor);
          } finally {
            FlutterError.onError = oldOnError;
          }
          expect(
            errors.map((e) => e.exceptionAsString()),
            isEmpty,
            reason: 'Overflow at ${factor}x',
          );
        },
      );
    }
  });

  group('fingerprint lock', () {
    // The app is in front when each test starts.
    setUp(
      () => TestWidgetsFlutterBinding.instance.handleAppLifecycleStateChanged(
        AppLifecycleState.resumed,
      ),
    );

    testWidgets(
      'turning it on asks for the fingerprint, and leaving the app locks it',
      (tester) async {
        final controller = makeController();
        await pumpApp(tester, controller);
        await openSettings(tester, 'Privacy & security');

        await tester.tap(findHpSwitch('Lock with fingerprint'));
        await tester.pumpAndSettle();
        expect(auth.prompts, 1);
        expect(controller.lockEnabled, isTrue);
        expect(find.text('Habits Pen is locked.'), findsNothing);

        // Coming back opens the prompt; closing it leaves the app locked.
        auth.outcomes.add(AuthOutcome.cancelled);
        await leaveAndReturn(tester);
        expect(auth.prompts, 2);
        expect(find.text('Habits Pen is locked.'), findsOneWidget);

        // Trying again opens the app where it was left.
        await tester.tap(find.byTooltip('Unlock'));
        await tester.pumpAndSettle();
        expect(auth.prompts, 3);
        expect(find.text('Habits Pen is locked.'), findsNothing);
        expect(find.text('Lock with fingerprint'), findsOneWidget);

        // Turning it off asks again.
        await tester.tap(findHpSwitch('Lock with fingerprint'));
        await tester.pumpAndSettle();
        expect(auth.prompts, 4);
        expect(controller.lockEnabled, isFalse);
        await leaveAndReturn(tester);
        expect(find.text('Habits Pen is locked.'), findsNothing);
        expect(auth.prompts, 4);
      },
    );

    testWidgets('a locked app asks for the fingerprint as soon as it opens', (
      tester,
    ) async {
      final controller = makeController(signedIn: false);
      final db = controller.repository.db;
      db.setMeta('server_url', 'https://habits.test');
      db.setMeta('user_email', email);
      db.setMeta('app_lock', 'on');
      FlutterSecureStorage.setMockInitialValues({'session_token': 'token-1'});
      auth.outcomes.add(AuthOutcome.lockedOut);
      await controller.start();
      expect(controller.locked, isTrue);
      expect(db.meta('server_url'), 'https://habits.test');

      await pumpApp(tester, controller);
      expect(auth.prompts, 1);
      expect(find.textContaining('Too many tries'), findsOneWidget);

      await tester.tap(find.byTooltip('Unlock'));
      await tester.pumpAndSettle();
      expect(controller.locked, isFalse);
      expect(find.byType(HpBottomBar), findsOneWidget);
      // Starting began the once-a-minute sync; stop it before the test ends.
      controller.sync.stop();
    });

    testWidgets('it cannot be turned on without a screen lock on the phone', (
      tester,
    ) async {
      final controller = makeController();
      auth.isAvailable = false;
      await pumpApp(tester, controller);
      await openSettings(tester, 'Privacy & security');
      await tester.tap(findHpSwitch('Lock with fingerprint'));
      await tester.pumpAndSettle();
      expect(controller.lockEnabled, isFalse);
      expect(auth.prompts, 0);
      expect(find.textContaining('Set up a screen lock'), findsOneWidget);
    });

    testWidgets(
      'system Back while locked never pops child routes underneath LockScreen',
      (tester) async {
        final controller = makeController();
        controller.repository.db.setMeta('app_lock', 'on');
        await pumpApp(tester, controller);
        await openSettings(tester, 'Privacy & security');
        expect(find.text('Lock with fingerprint'), findsOneWidget);

        // Lock the app by backgrounding and returning with a cancelled prompt.
        auth.outcomes.add(AuthOutcome.cancelled);
        await leaveAndReturn(tester);
        expect(controller.locked, isTrue);
        expect(find.text('Habits Pen is locked.'), findsOneWidget);

        // Dispatch Android system Back while locked: must be intercepted.
        await tester.binding.handlePopRoute();
        await tester.pumpAndSettle();
        expect(controller.locked, isTrue);
        expect(find.text('Habits Pen is locked.'), findsOneWidget);

        // Unlock: the child route (Privacy & security) must still be on top.
        await tester.tap(find.byTooltip('Unlock'));
        await tester.pumpAndSettle();
        expect(controller.locked, isFalse);
        expect(find.text('Lock with fingerprint'), findsOneWidget);
      },
    );

    testWidgets(
      'backgrounding while turning off biometric lock still locks on hide/resume',
      (tester) async {
        final gate = Completer<AuthOutcome>();
        final pendingAuth = _CompleterAuthenticator(gate);
        server = FakeServer();
        final controller = AppController(
          repository: Repository(LocalDb.inMemory()),
          api: ApiClient(client: server.client)
            ..baseUrl = 'https://habits.test',
          reminders: Reminders(),
          authenticator: pendingAuth,
        );
        controller.repository.db.setMeta('server_url', 'https://habits.test');
        controller.repository.db.setMeta('user_email', email);
        controller.repository.db.setMeta('user_name', 'Me');
        controller.repository.db.setMeta('app_lock', 'on');
        controller.api.token = 'token-1';
        controller.signedIn = true;
        controller.repository.onLocalChange = null;

        await pumpApp(tester, controller);
        await openSettings(tester, 'Privacy & security');

        // Start turning OFF the lock: prompt is now pending on `gate`.
        await tester.tap(findHpSwitch('Lock with fingerprint'));
        await tester.pump();
        expect(controller.authenticating, isTrue);
        expect(controller.disablingLock, isTrue);

        // User switches apps while the biometric turn-off prompt is up.
        for (final state in const [
          AppLifecycleState.inactive,
          AppLifecycleState.hidden,
          AppLifecycleState.paused,
        ]) {
          tester.binding.handleAppLifecycleStateChanged(state);
        }
        await tester.pump();
        expect(controller.locked, isTrue);

        // Android cancels the turn-off prompt when backgrounded.
        gate.complete(AuthOutcome.cancelled);
        await tester.pump();

        // User returns to the app: it resumes locked and prompts for unlock.
        for (final state in const [
          AppLifecycleState.hidden,
          AppLifecycleState.inactive,
          AppLifecycleState.resumed,
        ]) {
          tester.binding.handleAppLifecycleStateChanged(state);
        }
        await tester.pumpAndSettle();

        // Returning to the app leaves it locked (lock still enabled).
        expect(controller.lockEnabled, isTrue);
        expect(controller.locked, isTrue);
        expect(find.text('Habits Pen is locked.'), findsOneWidget);
      },
    );
  });

  testWidgets(
    'a session ended by the server returns to the login screen with data kept',
    (tester) async {
      final controller = makeController();
      final repo = controller.repository;
      repo.addHabit(
        name: 'Read',
        kind: HabitKind.check,
        weight: 2,
        weekdays: 127,
        startDate: today,
      );
      // This server rejects the device's session.
      controller.api.token = 'revoked';
      final rejecting =
          ApiClient(
              client: MockClient(
                (_) async => http.Response('{"detail":"Not signed in"}', 401),
              ),
            )
            ..baseUrl = 'https://habits.test'
            ..token = 'revoked';
      final ended = AppController(
        repository: repo,
        api: rejecting,
        reminders: Reminders(),
      )..signedIn = true;
      repo.onLocalChange = null;
      await pumpApp(tester, ended);
      expect(find.byType(HpBottomBar), findsOneWidget);

      await ended.sync.sync();
      await tester.pumpAndSettle();

      expect(
        find.text('You were signed out. Log in again to keep syncing.'),
        findsOneWidget,
      );
      expect(repo.habits, hasLength(1)); // nothing unsynced is thrown away
      expect(repo.pendingChanges, 1);
    },
  );

  group('reminders lifecycle, deep-linking & privacy', () {
    testWidgets(
      'logging entries 5 times triggers 0 extra exact-alarm checks or schedules',
      (tester) async {
        final platform = _AppFakeReminderPlatform();
        final reminders = Reminders(
          platform: platform,
          now: () => DateTime.utc(2026, 3, 2, 5, 0),
        );
        await reminders.init();
        server = FakeServer();
        final controller = AppController(
          repository: Repository(LocalDb.inMemory()),
          api: ApiClient(client: server.client)
            ..baseUrl = 'https://habits.test',
          reminders: reminders,
          authenticator: FakeAuthenticator(),
        );
        controller.repository.db.setMeta('server_url', 'https://habits.test');
        controller.repository.db.setMeta('user_email', email);
        controller.repository.db.setMeta('user_name', 'Me');
        controller.api.token = 'token-1';
        controller.signedIn = true;
        controller.repository.onLocalChange = null;

        final h = controller.repository.addHabit(
          name: 'Morning run',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: today,
          reminderTime: '07:00',
        );
        await reminders.update(
          controller.repository.habits,
          controller.repository.categories,
        );
        expect(platform.pendingById, hasLength(7));

        final checksBefore = platform.exactCheckCalls;
        final schedulesBefore = platform.scheduleCalls;

        // Tick / log 5 times: reminder-relevant fields never changed.
        for (var i = 0; i < 5; i++) {
          controller.repository.logEntry(h, today, i.isEven ? 100 : 0);
        }
        await tester.pumpAndSettle();

        expect(platform.exactCheckCalls, checksBefore);
        expect(platform.scheduleCalls, schedulesBefore);
      },
    );

    testWidgets(
      'notification tap navigates from Settings to Today on todayString()',
      (tester) async {
        final realClock = clock;
        clock = () => DateTime(2026, 11, 18, 12);
        addTearDown(() => clock = realClock);
        final fixedToday = todayString();

        final platform = _AppFakeReminderPlatform();
        final reminders = Reminders(
          platform: platform,
          now: () => DateTime.utc(2026, 11, 18, 6, 0),
        );
        await reminders.init();
        server = FakeServer();
        final controller = AppController(
          repository: Repository(LocalDb.inMemory()),
          api: ApiClient(client: server.client)
            ..baseUrl = 'https://habits.test',
          reminders: reminders,
          authenticator: FakeAuthenticator(),
        );
        controller.repository.db.setMeta('server_url', 'https://habits.test');
        controller.repository.db.setMeta('user_email', email);
        controller.repository.db.setMeta('user_name', 'Me');
        controller.api.token = 'token-1';
        controller.signedIn = true;
        controller.repository.onLocalChange = null;

        final cat = controller.repository.addCategory(
          'Morning',
          startTime: '07:00',
        );
        controller.repository.addHabit(
          name: 'Drink water',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: fixedToday,
          categoryIds: [cat.id],
        );

        await pumpApp(tester, controller);
        await openTab(tester, 'Settings');
        expect(find.text('Settings.'), findsOneWidget);

        // Simulate tapping the routine notification.
        platform.onNotificationTap?.call('routine:${cat.id}');
        await tester.pumpAndSettle();

        // Back on Today tab on today's date (Nov 18, 2026).
        expect(find.text('Settings.'), findsNothing);
        expect(find.text('Drink water'), findsOneWidget);
      },
    );

    testWidgets(
      'plain 401 remote sign-out clears reminders so pending alarms == 0',
      (tester) async {
        final platform = _AppFakeReminderPlatform();
        final reminders = Reminders(
          platform: platform,
          now: () => DateTime.utc(2026, 3, 2, 5, 0),
        );
        await reminders.init();
        server = FakeServer();
        final controller = AppController(
          repository: Repository(LocalDb.inMemory()),
          api: ApiClient(client: server.client)
            ..baseUrl = 'https://habits.test',
          reminders: reminders,
          authenticator: FakeAuthenticator(),
        );
        controller.repository.db.setMeta('server_url', 'https://habits.test');
        controller.repository.db.setMeta('user_email', email);
        controller.repository.db.setMeta('user_name', 'Me');
        controller.api.token = 'token-1';
        controller.signedIn = true;
        controller.repository.onLocalChange = null;

        controller.repository.addHabit(
          name: 'Private habit',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: today,
          reminderTime: '08:00',
        );
        await reminders.update(
          controller.repository.habits,
          controller.repository.categories,
        );
        expect(platform.pendingById, hasLength(7));

        await pumpApp(tester, controller);
        server.revoked = true;
        await controller.sync.sync();
        await tester.pumpAndSettle();

        expect(controller.signedIn, isFalse);
        expect(platform.cancelAllCalls, 1);
        expect(platform.pendingById, isEmpty);
      },
    );

    testWidgets(
      'cold start with lockEnabled=true never calls requestNotificationsPermission while locked',
      (tester) async {
        final platform = _AppFakeReminderPlatform()
          ..notificationsAllowed = false;
        final reminders = Reminders(
          platform: platform,
          now: () => DateTime.utc(2026, 3, 2, 5, 0),
        );
        await reminders.init();
        server = FakeServer();
        auth = FakeAuthenticator()..outcomes.add(AuthOutcome.cancelled);
        final controller = AppController(
          repository: Repository(LocalDb.inMemory()),
          api: ApiClient(client: server.client)
            ..baseUrl = 'https://habits.test',
          reminders: reminders,
          authenticator: auth,
        );
        final db = controller.repository.db;
        db.setMeta('server_url', 'https://habits.test');
        db.setMeta('user_email', email);
        db.setMeta('app_lock', 'on');
        controller.repository.addHabit(
          name: 'Read',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: today,
          reminderTime: '08:00',
        );
        FlutterSecureStorage.setMockInitialValues({'session_token': 'token-1'});

        await controller.start();
        await pumpApp(tester, controller);
        expect(controller.locked, isTrue);
        expect(find.text('Habits Pen is locked.'), findsOneWidget);
        expect(platform.permissionRequests, 0);

        controller.sync.stop();
      },
    );
  });

  group('HomeShell state preservation & Back-to-Today (Prompt 09)', () {
    testWidgets(
      'preserves Habits sub-tab state across tab switches and routes Android Back to Today before exiting',
      (tester) async {
        final controller = makeController();
        controller.repository.addHabit(
          name: 'Read',
          kind: HabitKind.check,
          weight: 2,
          weekdays: 127,
          startDate: today,
        );
        await pumpApp(tester, controller);

        // Today -> Habits -> switch Habits sub-tab to Routines
        await openTab(tester, 'Habits');
        await tester.tap(find.text('Routines'));
        await tester.pumpAndSettle();
        expect(find.text('New routine'), findsOneWidget);

        // Switch away to Stats, then back to Habits: Routines sub-tab stays active!
        await openTab(tester, 'Stats');
        await openTab(tester, 'Habits');
        expect(find.text('New routine'), findsOneWidget);

        // Switch to Stats and trigger Android system Back -> returns to Today instead of popping root
        await openTab(tester, 'Stats');
        expect(find.text('Stats.'), findsOneWidget);
        await tester.binding.handlePopRoute();
        await tester.pumpAndSettle();
        expect(find.byType(TodayWeekHeader), findsOneWidget);
      },
    );
  });
}

class _AppFakeReminderPlatform implements ReminderPlatform {
  final pendingById = <int, PendingReminder>{};
  final existingChannels = <String>{};
  int exactCheckCalls = 0;
  int scheduleCalls = 0;
  int cancelAllCalls = 0;
  int permissionRequests = 0;
  bool notificationsAllowed = true;
  bool exactAllowed = true;
  void Function(String? payload)? onNotificationTap;

  @override
  Future<bool> init({void Function(String? payload)? onNotificationTap}) async {
    this.onNotificationTap = onNotificationTap;
    return true;
  }

  @override
  Future<String> localTimezoneName() async => 'UTC';

  @override
  Future<String?> launchNotificationPayload() async => null;

  @override
  Future<bool> areNotificationsEnabled() async => notificationsAllowed;

  @override
  Future<bool> canScheduleExactNotifications() async {
    exactCheckCalls++;
    return exactAllowed;
  }

  @override
  Future<bool> requestNotificationsPermission() async {
    permissionRequests++;
    return notificationsAllowed;
  }

  @override
  Future<void> openAppNotificationSettings() async {}

  @override
  Future<void> requestExactAlarmsPermission() async {}

  @override
  Future<void> ensureChannel(ReminderChannelSpec channel) async {
    existingChannels.add(channel.id);
  }

  @override
  Future<List<String>> existingChannelIds() async => existingChannels.toList();

  @override
  Future<void> deleteChannel(String channelId) async {
    existingChannels.remove(channelId);
  }

  @override
  Future<List<PendingReminder>> pendingNotificationRequests() async =>
      pendingById.values.toList();

  @override
  Future<void> cancel(int id) async {
    pendingById.remove(id);
  }

  @override
  Future<void> cancelAll() async {
    cancelAllCalls++;
    pendingById.clear();
  }

  @override
  Future<void> scheduleWeekly(
    PlannedReminder item, {
    required bool exact,
    required tz.TZDateTime scheduledDate,
  }) async {
    scheduleCalls++;
    pendingById[item.id] = PendingReminder(
      id: item.id,
      title: item.title,
      body: item.body,
      payload: item.payload,
    );
  }
}
