// Unit tests for routine & habit reminder planning, Android channel mapping,
// weekday bitmask scheduling, mutex serialization, diff-based cancellation,
// 500-alarm capping, channel pruning, timezone fallback, and permission flow.
import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:habits/core/models.dart';
import 'package:habits/data/reminders.dart';
import 'package:timezone/timezone.dart' as tz;

class _ScheduledCall {
  const _ScheduledCall(this.item, this.exact, this.scheduledDate);

  final PlannedReminder item;
  final bool exact;
  final tz.TZDateTime scheduledDate;
}

class _FakeReminderPlatform implements ReminderPlatform {
  final createdChannels = <ReminderChannelSpec>[];
  final existingChannels = <String>{};
  final deletedChannels = <String>[];
  final pendingById = <int, PendingReminder>{};
  final scheduledById = <int, _ScheduledCall>{};
  final cancelledIds = <int>[];

  int scheduleCalls = 0;
  int exactCheckCalls = 0;
  int cancelAllCalls = 0;
  int permissionRequests = 0;
  int openSettingsCalls = 0;
  bool notificationsAllowed = true;
  bool exactAllowed = true;
  String timezone = 'UTC';
  String? launchPayload;
  void Function(String? payload)? onNotificationTap;

  /// Optional hook invoked during [scheduleWeekly] so tests can pause or throw.
  Future<void> Function(PlannedReminder item)? onSchedule;

  List<_ScheduledCall> get scheduled => scheduledById.values.toList();

  @override
  Future<bool> init({void Function(String? payload)? onNotificationTap}) async {
    this.onNotificationTap = onNotificationTap;
    return true;
  }

  @override
  Future<String> localTimezoneName() async => timezone;

  @override
  Future<String?> launchNotificationPayload() async => launchPayload;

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
  Future<void> openAppNotificationSettings() async {
    openSettingsCalls++;
  }

  @override
  Future<void> requestExactAlarmsPermission() async {}

  @override
  Future<void> ensureChannel(ReminderChannelSpec channel) async {
    createdChannels.add(channel);
    existingChannels.add(channel.id);
  }

  @override
  Future<List<String>> existingChannelIds() async => existingChannels.toList();

  @override
  Future<void> deleteChannel(String channelId) async {
    deletedChannels.add(channelId);
    existingChannels.remove(channelId);
  }

  @override
  Future<List<PendingReminder>> pendingNotificationRequests() async =>
      pendingById.values.toList();

  @override
  Future<void> cancel(int id) async {
    cancelledIds.add(id);
    pendingById.remove(id);
    scheduledById.remove(id);
  }

  @override
  Future<void> cancelAll() async {
    cancelAllCalls++;
    pendingById.clear();
    scheduledById.clear();
  }

  @override
  Future<void> scheduleWeekly(
    PlannedReminder item, {
    required bool exact,
    required tz.TZDateTime scheduledDate,
  }) async {
    if (onSchedule != null) {
      await onSchedule!(item);
    }
    scheduleCalls++;
    scheduledById[item.id] = _ScheduledCall(item, exact, scheduledDate);
    pendingById[item.id] = PendingReminder(
      id: item.id,
      title: item.title,
      body: item.body,
      payload: item.payload,
    );
  }
}

