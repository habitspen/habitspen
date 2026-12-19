import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:isolate';
import 'dart:typed_data';

import 'package:flutter/foundation.dart' show kDebugMode;
import 'package:http/http.dart' as http;

import '../core/models.dart';
import '../core/version.dart';

/// A failed request. [status] is the HTTP status, or 0 when the server could
/// not be reached at all.
class ApiException implements Exception {
  const ApiException(this.status, this.message, {this.retryAfter, this.code});

  final int status;
  final String message;

  /// Set on refusals the app reacts to, not only shows (backend/app/errors.py),
  /// e.g. "email_unverified", "account_deleted", "weak_password".
  final String? code;

  /// How long the server asked to wait (Retry-After), if it said.
  final Duration? retryAfter;

  bool get offline => status == 0;
  bool get unauthorized => status == 401;

  /// The server's rate limits refused the request: wait [retryAfter].
  bool get rateLimited => status == 429;

  /// The server no longer serves this version of the app ("Update required").
  bool get outdated => status == 426;

  /// The account was deleted: the phone removes its copy of the data.
  bool get accountDeleted => code == 'account_deleted';

  /// The right password, but the address isn't confirmed yet.
  bool get emailUnverified => code == 'email_unverified';

  /// Sign-up with an email address that already has a confirmed account.
  bool get emailTaken => code == 'email_taken';

  @override
  String toString() => message;
}

/// A signed-in device as listed by the server.
class DeviceSession {
  const DeviceSession({
    required this.id,
    required this.deviceName,
    required this.platform,
    required this.lastUsedAt,
    required this.current,
  });

  final String id;
  final String deviceName;
  final String platform;
  final DateTime lastUsedAt;
  final bool current;

  static DeviceSession fromJson(Map<String, dynamic> json) => DeviceSession(
    id: json['id'] as String,
    deviceName: json['device_name'] as String,
    platform: json['platform'] as String,
    lastUsedAt: DateTime.fromMillisecondsSinceEpoch(
      json['last_used_at'] as int,
    ),
    current: json['current'] as bool,
  );
}

/// One event of the account's Recent activity (backend/app/activity.py).
/// [title] is the server's words for it, the same as the web app shows.
class ActivityItem {
  const ActivityItem({
    required this.id,
    required this.at,
    required this.kind,
    required this.title,
    required this.device,
    required this.ip,
    required this.current,
  });

  final int id;
  final DateTime at;
  final String kind;
  final String title;
  final String device;
  final String ip;

  /// Done by this phone.
  final bool current;

  static ActivityItem fromJson(Map<String, dynamic> json) => ActivityItem(
    id: json['id'] as int,
    at: DateTime.fromMillisecondsSinceEpoch(json['at'] as int),
    kind: json['kind'] as String? ?? '',
    title: json['title'] as String? ?? 'Account activity',
    device: json['device'] as String? ?? '',
    ip: json['ip'] as String? ?? '',
    current: json['current'] as bool? ?? false,
  );
}

/// Per-connection AI/MCP permissions (backend/app/schemas.py McpPermissionsOut).
class McpPermissions {
  const McpPermissions({
    this.canLogHabits = true,
    this.canWriteHabits = true,
    this.canReadJournal = false,
    this.canWriteJournal = false,
    this.canArchiveHabits = false,
  });

  final bool canLogHabits;
  final bool canWriteHabits;
  final bool canReadJournal;
  final bool canWriteJournal;
  final bool canArchiveHabits;

  McpPermissions copyWith({
    bool? canLogHabits,
    bool? canWriteHabits,
    bool? canReadJournal,
    bool? canWriteJournal,
    bool? canArchiveHabits,
  }) => McpPermissions(
    canLogHabits: canLogHabits ?? this.canLogHabits,
    canWriteHabits: canWriteHabits ?? this.canWriteHabits,
    canReadJournal: canReadJournal ?? this.canReadJournal,
    canWriteJournal: canWriteJournal ?? this.canWriteJournal,
    canArchiveHabits: canArchiveHabits ?? this.canArchiveHabits,
  );

  Map<String, dynamic> toJson() => {
    'can_log_habits': canLogHabits,
    'can_write_habits': canWriteHabits,
    'can_read_journal': canReadJournal,
    'can_write_journal': canWriteJournal,
    'can_archive_habits': canArchiveHabits,
  };

