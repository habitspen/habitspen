import 'dart:async';
import 'dart:isolate';

import 'package:flutter/foundation.dart';
import 'package:flutter_local_notifications/flutter_local_notifications.dart';
import 'package:timezone/data/latest_all.dart' as tzdata;
import 'package:timezone/timezone.dart' as tz;

import '../core/models.dart';
import '../ui/hp_controls.dart';
import 'system_channel.dart';

/// Safe cap well below Android's 500-alarm per-app `AlarmManager` ceiling.
const maxScheduledReminders = 450;

/// What the phone currently allows the app to do with reminders.
class ReminderStatus {
  const ReminderStatus({
    required this.available,
    required this.notificationsAllowed,
    required this.onTime,
    this.truncatedCount = 0,
  });

  /// False when reminders could not be set up on this device at all.
  final bool available;

  /// Whether Android lets the app show notifications.
  final bool notificationsAllowed;

  /// Whether reminders fire at the exact minute. Without this permission
  /// Android may deliver them up to an hour late to save battery.
  final bool onTime;

  /// How many planned reminders were skipped to stay within [maxScheduledReminders].
  final int truncatedCount;
}

/// Parsed deep-link target carried in a notification's payload
/// (`routine:<id>` or `habit:<id>`).
@immutable
class ReminderTarget {
  const ReminderTarget({required this.kind, required this.id});

  /// Either `'routine'` or `'habit'`.
  final String kind;
  final String id;

  bool get isRoutine => kind == 'routine';
  bool get isHabit => kind == 'habit';

  static ReminderTarget? parse(String? payload) {
    if (payload == null || payload.isEmpty) return null;
    final sep = payload.indexOf(':');
    if (sep <= 0 || sep >= payload.length - 1) return null;
    final kind = payload.substring(0, sep);
    final id = payload.substring(sep + 1);
    if (kind != 'routine' && kind != 'habit') return null;
    return ReminderTarget(kind: kind, id: id);
  }

  @override
  bool operator ==(Object other) =>
      identical(this, other) ||
      other is ReminderTarget && kind == other.kind && id == other.id;

  @override
  int get hashCode => Object.hash(kind, id);
}

/// Summary of a pending scheduled notification reported by Android.
@immutable
class PendingReminder {
  const PendingReminder({
    required this.id,
    this.title,
    this.body,
    this.payload,
  });

  final int id;
  final String? title;
  final String? body;
  final String? payload;
}

/// Android notification channel configuration.
///
/// Android locks a channel's sound and vibration pattern once created, so
/// routines use one channel per `(sound, vibration)` combination
/// (`routine_v1_<sound>_<vibration>`). Habit reminders use `habit_reminders`.
@immutable
class ReminderChannelSpec {
  const ReminderChannelSpec({
    required this.id,
    required this.name,
    required this.description,
    required this.playSound,
    this.rawSound,
    this.enableVibration = true,
    this.vibrationPattern,
  });

  final String id;
  final String name;
  final String description;
  final bool playSound;

  /// Android `res/raw` file name without extension (e.g. `hp_sunrise`),
  /// or null for default system sound (habit reminders) or silent.
  final String? rawSound;

  /// Whether the channel vibrates (`false` when vibration is `"none"`).
  final bool enableVibration;

  /// Android waveform timings `[delay0, on, off, ...]`, or null for default/none.
  final List<int>? vibrationPattern;

  static const habitChannel = ReminderChannelSpec(
    id: 'habit_reminders',
    name: 'Habit reminders',
    description: 'Reminders at the times you set for individual habits',
    playSound: true,
    enableVibration: true,
  );

