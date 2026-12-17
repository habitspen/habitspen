import 'dart:async';
import 'dart:convert';
import 'dart:math';

import 'package:flutter/material.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import 'core/models.dart';
import 'data/api_client.dart';
import 'data/app_lock.dart';
import 'data/backup.dart';
import 'data/backup_files.dart';
import 'data/csv_export.dart';
import 'data/guest_merge.dart';
import 'data/importers/importers.dart';
import 'data/reminders.dart';
import 'data/repository.dart';
import 'data/sync_service.dart';
import 'data/system_channel.dart';

/// How this phone is used (DECISIONS.md T6): not yet (the welcome or login
/// screen), without an account (a guest: everything stays on this phone), or
/// signed in to an account that syncs.
enum AppMode { signedOut, guest, signedIn }

/// The four Habits Pen appearance themes (DECISIONS.md U4), every one open to
/// everyone.
enum HpThemeId {
  light,
  dark,
  black,
  glass;

  bool get isDark => this != HpThemeId.light;

  String get label => switch (this) {
    HpThemeId.light => 'Light',
    HpThemeId.dark => 'Dark',
    HpThemeId.black => 'Black',
    HpThemeId.glass => 'Liquid Glass',
  };

  String get subtitle => switch (this) {
    HpThemeId.light => 'Grey mist',
    HpThemeId.dark => 'Graphite',
    HpThemeId.black => 'True black for OLED',
    HpThemeId.glass => 'Frosted, see-through',
  };

  static HpThemeId parse(String? value) => switch (value) {
    'dark' => HpThemeId.dark,
    'black' => HpThemeId.black,
    'glass' => HpThemeId.glass,
    _ => HpThemeId.light,
  };
}

/// The four Habits Pen accent colours (per-device, open to everyone).
enum HpAccentId {
  orange,
  blue,
  green,
  magenta;

  String get label => switch (this) {
    HpAccentId.orange => 'Orange',
    HpAccentId.blue => 'Blue',
    HpAccentId.green => 'Green',
    HpAccentId.magenta => 'Magenta',
  };

  static HpAccentId parse(String? value) => switch (value) {
    'blue' => HpAccentId.blue,
    'green' => HpAccentId.green,
    'magenta' => HpAccentId.magenta,
    _ => HpAccentId.orange,
  };
}

/// What a save of the backup file came to.
enum BackupSaveOutcome { saved, cancelled }

/// Where the session token is kept: Android's encrypted storage.
class TokenStore {
  static const _storage = FlutterSecureStorage();
  static const _key = 'session_token';

  Future<String?> read() async {
    try {
      return await _storage.read(key: _key);
    } catch (_) {
      // Unreadable storage (e.g. after restoring a backup onto a new phone)
      // is the same as being signed out.
      return null;
    }
  }

  Future<void> write(String? token) async {
    try {
      if (token == null) {
        await _storage.delete(key: _key);
      } else {
        await _storage.write(key: _key, value: token);
      }
    } catch (error) {
      debugPrint('Could not store the session: $error');
    }
  }

  static const _deviceKey = 'device_id';

  /// This phone's own random id, made once and kept across sign-outs (until
  /// the app is removed), sent with each sign-in: the server emails the owner
  /// about sign-ins from devices it doesn't know (backend/app/activity.py).
  /// Empty if the storage can't be used; the server then goes by the name.
  Future<String> deviceId() async {
    try {
      final stored = await _storage.read(key: _deviceKey);
      if (stored != null && stored.isNotEmpty) return stored;
      final random = Random.secure();
      final id = base64Url
          .encode(List<int>.generate(24, (_) => random.nextInt(256)))
          .replaceAll('=', '');
      await _storage.write(key: _deviceKey, value: id);
      return id;
    } catch (_) {
      return '';
    }
  }
}

/// App-wide state: who is signed in, phone-local Appearance preferences,
/// and the services the screens use.
class AppController extends ChangeNotifier {
  AppController({
    required this.repository,
    required this.api,
    required this.reminders,
    Authenticator? authenticator,
  }) : authenticator = authenticator ?? DeviceAuthenticator() {
    sync = SyncService(
      repository: repository,
      api: api,
      onUnauthorized: handleUnauthorized,
    );
    repository.onLocalChange = sync.schedule;
    repository.addListener(_onRepositoryChanged);
    reminders.onNotificationTap = _handleNotificationTap;
    final launchTarget = reminders.takePendingLaunchTarget();
    if (launchTarget != null) {
      _pendingNotificationTarget = launchTarget;
    }
  }

  /// Used until the user enters another address on the login screen.
  /// Override at build time with --dart-define=API_URL=...
  static const defaultServer = String.fromEnvironment(
    'API_URL',
    defaultValue: 'https://web.habitspen.com',
  );

  final Repository repository;
  final ApiClient api;
  final Reminders reminders;
  final Authenticator authenticator;
  final _tokens = TokenStore();
  late final SyncService sync;

  bool signedIn = false;
  bool _justLoggedIn = false;
  bool _movingGuestData = false;
  ReminderTarget? _pendingNotificationTarget;

