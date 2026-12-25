# Stage D: Everything That Rings

Written 24 Dec 2026. What Flutter `4.1.0+42` does with reminders, sounds and vibrations, and how the Kotlin app does it, for [Stage D](stage-d.md), slices D1 to D3 (laptopB). Files are under `frontends/mobile/lib/`. **Where this file gives no number or text, the named source file does; copy it, never invent it.**

Sources: `data/reminders.dart` with `test/reminders_test.dart`, `data/device_feedback.dart`, `ui/collection_sheet.dart`, `ui/habit_form_screen.dart`, `ui/settings_screen.dart` and `ui/settings_cards.dart` (Notifications), `android/app/src/main/` (manifest, `MainActivity.kt`, `res/raw/`).

---

## 1. The Way of a Reminder

```text
 HabitStore.state ─► planReminders (pure) ─► AlarmBook (only what differs) ─► AlarmManager
                                                                                   │ its time comes
                              next week's alarm is set ◄── AlarmReceiver ◄─────────┘
                                                                 └─► notification ─► a tap: stage-d.md §3.1
```

Each reminder is **one alarm for one weekday**, for the next time it is due. When it rings, the receiver sets it for the week after.

---

## 2. What Should Ring (R-01, R-02)

`:core:domain`, package `routine`, `ReminderPlan.kt`. Pure, no Android, no clock.

```kotlin
const val MAX_REMINDERS = 450
sealed interface ReminderTarget { OfRoutine(id: RoutineId) · OfHabit(id: HabitId) }
sealed interface ReminderBody { Names(first: List<String>, more: Int) · TimeForHabit · CheckIn }
sealed interface RingKind { Habit · Routine(sound: RoutineSound, vibration: RoutineVibration) }
data class PlannedReminder(val target: ReminderTarget, val weekday: DayOfWeek, val time: LocalTime,
    val title: String, val body: ReminderBody, val ring: RingKind)
data class ReminderPlan(val reminders: List<PlannedReminder>, val skipped: Int)
fun planReminders(habits: List<Habit>, routines: List<Routine>): ReminderPlan
```

1. **Only habits that aren't archived** count.
2. **A Routine** rings at its start time on each of its ring days on which **at least one of its habits is due** (`currentWeekdays`). Title: its name. Body: the habits due **that** day, in stored order: up to four names joined with ", ", from five on the first three and *" + N more"*. No start time, no ring days, no habit due: silent.
3. **A habit with a reminder time** rings on each day it is due, on its own, also when its Routine rings. Title: its name. Body: *"Time for your habit."*, for an Avoid habit *"Check in: did you stay clean today?"*.
4. **At most 450,** because Android refuses the 501st alarm of an app. Over it: Routines first, then by time, weekday and target; the rest is counted in `skipped`.
5. **It doesn't depend on today.** Whether a day is already done, or has a score, plays no part: today's app rings for a ticked habit too.

**No number from an ID.** Flutter makes a 30-bit number from the first seven characters of an ID, because its plugin wants one; two habits can get the same. Here an alarm is named by a text, its **key**: `habit:<id>:<1–7>` or `routine:<id>:<1–7>` (Monday is 1).

---

## 3. From the Plan to Alarms (R-05)

### 3.1 The types

`:core:reminders`. Public is only what others need:

```kotlin
class Reminders(context: Context, store: HabitStore, clock: Clock, scope: CoroutineScope, io: CoroutineDispatcher) {
    fun start()                                     // follows the store from now on; a second call does nothing
    fun refresh()                                   // on every return to the app
    suspend fun status(): ReminderStatus            // §6
    fun shouldAsk(): Boolean                        // §5.1; true at most once per process
    fun answered(allowed: Boolean)
    val wasDenied: Boolean
}
data class ReminderStatus(val isAllowed: Boolean, val isOnTime: Boolean)
class RingPreview(context: Context, scope: CoroutineScope, io: CoroutineDispatcher)      // §5.2, one in AppGraph
interface ReminderDependencies { val reminders: Reminders }       // HabitsApplication hands out AppGraph's
object ReminderTap { const val EXTRA = "com.habitspen.app.extra.REMINDER" }
```

Inside: `AlarmBook` (what is set, in memory and in its file), `nextRing`, `RingChannels`, `AlarmReceiver`, `SystemChangeReceiver`.

### 3.2 The exact moment

`nextRing(weekday, time, zone, now): Instant`: the first moment **after** `now` that is `ZonedDateTime.of(day, time, zone)` for a day with that weekday, looking at today and the seven days after it.