  static McpPermissions fromJson(Map<String, dynamic> json) => McpPermissions(
    canLogHabits: json['can_log_habits'] as bool? ?? true,
    canWriteHabits: json['can_write_habits'] as bool? ?? true,
    canReadJournal: json['can_read_journal'] as bool? ?? false,
    canWriteJournal: json['can_write_journal'] as bool? ?? false,
    canArchiveHabits: json['can_archive_habits'] as bool? ?? false,
  );
}

/// An active OAuth app or Personal Access Key connected to /mcp.
class McpConnection {
  const McpConnection({
    required this.id,
    required this.kind,
    required this.name,
    required this.tokenPrefix,
    required this.permissions,
    required this.createdAt,
    this.clientId,
    this.lastUsedAt,
    this.lastIp = '',
    this.expiresAt,
  });

  final String id;
  final String kind; // 'oauth' | 'key'
  final String name;
  final String? clientId;
  final String tokenPrefix;
  final McpPermissions permissions;
  final DateTime createdAt;
  final DateTime? lastUsedAt;
  final String lastIp;
  final DateTime? expiresAt;

  McpConnection copyWith({String? name, McpPermissions? permissions}) =>
      McpConnection(
        id: id,
        kind: kind,
        name: name ?? this.name,
        clientId: clientId,
        tokenPrefix: tokenPrefix,
        permissions: permissions ?? this.permissions,
        createdAt: createdAt,
        lastUsedAt: lastUsedAt,
        lastIp: lastIp,
        expiresAt: expiresAt,
      );

  static McpConnection fromJson(Map<String, dynamic> json) => McpConnection(
    id: json['id'] as String,
    kind: json['kind'] as String? ?? 'key',
    name: json['name'] as String? ?? '',
    clientId: json['client_id'] as String?,
    tokenPrefix: json['token_prefix'] as String? ?? '',
    permissions: McpPermissions.fromJson(
      (json['permissions'] as Map?)?.cast<String, dynamic>() ?? const {},
    ),
    createdAt: DateTime.fromMillisecondsSinceEpoch(json['created_at'] as int),
    lastUsedAt: json['last_used_at'] is int
        ? DateTime.fromMillisecondsSinceEpoch(json['last_used_at'] as int)
        : null,
    lastIp: json['last_ip'] as String? ?? '',
    expiresAt: json['expires_at'] is int
        ? DateTime.fromMillisecondsSinceEpoch(json['expires_at'] as int)
        : null,
  );
}

class McpConnectionsResult {
  const McpConnectionsResult({
    required this.serverUrl,
    required this.maxConnections,
    required this.connections,
  });

  final String serverUrl;
  final int maxConnections;
  final List<McpConnection> connections;
}

class McpKeyCreateResult {
  const McpKeyCreateResult({required this.connection, required this.secret});

  final McpConnection connection;
  final String secret;
}

/// One page of the account's journal entries (`GET /api/journal`).
class JournalEntriesPage {
  const JournalEntriesPage({
    required this.items,
    required this.total,
    required this.hasMore,
  });

  final List<JournalEntry> items;

  /// How many entries match, on every page together.
  final int total;
  final bool hasMore;
}

/// Talks to the Habits Pen server.
class ApiClient {
  ApiClient({http.Client? client}) : _http = client ?? http.Client();

  final http.Client _http;

  /// E.g. "https://habits.example.com", without a trailing slash.
  String baseUrl = '';

  /// The session token for this device, or null when signed out.
  String? token;

  /// Whether a plain http server may be used. Only debug builds (flutter run)
  /// may, to reach a server on this PC or the local network. Release builds,
  /// the ones on Google Play, only talk to servers over https, as their
  /// manifest says (android/app/src/debug/AndroidManifest.xml allows plain
  /// http in debug builds alone). Tests set it.
  static bool allowPlainHttp = kDebugMode;

  /// What a release build says about a plain http server address.
  static const httpsOnly = 'Use a server address that starts with https://.';

  /// Tidies what the user typed into the server field.
  static String normalizeUrl(String input) {
    var url = input.trim();
    while (url.endsWith('/')) {
      url = url.substring(0, url.length - 1);
    }
    if (url.endsWith('/api')) url = url.substring(0, url.length - 4);
    if (url.isNotEmpty && !url.contains('://')) url = 'https://$url';
    return url;
  }