  /// Where `meta` stores the phone-local theme choice (`light` | `dark` |
  /// `black` | `glass`, default `light`). Survives sign-out & `_wipePhone`.
  static const themeMetaKey = 'theme';

  /// Where `meta` stores the phone-local accent choice (`orange` | `blue` |
  /// `green` | `magenta`, default `orange`). Survives sign-out & `_wipePhone`.
  static const accentMetaKey = 'hp_accent';

  /// Where `meta` records that the phone has moved past the first-install
  /// welcome screen (started as guest, signed up, signed in, or signed out).
  /// Survives sign-out & `_wipePhone` so the welcome screen only appears on a
  /// fresh install and signing out always opens the login / sign-up screen.
  static const welcomeSeenKey = 'welcome_seen';

  /// Used without an account: the data is this phone's own, and nothing is
  /// ever sent to the server (T6).
  bool get isGuest => !signedIn && repository.isGuest;

  /// Signed in or a guest: the app itself (not the welcome or login screen).
  bool get inApp => signedIn || isGuest;

  AppMode get mode => signedIn
      ? AppMode.signedIn
      : isGuest
      ? AppMode.guest
      : AppMode.signedOut;

  /// The welcome screen only appears on a fresh install (before the app has
  /// been used as a guest or signed into an account). After signing out — or
  /// if a session ended remotely — the login / sign-up screen is always shown.
  bool get showWelcome =>
      !inApp &&
      repository.db.meta('user_email') == null &&
      repository.db.meta(welcomeSeenKey) == null;

  /// Where `meta` keeps the address a guest signed up with, until it logs in.
  static const pendingEmailKey = 'guest_pending_email';

  /// The address of the account a guest created on this phone and hasn't
  /// logged in to yet (it is waiting for the confirmation link), or null.
  String? get pendingGuestEmail =>
      isGuest ? repository.db.meta(pendingEmailKey) : null;

  /// True while the screen after logging in says the guest's data is moving.
  bool get movingGuestData => showWelcomeBack && _movingGuestData;

  /// What a guest is told when it signs up with an address that already has
  /// an account (a 409 at sign-up). Since 15 December 2026 a guest can log in
  /// to that account instead, and choose what happens to the phone's data.
  static const accountExistsMessage =
      'An account already exists on this email. Log in to it, or choose '
      'another.';

  /// True when a notification tap is waiting to be navigated to once the app
  /// is signed in, unlocked, and past [WelcomeBackScreen].
  bool get hasPendingNotificationTarget => _pendingNotificationTarget != null;

  void _handleNotificationTap(ReminderTarget target) {
    _pendingNotificationTarget = target;
    notifyListeners();
  }

  /// Returns and clears the pending notification deep-link target when the app
  /// is ready to display it (signed in, unlocked, not on WelcomeBackScreen).
  ReminderTarget? takePendingNotificationTarget() {
    if (!inApp || locked || showWelcomeBack) return null;
    final target = _pendingNotificationTarget;
    _pendingNotificationTarget = null;
    return target;
  }

  /// True right after logging in so the brief "Welcome back" screen shows once.
  bool get showWelcomeBack => signedIn && _justLoggedIn;

  void dismissWelcomeBack() {
    if (!_justLoggedIn) return;
    _justLoggedIn = false;
    _movingGuestData = false;
    notifyListeners();
  }

  /// Shown on the login screen, e.g. after the session was ended remotely.
  String? notice;

  /// True while the lock screen covers the app.
  bool locked = false;

  /// Why the last unlock attempt didn't work, for the lock screen.
  String? lockMessage;

  bool _authenticating = false;
  bool _disablingLock = false;

  /// True while the system's fingerprint prompt is showing.
  bool get authenticating => _authenticating;

  /// True while confirming a fingerprint to turn off an already-enabled lock.
  bool get disablingLock => _disablingLock;

  /// Whether the app asks for the fingerprint whenever it is opened or
  /// returned to. Kept on this phone only.
  bool get lockEnabled => repository.db.meta('app_lock') == 'on';

  /// Whether Today plays the 100% celebration (default on). Kept on this phone.
  bool get celebrationsEnabled => repository.db.meta('celebrations') != 'off';

  /// Whether the user asked for reduced motion inside the app (default false:
  /// matches the phone's own setting). Kept on this phone.
  bool get reduceMotion => repository.db.meta('reduce_motion') == 'on';

  /// Whether ticking a habit or switching a routine gives a light haptic tap
  /// (default on). Kept on this phone.
  bool get hapticsEnabled => repository.db.meta('haptics') != 'off';

  /// Whether the screen runs at its fastest refresh rate (90 or 120 Hz) while
  /// the app is open (default on). Off lets Android choose, saving a little
  /// battery. Kept on this phone.
  bool get highRefreshRate => repository.db.meta('high_refresh') != 'off';

