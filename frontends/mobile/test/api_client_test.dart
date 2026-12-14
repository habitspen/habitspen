import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:habits/data/api_client.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';

/// Release builds (Google Play) only talk to servers over https; debug builds
/// may also use plain http, to reach a server on the PC. Tests run as debug
/// builds, so each case sets [ApiClient.allowPlainHttp] the way it needs.
void main() {
  final debugDefault = ApiClient.allowPlainHttp;
  tearDown(() => ApiClient.allowPlainHttp = debugDefault);

  late List<Uri> sent;
  ApiClient client(String server) {
    sent = [];
    return ApiClient(
      client: MockClient((request) async {
        sent.add(request.url);
        return http.Response(
          jsonEncode({'signup': true, 'email': true}),
          200,
          headers: {'content-type': 'application/json'},
        );
      }),
    )..baseUrl = server;
  }

  test('tests run as a debug build, which may use plain http', () {
    expect(debugDefault, isTrue);
  });

  test(
    'a release build refuses a plain http server and sends nothing',
    () async {
      ApiClient.allowPlainHttp = false;
      final api = client('http://192.168.1.20:8000');
      await expectLater(
        api.features(),
        throwsA(
          isA<ApiException>()
              .having((e) => e.message, 'message', ApiClient.httpsOnly)
              .having((e) => e.status, 'status', 0),
        ),
      );
      expect(sent, isEmpty);
    },
  );

  test('the scheme is checked however it is written', () async {
    ApiClient.allowPlainHttp = false;
    final api = client('HTTP://habits.example.com');
    await expectLater(api.features(), throwsA(isA<ApiException>()));
    expect(sent, isEmpty);
  });

  test('a release build talks to an https server as before', () async {
    ApiClient.allowPlainHttp = false;
    final api = client('https://habits.example.com');
    final features = await api.features();
    expect(features.signup, isTrue);
    expect(
      sent.single.toString(),
      'https://habits.example.com/api/auth/features',
    );
  });

  test('a debug build may use a plain http server on the PC', () async {
    ApiClient.allowPlainHttp = true;
    final api = client('http://10.0.2.2:8000');
    await api.features();
    expect(sent.single.toString(), 'http://10.0.2.2:8000/api/auth/features');
  });

  test('404 and malformed login replies say Habits Pen server', () async {
    ApiClient.allowPlainHttp = false;
    final api404 = ApiClient(
      client: MockClient((_) async => http.Response('not found', 404)),
    )..baseUrl = 'https://habits.example.com';
    await expectLater(
      api404.features(),
      throwsA(
        isA<ApiException>().having(
          (e) => e.message,
          'message',
          "This address doesn't look like a Habits Pen server.",
        ),
      ),
    );

    final apiBadLogin = ApiClient(
      client: MockClient((_) async => http.Response('{"ok":true}', 200)),
    )..baseUrl = 'https://habits.example.com';
    await expectLater(
      apiBadLogin.login('a@b.com', 'pw', 'Pixel'),
      throwsA(
        isA<ApiException>().having(
          (e) => e.message,
          'message',
          "This address doesn't look like a Habits Pen server.",
        ),
      ),
    );
  });
}