  static ReminderChannelSpec forRoutine(String soundId, String vibrationId) {
    final sound = hpRoutineSoundEntry(soundId);
    final vibe = hpRoutineVibeEntry(vibrationId);
    final vibeDesc = vibe.hasVibration
        ? '${vibe.name.toLowerCase()} vibration'
        : 'no vibration';
    return ReminderChannelSpec(
      id: 'routine_v1_${sound.id}_${vibe.id}',
      name: 'Routine · ${sound.name} · ${vibe.name}',
      description: 'Routine reminders (${sound.name.toLowerCase()}, $vibeDesc)',
      playSound: sound.hasAudio,
      rawSound: sound.rawResource,
      enableVibration: vibe.hasVibration,
      vibrationPattern: vibe.androidWaveform,
    );
  }

  AndroidNotificationChannel toAndroidChannel() => AndroidNotificationChannel(
    id,
    name,
    description: description,
    importance: Importance.high,
    playSound: playSound,
    sound: rawSound != null
        ? RawResourceAndroidNotificationSound(rawSound!)
        : null,
    enableVibration: enableVibration,
    vibrationPattern: enableVibration && vibrationPattern != null
        ? Int64List.fromList(vibrationPattern!)
        : null,
  );

  NotificationDetails toNotificationDetails() => NotificationDetails(
    android: AndroidNotificationDetails(
      id,
      name,
      channelDescription: description,
      importance: Importance.high,
      priority: Priority.high,
      playSound: playSound,
      sound: rawSound != null
          ? RawResourceAndroidNotificationSound(rawSound!)
          : null,
      enableVibration: enableVibration,
      vibrationPattern: enableVibration && vibrationPattern != null
          ? Int64List.fromList(vibrationPattern!)
          : null,
    ),
  );

  @override
  bool operator ==(Object other) =>
      identical(this, other) ||
      other is ReminderChannelSpec &&
          id == other.id &&
          playSound == other.playSound &&
          rawSound == other.rawSound &&
          enableVibration == other.enableVibration &&
          listEquals(vibrationPattern, other.vibrationPattern);

  @override
  int get hashCode => Object.hash(
    id,
    playSound,
    rawSound,
    enableVibration,
    Object.hashAll(vibrationPattern ?? const []),
  );
}

/// One weekly notification to schedule on Android.
@immutable
class PlannedReminder {
  const PlannedReminder({
    required this.id,
    required this.title,
    required this.body,
    required this.weekday,
    required this.hour,
    required this.minute,
    required this.channel,
    required this.isRoutine,
    required this.payload,
  });

  final int id;
  final String title;
  final String body;

  /// 0 = Monday .. 6 = Sunday.
  final int weekday;
  final int hour;
  final int minute;
  final ReminderChannelSpec channel;
  final bool isRoutine;

  /// Structured deep-link payload (`routine:<id>` or `habit:<id>`).
  final String payload;
}