  /// Settings › Appearance › Lighter effects (owner, 17 Dec 2026): no live
  /// frosted blur (the tab bar, the strip above it, sheets, Liquid Glass's
  /// frost), 60 Hz, and shorter celebrations. On by default on phones weaker
  /// than a Galaxy A15 (`data/phone_class.dart`), off on the rest.
  /// Kept on this phone in `meta['lighter_effects']`:
  /// - unset: the phone isn't checked yet (off meanwhile);
  /// - `auto`: on by default, because the phone is weaker
  ///   ([autoLighterEffects]);
  /// - `normal`: checked, an A15 or faster: off ([keepFullEffects]);
  /// - `on` / `off`: the person's own choice, which the app never changes.
  static const lighterEffectsKey = 'lighter_effects';

  String? get _lighterChoice => repository.db.meta(lighterEffectsKey);

  bool get lighterEffects => _lighterChoice == 'auto' || _lighterChoice == 'on';

  /// Whether the app turned Lighter effects on by itself.
  bool get lighterEffectsAuto => _lighterChoice == 'auto';

  /// Whether the phone still has to be checked (nobody decided yet).
  bool get lighterEffectsUndecided => _lighterChoice == null;

  /// Asks Android for the refresh rate: a steady 60 Hz with Lighter
  /// effects, else the fastest (High refresh rate) or Android's choice.
  void _applyRefreshRate() {
    unawaited(
      lighterEffects
          ? SystemChannel.setSteadyRefreshRate()
          : SystemChannel.setHighRefreshRate(highRefreshRate),
    );
  }

  /// Persisted theme choice in local `meta` (default [HpThemeId.light]).
  HpThemeId get savedTheme => HpThemeId.parse(repository.db.meta(themeMetaKey));

  /// Effective theme rendered right now across the app, auth, and lock screens.
  HpThemeId get activeTheme => savedTheme;

  /// Alias for [activeTheme].
  HpThemeId get theme => activeTheme;

  /// Persisted accent choice in local `meta` (default [HpAccentId.orange]).
  HpAccentId get savedAccent =>
      HpAccentId.parse(repository.db.meta(accentMetaKey));

  /// Effective accent rendered right now across the app, auth, and lock screens.
  HpAccentId get activeAccent => savedAccent;

  String get serverUrl => repository.db.meta('server_url') ?? defaultServer;
  String get email => repository.db.meta('user_email') ?? '';
  String get displayName => repository.db.meta('user_name') ?? '';

  /// Restores the previous session, if there is one.
  Future<void> start() async {
    final db = repository.db;
    _applyRefreshRate();
    // Remove retired dark-look choices if an older version saved them.
    if (db.meta('accent') != null) db.setMeta('accent', null);
    if (db.meta('backdrop') != null) db.setMeta('backdrop', null);
    api.baseUrl = serverUrl;
    final token = await _tokens.read();
    if (token != null && db.meta('user_email') != null) {
      api.token = token;
      signedIn = true;
      locked = lockEnabled;
      if (db.meta(welcomeSeenKey) == null) db.setMeta(welcomeSeenKey, '1');
      sync.start();
      _updateReminders();
    } else if (isGuest) {
      // A guest: no session, no sync. Reminders and the lock work as for an
      // account.
      repository.ensureMainJournal();
      locked = lockEnabled;
      if (db.meta(welcomeSeenKey) == null) db.setMeta(welcomeSeenKey, '1');
      _updateReminders();
    }
    RecentsPrivacy.hideContent(inApp && lockEnabled);
  }

  /// What a wipe of the phone keeps: none of it is an account's data.
  static const _keptAcrossWipe = [
    'server_url',
    'celebrations',
    'reduce_motion',
    'haptics',
    'high_refresh',
    lighterEffectsKey,
    themeMetaKey,
    accentMetaKey,
    welcomeSeenKey,
  ];

  /// Empties the phone's database (sign-out, a deleted account, another
  /// account's log-in, guest mode), keeping the server address and
  /// phone-local Appearance choices.
  void _wipePhone() {
    final db = repository.db;
    final kept = {for (final key in _keptAcrossWipe) key: db.meta(key)};
    db.wipe();
    kept.forEach(db.setMeta);
  }

  // ---------------------------------------------------------------- guest

  /// "Start without an account" (T6): the phone becomes a guest's, empty,
  /// and opens on Today. Only Appearance choices made before are kept.
  void startGuest() {
    if (inApp) return;
    _wipePhone();
    repository.db.setMeta(welcomeSeenKey, '1');
    repository.db.setMeta(Repository.modeKey, 'guest');
    repository.ensureMainJournal();
    notice = null;
    locked = false;
    _pendingNotificationTarget = null;
    RecentsPrivacy.hideContent(false);
    notifyListeners();
    _updateReminders();
  }