  Future<dynamic> _send(
    String method,
    String path, {
    Object? body,
    Duration timeout = const Duration(seconds: 20),
  }) async {
    http.Response response;
    try {
      final uri = Uri.parse('$baseUrl/api$path');
      // Checked here, before anything is sent, so it also covers an address
      // saved by an earlier build.
      if (uri.scheme == 'http' && !allowPlainHttp) {
        throw const ApiException(0, httpsOnly);
      }
      final request = http.Request(method, uri);
      request.headers['Accept'] = 'application/json';
      // Lets the server tell an app that is too old to update.
      request.headers['X-Habits-Client'] = clientName;
      final token = this.token;
      if (token != null) request.headers['Authorization'] = 'Bearer $token';
      if (body != null) {
        request.headers['Content-Type'] = 'application/json';
        request.body = jsonEncode(body);
      }
      response = await http.Response.fromStream(
        await _http.send(request).timeout(timeout),
      );
    } on TimeoutException {
      throw const ApiException(0, 'The server took too long to answer.');
    } on SocketException {
      throw const ApiException(
        0,
        "Can't reach the server. Check your connection.",
      );
    } on http.ClientException {
      throw const ApiException(
        0,
        "Can't reach the server. Check your connection.",
      );
    } on HandshakeException {
      throw const ApiException(
        0,
        "Couldn't make a secure connection to the server.",
      );
    } on FormatException {
      throw const ApiException(0, "That server address doesn't look right.");
    } on ArgumentError {
      throw const ApiException(0, "That server address doesn't look right.");
    }

    if (response.statusCode == 204) return null;
    dynamic decoded;
    try {
      decoded = await decodeJsonBody(response.bodyBytes);
    } on FormatException {
      decoded = null; // not JSON: e.g. a proxy's error page
    }
    if (response.statusCode >= 400) {
      final seconds = int.tryParse(response.headers['retry-after'] ?? '');
      final code = decoded is Map ? decoded['code'] : null;
      throw ApiException(
        response.statusCode,
        _describe(decoded, response.statusCode),
        retryAfter: seconds == null ? null : Duration(seconds: seconds),
        code: code is String ? code : null,
      );
    }
    return decoded;
  }

  static String _describe(dynamic body, int status) {
    final detail = body is Map ? body['detail'] : null;
    if (detail is String) return detail;
    if (detail is List && detail.isNotEmpty) {
      // Validation errors: [{loc: [...], msg: "..."}]
      return detail.map((d) => d is Map ? '${d['msg']}' : '$d').join('; ');
    }
    if (status >= 500) return 'The server had a problem. Try again.';
    // The server's limits and nginx's say more in "detail"; these words are
    // only for an answer without it.
    if (status == 429) return 'Too many requests. Wait a moment and try again.';
    if (status == 413) return 'That request is too large.';
    if (status == 404) {
      return "This address doesn't look like a Habits Pen server.";
    }
    return 'Something went wrong ($status).';
  }

  /// Signs in and returns `{user: {...}, session_id, token}`. [deviceId] is
  /// this phone's own id (the same at every sign-in), so the server can tell
  /// a new device from a known one and email the owner about new ones.
  Future<Map<String, dynamic>> login(
    String email,
    String password,
    String deviceName, {
    String deviceId = '',
  }) async {
    final result = await _send(
      'POST',
      '/auth/login',
      body: {
        'email': email,
        'password': password,
        'device_name': deviceName,
        'platform': 'android',
        if (deviceId.isNotEmpty) 'device_id': deviceId,
      },
    );
    if (result is! Map<String, dynamic> || result['token'] is! String) {
      throw const ApiException(
        0,
        "This address doesn't look like a Habits Pen server.",
      );
    }
    return result;
  }

  Future<void> logout() =>
      _send('POST', '/auth/logout', timeout: const Duration(seconds: 4));

  // ---------------------------------------------------------------- accounts
  // backend/app/routers/account.py. The replies that only say what happens
  // next ("Check your email...") come back as that sentence.

  static String _detail(dynamic reply) =>
      reply is Map && reply['detail'] is String
      ? reply['detail'] as String
      : 'Done.';

  /// Whether sign-up and the emailed links work on this server.
  Future<({bool signup, bool email})> features() async {
    final reply = await _send('GET', '/auth/features');
    if (reply is! Map) return (signup: false, email: false);
    return (signup: reply['signup'] == true, email: reply['email'] == true);
  }