/// Pure planner shared by [Reminders] and unit tests: turns the current
/// [habits] and [categories] into every weekly notification Android should hold.
///
/// Rules:
/// - A routine rings once per chosen weekday at its start time, ONLY on
///   weekdays where at least one active member habit is actually due, naming
///   only the habits due on that weekday, using the channel for its
///   `(sound, vibration)` pair.
/// - Routines without a start time ("Any"), with no days selected (`weekdays == 0`),
///   or with no active habits due on a given weekday are skipped.
/// - Habits with their own reminder time keep ringing independently on the
///   weekdays they are due.
List<PlannedReminder> planReminders(
  List<Habit> habits,
  List<HabitCategory> categories,
) {
  final activeHabits = [
    for (final h in habits)
      if (!h.deleted && !h.archived) h,
  ];

  final habitsByRoutine = <String, List<Habit>>{};
  for (final h in activeHabits) {
    for (final cid in h.effectiveCategoryIds) {
      (habitsByRoutine[cid] ??= []).add(h);
    }
  }

  final planned = <PlannedReminder>[];

  // 1. Routines
  for (final cat in categories) {
    if (cat.deleted) continue;
    final mins = hpClockToMins(cat.startTime);
    final mask = normalizeRoutineWeekdays(cat.weekdays);
    if (mins == null || mask == 0) continue;
    final members = habitsByRoutine[cat.id];
    if (members == null || members.isEmpty) continue;

    final hour = mins ~/ 60;
    final minute = mins % 60;
    final channel = ReminderChannelSpec.forRoutine(cat.sound, cat.vibration);

    for (var weekday = 0; weekday < 7; weekday++) {
      if ((mask >> weekday) & 1 == 0) continue;
      final dueMembers = [
        for (final h in members)
          if ((h.currentWeekdays >> weekday) & 1 != 0) h,
      ];
      if (dueMembers.isEmpty) continue;
      planned.add(
        PlannedReminder(
          id: routineNotificationId(cat.id, weekday),
          title: cat.name,
          body: _routineBody(dueMembers),
          weekday: weekday,
          hour: hour,
          minute: minute,
          channel: channel,
          isRoutine: true,
          payload: 'routine:${cat.id}',
        ),
      );
    }
  }

  // 2. Individual habit reminders
  for (final habit in activeHabits) {
    final mins = hpClockToMins(habit.reminderTime);
    if (mins == null) continue;
    final hour = mins ~/ 60;
    final minute = mins % 60;
    final body = habit.kind == HabitKind.avoid
        ? 'Check in: did you stay clean today?'
        : 'Time for your habit.';
    for (var weekday = 0; weekday < 7; weekday++) {
      if ((habit.currentWeekdays >> weekday) & 1 == 0) continue;
      planned.add(
        PlannedReminder(
          id: habitNotificationId(habit.id, weekday),
          title: habit.name,
          body: body,
          weekday: weekday,
          hour: hour,
          minute: minute,
          channel: ReminderChannelSpec.habitChannel,
          isRoutine: false,
          payload: 'habit:${habit.id}',
        ),
      );
    }
  }

  return planned;
}

/// Caps [planned] at [limit] alarms (prioritizing active routines, then
/// earliest-time habit reminders) to stay safely under Android's 500-alarm cap.
({List<PlannedReminder> items, int truncated}) capReminders(
  List<PlannedReminder> planned, {
  int limit = maxScheduledReminders,
}) {
  if (planned.length <= limit) {
    return (items: planned, truncated: 0);
  }
  final sorted = [...planned]
    ..sort((a, b) {
      if (a.isRoutine != b.isRoutine) return a.isRoutine ? -1 : 1;
      final byTime = (a.hour * 60 + a.minute).compareTo(b.hour * 60 + b.minute);
      if (byTime != 0) return byTime;
      final byDay = a.weekday.compareTo(b.weekday);
      if (byDay != 0) return byDay;
      return a.id.compareTo(b.id);
    });
  return (
    items: sorted.take(limit).toList(),
    truncated: planned.length - limit,
  );
}

String _routineBody(List<Habit> members) {
  if (members.length <= 4) {
    return members.map((h) => h.name).join(', ');
  }
  final first = members.take(3).map((h) => h.name).join(', ');
  return '$first + ${members.length - 3} more';
}

/// Stable positive 30-bit id for a habit reminder (`0 .. 0x3FFFFFFF`).
int habitNotificationId(String habitId, int weekday) {
  final clean = habitId.replaceAll('-', '');
  final prefix = clean.length >= 7 ? clean.substring(0, 7) : clean;
  final raw =
      (int.tryParse(prefix, radix: 16) ?? habitId.hashCode) & 0x07FFFFFF;
  return raw * 8 + (weekday & 7);
}

/// Stable positive 31-bit id for a routine reminder (`0x40000000 .. 0x7FFFFFFF`),
/// guaranteed never to collide with [habitNotificationId].
int routineNotificationId(String categoryId, int weekday) {
  final clean = categoryId.replaceAll('-', '');
  final prefix = clean.length >= 7 ? clean.substring(0, 7) : clean;
  final raw =
      (int.tryParse(prefix, radix: 16) ?? categoryId.hashCode) & 0x07FFFFFF;
  return 0x40000000 | (raw * 8 + (weekday & 7));
}