  /// Create account, for a guest (T8): creates a brand-new account for this
  /// guest's data, sending the phone's main journal id so it becomes the
  /// account's. The phone stays a guest, with everything on it, until it
  /// logs in to that account (after the emailed link confirms the address).
  /// An address that already has an account is refused (409 `email_taken`):
  /// the [ApiException] then carries [accountExistsMessage].
  Future<String> guestSignUp(String email, String password, String name) async {
    if (!isGuest) throw StateError('Only a guest signs up from this phone.');
    _useServer(serverUrl);
    final journal = repository.ensureMainJournal();
    try {
      final said = await api.signUp(
        email.trim(),
        password,
        name.trim(),
        mainJournalId: journal.id,
      );
      if (isGuest) {
        repository.db.setMeta(pendingEmailKey, email.trim());
        notifyListeners();
      }
      return said;
    } on ApiException catch (error) {
      if (!error.emailTaken) rethrow;
      throw ApiException(error.status, accountExistsMessage, code: error.code);
    }
  }

  /// "Delete guest data" (Settings › Data & sync): removes everything on this
  /// phone, with no server involved, and returns to the login / sign-up screen.
  Future<void> deleteGuestData() async {
    if (!isGuest) return;
    _pendingNotificationTarget = null;
    _wipePhone();
    repository.db.setMeta(welcomeSeenKey, '1');
    await reminders.clear();
    RecentsPrivacy.hideContent(false);
    locked = false;
    notice = null;
    notifyListeners();
    repository.notifyRemoteChange();
  }

  /// "Save a backup file" (T7): everything on this phone as one JSON file,
  /// saved wherever the person picks with Android's own picker.
  Future<BackupSaveOutcome> saveBackup() async {
    final text = encodeBackup(buildBackup(repository.db));
    final saved = await BackupFiles.save(backupFileName(), utf8.encode(text));
    return saved ? BackupSaveOutcome.saved : BackupSaveOutcome.cancelled;
  }

  Future<BackupSaveOutcome> saveHabitsCsv() async {
    final bytes = buildHabitsCsvBytes(repository.db);
    final saved = await BackupFiles.save(
      habitsCsvFileName(),
      bytes,
      mimeType: 'text/csv',
    );
    return saved ? BackupSaveOutcome.saved : BackupSaveOutcome.cancelled;
  }

  Future<BackupSaveOutcome> saveJournalCsv() async {
    final bytes = buildJournalCsvBytes(repository.db);
    final saved = await BackupFiles.save(
      journalCsvFileName(),
      bytes,
      mimeType: 'text/csv',
    );
    return saved ? BackupSaveOutcome.saved : BackupSaveOutcome.cancelled;
  }

  Future<ImportPreview?> pickImport() async {
    final bytes = await BackupFiles.open();
    if (bytes == null) return null;
    return parseImportBytes(bytes);
  }

  Future<void> applyImport(ImportPreview preview, ImportMode mode) async {
    final contents = preview.contents;
    final db = repository.db;
    if (signedIn && !isGuest) {
      await api.importData({
        'mode': mode.name,
        'categories': [for (final c in contents.categories) c.toJson()],
        'habits': [for (final h in contents.habits) h.toJson()],
        'entries': [for (final e in contents.entries) e.toJson()],
        'day_notes': [for (final n in contents.dayNotes) n.toJson()],
        'journals': [for (final j in contents.journals) j.toJson()],
        'journal_entries': [
          for (final je in contents.journalEntries) je.toJson(),
        ],
        'journal_prompts': [
          for (final jp in contents.journalPrompts) jp.toJson(),
        ],
      });
      await sync.sync(manual: true);
    } else if (mode == ImportMode.replace) {
      db.replaceAllData(
        categories: contents.categories,
        habits: contents.habits,
        entries: contents.entries,
        dayNotes: contents.dayNotes,
        journals: contents.journals,
        journalEntries: contents.journalEntries,
        journalPrompts: contents.journalPrompts,
      );
      repository.ensureMainJournal();
    } else {
      final mainJournal = repository.ensureMainJournal();
      final journalMap = <String, String>{};
      db.transaction(() {
        for (final c in contents.categories) {
          db.putCategory(c, dirty: true);
        }
        for (final h in contents.habits) {
          db.putHabit(h, dirty: true);
        }
        for (final e in contents.entries) {
          db.putEntry(e, dirty: true);
        }
        for (final n in contents.dayNotes) {
          db.putDayNote(n, dirty: true);
        }
        for (final j in contents.journals) {
          if (j.isMain) {
            journalMap[j.id] = mainJournal.id;
          } else {
            journalMap[j.id] = j.id;
            db.putJournal(j, dirty: true);
          }
        }
        for (final je in contents.journalEntries) {
          final targetJid = je.journalId == null
              ? mainJournal.id
              : (journalMap[je.journalId] ?? mainJournal.id);
          db.putJournalEntry(je.copyWith(journalId: targetJid), dirty: true);
        }
        for (final jp in contents.journalPrompts) {
          db.putJournalPrompt(jp, dirty: true);
        }
      });
    }
    repository.notifyRemoteChange();
    try {
      await reminders.update(repository.habits, repository.categories);
    } catch (error) {
      debugPrint('Reminders after import: $error');
    }
  }

  /// "Restore from a backup file", first step: lets the person pick a file
  /// and checks it. Null when the picker was closed. Throws [BackupRefused]
  /// (with the words to show) when it can't be restored; nothing changes.
  Future<BackupContents?> pickBackup() async {
    final bytes = await BackupFiles.open();
    if (bytes == null) return null;
    return readBackupInBackground(bytes);
  }