- **A time the clocks skip:** Java moves it by the length of the gap, so 02:30 rings at 03:30.
- **A time that comes twice:** Java takes the first one. Once that is over, the next is a week later.
- The zone comes from `clock`, which follows the phone (`SystemZoneClock`).

### 3.3 One after the other

All work with alarms, channels and the file runs in `withContext(worker)`, `worker = io.limitedParallelism(1)`, in blocks **without a suspension point**. So two of them can never mix, without a `Mutex`. A block takes the newest snapshot itself (`store.state.value`, which doesn't wait): so two changes at once end in the second, whichever block runs first. Only *waiting* for the store comes before a block.

### 3.4 Setting only what differs

`Reminders.start()` collects `store.state` and looks at three things of a `Ready` snapshot: the lists `habits` and `routines` and the mode, each compared with `===`. **A tick changes none of them, so it costs nothing** ([04 §8.2](04-persistence-and-upgrade.md#82-what-a-write-changes-changeset-and-how-the-next-snapshot-is-made)).

First every key in the book that is no longer planned is cancelled: Android refuses the 501st alarm, and a restored backup can put 450 new ones in place of 450 old ones. Then, for each planned reminder, with `moment = nextRing(…)`:

| Case | What happens |
|---|---|
| set in this process with the same content, moment and exactness | nothing |
| **still on its way:** the book holds a moment that is over, but by less than two hours, it is this reminder's weekday and time, and Android still knows the alarm (`FLAG_NO_CREATE`; after a restart or *Force stop* it doesn't) | the alarm stays; only its texts are renewed. Without the permission for exact times Android may bring it up to an hour late, and setting it anew would swallow today's |
| everything else | set, in place of the old one |

Then the book is written.

- **The book** is a small text file in `noBackupFilesDir`, `reminders.txt`: one line per alarm with key, moment and whether it is exact. Android can't be asked which alarms are set. It holds **no names**. Written to a second file first, then renamed. Missing or unreadable: everything is set anew.
- **The first plan of a process sets everything,** whatever the book says, except what is still on its way. Android forgets an app's alarms after *Force stop* without telling it (choice C37).
- **Shown notifications stay** when alarms change. Only §3.6 takes them away.
- **An alarm** is `setExactAndAllowWhileIdle`, or `setAndAllowWhileIdle` without the permission (`canScheduleExactAlarms`, asked from Android 12 on; before that always allowed), with `RTC_WAKEUP`. The `PendingIntent` is a broadcast to `AlarmReceiver`, immutable, with `FLAG_UPDATE_CURRENT`. Its address is `habitspen:reminder/<SHA-256 of key>`. Samsung logs the address, so the original target belongs only in the extras with the title, finished body, weekday, time, sound and vibration. An update cancels the previous preview's plain addresses before setting replacements.
- **If Android refuses:** exact is tried once more as inexact; any other failure is logged with a constant text and left alone until the plan changes or the app is opened again. Never a loop.

### 3.5 When it rings

`AlarmReceiver` (not exported): `goAsync()`, then in the worker

1. if this process already has a plan, ignore a key or time that is no longer in it. Otherwise take the latest words, sound and vibration from that plan. Without a plan use the delivered extras.
2. make sure the channel is there, show the notification;
3. set the same reminder for its next moment and write the book.

It needs neither the store nor the database, so it also rings if `habits.db` can't be opened. It ends within Android's 10 seconds.

**The notification** (`Notification.Builder`) uses the channel, small icon `ic_stat_habit`, title, body and `setAutoCancel(true)`. Its tag is the SHA-256 of the target, its number the weekday. Another weekday's stands beside it. The tap starts the app with its own launch intent and the extra of [stage-d.md §3.1](stage-d.md#31-the-words-in-a-notifications-intent), immutable, with `FLAG_ACTIVITY_SINGLE_TOP` (an open app gets it in `onNewIntent`). The address uses the same tag, so Android can tell targets apart without printing their IDs. App Lock leaves names visible in notifications as in Fapp.

**While the phone was off:** a reminder whose time passed is not shown afterwards; the next one is a week later. The same as today.

### 3.6 What sets them again

| Event | What happens |
|---|---|
| the app is opened (`start`, after the start animation) | plan and book, §3.4 |
| the app comes back to the front (`refresh`) | nothing, unless the zone, the permission for exact times or a failure since the last time asks for it: then as below |
| restart (`BOOT_COMPLETED`, `android.intent.action.QUICKBOOT_POWERON`, `com.htc.intent.action.QUICKBOOT_POWERON`), app update (`MY_PACKAGE_REPLACED`) | everything is set |
| clock or time zone changed (`TIME_SET`, `TIMEZONE_CHANGED`) | everything is worked out anew and set (choice C35) |
| permission for exact times given (`android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`) | everything is set, now exact |
| the mode becomes signed out (**Delete guest data**; from Stage E signing out) | all alarms cancelled, all shown notifications taken away, the book deleted |

`SystemChangeReceiver` (not exported) does the middle four: `goAsync()`, wait up to 8 seconds for the store to be `Ready`, apply. If the store takes longer, the broadcast is finished in time and the work goes on in `AppGraph.scope` as long as the process lives. `CannotOpen`: nothing.

After a restart nothing rings before the phone has been unlocked once: until then Android doesn't let the app at its files. The same as today.

### 3.7 The manifest of `:core:reminders`

`POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `SCHEDULE_EXACT_ALARM`, `VIBRATE`, and the two receivers with `exported="false"`. They get into the app by merging, so `:app`'s own manifest isn't touched. **Not** `USE_EXACT_ALARM`: Google Play allows it to alarm clocks and calendars only.

---

## 4. Channels, Sounds, Vibrations (R-03, R-04)

| | Habits | Routines |
|---|---|---|
| ID | `habit_reminders` | `routine_v1_<sound>_<vibration>` with the stored words, e.g. `routine_v1_soft_bell_long_wave` |
| Name | Habit reminders | *"Routine · Soft bell · Long wave"* |
| Description | Reminders at the times you set for individual habits | *"Routine reminders (soft bell, long wave vibration)"*, or *"…, no vibration)"* |
| Sound | the phone's own | the WAV, or none for Silent |
| Vibration | the phone's own | the pattern, or off for None |

- Importance *high* for all. Android fixes sound and vibration when a channel is made; that is why each pair has its own.
- **Only channels in use exist:** they are made when a plan needs them, and `routine_v1_…` channels no plan uses are deleted. `habit_reminders` stays once it is there.
- **The sound's address names the file, not its number:** `android.resource://<package>/raw/hp_chime`. A channel keeps the address for good, and numbers change with every build.

| Sound | File | Length | Second line |
|---|---|---|---|
| Sunrise | `hp_sunrise.wav` | 1,350 ms | Four rising tones |
| Chime | `hp_chime.wav` | 1,000 ms | Two bright notes |
| Soft bell | `hp_soft_bell.wav` | 1,250 ms | One warm ring |
| Marimba | `hp_marimba.wav` | 900 ms | A quick wooden roll |
| Silent | — | — | Vibration only |

| Vibration | On, off, on … in ms | Second line |
|---|---|---|
| None | — | Sound only |
| Heartbeat | 120, 80, 220 | Two quick beats |
| Pulse | 150, 150, 150, 150, 150 | Three even buzzes |
| Long wave | 700 | One long buzz |
| Rapid | 60, 50, 60, 50, 60, 50, 60 | Four short taps |

Android's list begins with a pause, so a 0 goes in front. Names and second lines are in `:core:ui` already (`soundName` … `vibrationHint`); channel names are texts of `:core:reminders`, because that module can't see `:core:ui`.

**The files** are copied byte for byte from `frontends/mobile/android/app/src/main/res/`: the four WAV files, `raw/keep.xml` (their names are used as text, so the release build must not remove them) and `drawable/ic_stat_habit.xml`.

---

## 5. In the Editors (D2)

### 5.1 Asking for the permission

Never at a start. **After saving, before the editor closes**, once per process, and only if notifications aren't allowed yet:

| Saved | Asks when |
|---|---|
| a new habit | it has a reminder time, or is in a Routine that rings |
| a changed habit | the reminder time is new (none before), or it joined a Routine that rings |
| a new Routine | it has a start time, ring days and at least one habit that isn't archived |
| a changed Routine | all three are true now and weren't before |

*A Routine that rings* here means: a start time and ring days.

1. `write` in the ViewModel: `Saved`, one of the four cases, and `reminders.shouldAsk()` → the state gets `permission = WANTED`; the outcome waits.
2. The screen sees `WANTED`, sends `PermissionShown` (state `SHOWN`, so a turned phone doesn't ask twice) and starts `ActivityResultContracts.RequestPermission` with `POST_NOTIFICATIONS`.
3. The answer → `PermissionAnswered(allowed)` → `reminders.answered(…)` → the outcome goes out: the editor closes, then the toast comes, **whatever the answer was**.

`shouldAsk()` is false before Android 13, where there is nothing to ask. `HabitEditorViewModel` and `RoutineEditorViewModel` get the parameter `reminders: Reminders`, `tilesEntries` too. The habit was saved before the question, so an app closed by Android meanwhile loses nothing; the open question is kept in the saved state, and the editor then closes instead of saving a second time.

### 5.2 Trying a sound or a vibration (E-05)

```kotlin
class RingPreview { val playing: StateFlow<RoutineSound?>; fun toggle(sound: RoutineSound); fun stop(); fun buzz(vibration: RoutineVibration) }
```

- **Sound:** one `MediaPlayer`, `USAGE_MEDIA` with `CONTENT_TYPE_SONIFICATION`, so it is heard with the phone on vibrate or Do not disturb. Prepared off the main thread. A second one replaces the first; a late *prepared* of a sound that was already stopped plays nothing. `playing` is null again when it ends or fails.
- **Vibration:** `VibrationEffect.createWaveform(pattern, -1)`; `VibratorManager` from Android 12 on. *Vibrate on ticks* in Appearance plays no part.
- **It stops** when the editor is paused, saved, deleted, closed, and when the last ring day is taken away.

**The sound rows:** a tap on the row picks the sound **and** plays it, or stops it if it is the one playing. The new button at the right only plays or stops. Row at least 58 dp, right padding 6 dp instead of 12.

- Button: circle of 44 dp, gives way to 0.93; accent while playing, else surface on the picked row and raised on the others, with a hairline border while not playing; 180 ms. In it a triangle of 14 dp, corners at (0.25, 0.14), (0.88, 0.5), (0.25, 0.86), or the moving bars. TalkBack: *"Play Chime"* / *"Stop Chime"*, a stop of its own beside the row. **Silent has none;** picking it stops what plays.
- **The bars, `HpEqualizer`** (`hp_controls.dart`), new in `:core:designsystem`: three of 3 dp, 2.5 dp apart, corners 2, height 16 dp × (0.35 + 0.65 · sin(π · phase)), each a third further on, 600 ms a round. Standing still with Reduce motion and *Remove animations*: phases 0.2, 0.5, 0.2. It moves while drawing, without recomposing.

**The vibration section** gets *"Buzzes when picked"* at the right of its heading. A tap on one buzzes it, also on the one already picked; None is quiet.

---

## 6. Settings › Notifications (ST-04, D3)

Index row *Notifications* opens it; it shows no value, as today. An ordinary page of [stage-c-screens.md §2.1](stage-c-screens.md#21-index-st-01).

### 6.1 The state

`NotificationsUiState`: `card: ReminderCard` (`CHECKING`, `OFF`, `LATE`, `ON`), `canOpenSettings`, `skipped`, `rows: List<RingRow>`. `card` is read again when the page opens, at every return to it, and after an answer to the question. `rows` and `skipped` (from `planReminders`) follow the store.

Section *"Reminders"* / *"Routines and habit reminders ring on this phone on the days they’re due. Set the times on the Tiles screen."*, then the card: radius 24, padding 16; circle of 40 dp with an icon of 20; title 16 / 700; message 14 / 500, line height 1.4. Changes fade in 260 ms.

| State | Title and message | Icon | Button |
|---|---|---|---|
| `CHECKING` | *"Checking…"* / *"Looking at Android’s settings for Habits Pen."* | refresh, muted | — |
| `OFF` | *"Notifications are off"* / *"Android is blocking notifications for Habits Pen, so nothing will ring."* | bell crossed out, accent; **the card is reversed**, the message at 0.78 | **Allow notifications**; after a no also **Open system settings** |
| `LATE` | *"Reminders may be late"* / *"Android may show reminders up to an hour late to save battery. Allow alarms and reminders for Habits Pen to get them on time."* | clock, accent text colour | **Allow on-time reminders** |
| `ON` | *"Reminders are on"* / *"Reminders arrive at the time you set on each habit and routine."* | bell, the green for good | — |

- Notifications off wins over late.
- **Allow notifications:** asks Android; after a no in this process it opens Android's page instead (`ACTION_APP_NOTIFICATION_SETTINGS`), as does **Open system settings**. Before Android 13 nothing can be asked, so the first tap counts as a no.
- **Allow on-time reminders:** `ACTION_REQUEST_SCHEDULE_EXACT_ALARM` for this app; if the phone has no such page, the app's own page in Android's settings.
- More than 450: *"Android allows up to 450 scheduled reminders at once. 50 later reminders were skipped."*, 14 / 600 in the accent text colour, on the reversed card in the accent.
- Buttons are the tonal pills of Settings, 14 dp above, 8 dp between them. Colours of the circle: raised with a hairline; on the reversed card the background colour in dark themes and `0xFF262626` in light ones, without a line.

### 6.2 What rings

Section *"What rings"* / *"Everything that can remind you."* One card, padding 6.

- **Rows:** each Routine with a start time, ring days and a habit that isn't archived; each such habit with a reminder time. Sorted by time, Routines before habits, then by name in small letters.
- Row at least 60 dp, padding 12 and 8: time 18 / 600 in the display font, at least 78 dp wide, *"AM"* 14 / 600 muted · dot of 10 dp in its colour · name 15 / 700, one line · *"Routine · Chime · weekdays"* or *"Habit reminder · every day"* 14 / 500 muted, two lines (`daysPhrase`) · chevron 16 dp. A line between rows, 12 dp in. TalkBack: *"Edit Morning, 7:00 AM, Routine · Chime · weekdays"*.
- A tap opens **that** editor over the page; the list is right again when it closes.
- **Empty:** *"Nothing is set to ring yet. Turn on a reminder on any habit or routine."*, 15 / 500 muted, padding 16.
- Below, 12 dp: the outlined pill *"Change times on Habits"*, which closes the page and shows the Tiles tab. The word *Habits* is today's text.
- With 1,024 habits the list can be long: rows are items of the page's lazy list.

`NotificationsLinks(onEditHabit, onEditRoutine, onOpenTiles)`; `:app` connects them through `PageStack` as in [stage-c.md §3.5](stage-c.md#35-doors-and-rooms). `settingsEntries` gets `reminders: Reminders`.

---

## 7. Tests

| Test | Holds |
|---|---|
| `ReminderPlanTest` | every planning case of `reminders_test.dart`: due days, four and five names, muted, *Any*, empty, archived, Avoid, habit and Routine together, 450 and one more; the numbers from IDs fall away |
| `NextRingTest` | before, at and after the minute; Sunday to Monday; Berlin 28 Mar 2027 02:30 → 03:30 and 31 Oct 2027 02:30, first time only; a zone without clock changes; a day a zone left out (Samoa, 30 Dec 2011) |
| `AlarmBookTest` | write and read back; torn, empty and foreign lines; only what differs is set; a changed time replaces; a removed habit is cancelled |
| `RemindersTest` | a tick, a note and a changed theme make no call to Android; the first plan sets everything; an inexact one still on its way survives opening the app, and only for two hours; exact ↔ inexact; Android refusing one, refusing all, no loop; two changes at once end in the second; signing out clears |
| `RingChannelsTest` | IDs, names, sound address, patterns; unused ones deleted; a Routine that changes its sound |
| `ReceiversTest` | the ring shows the right words and sets next week's; one that is no longer planned stays quiet; each event of §3.6; a store that never gets ready ends in time |
| `ReminderManifestTest` | the merged manifest: exactly the four permissions of §3.7 and that of the lock, no `USE_EXACT_ALARM`, receivers not exported; the three backup settings; WAV files equal to Flutter's |

Robolectric's shadows stand in for Android's services: no interface is written for them ([02b §5](02b-coding-standards-and-slop-ban.md#5-interface-allowlist)).

---

## 8. Trying It on a Phone

`P=com.habitspen.app.next`. Everything changed here is put back at the end.

| To see | Command |
|---|---|
| which alarms are set, and when | `adb shell dumpsys alarm`, then look for `$P` |
| channels and shown notifications | `adb shell dumpsys notification --noredact`, the same |
| permission taken and given back | `adb shell pm revoke $P android.permission.POST_NOTIFICATIONS`, `pm grant …` (Android 13 and newer) |
| exact times refused and allowed | `adb shell cmd appops set $P SCHEDULE_EXACT_ALARM deny`, then `default` (Android 12 and newer) |
| sleep mode | `adb shell cmd deviceidle force-idle`, afterwards `unforce` |
| battery saver | by hand, with the switch in Android's settings. **Not with `settings put global low_power 1`:** on the A15 that starts Samsung's *Maximum power saving*, which stops and pauses most apps, and `low_power 0` doesn't bring them back. Only that switch does, on and off again |
| *Force stop* | `adb shell am force-stop $P`, then open the app |
| another time zone | by hand in Android's settings; note the old one first, *automatic* back on afterwards |

**Which phone can show what:** the A01 has Android 12 (`ro.build.version.sdk` 31): exact times can be refused there, but the question about notifications doesn't exist (that needs 33). There `OFF` is made by hand, by switching the app's notifications off in Android's settings. The question itself needs the A15: *Not run* on laptopB.

**Measured on the A01, in the log:** the first plan with 450 alarms (a backup with 65 habits that all ring daily, made by the new size `reminders` of `make_sample_backup.py`) within 1.5 s and never on the main thread; a tick with the same data makes no call; the app's start isn't slower than before D1.