  /// Creates an account. A guest phone sends [mainJournalId], its own main
  /// journal's id, so the new account's main journal is that same journal
  /// (DECISIONS.md T8; the server ignores an id that is already taken).
  Future<String> signUp(
    String email,
    String password,
    String name, {
    String? mainJournalId,
  }) async => _detail(
    await _send(
      'POST',
      '/auth/signup',
      body: {
        'email': email,
        'password': password,
        'display_name': name,
        'main_journal_id': ?mainJournalId,
      },
    ),
  );

  Future<String> resendVerification(String email) async => _detail(
    await _send('POST', '/auth/verify/resend', body: {'email': email}),
  );

  /// Emails a 6-digit code to choose a new password (from 1.7.0; the server
  /// sent a link before).
  Future<String> forgotPassword(String email) async => _detail(
    await _send('POST', '/auth/password/forgot', body: {'email': email}),
  );

  /// The emailed code, swapped for the secret [resetPassword] takes. A wrong
  /// code is 400 `code_wrong` (its message says how many tries are left), a
  /// code tried too often 410 `code_gone`.
  Future<String> checkResetCode(String email, String code) async {
    final reply = await _send(
      'POST',
      '/auth/password/code',
      body: {'email': email, 'code': code},
    );
    return (reply as Map<String, dynamic>)['token'] as String;
  }

  /// Sets the new password with the secret from [checkResetCode]. Every
  /// device is signed out (this one isn't signed in yet).
  Future<void> resetPassword(String token, String newPassword) async {
    await _send(
      'POST',
      '/auth/password/reset',
      body: {'token': token, 'new_password': newPassword},
    );
  }

  /// Whether a sign-in from a new device emails the account (Settings).
  Future<Map<String, dynamic>> setSignInEmails(bool on) async =>
      await _send('PATCH', '/auth/me', body: {'sign_in_emails': on})
          as Map<String, dynamic>;

  /// Updates the account's display name on the server (Settings › Account).
  Future<Map<String, dynamic>> updateProfile(String displayName) async =>
      await _send('PATCH', '/auth/me', body: {'display_name': displayName})
          as Map<String, dynamic>;

  /// The account as the server has it now: `{id, email, display_name}`.
  Future<Map<String, dynamic>> me() async =>
      await _send('GET', '/auth/me') as Map<String, dynamic>;

  Future<void> changePassword(String current, String next) => _send(
    'POST',
    '/auth/password',
    body: {'current_password': current, 'new_password': next},
  );

  Future<String> changeEmail(String newEmail, String password) async => _detail(
    await _send(
      'POST',
      '/auth/email',
      body: {'new_email': newEmail, 'password': password},
    ),
  );

  Future<void> deleteAccount(String password) =>
      _send('POST', '/auth/delete', body: {'password': password});

  /// Uploads local changes and returns the server's reply:
  /// `{cursor, more, database, changes, rejected}` (backend/app/routers/sync.py).
  /// Large first-sync batches (up to 500 uploaded / 1,000 downloaded rows) get
  /// a 60 s timeout (matching nginx) so slow networks or busy servers don't
  /// time out prematurely at the 20 s default.
  Future<Map<String, dynamic>> sync(
    int cursor,
    Map<String, dynamic> changes, {
    String? today,
  }) async {
    final result = await _send(
      'POST',
      '/sync',
      body: {
        'cursor': cursor,
        'changes': changes,
        if (today != null && today.isNotEmpty) 'today': today,
      },
      timeout: const Duration(seconds: 60),
    );
    return result as Map<String, dynamic>;
  }

  // ---------------------------------------------------------------- the account's lists
  // Read only, before a guest's data goes into an account that already has
  // some (data/guest_merge.dart): what is there, to check it all fits.

  /// Every habit, archived ones included (`archived_on` set).
  Future<List<Map<String, dynamic>>> accountHabits() async =>
      ((await _send('GET', '/habits')) as List).cast<Map<String, dynamic>>();

  Future<List<Map<String, dynamic>>> accountRoutines() async =>
      ((await _send('GET', '/categories')) as List)
          .cast<Map<String, dynamic>>();

  /// The account's groups (`GET /api/groups`, server migration 0024).
  Future<List<Map<String, dynamic>>> accountGroups() async =>
      ((await _send('GET', '/groups')) as List).cast<Map<String, dynamic>>();

  /// Every journal, the main one included (`is_main`).
  Future<List<Map<String, dynamic>>> accountJournals() async =>
      ((await _send('GET', '/journals')) as List).cast<Map<String, dynamic>>();

