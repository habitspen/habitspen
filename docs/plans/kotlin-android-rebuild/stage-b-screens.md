# Stage B: the screens

Written 23 Dec 2026. What each screen of [Stage B](stage-b.md) does, taken from the Flutter source of `4.1.0+42`. Slices, controls, movement and tests are in [stage-b.md](stage-b.md). Files are under `frontends/mobile/lib/ui/`. **Where this file gives no number or text, the named source file does; copy it, never invent it.**

---

## 1. For Every Screen

**Shape** ([02b §3.3](02b-coding-standards-and-slop-ban.md#33-screen-state)): `<Name>Screen` with its ViewModel, `<Name>Content` that only draws, one `UiState`, one sealed `Event`. The `UiState` holds finished texts and figures, so drawing works nothing out.

**Texts** go to the module's `strings.xml`, word for word, with `<plurals>` where Flutter writes "1 habit / 2 habits". The curly `’` and the dots `·` stay.

**Refusals** are shown by `:core:ui`'s `refusalText(problem)`, the same sentence everywhere:

| Problem | Text |
|---|---|
| 512 active habits, adding | You can have up to 512 active habits. Archive or delete one to add a new one. |
| the same, restoring | … Archive or delete one to restore this one. |
| 1,024 habits | You can have up to 1,024 habits, archived ones included. Delete a habit to add a new one. |
| 128 Routines | You can have up to 128 routines. Delete a routine to add a new one. |
| 128 Groups · stored Groups | You can have up to 128 groups. Delete a group to add a new one. · This phone holds *N* groups, deleted ones included, which is the most it can store. |
| Group name | Type a name for the group. · A group name can be up to 40 characters. · "Completed" is used for done habits on Today. Choose another name. · You already have a group called Health. |
| days can't change (K7) | [03b §2.3](03b-domain-rules-spec.md#23-schedules-normalize-change-shorten) |

A write that fails (`WriteResult.Failed`) has no text in Flutter. Here the screen keeps what the person typed and says *"Couldn't save. Try again."*, or on a full phone *"Your phone is out of space. Free up some space, then try again."* (choice C23).

**360 × 640 dp with text at 2×:** nothing is cut off, overlaps or can't be reached. Rows grow, button rows wrap, habit names take two lines and then end in `…`. Content ends above the bar.

**TalkBack:** every control has the label Flutter gives it (`semanticLabel` in the source), its state (done, on, selected, expanded) and at least 48 dp. What is done by dragging also has custom actions. Drawings without meaning are silent. Headings are marked as headings.

**Keyboard:** the field in use stays visible above it. **Done** closes it. It never opens by itself when an editor opens.

**No loading picture in this stage:** the splash stays until the data is there. The grey placeholders and *"Downloading your data…"* belong to the first sync (Stage E).

**Error state:** if the store can't open the database, the whole app shows Stage A's *can't open* screen with **Try again**. Today has no error text of its own.

---

## 2. Today

Source: `today_screen.dart`, `today_view.dart`, `today_week_header.dart`, `today_carousel.dart`, `today_habit_grid.dart`, `today_celebration.dart`.

### 2.1 State and events

| `TodayUiState` | Holds |
|---|---|
| `day`, `today`, `isFuture` | the day shown; "following today" is kept in the ViewModel |
| `header` | month name, score or none, perfect, perfect-day streak, celebration number |
| `week`, `weeks: IntRange`, `earliestMonth` | seven `WeekDay`s (letter, number, score, crown, spoken text), how far the strip goes |
| `routines`, `currentRoutine` | cards as §2.4, index of the one whose time it is |
| `parts` | not-done Tiles without Group, each Group with something left, Completed, with their folds |
| `empty` | none, rest day, or no habits |
| `mode` | normal, create menu, Edit layout |
| `message` | toast with or without Undo |

Events: `PickDay`, `ShowWeek`, `BackToToday`, `Tick`, `SetPercent`, `SetAvoid`, `UndoClear`, `FoldCompleted`, `FoldGroup`, `EnterEditLayout`, `LeaveEditLayout`, `MoveTile(id, before/after)`, `ResizeTile`, `OpenMenu`, `CloseMenu`, `MessageShown`. Opening an editor is a lambda, not an event.

**The clock.** At every full minute while visible, and on resume, the ViewModel looks at the time again: countdowns move, and at midnight or in a new time zone a person who was on today is on the new today; someone looking at another day stays there. The celebration is reset then.

**Changing the day** fades and lifts in (240 ms, 10 dp) only the parts that look different: Routine cards, Tiles, footer, each compared with what was shown.

### 2.2 Header, week strip, calendar (T-01 to T-04)

- **Header:** the short month with its accent stop (`Dec.`); a month change rolls: the old name is gone half-way, then the new one comes. **Today** pill (*"Back to today"*) only when away from today or its week. Calendar button 44 dp, *"Open / Close month calendar"*. Score ring 56 dp: number without `%`; spoken *"Daily score 75 percent"*, *"No habits due"*, *"Not started yet"*.
- **Week strip:** Monday to Sunday, one pill 42 × 54 per day, shrinking on narrow phones, crown row above it. The strip follows the finger week by week. **Browsing picks no day:** a day is selected only by a tap, and only the week that holds it shows it. The picked day fades over in 180 ms, growing from 0.92.
- **How far:** back to the week of the first habit's start (53 weeks at least, never before 1 Jan 2000), ahead 4 weeks, or to a chosen day further on.
- **Spoken day:** *"Sunday November 15, score 80%, perfect day, today"*, ahead *", planned"*; with the year when it isn't this one.
- **Calendar:** unfolds in 400 ms in the strip's place. **Always six rows,** so its height never changes. Months slide; ‹ › say *"Previous / Next month"*. A tap on a day keeps it open; **Today** brings both back. Earliest month: 11 months back, or the first habit's start.
- **Past days** can be ticked like today. **Future days** show what is planned, take no ticks, and say *"Future days are view-only previews."* under the strip.

### 2.3 Tiles (T-06 to T-11, T-14)

- **Grid:** two columns, 18 dp from the edges, 12 dp apart. A wide Tile fills a row. Small Tiles are packed densely, as `packHabitGridRows` does: a small Tile waiting for a partner gets the next small one, even past a wide Tile. `packTiles` in `:core:ui` is a pure function with Flutter's cases as tests.
- **Every Tile:** the habit's icon box (44 dp; 36 dp on small Tiles under 380 dp of screen; under 340 dp the name goes below it), name on at most two lines, the flame with the streak, and its control. Tapping a Tile's body would open the Habit page (Stage C).

| Type | Control | Rules |
|---|---|---|
| Check-off | tick circle, 40 dp | tap on, tap off |
| Percentage | bar 28 dp drawn, 48 dp to touch | the fill follows the finger exactly, the number moves in steps of 5, a light tick every 10%; let go: glides to the step in 180 ms. **0% clears the entry.** TalkBack: *"… progress"*, up and down by 5 |
| Avoid | **Clean \| Slip** pill | tapping the active half clears it. Slip gives a stronger tick and soft stripes behind the Tile |

- **Second line on wide Tiles:**

| Type | Text |
|---|---|
| Check-off, Percentage | *"12-day streak · weekdays"*, or the description, or the days alone |
| Avoid with a streak | *"12 days clean · best 30"* |
| Avoid, something this week | *"3 of 5 clean this week"* |
| Avoid, nothing yet | *"Ready for today"* on today, else the days |

  The exact rule, per type and size, is `buildTodayHabitTiles`; port it with `today_view_test.dart`.
- **Streak:** on today it counts what is ticked now (`liveHabitStreak`). The number rolls 120 ms after the tick. The flame lights in 700 ms and goes out in 450 ms. Unlit it is grey at reduced opacity.
- **Order:** not-done Tiles first, without a heading: ungrouped ones, then each Group that has something left under its heading. Then **Completed** with its fold arrow, Tiles in Group order, no Group headings. Folds are kept on this phone; Today's and Tiles' folds are separate. Future days have no Completed section.
- **A Tile that gets done** stays 350 ms where it is, so tick and flame can be seen, then glides to Completed (650 ms) while the others close up. Un-ticked it goes back in 550 ms. Un-ticked within the 350 ms it doesn't move at all.
- **Undo (T-14):** clearing an entry that had a note says *"Cleared Drink water and its note"* with **Undo** for 6.5 s, which brings value and note back. Without a note nothing is said.
- **Empty (T-17):** *"Rest day — nothing scheduled"* or *"No habits yet — add your first habit"*, then **Create habit** and *"Write about today"*, centred, without a box.
- **Footer:** *"Write about today · 2"* pill, not on future days (the journal comes with Stage C).

### 2.4 Routine cards (T-05)

- **Carousel:** cards 82% wide, side cards at 0.96 and 72% opacity. It opens on the Routine whose time it is, or the next one; ticking never moves it. A new day centres again.
- **Card:** icon, name on up to two lines, state pill (*Done* · *3 left* · *Starts in 25 min* · *Later* · *No habits*), start and end time with one shared AM/PM and the duration, or **Any**; *"2 of 5 habits"* or *"No habits due"*; **Tap to open / Close** with an arrow.
- **Open:** the due habits as rows with their icon and a 32 dp tick, folding open over 320 ms, closed in 220 ms; the carousel's height follows the card. The card's time opens the Routine editor.
- **Countdown** texts from `formatStartsIn`: *"Starts now"*, *"Starts in 25 min"*, *"Starts in 2 h 10 min"*.
- **Dots** in the middle, the active one wider; **Current** beside them on today only: slides to the Routine whose time it is (380 ms for one card, at most 650 ms). With many Routines the dots scroll and never run into the button.
- At its last card a swipe goes on to the Tiles tab.

---

## 3. Today's Modes

**Create menu (T-16).** Round **+**, 56 dp, bottom right above the bar. A tap turns it 45° into ×, tints the page (no blur) and opens a 268 dp menu in 260 ms: **Routine** *"Habits for a time of day"*, **Habit** *"Something to do or avoid"*. × , the page and Back close it. There is no third entry.

**Edit layout (T-12).** Opened by its button beside the *"Habits"* heading or by holding a Tile (Android's normal long press, 500 ms).

1. Tiles wobble by half a degree, neighbours against each other. The wobble moves a layer; nothing is drawn again.
2. Each Tile has a round badge at its top right: *"Make Drink water compact / wide"*.
3. After resting 180 ms on a Tile it lifts and follows the finger; a quick swipe scrolls the page instead. Others make room in 260 ms. Near the top or bottom edge the page scrolls by itself.
4. **A Tile stays in its own part:** not done or Completed, and its own Group. It can't be held over another part either.
5. TalkBack: *"Move Drink water earlier"* and *"later"*, in the same bounds.
6. No ticking, no tab swiping. The **+** gives way to a **Done** pill. Back ends it too.
7. **The order is one for the whole app** (Habit order), so a move changes the Tiles tab as well. A move among the day's Tiles leaves habits that aren't due today where they are.

A swap may not flip back at once: `today_habit_grid.dart` waits 150 ms and 16 dp. Port both, or Tiles flicker under the finger.

**Celebration (T-18).** When a tick takes **today** from less than perfect to perfect: 3 rings, 5 embers and a flame at the ring's corner, 1.3 s, a stronger vibration, and *"5-day streak · 100% today"* (or *"100% today!"*). The flame then stays lit and still (`flickerOn` is `false` in the source). Un-ticking and ticking again celebrates again. With **Celebrate perfect days** off, or `Fades` / `None`, only the normal tick is felt and the flame simply shows.

---

## 4. The Tiles Tab

Source: `habits_screen.dart`, `group_ui.dart`, `today_timeline.dart`.

| `TilesUiState` | Holds |
|---|---|
| `pane` | Habits or Routines |
| `parts` | ungrouped habits, then every Group, empty ones too, with folds |
| `archived`, `archivedOpen` | |
| `routines`, `routinesLine` | rows; *"3 routines · next Midday reset at 1:00 PM"* |
| `mode` | browse, Group mode (selected habits), Reorder |
| `ask` | none, *Move to* sheet, name sheet (new or a Group, with its problem) |
| `timeline` | today's stops |
| `message` | toast |

- **Header (TL-01):** *"Tiles."*, below it *"12 active habits"* or the Routines line, and a **+** that says *"New habit"* or *"New routine"*. When a limit is reached, **+** shows the refusal instead of opening an editor.
- **Switch:** **Habits | Routines**, 52 dp; its knob follows the finger while the panes are swiped. Past the outer edges the swipe goes on to Today or Journal. Off in Group mode and Reorder.
- **Habit row (TL-02):** icon, name, *"Weekdays · Check-off · Morning, Evening · 8:00 AM"*, importance as one to three dots, arrow. A tap opens the editor.
- **Group mode (TL-04):** **Group** button → *"Select habits to group"* and **Done**. A tap selects a row (round mark). *"Move 2 to a group"* floats above the bar once something is selected.
  - Sheet *"Move 2 habits to"*: **New group…**, every Group, **No group**. Afterwards *"Moved 2 habits to Health"* or *"Moved 2 habits out of their groups"*; the selection is empty, the mode stays on, a folded target opens.
  - The pencil on a heading opens *"Edit group"*: rename, or **Delete group** → *"Delete the group Health?"* with *"Its 3 habits stay, without a group."* / *"Its habit stays, without a group."* / *"It has no habits."*; **Delete group** or **Keep it**. Archived habits are counted. Then *"Deleted the group Health"*.
- **Reorder (TL-03):** hint *"Drag a habit or a group, or use the arrows. Today follows this order."* (without Groups: *"Drag a habit, or use the arrows. …"*). Handles, and ↑ ↓ for each row and heading. A habit dragged past a heading joins that Group; a dragged heading folds and takes its habits along. Each finished move is saved at once. `reorderLines` and `reorderResult` from Stage A decide the result.
- **Empty:** *"No habits yet"* with *"Add your first habit to start tracking your daily score and streaks."*, or *"All habits are archived"* with *"Restore one below, or start a new habit."*; both with **New habit**. An empty Group says *"No habits"*.
- **Archived (TL-06):** *"Archived · 3"* folds. Rows say *"History and streaks kept"* and have **Restore** → *"… restored"*, back into its Group.
- **Routines (TL-07):** *"6:30 – 8:00 AM · 4 habits · rings weekdays"*, *Muted* with no days, *"Won’t ring without habits"* without habits. A Routine whose habits due today are all done is shaded with a check. Below: a dashed **New routine** button and the sentence that explains Routines.
- **Today’s timeline (TL-08)** stands under both panes: *"Every routine in time order, with its habits to tick."* or *"No routines scheduled for today."*. Time on the left, a rail with a dot, name, state pill and a chip per habit, which ticks it: 100 on, cleared off, for every type. Un-ticking one with a note offers **Undo** (*"Cleared Drink water"*). It moves with the clock like Today's cards. No celebration here.

---

## 5. The Habit Editor

Source: `habit_form_screen.dart`, `hp_form_parts.dart`.

**State:** the draft (all fields, in `SavedStateHandle`), the habit it began from, Routines and Groups to choose from, *More options* open or not, `ask` (none, discard, delete, new Group), `error`. Events: one per field, `Save`, `RequestClose`, `Archive`, `Delete`, `ConfirmDiscard`, `ConfirmDelete`, `KeepEditing`.

**Order of the sheet:** *New habit / Edit habit* with **Cancel** and **Add / Save** · live preview · Name · Type · Icon · Colour · Days · **More options** · for an existing habit **View history & stats**, **Archive habit** (*"Hides it from Today. History is kept."*), **Delete habit**.

| Field | New habit starts with | Rules |
|---|---|---|
| Name | empty, hint *"e.g. Stretch for 10 minutes"* | trimmed, 1–100 code points; typing stops at 60 for a name that isn't longer already; past 60: *"Longer than 60 characters. You can keep it or shorten it."* |
| Type | Check-off | locked afterwards: *"Can’t be changed. Make a new habit instead."* |
| Icon | sun | 11 Icon sets in a row of chips that opens on the picked one; an automatic icon shows as picked |
| Colour | blue | 5 + 4 |
| Days | every day | none picked: *"Pick at least one day."* and no saving |
| Description | empty, *"A short cue or goal (optional)"* | typing stops at 100; up to 2,000 kept |
| Importance | Medium | Low, Medium, High with *"Counts 2× in your daily score."* |
| Group | No group | No group · every Group · **New group**, which asks for a name; the Group is made when the habit is saved |
| Routines | none | chips with their time; *"No routines yet."*; *"Reminded with Morning at 6:30 AM."* |
| Reminder | off, 8:00 AM | *"Its own reminder"*: *"At 8:00 AM on its days"*, *"Off"*, *"Off · its routine reminds you"* |
| Tile size | **wide** | not in the editor; changed in Edit layout |

- **More options** says what is inside: *"Medium importance · no routine · no reminder"*.
- **Add / Save works only when** the name and the days are valid and something changed. For a new habit, a typed name is what counts as changed.
- **Closing with changes** (Cancel, Back, scrim, swipe) asks *"Discard unsaved changes?"* (E-06). Back while a card shows closes the card.
- **Afterwards:** *"Stretch added"*, *"Habit saved"*, *"Stretch archived"* with **Undo** (which can be refused at the limit), *"Stretch deleted"*.
- **Delete** asks *"Delete Stretch?"*: *"Its logs, notes and streaks are removed from Habits Pen. This can’t be undone. Archive it instead to keep its history."*; **Delete habit** or **Keep it**. Its journal entries stay, without the link.
- **Days changed** count from today on; earlier days keep theirs (K7). If that isn't possible any more, everything stays in the editor and the sentence of [03b §2.3](03b-domain-rules-spec.md#23-schedules-normalize-change-shorten) shows in the error line; the other changes can be saved once the days are put back.
- **A Routine or Group deleted meanwhile** disappears from the draft without counting as a change.
- **The sheet opens fast:** the part below the fold arrives when the sheet is half-way up, in a 220 ms fade. Only if the A01 needs it.

---

## 6. The Routine Editor

Source: `collection_sheet.dart`. Same frame, guard and header as §5, *New routine / Edit routine*.

**Order:** preview card (name, days badge, times, up to 8 habit icons and *"+3"*, sound line or *Muted*) · Name · Time · Habits · Icon · Colour · **More options** (only with a start time) · **Delete routine**.

| Field | New Routine starts with | Rules |
|---|---|---|
| Name | empty, *"e.g. Evening reset"* | 1–60 code points; typing stops at 40 |
| Start time | on, 7:00 PM | off = *"Any"*: *"Off · no reminder"*; it also turns the end time off |
| Habits | none | active habits as tiles in two columns, *"3 picked"*; *"No habits yet. Add some first."*; *"Pick a habit for this routine to ring."* Archived members stay members, unseen |
| Icon | Auto | Auto and 20 in one grid; Auto follows the start time |
| Colour | yellow | |
| End time | off; one hour after the start when turned on | shows *"8:00 PM · 1 h"*; may be past midnight |
| Rings on | every day | none: *"No days picked · it won’t ring."* |
| Sound | Flutter's default | 5 rows with their words; the play buttons come with the reminders in Stage D and aren't shown until then |
| Vibration | Flutter's default | 5 choices; picking one doesn't buzz until Stage D, so *"Buzzes when picked"* is left out until then |

- **More options** line: *"until 8:00 PM · weekdays · Chime · Pulse"*, or *"won’t ring"*.
- **No start time:** days, sound and vibration keep their stored values and don't count as changed.
- **Afterwards:** *"Evening added"*, *"Routine saved"*, *"Evening deleted"*. **Delete** asks *"Delete Evening?"*: *"Its habits stay on Today; they just won’t ring together any more. This can’t be undone."*
- Saving writes the Routine and only the habits whose membership changed, together.

---

## 7. Welcome

Source: `welcome_screen.dart`, `welcome_preview.dart`. Shown on a phone that has never been past it (`welcome_seen` absent and no account).

**State:** `starting`, and the preview's own small state (two habits, ticked or not). Events: `StartWithoutAccount`, `LogIn`, `TickDemo`.

- **From the top:** logo and name · the live preview · *"One small habit / a day."* · *"Tick it off, watch your day fill up, and write a line about how it went."* · **Start without an account** (56 dp, black, orange arrow; *"Setting up…"* while it works; a second tap does nothing) · **Log in or sign up** (52 dp).
- **Short phones** use the compact sizes of the source; what still doesn't fit is scaled down, so both buttons are always on the screen. Text at 2× included.
- **The preview** is made of Today's own parts (`:core:ui`): month, score ring, week strip, and the Tiles *Drink water* and *Read 10 pages*. It is scored by the real rules and touches no database. A 6 s demonstration ticks both, shows **Perfect day** and starts over; the first touch ends it for good and the person can tick by themselves. With `Fades` or `None` it doesn't play.
- **Start without an account** calls `startGuest()` and moves into Home (420 ms).
- **Log in or sign up** shows the *not built yet* line until Stage E.

---

## 8. Look Hardest At

For CHECK, and for the comparison in B8:

1. **Drag and swipe on the A01** with the heavy sample: bar, week strip, tabs from inside the cards, Edit layout across a page scroll, a second finger during each.
2. **Ticks in quick succession:** two Tiles within 350 ms; the last one that makes the day perfect, un-ticked while it celebrates; a tick at 23:59:59.
3. **Days:** the first day of history, a habit starting today, a day with only archived habits, 29 February, a change of time zone while the app is open.
4. **Many and long:** 128 Routines' dots, 128 Groups, a 100-character name, a name of emoji, names in Arabic script.
5. **2× text on 360 × 640** in both editors and Welcome; the largest display size on the A01.
6. **TalkBack** through one whole day: tick, percentage, Slip, Edit layout by actions, Reorder by arrows.
7. **Interrupted:** rotation, a call, or the app closed while an editor has changes, a card asks, or a Tile hangs on the finger.