/// Thin platform adapter so [Reminders] can be verified end-to-end with fakes
/// in unit tests without needing an Android device.
abstract class ReminderPlatform {
  Future<bool> init({void Function(String? payload)? onNotificationTap});
  Future<String> localTimezoneName();
  Future<String?> launchNotificationPayload();
  Future<bool> areNotificationsEnabled();
  Future<bool> canScheduleExactNotifications();
  Future<bool> requestNotificationsPermission();
  Future<void> openAppNotificationSettings();
  Future<void> requestExactAlarmsPermission();
  Future<void> ensureChannel(ReminderChannelSpec channel);
  Future<List<String>> existingChannelIds();
  Future<void> deleteChannel(String channelId);
  Future<List<PendingReminder>> pendingNotificationRequests();
  Future<void> cancel(int id);
  Future<void> cancelAll();
  Future<void> scheduleWeekly(
    PlannedReminder item, {
    required bool exact,
    required tz.TZDateTime scheduledDate,
  });
}

class _AndroidReminderPlatform implements ReminderPlatform {
  final _plugin = FlutterLocalNotificationsPlugin();

  AndroidFlutterLocalNotificationsPlugin? get _android => _plugin
      .resolvePlatformSpecificImplementation<
        AndroidFlutterLocalNotificationsPlugin
      >();

  @override
  Future<bool> init({void Function(String? payload)? onNotificationTap}) async {
    await _plugin.initialize(
      settings: const InitializationSettings(
        android: AndroidInitializationSettings('ic_stat_habit'),
      ),
      onDidReceiveNotificationResponse: (response) {
        onNotificationTap?.call(response.payload);
      },
    );
    return true;
  }

  @override
  Future<String> localTimezoneName() async {
    return SystemChannel.timeZone();
  }

  @override
  Future<String?> launchNotificationPayload() async {
    final details = await _plugin.getNotificationAppLaunchDetails();
    if (details?.didNotificationLaunchApp == true) {
      return details?.notificationResponse?.payload;
    }
    return null;
  }

  @override
  Future<bool> areNotificationsEnabled() async =>
      await _android?.areNotificationsEnabled() ?? true;

  @override
  Future<bool> canScheduleExactNotifications() async =>
      await _android?.canScheduleExactNotifications() ?? false;

  @override
  Future<bool> requestNotificationsPermission() async =>
      await _android?.requestNotificationsPermission() ?? true;

  @override
  Future<void> openAppNotificationSettings() async {
    await _android?.openAppNotificationSettings();
  }

  @override
  Future<void> requestExactAlarmsPermission() async {
    await _android?.requestExactAlarmsPermission();
  }

  @override
  Future<void> ensureChannel(ReminderChannelSpec channel) async {
    await _android?.createNotificationChannel(channel.toAndroidChannel());
  }

  @override
  Future<List<String>> existingChannelIds() async {
    final channels = await _android?.getNotificationChannels();
    if (channels == null) return const [];
    return [for (final c in channels) c.id];
  }

  @override
  Future<void> deleteChannel(String channelId) async {
    await _android?.deleteNotificationChannel(channelId: channelId);
  }

  @override
  Future<List<PendingReminder>> pendingNotificationRequests() async {
    final pending = await _plugin.pendingNotificationRequests();
    return [
      for (final p in pending)
        PendingReminder(
          id: p.id,
          title: p.title,
          body: p.body,
          payload: p.payload,
        ),
    ];
  }

  @override
  Future<void> cancel(int id) => _plugin.cancel(id: id);

  @override
  Future<void> cancelAll() => _plugin.cancelAll();

  @override
  Future<void> scheduleWeekly(
    PlannedReminder item, {
    required bool exact,
    required tz.TZDateTime scheduledDate,
  }) => _plugin.zonedSchedule(
    id: item.id,
    title: item.title,
    body: item.body,
    payload: item.payload,
    scheduledDate: scheduledDate,
    notificationDetails: item.channel.toNotificationDetails(),
    // Exact needs the user's permission on Android 14+. Without it
    // Android picks the moment itself, up to an hour late.
    androidScheduleMode: exact
        ? AndroidScheduleMode.exactAllowWhileIdle
        : AndroidScheduleMode.inexactAllowWhileIdle,
    matchDateTimeComponents: DateTimeComponents.dayOfWeekAndTime,
  );
}