  /// Second step, once the person confirmed: replaces everything on this
  /// phone with [contents] in one transaction (all or nothing: on failure it
  /// throws and nothing changed), then reschedules reminders.
  Future<void> restoreBackup(BackupContents contents) async {
    if (!isGuest) throw StateError('Only a guest restores a backup file.');
    repository.db.replaceAllData(
      categories: contents.categories,
      habits: contents.habits,
      entries: contents.entries,
      dayNotes: contents.dayNotes,
      journals: contents.journals,
      journalEntries: contents.journalEntries,
      journalPrompts: contents.journalPrompts,
    );
    repository.ensureMainJournal();
    repository.notifyRemoteChange();
    try {
      await reminders.update(repository.habits, repository.categories);
    } catch (error) {
      // The data is restored; reminders are set again at the next change.
      debugPrint('Reminders after a restore: $error');
    }
  }

  // ---------------------------------------------------------------- appearance

  void setCelebrationsEnabled(bool on) {
    if (on == celebrationsEnabled) return;
    repository.db.setMeta('celebrations', on ? null : 'off');
    notifyListeners();
  }

  void setReduceMotion(bool on) {
    if (on == reduceMotion) return;
    repository.db.setMeta('reduce_motion', on ? 'on' : null);
    notifyListeners();
  }

  void setHapticsEnabled(bool on) {
    if (on == hapticsEnabled) return;
    repository.db.setMeta('haptics', on ? null : 'off');
    notifyListeners();
  }

  void setHighRefreshRate(bool on) {
    if (on == highRefreshRate) return;
    repository.db.setMeta('high_refresh', on ? null : 'off');
    _applyRefreshRate();
    notifyListeners();
  }

  /// The person's own choice for Lighter effects; the app never changes it
  /// afterwards.
  void setLighterEffects(bool on) {
    if (on == lighterEffects &&
        !lighterEffectsUndecided &&
        !lighterEffectsAuto) {
      return;
    }
    repository.db.setMeta(lighterEffectsKey, on ? 'on' : 'off');
    _applyRefreshRate();
    notifyListeners();
  }

  /// The phone is weaker than a Galaxy A15 (`checkPhone`): Lighter effects
  /// on by default, unless the person already chose.
  void autoLighterEffects() {
    if (!lighterEffectsUndecided) return;
    repository.db.setMeta(lighterEffectsKey, 'auto');
    _applyRefreshRate();
    notifyListeners();
  }

  /// The phone is an A15 or faster: remembers that it was checked, so it
  /// isn't checked again, and keeps the full effects.
  void keepFullEffects() {
    if (!lighterEffectsUndecided) return;
    repository.db.setMeta(lighterEffectsKey, 'normal');
  }

  /// Selects [next] as the device theme.
  void selectTheme(HpThemeId next) {
    if (savedTheme == next) return;
    repository.db.setMeta(themeMetaKey, next.name);
    notifyListeners();
  }

  /// Selects [next] as the device accent colour.
  void selectAccent(HpAccentId next) {
    if (savedAccent == next) return;
    repository.db.setMeta(accentMetaKey, next.name);
    notifyListeners();
  }

  // ---------------------------------------------------------------- lock

  /// The app went to the background: lock it, unless the fingerprint
  /// prompt itself is what covered it (except when turning off an already-
  /// enabled lock, so app-switching can never leave the app unlocked).
  void appHidden() {
    if (!inApp || !lockEnabled || locked) return;
    if (_authenticating && !_disablingLock) return;
    FocusManager.instance.primaryFocus?.unfocus();
    locked = true;
    lockMessage = null;
    notifyListeners();
  }

  /// Shows the fingerprint prompt and opens the app if it succeeds.
  Future<void> unlock() async {
    if (!locked || _authenticating) return;
    final outcome = await _authenticate('Unlock to see your habits');
    if (outcome == AuthOutcome.success) {
      locked = false;
      lockMessage = null;
    } else {
      lockMessage = _describe(outcome);
    }
    notifyListeners();
  }

  /// Turns the lock on or off once the owner confirms with their
  /// fingerprint. Returns a message to show when that didn't work.
  Future<String?> setLockEnabled(bool on) async {
    if (on == lockEnabled || _authenticating) return null;
    _authenticating = true;
    _disablingLock = !on;
    notifyListeners();
    try {
      if (on && !await authenticator.available()) {
        return _describe(AuthOutcome.notSetUp);
      }
      final outcome = await authenticator.authenticate(
        on ? 'Confirm to turn on the lock' : 'Confirm to turn off the lock',
      );
      if (outcome == AuthOutcome.success) {
        repository.db.setMeta('app_lock', on ? 'on' : null);
        if (!on) locked = false;
        RecentsPrivacy.hideContent(on);
      }
      return _describe(outcome);
    } finally {
      _disablingLock = false;
      _authenticating = false;
      notifyListeners();
    }
  }

  Future<AuthOutcome> _authenticate(String reason) async {
    _authenticating = true;
    notifyListeners();
    try {
      return await authenticator.authenticate(reason);
    } finally {
      _authenticating = false;
    }
  }