void main() {
  const start = '2026-03-02';

  Habit habit({
    required String id,
    required String name,
    List<String> categoryIds = const [],
    int weekdays = 127,
    String? reminderTime,
    String? archivedOn,
  }) => Habit(
    id: id,
    name: name,
    kind: HabitKind.check,
    categoryId: categoryIds.isEmpty ? null : categoryIds.first,
    categoryIds: categoryIds,
    schedule: [Segment(start, weekdays)],
    startDate: start,
    reminderTime: reminderTime,
    archivedOn: archivedOn,
  );

  HabitCategory routine({
    required String id,
    required String name,
    String? startTime = '06:30',
    int weekdays = 127,
    String sound = 'chime',
    String vibration = 'pulse',
  }) => HabitCategory(
    id: id,
    name: name,
    startTime: startTime,
    weekdays: weekdays,
    sound: sound,
    vibration: vibration,
  );

  group('ReminderChannelSpec', () {
    test('maps every sound and vibration pair to a deterministic channel', () {
      final sunriseHb = ReminderChannelSpec.forRoutine('sunrise', 'heartbeat');
      expect(sunriseHb.id, 'routine_v1_sunrise_heartbeat');
      expect(sunriseHb.playSound, isTrue);
      expect(sunriseHb.rawSound, 'hp_sunrise');
      expect(sunriseHb.enableVibration, isTrue);
      expect(sunriseHb.vibrationPattern, [0, 120, 80, 220]);

      final chimePulse = ReminderChannelSpec.forRoutine('chime', 'pulse');
      expect(chimePulse.id, 'routine_v1_chime_pulse');
      expect(chimePulse.rawSound, 'hp_chime');
      expect(chimePulse.vibrationPattern, [0, 150, 150, 150, 150, 150]);

      final softBellWave = ReminderChannelSpec.forRoutine(
        'soft_bell',
        'long_wave',
      );
      expect(softBellWave.id, 'routine_v1_soft_bell_long_wave');
      expect(softBellWave.rawSound, 'hp_soft_bell');
      expect(softBellWave.vibrationPattern, [0, 700]);

      final marimbaRapid = ReminderChannelSpec.forRoutine('marimba', 'rapid');
      expect(marimbaRapid.id, 'routine_v1_marimba_rapid');
      expect(marimbaRapid.rawSound, 'hp_marimba');
      expect(marimbaRapid.vibrationPattern, [0, 60, 50, 60, 50, 60, 50, 60]);

      final silentHb = ReminderChannelSpec.forRoutine('silent', 'heartbeat');
      expect(silentHb.id, 'routine_v1_silent_heartbeat');
      expect(silentHb.playSound, isFalse);
      expect(silentHb.rawSound, isNull);
      expect(silentHb.enableVibration, isTrue);
      expect(silentHb.vibrationPattern, [0, 120, 80, 220]);

      final chimeNone = ReminderChannelSpec.forRoutine('chime', 'none');
      expect(chimeNone.id, 'routine_v1_chime_none');
      expect(chimeNone.playSound, isTrue);
      expect(chimeNone.rawSound, 'hp_chime');
      expect(chimeNone.enableVibration, isFalse);
      expect(chimeNone.vibrationPattern, isNull);
    });
  });

  group('planReminders', () {
    test(
      'schedules one notification per routine day naming its active habits',
      () {
        final morning = routine(
          id: 'r-morning',
          name: 'Morning kickstart',
          startTime: '06:30',
          weekdays: 0x1F, // Mon..Fri (5 days)
          sound: 'sunrise',
          vibration: 'heartbeat',
        );
        final habits = [
          habit(id: 'h1', name: 'Morning run', categoryIds: ['r-morning']),
          habit(id: 'h2', name: 'Drink water', categoryIds: ['r-morning']),
          habit(
            id: 'h3',
            name: 'Archived stretch',
            categoryIds: ['r-morning'],
            archivedOn: start,
          ),
        ];

        final planned = planReminders(habits, [morning]);
        expect(planned, hasLength(5));
        expect(planned.map((p) => p.weekday), [0, 1, 2, 3, 4]);
        for (final item in planned) {
          expect(item.isRoutine, isTrue);
          expect(item.hour, 6);
          expect(item.minute, 30);
          expect(item.title, 'Morning kickstart');
          expect(item.body, 'Morning run, Drink water');
          expect(item.payload, 'routine:r-morning');
          expect(item.channel.id, 'routine_v1_sunrise_heartbeat');
          expect(item.channel.rawSound, 'hp_sunrise');
        }
      },
    );

    test(
      'intersects routine weekdays with member habits and omits empty days',
      () {
        final daily = routine(
          id: 'r-daily',
          name: 'Daily',
          startTime: '07:00',
          weekdays: 127, // Every day
        );
        final habitA = habit(
          id: 'h-a',
          name: 'Habit A',
          categoryIds: ['r-daily'],
          weekdays: 0x15, // Mon (0), Wed (2), Fri (4)
        );
        final habitB = habit(
          id: 'h-b',
          name: 'Habit B',
          categoryIds: ['r-daily'],
          weekdays: 0x0A, // Tue (1), Thu (3)
        );

        final planned = planReminders([habitA, habitB], [daily]);
        expect(planned, hasLength(5));
        expect(planned.map((p) => p.weekday), [0, 1, 2, 3, 4]);
        // Saturday (5) and Sunday (6) schedule 0 alarms.
        expect(planned.where((p) => p.weekday == 5 || p.weekday == 6), isEmpty);

        final mon = planned.singleWhere((p) => p.weekday == 0);
        final tue = planned.singleWhere((p) => p.weekday == 1);
        expect(mon.body, 'Habit A');
        expect(tue.body, 'Habit B');
      },
    );

    test('summarises routines with more than four active habits cleanly', () {
      final morning = routine(id: 'r1', name: 'Morning', weekdays: 1);
      final habits = [
        for (var i = 1; i <= 5; i++)
          habit(id: 'h$i', name: 'Habit $i', categoryIds: ['r1']),
      ];
      final planned = planReminders(habits, [morning]);
      expect(planned, hasLength(1));
      expect(planned.single.body, 'Habit 1, Habit 2, Habit 3 + 2 more');
    });

    test('skips untimed, muted (0 days), and empty/archived-only routines', () {
      final untimed = routine(id: 'r1', name: 'Anytime', startTime: null);
      final muted = routine(id: 'r2', name: 'Muted', weekdays: 0);
      final empty = routine(id: 'r3', name: 'Empty', startTime: '08:00');
      final archivedOnly = routine(
        id: 'r4',
        name: 'Archived only',
        startTime: '09:00',
      );
      final habits = [
        habit(id: 'h1', name: 'Water', categoryIds: ['r1', 'r2']),
        habit(id: 'h2', name: 'Old', categoryIds: ['r4'], archivedOn: start),
      ];

      final planned = planReminders(habits, [
        untimed,
        muted,
        empty,
        archivedOnly,
      ]);
      expect(planned, isEmpty);
    });

    test('habit own reminders schedule independently with disjoint IDs', () {
      final r = routine(
        id: 'same-id',
        name: 'Evening',
        startTime: '21:00',
        weekdays: 127,
        sound: 'soft_bell',
        vibration: 'long_wave',
      );
      final h = habit(
        id: 'same-id',
        name: 'Read 20 pages',
        categoryIds: ['same-id'],
        weekdays: 0x60, // Sat (5), Sun (6)
        reminderTime: '21:30',
      );

      final planned = planReminders([h], [r]);
      // Routine only fires on Sat & Sun (when h is due) + 2 habit alarms = 4.
      expect(planned, hasLength(4));
      final ids = planned.map((p) => p.id).toSet();
      expect(ids, hasLength(4));

      final habitItems = planned.where((p) => !p.isRoutine).toList();
      expect(habitItems, hasLength(2));
      expect(habitItems.map((p) => p.weekday), [5, 6]);
      expect(habitItems.first.title, 'Read 20 pages');
      expect(habitItems.first.payload, 'habit:same-id');
      expect(habitItems.first.hour, 21);
      expect(habitItems.first.minute, 30);
      expect(habitItems.first.channel.id, ReminderChannelSpec.habitChannel.id);
    });
  });

  group('Reminders.update with fake platform', () {
    test(
      'creates channels, schedules exact dates on matching weekdays, and deduplicates without cancelAll or unsolicited permission prompts',
      () async {
        // Monday 2026-03-02 at 06:45 UTC (after 06:30, before 07:00).
        final platform = _FakeReminderPlatform();
        final reminders = Reminders(
          platform: platform,
          now: () => DateTime.utc(2026, 3, 2, 6, 45),
        );
        await reminders.init();

        final r1 = routine(
          id: 'r1',
          name: 'Morning',
          startTime: '06:30',
          weekdays: 0x05, // Mon (0) + Wed (2)
          sound: 'sunrise',
          vibration: 'heartbeat',
        );
        final r2 = routine(
          id: 'r2',
          name: 'Quiet',
          startTime: '22:00',
          weekdays: 0x40, // Sun (6)
          sound: 'silent',
          vibration: 'rapid',
        );
        final h1 = habit(
          id: 'h1',
          name: 'Run',
          categoryIds: ['r1'],
          weekdays: 0x05, // Mon (0) + Wed (2)
          reminderTime: '07:00',
        );
        final h2 = habit(id: 'h2', name: 'Stretch', categoryIds: ['r2']);

        await reminders.update([h1, h2], [r1, r2]);
        expect(platform.cancelAllCalls, 0);
        expect(platform.permissionRequests, 0);
        expect(
          platform.createdChannels.map((c) => c.id),
          unorderedEquals([
            'routine_v1_sunrise_heartbeat',
            'routine_v1_silent_rapid',
            ReminderChannelSpec.habitChannel.id,
          ]),
        );
        expect(platform.scheduled, hasLength(5));

        // Monday 06:30 already passed (it's 06:45) -> scheduled for next Monday (Mar 9).
        final monRoutine = platform.scheduled.firstWhere(
          (c) =>
              c.item.isRoutine &&
              c.item.title == 'Morning' &&
              c.item.weekday == 0,
        );
        expect(monRoutine.exact, isTrue);
        expect(monRoutine.scheduledDate.year, 2026);
        expect(monRoutine.scheduledDate.month, 3);
        expect(monRoutine.scheduledDate.day, 9);
        expect(
          (monRoutine.scheduledDate.hour, monRoutine.scheduledDate.minute),
          (6, 30),
        );

        // Wednesday 06:30 -> this Wednesday (Mar 4).
        final wedRoutine = platform.scheduled.firstWhere(
          (c) =>
              c.item.isRoutine &&
              c.item.title == 'Morning' &&
              c.item.weekday == 2,
        );
        expect(wedRoutine.scheduledDate.day, 4);

        // Monday 07:00 is still ahead today -> scheduled for today (Mar 2).
        final monHabit = platform.scheduled.firstWhere(
          (c) => !c.item.isRoutine && c.item.weekday == 0,
        );
        expect(monHabit.scheduledDate.day, 2);
        expect(
          (monHabit.scheduledDate.hour, monHabit.scheduledDate.minute),
          (7, 0),
        );

        // Calling update again with unchanged data makes zero platform calls.
        final checksBefore = platform.exactCheckCalls;
        final schedulesBefore = platform.scheduleCalls;
        await reminders.update([h1, h2], [r1, r2]);
        expect(platform.exactCheckCalls, checksBefore);
        expect(platform.scheduleCalls, schedulesBefore);
        expect(platform.cancelAllCalls, 0);

        // Clearing removes everything via cancelAll.
        await reminders.clear();
        expect(platform.cancelAllCalls, 1);
        expect(platform.scheduled, isEmpty);
      },
    );

    test(
      'uses inexact mode when exact alarm permission is not granted',
      () async {
        final platform = _FakeReminderPlatform()..exactAllowed = false;
        final reminders = Reminders(
          platform: platform,
          now: () => DateTime.utc(2026, 3, 2, 5, 0),
        );
        await reminders.init();
        final r = routine(
          id: 'r1',
          name: 'Morning',
          startTime: '06:30',
          weekdays: 1,
        );
        final h = habit(id: 'h1', name: 'Run', categoryIds: ['r1']);

        await reminders.update([h], [r]);
        expect(platform.scheduled, hasLength(1));
        expect(platform.scheduled.single.exact, isFalse);
      },
    );

    test(
      'serializes overlapping update() calls so stale alarms from call #1 never survive',
      () async {
        final platform = _FakeReminderPlatform();
        final gate = Completer<void>();
        final call1Entered = Completer<void>();
        var pausedOnce = false;
        platform.onSchedule = (item) async {
          if (!pausedOnce) {
            pausedOnce = true;
            call1Entered.complete();
            await gate.future;
          }
        };

        final reminders = Reminders(
          platform: platform,
          now: () => DateTime.utc(2026, 3, 2, 5, 0),
        );
        await reminders.init();

        final r1 = routine(id: 'r1', name: 'Old Morning', weekdays: 1);
        final h1 = habit(id: 'h1', name: 'Run', categoryIds: ['r1']);
        final r2 = routine(id: 'r2', name: 'New Evening', startTime: '20:00', weekdays: 2);
        final h2 = habit(id: 'h2', name: 'Read', categoryIds: ['r2']);

        // Fire call #1 (pauses mid-schedule on `gate`).
        final f1 = reminders.update([h1], [r1]);
        await call1Entered.future;

        // Fire call #2 while call #1 is still in flight.
        var call2Done = false;
        final f2 = reminders.update([h2], [r2]).then((_) => call2Done = true);
        await Future<void>.delayed(Duration.zero);
        expect(call2Done, isFalse);

        // Release call #1; call #2 must run after it and leave strictly r2's alarm.
        gate.complete();
        await Future.wait([f1, f2]);

        expect(call2Done, isTrue);
        expect(platform.scheduled, hasLength(1));
        expect(platform.scheduled.single.item.title, 'New Evening');
        expect(platform.scheduled.single.item.payload, 'routine:r2');
        expect(platform.cancelAllCalls, 0);
      },
    );

    test(
      'cold-start update preserves unread notifications and avoids cancelAll for unchanged plan',
      () async {
        final platform = _FakeReminderPlatform();
        final r = routine(
          id: 'r1',
          name: 'Morning',
          startTime: '06:30',
          weekdays: 1,
        );
        final h = habit(id: 'h1', name: 'Run', categoryIds: ['r1']);
        final expectedId = routineNotificationId('r1', 0);

        // Seed Android's existing pending notification from before cold start.
        platform.pendingById[expectedId] = PendingReminder(
          id: expectedId,
          title: 'Morning',
          body: 'Run',
          payload: 'routine:r1',
        );

        final reminders = Reminders(
          platform: platform,
          now: () => DateTime.utc(2026, 3, 2, 5, 0),
        );
        await reminders.init();
        await reminders.update([h], [r]);

        expect(platform.cancelAllCalls, 0);
        expect(platform.cancelledIds, isEmpty);
        expect(platform.scheduleCalls, 0);
        expect(platform.pendingById.containsKey(expectedId), isTrue);
      },
    );

    test(
      'switches routine to vibration "none" with enableVibration=false and prunes orphaned channel',
      () async {
        final platform = _FakeReminderPlatform();
        final reminders = Reminders(
          platform: platform,
          now: () => DateTime.utc(2026, 3, 2, 5, 0),
        );
        await reminders.init();

        final h = habit(id: 'h1', name: 'Run', categoryIds: ['r1']);
        final rPulse = routine(
          id: 'r1',
          name: 'Morning',
          weekdays: 1,
          sound: 'chime',
          vibration: 'pulse',
        );
        await reminders.update([h], [rPulse]);
        expect(platform.existingChannels, contains('routine_v1_chime_pulse'));

        final rNone = routine(
          id: 'r1',
          name: 'Morning',
          weekdays: 1,
          sound: 'chime',
          vibration: 'none',
        );
        await reminders.update([h], [rNone]);

        final noneSpec = platform.createdChannels.lastWhere(
          (c) => c.id == 'routine_v1_chime_none',
        );
        expect(noneSpec.enableVibration, isFalse);
        expect(noneSpec.vibrationPattern, isNull);
        expect(platform.deletedChannels, contains('routine_v1_chime_pulse'));
        expect(
          platform.existingChannels,
          isNot(contains('routine_v1_chime_pulse')),
        );
      },
    );

    test(
      'caps scheduled alarms at 450, reports truncatedCount, and avoids retry storm on PlatformException',
      () async {
        final platform = _FakeReminderPlatform();
        final reminders = Reminders(
          platform: platform,
          now: () => DateTime.utc(2026, 3, 2, 5, 0),
        );
        await reminders.init();

        // 100 daily routines = 700 potential alarms.
        final routines = [
          for (var i = 0; i < 100; i++)
            routine(
              id: 'r-${i.toString().padLeft(3, '0')}',
              name: 'Routine $i',
              startTime:
                  '${(i % 24).toString().padLeft(2, '0')}:${((i * 5) % 60).toString().padLeft(2, '0')}',
              weekdays: 127,
            ),
        ];
        final habits = [
          for (var i = 0; i < 100; i++)
            habit(
              id: 'h-$i',
              name: 'Habit $i',
              categoryIds: ['r-${i.toString().padLeft(3, '0')}'],
            ),
        ];

        await reminders.update(habits, routines);
        expect(platform.scheduled.length, lessThanOrEqualTo(450));
        expect(platform.scheduled.length, maxScheduledReminders);
        expect(reminders.truncatedCount, 700 - maxScheduledReminders);
        final status = await reminders.status();
        expect(status.truncatedCount, 700 - maxScheduledReminders);

        // Simulate SecurityException / PlatformException on a new plan:
        // subsequent unchanged update() calls must NOT retry-storm.
        final platform2 = _FakeReminderPlatform();
        var throwsCount = 0;
        platform2.onSchedule = (_) async {
          throwsCount++;
          throw PlatformException(code: 'exact_alarms_not_permitted');
        };
        final r2 = Reminders(
          platform: platform2,
          now: () => DateTime.utc(2026, 3, 2, 5, 0),
        );
        await r2.init();
        await r2.update([habits.first], [routines.first]);
        expect(throwsCount, 1);

        // Repeated unchanged updates (e.g. habit ticks) do NOT retry.
        await r2.update([habits.first], [routines.first]);
        await r2.update([habits.first], [routines.first]);
        expect(throwsCount, 1);
      },
    );

    test(
      'unknown OEM timezone falls back safely so init() still succeeds',
      () async {
        final platform = _FakeReminderPlatform()..timezone = 'Mars/Olympus';
        final reminders = Reminders(
          platform: platform,
          now: () => DateTime.utc(2026, 3, 2, 5, 0),
        );
        await reminders.init();

        expect(reminders.ready, isTrue);
        expect(reminders.timezoneId, tz.UTC.name);
        final r = routine(id: 'r1', name: 'Morning', weekdays: 1);
        final h = habit(id: 'h1', name: 'Run', categoryIds: ['r1']);
        await reminders.update([h], [r]);
        expect(platform.scheduled, hasLength(1));
      },
    );

    test(
      'allowNotifications does not yank to system settings on first denial',
      () async {
        final platform = _FakeReminderPlatform()..notificationsAllowed = false;
        final reminders = Reminders(platform: platform);
        await reminders.init();

        // First tap: requests Android permission cleanly, does NOT open settings.
        final first = await reminders.allowNotifications();
        expect(first, isFalse);
        expect(platform.permissionRequests, 1);
        expect(platform.openSettingsCalls, 0);
        expect(reminders.permissionDeniedOnce, isTrue);

        // Second tap after denial: opens system notification settings.
        await reminders.allowNotifications();
        expect(platform.openSettingsCalls, 1);
      },
    );
  });

  test('reminders asked for before init are scheduled once init finishes', () async {
    // The app starts reminders after its first frame, while the controller
    // asks for them during its start: nothing may be lost in between.
    final platform = _FakeReminderPlatform();
    final reminders = Reminders(
      platform: platform,
      now: () => DateTime.utc(2026, 3, 2, 6, 45),
    );
    final r1 = routine(
      id: 'r1',
      name: 'Morning',
      startTime: '06:30',
      weekdays: 0x05,
      sound: 'sunrise',
      vibration: 'heartbeat',
    );
    final h1 = habit(id: 'h1', name: 'Run', categoryIds: ['r1']);

    await reminders.update([h1], [r1]);
    expect(platform.scheduled, isEmpty);
    await reminders.init();
    expect(platform.scheduled, isNotEmpty);
  });
}