class _QueuedReminderOp {
  const _QueuedReminderOp.update({
    required this.habits,
    required this.categories,
    required this.refreshTimezone,
    required this.checkPermissions,
  }) : isClear = false;

  const _QueuedReminderOp.clear()
    : isClear = true,
      habits = const [],
      categories = const [],
      refreshTimezone = false,
      checkPermissions = false;

  final bool isClear;
  final List<Habit> habits;
  final List<HabitCategory> categories;
  final bool refreshTimezone;
  final bool checkPermissions;
}

/// Routine and per-habit reminder notifications.
///
/// Each active ringing routine and each habit with its own reminder gets one
/// weekly repeating notification per chosen weekday. They are stored by
/// Android itself, so they fire without the app running and survive restarts.
class Reminders {
  Reminders({ReminderPlatform? platform, this.now})
    : _platform = platform ?? _AndroidReminderPlatform();

  final ReminderPlatform _platform;
  final DateTime Function()? now;

  bool _ready = false;
  bool _askedPermission = false;
  bool _permissionDeniedOnce = false;
  int _truncatedCount = 0;
  String _timezoneId = 'UTC';

  /// Fast-path signature of the last applied plan (excluding `exact`).
  String? _lastPlanSignature;

  /// Full signature of the last applied plan (including `exact` and timezone).
  String? _lastFullSignature;
  bool _hasScheduledOnce = false;

  /// Per-ID item signatures tracked within this process so unchanged alarms are
  /// never cancelled or rescheduled.
  final Map<int, String> _scheduledById = {};

  /// Async serialization mutex + single-slot coalescer.
  bool _inFlight = false;
  _QueuedReminderOp? _pendingOp;
  final List<Completer<void>> _pendingWaiters = [];

  /// Deep-link callback invoked when the user taps a reminder notification.
  void Function(ReminderTarget target)? onNotificationTap;
  ReminderTarget? _pendingLaunchTarget;

  bool get ready => _ready;
  int get truncatedCount => _truncatedCount;
  bool get permissionDeniedOnce => _permissionDeniedOnce;
  String get timezoneId => _timezoneId;

  /// Returns and clears any deep-link target from a cold-start notification tap.
  ReminderTarget? takePendingLaunchTarget() {
    final target = _pendingLaunchTarget;
    _pendingLaunchTarget = null;
    return target;
  }

  /// Parses and dispatches a tapped notification payload (`routine:<id>` or
  /// `habit:<id>`).
  void handleNotificationPayload(String? payload) {
    final target = ReminderTarget.parse(payload);
    if (target == null) return;
    final handler = onNotificationTap;
    if (handler != null) {
      handler(target);
    } else {
      _pendingLaunchTarget = target;
    }
  }

  /// Decodes the time zone database on a background isolate, so the app's
  /// start doesn't pause the screen for it. [init] skips the decoding when
  /// this has run. Safe to skip: [init] decodes on the spot then.
  static Future<void> preloadTimeZones() async {
    if (tz.timeZoneDatabase.isInitialized) return;
    final locations = await Isolate.run(() {
      tzdata.initializeTimeZones();
      return tz.timeZoneDatabase.locations.values.toList();
    });
    if (tz.timeZoneDatabase.isInitialized) return;
    for (final location in locations) {
      tz.timeZoneDatabase.add(location);
    }
  }

  /// The latest [update] asked for before [init] finished, applied once it
  /// has (the app starts reminders after its first frame is on screen).
  ({List<Habit> habits, List<HabitCategory> categories})? _wantedBeforeReady;
  bool _initDone = false;

  Future<void> init() async {
    try {
      await _init();
    } finally {
      _initDone = true;
    }
    final wanted = _wantedBeforeReady;
    _wantedBeforeReady = null;
    if (_ready && wanted != null) {
      await update(wanted.habits, wanted.categories);
    }
  }