  static String? _describe(AuthOutcome outcome) => switch (outcome) {
    AuthOutcome.success || AuthOutcome.cancelled => null,
    AuthOutcome.notSetUp =>
      "Set up a screen lock (PIN, pattern or password) in your phone's "
          'settings first.',
    AuthOutcome.lockedOut =>
      "Too many tries. Wait a moment, or use your phone's PIN, pattern or "
          'password.',
    AuthOutcome.failed => "That didn't work. Try again.",
  };

  /// Signs in. Throws [ApiException] with a readable message on failure.
  ///
  /// From guest mode, logging in to the account the guest created on this
  /// phone ([pendingGuestEmail]) moves every record into it, as before (T8).
  /// Any other account (the owner's choice, 15 December 2026): when the
  /// phone holds nothing, it simply becomes that account's; otherwise the
  /// session is made but the phone stays the guest's, untouched, and a
  /// [GuestLoginChoice] comes back for the log-in screen to ask what happens
  /// to the phone's data: [finishGuestLogin] or [cancelGuestLogin].
  Future<GuestLoginChoice?> login(
    String server,
    String email,
    String password,
  ) async {
    final fromGuest = isGuest;
    final pending = repository.db.meta(pendingEmailKey)?.trim().toLowerCase();
    final toNewAccount =
        fromGuest && pending != null && pending == email.trim().toLowerCase();
    final url = ApiClient.normalizeUrl(server);
    if (url.isEmpty) throw const ApiException(0, 'Enter the server address.');
    api.baseUrl = url;
    final result = await api.login(
      email.trim(),
      password,
      'Android phone',
      deviceId: await _tokens.deviceId(),
    );
    final db = repository.db;
    if (fromGuest && isGuest && !toNewAccount) {
      final choice = GuestLoginChoice(
        serverUrl: url,
        login: result,
        phone: GuestPhoneData.of(db),
      );
      if (!choice.phone.isEmpty) return choice;
      await finishGuestLogin(choice, addPhoneData: false);
      return null;
    }
    final user = result['user'] as Map<String, dynamic>;
    final userId = '${user['id']}';
    if (fromGuest && isGuest) {
      _startGuestMove();
    } else {
      // Data left over from another account or another server must not mix
      // in. The account is known by its id: its email may have changed
      // meanwhile (Settings, "Change email"), and its unsynced changes must
      // survive that. Phones from before 1.2.0 stored only the email.
      final storedId = db.meta('user_id');
      final sameAccount =
          db.meta('server_url') == url &&
          (storedId != null
              ? storedId == userId
              : db.meta('user_email') == user['email']);
      if (!sameAccount) {
        sync.stop();
        _wipePhone();
      }
    }
    await _finishLogin(url, result);
    return null;
  }

  /// The guest's answer to a [GuestLoginChoice]. With [addPhoneData], the
  /// phone's data goes into the account: first a read-only check that it
  /// all fits the account's limits (throws [GuestDataDoesNotFit], nothing
  /// changed, the guest stays a guest), then the same move as into a new
  /// account: the next sync downloads the account, then uploads every record
  /// once (SyncService.guestMoveKey). Without it, the phone's data is
  /// removed and the account's downloads, as at any log-in.
  Future<void> finishGuestLogin(
    GuestLoginChoice choice, {
    required bool addPhoneData,
  }) async {
    if (!isGuest) throw StateError('Only a guest chooses this.');
    api.baseUrl = choice.serverUrl;
    if (addPhoneData) {
      api.token = choice.token;
      try {
        final problem = await guestDataDoesNotFit(
          api,
          GuestPhoneData.of(repository.db),
        );
        if (problem != null) throw GuestDataDoesNotFit(problem);
      } finally {
        api.token = null;
      }
      if (!isGuest) throw StateError('Only a guest chooses this.');
      _startGuestMove();
    } else {
      sync.stop();
      _wipePhone();
    }
    await _finishLogin(choice.serverUrl, choice.login);
  }

  /// The guest closed the choice without picking: the session just made
  /// ends, and the phone stays the guest's, unchanged.
  Future<void> cancelGuestLogin(GuestLoginChoice choice) async {
    if (signedIn) return;
    api.baseUrl = choice.serverUrl;
    api.token = choice.token;
    try {
      await api.logout();
    } on ApiException {
      // Offline: the session stays listed under the account's devices until
      // it expires or is signed out there; nothing on this phone uses it.
    } finally {
      api.token = null;
    }
  }

  /// The guest's data moves into the account being logged in to. Nothing is
  /// wiped: the next sync downloads the account, then uploads every record
  /// once (SyncService.guestMoveKey).
  void _startGuestMove() {
    final db = repository.db;
    sync.stop();
    db.transaction(() {
      db.prepareGuestMove(DateTime.now().millisecondsSinceEpoch);
      db.setMeta(SyncService.guestMoveKey, '1');
      db.setMeta(Repository.modeKey, null);
      db.setMeta(pendingEmailKey, null);
    });
    _movingGuestData = true;
  }