  Future<List<Map<String, dynamic>>> accountJournalPrompts() async =>
      ((await _send('GET', '/journal/prompts')) as List)
          .cast<Map<String, dynamic>>();

  /// Journal entries from [start] to [end] (days, both included; all when
  /// null), newest first.
  Future<JournalEntriesPage> accountJournalEntries({
    String? start,
    String? end,
    int offset = 0,
    int limit = 50,
  }) async {
    final query = Uri(
      queryParameters: {
        'start': ?start,
        'end': ?end,
        'offset': '$offset',
        'limit': '$limit',
      },
    ).query;
    final result =
        await _send('GET', '/journal?$query') as Map<String, dynamic>;
    return JournalEntriesPage(
      items: [
        for (final row in result['items'] as List)
          JournalEntry.fromJson(row as Map<String, dynamic>),
      ],
      total: result['total'] as int,
      hasMore: result['has_more'] == true,
    );
  }

  Future<List<DeviceSession>> sessions() async {
    final result = await _send('GET', '/auth/sessions') as List;
    return [
      for (final s in result) DeviceSession.fromJson(s as Map<String, dynamic>),
    ];
  }

  Future<void> revokeSession(String id) =>
      _send('DELETE', '/auth/sessions/$id');

  Future<void> revokeOtherSessions() =>
      _send('POST', '/auth/sessions/revoke-others');

  /// The account's Recent activity, newest first, and whether older ones exist.
  Future<({List<ActivityItem> items, bool more})> activity({
    int offset = 0,
    int limit = 20,
  }) async {
    final result = await _send(
      'GET',
      '/auth/activity?offset=$offset&limit=$limit',
    ) as Map<String, dynamic>;
    return (
      items: [
        for (final item in result['items'] as List)
          ActivityItem.fromJson(item as Map<String, dynamic>),
      ],
      more: result['more'] as bool? ?? false,
    );
  }

  /// Active AI/MCP OAuth connections & Personal Access Keys.
  Future<McpConnectionsResult> mcpConnections() async {
    final result =
        await _send('GET', '/mcp/connections') as Map<String, dynamic>;
    return McpConnectionsResult(
      serverUrl:
          result['server_url'] as String? ?? 'https://web.habitspen.com/mcp',
      maxConnections: result['max_connections'] as int? ?? 20,
      connections: [
        for (final item in result['connections'] as List? ?? const [])
          McpConnection.fromJson(item as Map<String, dynamic>),
      ],
    );
  }

  Future<McpKeyCreateResult> createMcpKey({
    required String name,
    required McpPermissions permissions,
  }) async {
    final result = await _send(
      'POST',
      '/mcp/keys',
      body: {'name': name, 'permissions': permissions.toJson()},
    ) as Map<String, dynamic>;
    return McpKeyCreateResult(
      connection: McpConnection.fromJson(
        result['connection'] as Map<String, dynamic>,
      ),
      secret: result['secret'] as String,
    );
  }

  Future<McpConnection> updateMcpConnection(
    String id,
    Map<String, dynamic> patch,
  ) async {
    final result = await _send(
      'PATCH',
      '/mcp/connections/$id',
      body: patch,
    ) as Map<String, dynamic>;
    return McpConnection.fromJson(result);
  }

  Future<void> revokeMcpConnection(String id) =>
      _send('DELETE', '/mcp/connections/$id');

  /// Bulk import (JSON, CSV, or Loop parsed payload) in merge or replace mode.
  Future<Map<String, dynamic>> importData(Map<String, dynamic> payload) async {
    final result = await _send(
      'POST',
      '/import',
      body: payload,
      timeout: const Duration(seconds: 60),
    );
    return result as Map<String, dynamic>;
  }
}

/// Replies bigger than this are decoded on another isolate (see
/// [decodeJsonBody]).
const largeReplyBytes = 64 * 1024;

/// Decodes a reply's JSON. A big one (a page of a first sync, an export)
/// is decoded on a background isolate, so the UI thread isn't busy for
/// tens of milliseconds on a slow phone; a small one here, where starting an
/// isolate would cost more than it saves.
Future<dynamic> decodeJsonBody(Uint8List bytes) {
  if (bytes.length < largeReplyBytes) {
    return Future.value(jsonDecode(utf8.decode(bytes)));
  }
  return Isolate.run(() => jsonDecode(utf8.decode(bytes)));
}