  Future<void> _init() async {
    try {
      if (!tz.timeZoneDatabase.isInitialized) tzdata.initializeTimeZones();
      await _refreshTimezone();
      _ready = await _platform.init(
        onNotificationTap: handleNotificationPayload,
      );
      if (_ready) {
        try {
          final launchPayload = await _platform.launchNotificationPayload();
          final target = ReminderTarget.parse(launchPayload);
          if (target != null) {
            final handler = onNotificationTap;
            if (handler != null) {
              handler(target);
            } else {
              _pendingLaunchTarget = target;
            }
          }
        } catch (error) {
          debugPrint('Could not read notification launch details: $error');
        }
      }
    } catch (error) {
      // The app works without reminders; don't let a failure here stop it.
      debugPrint('Reminders unavailable: $error');
    }
  }

  /// Refreshes the local timezone from Android with a safe fallback when an
  /// OEM reports an unrecognized IANA zone name. Returns true if it changed.
  Future<bool> _refreshTimezone() async {
    String name = 'UTC';
    try {
      final reported = await _platform.localTimezoneName();
      if (reported.isNotEmpty) name = reported;
    } catch (error) {
      debugPrint('Could not read local timezone: $error');
    }
    tz.Location location;
    try {
      location = tz.getLocation(name);
    } catch (error) {
      debugPrint('Unknown timezone "$name", falling back to UTC: $error');
      location = tz.UTC;
    }
    tz.setLocalLocation(location);
    final nextId = location.name;
    final changed = nextId != _timezoneId;
    _timezoneId = nextId;
    return changed;
  }

  Future<ReminderStatus> status() async {
    if (!_ready) {
      return ReminderStatus(
        available: false,
        notificationsAllowed: false,
        onTime: false,
        truncatedCount: _truncatedCount,
      );
    }
    try {
      return ReminderStatus(
        available: true,
        notificationsAllowed: await _platform.areNotificationsEnabled(),
        onTime: await _platform.canScheduleExactNotifications(),
        truncatedCount: _truncatedCount,
      );
    } catch (error) {
      debugPrint('Could not read the reminder permissions: $error');
      return ReminderStatus(
        available: true,
        notificationsAllowed: true,
        onTime: false,
        truncatedCount: _truncatedCount,
      );
    }
  }

  /// Requests notification permission once when the user explicitly turns on
  /// a reminder in the Habit or Routine editor (never during cold start/lock).
  Future<void> ensurePermission() async {
    if (!_ready || _askedPermission) return;
    _askedPermission = true;
    try {
      if (await _platform.areNotificationsEnabled()) return;
      final granted = await _platform.requestNotificationsPermission();
      _permissionDeniedOnce = !granted;
    } catch (error) {
      debugPrint('Could not ask for notifications: $error');
    }
  }

  /// Asks Android to let the app show notifications. On first denial, keeps
  /// the user in the app instead of yanking them to System Settings; only opens
  /// system settings if permission was already denied previously.
  Future<bool> allowNotifications() async {
    if (!_ready) return false;
    try {
      if (_permissionDeniedOnce) {
        await _platform.openAppNotificationSettings();
        return false;
      }
      _askedPermission = true;
      final granted = await _platform.requestNotificationsPermission();
      _permissionDeniedOnce = !granted;
      return granted;
    } catch (error) {
      debugPrint('Could not ask for notifications: $error');
      return false;
    }
  }

  /// Explicitly opens Android's notification settings for Habits Pen.
  Future<void> openNotificationSettings() async {
    if (!_ready) return;
    try {
      await _platform.openAppNotificationSettings();
    } catch (error) {
      debugPrint('Could not open notification settings: $error');
    }
  }

  /// Opens Android's "Alarms & reminders" setting for this app, where the
  /// user can allow reminders at the exact time.
  Future<void> allowOnTime() async {
    if (!_ready) return;
    try {
      await _platform.requestExactAlarmsPermission();
    } catch (error) {
      debugPrint('Could not ask for on-time reminders: $error');
    }
  }