  /// The end of every log-in: the phone remembers the account, keeps the
  /// session, and starts syncing.
  Future<void> _finishLogin(String url, Map<String, dynamic> result) async {
    final db = repository.db;
    final user = result['user'] as Map<String, dynamic>;
    db.setMeta(welcomeSeenKey, '1');
    db.setMeta(Repository.modeKey, null);
    db.setMeta(pendingEmailKey, null);
    db.setMeta('server_url', url);
    db.setMeta('user_id', '${user['id']}');
    db.setMeta('user_email', user['email'] as String);
    db.setMeta('user_name', user['display_name'] as String? ?? '');
    if (db.meta('database_id') == null) {
      db.setMeta(SyncService.initialSyncKey, '1');
    }
    _rememberSignInEmails(user);

    api.token = result['token'] as String;
    await _tokens.write(api.token);
    signedIn = true;
    _justLoggedIn = true;
    notice = null;
    RecentsPrivacy.hideContent(lockEnabled);
    notifyListeners();
    repository.notifyRemoteChange();
    sync.start();
  }

  /// Signs out and removes this account's data from the phone.
  Future<void> logout() async {
    sync.stop();
    try {
      await api.logout();
    } on ApiException {
      // Offline: the token is discarded below, so the session is unusable anyway.
    }
    await _forgetAccount();
  }

  /// Ends the session on this phone and removes the account's data from it,
  /// keeping only the server address and phone-local Appearance choices.
  Future<void> _forgetAccount({String? message}) async {
    sync.stop();
    api.token = null;
    _justLoggedIn = false;
    _pendingNotificationTarget = null;
    await _tokens.write(null);

    _wipePhone();
    repository.db.setMeta(welcomeSeenKey, '1');
    await reminders.clear();
    RecentsPrivacy.hideContent(false);

    signedIn = false;
    locked = false;
    notice = message;
    notifyListeners();
    repository.notifyRemoteChange();
  }

  /// Routes any 401 [ApiException] (from sync, account refresh, devices,
  /// activity, or sign-in-email settings) through the single session-ended
  /// path, wiping local data when the account was deleted.
  void handleUnauthorized(ApiException error) {
    if (!error.unauthorized || !signedIn) return;
    _sessionEnded(error);
  }

  /// The server rejected this device's session (signed out from another
  /// device, password changed or reset, or expired). Local data is kept so
  /// nothing unsynced is lost; it uploads after the next sign-in. If the
  /// account itself was deleted, there is nothing to sign in to: the data
  /// goes too.
  void _sessionEnded(ApiException error) {
    if (error.accountDeleted) {
      _forgetAccount(message: accountDeletedNotice);
      return;
    }
    sync.stop();
    api.token = null;
    _justLoggedIn = false;
    _pendingNotificationTarget = null;
    _tokens.write(null);
    reminders.clear();
    RecentsPrivacy.hideContent(false);
    signedIn = false;
    locked = false;
    repository.db.setMeta(welcomeSeenKey, '1');
    notice = 'You were signed out. Log in again to keep syncing.';
    notifyListeners();
  }

  /// Shown on the sign-in screen once a deleted account's data is gone.
  static const accountDeletedNotice =
      'This account was deleted, so its data was removed from this phone.';

  // ---------------------------------------------------------------- account

  /// Points the API at the server typed on the sign-in screen.
  void _useServer(String server) {
    final url = ApiClient.normalizeUrl(server);
    if (url.isEmpty) throw const ApiException(0, 'Enter the server address.');
    api.baseUrl = url;
  }

  /// Whether the server typed on the sign-in screen offers sign-up and
  /// emailed links. Null when it can't be asked (offline, wrong address).
  Future<({bool signup, bool email})?> features(String server) async {
    try {
      _useServer(server);
      return await api.features();
    } on ApiException {
      return null;
    }
  }

  /// Creates an account; the server emails a link to confirm the address,
  /// which opens the web app. Returns what the server says happens next.
  Future<String> signUp(
    String server,
    String email,
    String password,
    String name,
  ) async {
    _useServer(server);
    final result = await api.signUp(email.trim(), password, name.trim());
    repository.db.setMeta(welcomeSeenKey, '1');
    return result;
  }

  Future<String> resendVerification(String server, String email) {
    _useServer(server);
    return api.resendVerification(email.trim());
  }

  /// Emails a 6-digit code to choose a new password
  /// (`ui/reset_code_screen.dart` asks for it).
  Future<String> forgotPassword(String server, String email) {
    _useServer(server);
    return api.forgotPassword(email.trim());
  }

  /// The emailed code, swapped for the secret that sets the new password.
  Future<String> checkResetCode(String server, String email, String code) {
    _useServer(server);
    return api.checkResetCode(email.trim(), code);
  }

  /// Sets the new password (every device is signed out, so this one then
  /// signs in with it).
  Future<void> resetPassword(String server, String token, String password) {
    _useServer(server);
    return api.resetPassword(token, password);
  }