  /// Makes the scheduled notifications match [habits], [categories], and the
  /// current permissions. Serialized and cheap to call often: when the
  /// reminder-relevant plan signature is unchanged, returns immediately with
  /// zero platform channel calls.
  Future<void> update(
    List<Habit> habits, [
    List<HabitCategory> categories = const [],
    bool refreshTimezone = false,
    bool checkPermissions = false,
  ]) {
    if (!_ready) {
      if (!_initDone) {
        _wantedBeforeReady = (
          habits: List<Habit>.of(habits),
          categories: List<HabitCategory>.of(categories),
        );
      }
      return Future.value();
    }

    // Fast path: when idle and nothing reminder-relevant changed, avoid every
    // platform channel call (including `canScheduleExactNotifications()`).
    if (!_inFlight &&
        !refreshTimezone &&
        !checkPermissions &&
        _hasScheduledOnce) {
      final capped = capReminders(planReminders(habits, categories));
      final planSig = _planSignature(capped.items, _timezoneId);
      if (planSig == _lastPlanSignature) {
        return Future.value();
      }
    }

    return _enqueue(
      _QueuedReminderOp.update(
        habits: List<Habit>.of(habits),
        categories: List<HabitCategory>.of(categories),
        refreshTimezone: refreshTimezone,
        checkPermissions: checkPermissions,
      ),
    );
  }

  /// Removes every scheduled reminder, e.g. when signing out or on 401.
  Future<void> clear() {
    if (!_ready) {
      _resetState();
      return Future.value();
    }
    return _enqueue(const _QueuedReminderOp.clear());
  }

  void _resetState() {
    _lastPlanSignature = null;
    _lastFullSignature = null;
    _hasScheduledOnce = false;
    _truncatedCount = 0;
    _scheduledById.clear();
  }

  Future<void> _enqueue(_QueuedReminderOp op) {
    if (_inFlight) {
      final prev = _pendingOp;
      if (prev != null && !prev.isClear && !op.isClear) {
        _pendingOp = _QueuedReminderOp.update(
          habits: op.habits,
          categories: op.categories,
          refreshTimezone: prev.refreshTimezone || op.refreshTimezone,
          checkPermissions: prev.checkPermissions || op.checkPermissions,
        );
      } else {
        _pendingOp = op;
      }
      final completer = Completer<void>();
      _pendingWaiters.add(completer);
      return completer.future;
    }

    _inFlight = true;
    return _drain(op);
  }

  Future<void> _drain(_QueuedReminderOp initial) async {
    var current = initial;
    var waiters = <Completer<void>>[];
    try {
      while (true) {
        try {
          if (current.isClear) {
            await _runClear();
          } else {
            await _runUpdate(current);
          }
        } finally {
          for (final w in waiters) {
            if (!w.isCompleted) w.complete();
          }
        }
        final next = _pendingOp;
        if (next == null) break;
        _pendingOp = null;
        waiters = List<Completer<void>>.of(_pendingWaiters);
        _pendingWaiters.clear();
        current = next;
      }
    } finally {
      _inFlight = false;
      for (final w in _pendingWaiters) {
        if (!w.isCompleted) w.complete();
      }
      _pendingWaiters.clear();
    }
  }

  Future<void> _runClear() async {
    _resetState();
    try {
      await _platform.cancelAll();
    } catch (error) {
      debugPrint('Could not clear reminders: $error');
    }
  }

  Future<void> _runUpdate(_QueuedReminderOp op) async {
    var tzChanged = false;
    if (op.refreshTimezone) {
      tzChanged = await _refreshTimezone();
    }

    final capped = capReminders(planReminders(op.habits, op.categories));
    final items = capped.items;
    _truncatedCount = capped.truncated;
    final planSig = _planSignature(items, _timezoneId);

    if (!op.checkPermissions &&
        !tzChanged &&
        _hasScheduledOnce &&
        planSig == _lastPlanSignature) {
      return;
    }

    try {
      final onTime = items.isEmpty
          ? false
          : await _platform.canScheduleExactNotifications();
      final fullSig = '$_timezoneId|$onTime|$planSig';
      if (_hasScheduledOnce && !tzChanged && fullSig == _lastFullSignature) {
        _lastPlanSignature = planSig;
        return;
      }

      // Diff against Android's pending alarms instead of calling `cancelAll()`
      // so unread notifications sitting in the shade are never wiped.
      final pending = await _platform.pendingNotificationRequests();
      final pendingById = {for (final p in pending) p.id: p};
      final desiredById = {for (final item in items) item.id: item};

      for (final p in pending) {
        if (!desiredById.containsKey(p.id)) {
          await _platform.cancel(p.id);
          _scheduledById.remove(p.id);
        }
      }

      // Ensure active channels exist and prune orphaned `routine_v1_*` channels.
      final activeChannelIds = <String>{};
      for (final item in items) {
        if (activeChannelIds.add(item.channel.id)) {
          await _platform.ensureChannel(item.channel);
        }
      }
      final existingChannels = await _platform.existingChannelIds();
      for (final channelId in existingChannels) {
        if (channelId.startsWith('routine_v1_') &&
            !activeChannelIds.contains(channelId)) {
          await _platform.deleteChannel(channelId);
        }
      }

      for (final item in items) {
        final itemSig = _itemSignature(
          item,
          exact: onTime,
          timezoneId: _timezoneId,
        );
        final existing = pendingById[item.id];
        final prevTracked = _scheduledById[item.id];
        final unchanged =
            existing != null &&
            !tzChanged &&
            (prevTracked != null
                ? prevTracked == itemSig
                : (existing.title == item.title &&
                      existing.body == item.body &&
                      existing.payload == item.payload));
        if (unchanged) {
          _scheduledById[item.id] = itemSig;
          continue;
        }
        if (existing != null) {
          await _platform.cancel(item.id);
        }
        await _platform.scheduleWeekly(
          item,
          exact: onTime,
          scheduledDate: _next(item.weekday, item.hour, item.minute),
        );
        _scheduledById[item.id] = itemSig;
      }

      _lastPlanSignature = planSig;
      _lastFullSignature = fullSig;
      _hasScheduledOnce = true;
    } catch (error) {
      // Keep `_lastPlanSignature` so an Android PlatformException /
      // SecurityException does not trigger an infinite retry storm on every
      // subsequent habit tick. A genuine plan change or explicit refresh will
      // retry cleanly.
      _lastPlanSignature = planSig;
      _hasScheduledOnce = true;
      debugPrint('Could not schedule reminders: $error');
    }
  }

  static String _planSignature(List<PlannedReminder> items, String tzId) => [
    tzId,
    for (final p in items)
      '${p.id}|${p.title}|${p.body}|${p.weekday}|${p.hour}:${p.minute}|${p.channel.id}|${p.payload}',
  ].join(';');

  static String _itemSignature(
    PlannedReminder p, {
    required bool exact,
    required String timezoneId,
  }) =>
      '$timezoneId|$exact|${p.id}|${p.title}|${p.body}|${p.weekday}|${p.hour}:${p.minute}|${p.channel.id}|${p.payload}';

  /// The next moment it is [weekday] (0 = Monday) at [hour]:[minute] local time.
  tz.TZDateTime _next(int weekday, int hour, int minute) {
    final current = now != null
        ? tz.TZDateTime.from(now!(), tz.local)
        : tz.TZDateTime.now(tz.local);
    var at = tz.TZDateTime(
      tz.local,
      current.year,
      current.month,
      current.day,
      hour,
      minute,
    );
    while (at.weekday != weekday + 1 || !at.isAfter(current)) {
      at = tz.TZDateTime(tz.local, at.year, at.month, at.day + 1, hour, minute);
    }
    return at;
  }
}