  /// Whether a sign-in from a new device emails the account (the owner's
  /// choice: off unless switched on in Settings). Kept on the server; this
  /// is the last answer seen (null before the first one).
  bool? get signInEmails => switch (repository.db.meta('sign_in_emails')) {
    'on' => true,
    'off' => false,
    _ => null,
  };

  void _rememberSignInEmails(Map<String, dynamic> user) {
    final on = user['sign_in_emails'];
    if (on is bool) repository.db.setMeta('sign_in_emails', on ? 'on' : 'off');
  }

  /// Switches the new sign-in emails on or off on the server.
  Future<void> setSignInEmails(bool on) async {
    final user = await api.setSignInEmails(on);
    _rememberSignInEmails(user);
    notifyListeners();
  }

  /// Updates the account's display name on the server and saves it locally.
  Future<void> updateDisplayName(String name) async {
    final trimmed = name.trim();
    final user = await api.updateProfile(trimmed);
    repository.db.setMeta(
      'user_name',
      user['display_name'] as String? ?? trimmed,
    );
    notifyListeners();
  }

  /// Asks the server for the account's current email and name, which may
  /// have changed on another device.
  Future<void> refreshAccount() async {
    if (!signedIn) return;
    try {
      final user = await api.me();
      final db = repository.db;
      final emails = signInEmails;
      _rememberSignInEmails(user);
      if (user['email'] == db.meta('user_email') &&
          user['display_name'] == db.meta('user_name')) {
        if (signInEmails != emails) notifyListeners();
        return;
      }
      db.setMeta('user_id', '${user['id']}');
      db.setMeta('user_email', user['email'] as String);
      db.setMeta('user_name', user['display_name'] as String? ?? '');
      notifyListeners();
    } on ApiException catch (error) {
      if (error.unauthorized) handleUnauthorized(error);
    }
  }

  /// Changing the password signs out every other device; this one stays.
  Future<void> changePassword(String current, String next) =>
      api.changePassword(current, next);

  /// Emails a confirmation link to the new address. Returns what the server
  /// says happens next.
  Future<String> changeEmail(String newEmail, String password) =>
      api.changeEmail(newEmail.trim(), password);

  /// Deletes the account on the server, then everything of it on this phone.
  Future<void> deleteAccount(String password) async {
    await api.deleteAccount(password);
    await _forgetAccount(message: 'Your account was deleted.');
  }

  /// Brings the scheduled reminders in line with the habits, routines, local
  /// timezone, and what Android currently allows (the user may just have
  /// changed a permission or crossed timezones).
  Future<void> refreshReminders() async {
    if (inApp) {
      await reminders.update(
        repository.habits,
        repository.categories,
        true,
        true,
      );
    }
  }

  void _updateReminders() {
    if (!inApp) return;
    final habits = repository.habits;
    final categories = repository.categories;
    _remindedHabits = habits;
    _remindedCategories = categories;
    reminders.update(habits, categories);
  }

  List<Habit>? _remindedHabits;
  List<HabitCategory>? _remindedCategories;

  /// Reminders depend only on habits and routines. The repository keeps the
  /// same list objects until one of those changes, so a tick, a note or a
  /// journal entry skips replanning in the frame that plays its animation.
  void _onRepositoryChanged() {
    if (identical(repository.habits, _remindedHabits) &&
        identical(repository.categories, _remindedCategories)) {
      return;
    }
    _updateReminders();
  }
}

/// Gives the widgets below it access to the [AppController].
class AppScope extends InheritedNotifier<AppController> {
  AppScope({
    super.key,
    required AppController controller,
    required Widget child,
  }) : super(
         notifier: controller,
         child: _AppIdentity(controller: controller, child: child),
       );

  /// The [AppController] for a build that only needs objects it holds for
  /// good ([AppController.repository], `sync`, `reminders`) and
  /// listens to those itself: it rebuilds only if the controller is
  /// replaced, not on every change the controller announces.
  static AppController stableOf(BuildContext context) =>
      context.dependOnInheritedWidgetOfExactType<_AppIdentity>()!.controller;

  static AppController of(BuildContext context) =>
      context.dependOnInheritedWidgetOfExactType<AppScope>()!.notifier!;

  /// Returns the [AppController] when an [AppScope] is above [context], or
  /// null in isolated widget tests.
  static AppController? maybeOf(BuildContext context) =>
      context.dependOnInheritedWidgetOfExactType<AppScope>()?.notifier;

  /// Like [of], for event handlers: does not rebuild on changes.
  static AppController read(BuildContext context) =>
      context.getInheritedWidgetOfExactType<AppScope>()!.notifier!;

  /// Like [read], or null in isolated widget tests.
  static AppController? maybeRead(BuildContext context) =>
      context.getInheritedWidgetOfExactType<AppScope>()?.notifier;
}

/// Tells [AppScope.stableOf] callers when the controller itself changes.
class _AppIdentity extends InheritedWidget {
  const _AppIdentity({required this.controller, required super.child});

  final AppController controller;

  @override
  bool updateShouldNotify(_AppIdentity oldWidget) =>
      !identical(controller, oldWidget.controller);
}
