# Stage F: the walk

Every row of [01 §6](01-charter-and-parity.md#6-parity-inventory), looked at with **Kapp** (5.0.0) beside **Fapp** (4.1.2). How it is done is in [stage-f-compare.md §1](stage-f-compare.md). The differences and their numbers are in [stage-f-walk-differences.md](stage-f-walk-differences.md).

**A15 column:** BUILD chat 1, 26 Dec 2026, both apps as guests with the same sample. **A01 column:** BUILD chat 3, 27 and 28 Dec 2026, a shorter walk the owner asked for, Kapp beside Fapp 4.1.0 as guests. Its *Not run* rows were done in [CHECK + FIX](../../logs/work/2026-12/2026-12-28-kotlin-stage-f-check-fix.md), 28 Dec 2026: the account rows in a disposable debug copy against a throwaway server on the PC.

*same* · *repaired* (number) · *told* (K or C number) · *open* (number).

## Shell, look & shared rules

| Row | A15 | A01 | How it was seen (A15) |
|---|---|---|---|
| SH-01 | same | same | filmed a cold start of each; the same 260 ms hold and 780 ms move in both codes |
| SH-02 | repaired (7); open (88) | same | bar beside bar in Light, Dark, Black; drags short, past half-way, out and back, flicked |
| SH-03 | same | same | filmed a tab swipe and a far-tab tap; Tiles kept its scroll |
| SH-04 | same; open (83) | same | Back step by step from a Settings page and the Habit page; swipe back filmed with gestures |
| SH-05 | open (40) | repaired (89) | Appearance cards and every tab in all four themes |
| SH-06 | same | same | Orange; the four accent circles in Appearance |
| SH-07 | repaired (64) | same | filmed Light to Dark in both, read both curves |
| SH-08 | repaired (1–3, 66) | repaired (101) | titles, line breaks and weights on every screen |
| SH-09 | same | same | habit and routine icon pickers, group strip |
| SH-10 | repaired (81); open (82) | same | filmed tab, sheet, card and tick under Reduce motion and Remove animations |
| SH-11 | repaired (8, 18, 21, 24, 54, 59, 68, 73, 75, 86); open (55) | same | sheets (also sideways), question cards, toasts, a toast filmed; slow drags and flicks timed, Cancel with the keyboard up |
| SH-12 | repaired (77, 78); open (79) | same; TalkBack on: Not run (needs an ear) | names TalkBack reads on Today, habit editor, writer; TalkBack on once; 48 dp; contrast by ContrastTest |
| SH-13 | same | same | month names on Today, Journal, Stats, habit page |
| SH-14 | same | same | asked the phone: 90 Hz at home, 60 Hz with either app in front |
| SH-15 | same | same | tapped a Water reminder in Kapp: its Habit page; Fapp's rule read in its code (its release sets no reminders) |
| SH-16 | same | same | sent a memory warning with each in front: the page and its data stayed |
| SH-17 | same | same | tests: ScoringCasesTest runs the shared scoring cases; scores match on screen |
| SH-18 | same | same | tests: RoutineCasesTest runs the shared cases; Current card seen in both |
| SH-19 | same | same | tests: GroupsTest; names and order seen on Tiles and Today |
| SH-20 | same | same (tests) | tests: LimitsMatchServerTest holds them to the server's numbers |

## Today

| Row | A15 | A01 | How it was seen (A15) |
|---|---|---|---|
| T-01 | same | same | header, score ring 0, Month calendar button |
| T-02 | same | same | swiped to last week, picked past and future days |
| T-03 | same | same | month opened, 10 Dec picked, Today brought it back |
| T-04 | same | same | 24 Dec ticked view, 27 Dec view-only line |
| T-05 | same | same | routine cards, dots, Current pill, countdown text |
| T-06 | same | same | two columns of wide and compact tiles |
| T-07 | same | same | filmed Morning run ticked, frame by frame |
| T-08 | same | same | dragged Water and Read along their bars |
| T-09 | same | same | tapped Clean on No phone in bed |
| T-10 | same | same | folded and unfolded Completed after two done |
| T-11 | open (63) | same | Group headings, a fold filmed in both |
| T-12 | same | same | Edit layout: size buttons, Done, group headings |
| T-13 | same | same | Morning run's Tile opened its page, Back to Today |
| T-14 | same | same | un-ticked Morning run with a note, then Undo |
| T-15 | same | same | Write about today pill under the tiles |
| T-16 | open (76) | open (76) | menu with Routine and Habit, + turned to × |
| T-17 | same | same | restored an empty backup: Today, Tiles, Routines, Journal, Stats |
| T-18 | same | same | filmed the last tick of the day in both |
| T-19 | same | same | not on screen: card compared with hp_theme.dart line by line, UpdateRequiredCardTest |
| T-20 | same | tests only | not waited for: midnight test, minute timer read in both codes |

## Tiles, editors & Habit page

| Row | A15 | A01 | How it was seen (A15) |
|---|---|---|---|
| TL-01 | same | open (105) | title, count, Habits / Routines switch, + button |
| TL-02 | open (74) | open (93) | rows with type, routine, reminder and dots; also at 2× text and largest display size |
| TL-03 | repaired (56) | same | filmed a row dragged past another, arrows, Done |
| TL-04 | repaired (57) | same | ticked two habits, opened a group's sheet |
| TL-05 | repaired (23); open (37) | same | Rename group sheet and the delete card |
| TL-06 | same | same | opened Archived, tapped Restore, toast, habit back in its Group |
| TL-07 | same | same | three routines with time, habits and ring days |
| TL-08 | same | open (95) | Today's timeline under Routines |
| E-01 | repaired (16, 17, 34, 75); open (41, 71) | repaired (103) | New habit sheet top to bottom |
| E-02 | repaired (11, 33); open (41) | open (99) | More options opened and read |
| E-03 | repaired (60) | same | scrolled the foot, Delete card, Archive, toast |
| E-04 | repaired (33, 34, 42, 47) | repaired (91) | New routine sheet, time stepper, habit tiles |
| E-05 | repaired (33) | same | routine More options: days, sounds, vibrations |
| E-06 | same; open (87) | same | typed in the name, Back: Discard card; Back with the keyboard up |
| H-01 | same | same | archived habit's page: Tiles back label, Edit, banner, Restore |
| H-02 | repaired (10, 43) | same | Water's four tiles |
| H-03 | same | open (49) | swiped to November and back, legend and due-day count |
| H-04 | repaired (52, 53) | same | picked today, added a note, saved, read it in the panel |
| H-05 | repaired (25, 51) | same | bars and linked entries, Morning run's page |

## Journal & Stats

| Row | A15 | A01 | How it was seen (A15) |
|---|---|---|---|
| J-01 | repaired (32, 50) | same | Journals sheet and New journal |
| J-02 | same | same | search, Filter sheet, picked Dreams, still picked after reopening |
| J-03 | same | same | day headers with score, rows, jump button both ways |
| J-04 | repaired (22) | same | entry sheet of yesterday's first entry |
| J-05 | repaired (29, 30); told (35) | repaired (103); open (97) | writer, its panels, date, discard |
| J-06 | repaired (19, 31); open (38) | same | Prompts panel and My prompts |
| S-01 | repaired (4, 12); open (70) | open (70) | four tiles with 0, 69 %, 70 %, 11 days |
| S-02 | same | same | tapped 2 Dec: ring, day line, Open day to Today on that day |
| S-03 | repaired (62, 65) | same | 30 days chart, a finger held on it |
| S-04 | same | open (93) | completion card, tapped Morning run to its page and back |
| S-05 | repaired (25, 28) | same | mood rows and labels |

## Settings, account & guest

| Row | A15 | A01 | How it was seen (A15) |
|---|---|---|---|
| ST-01 | repaired (13, 14); open (70) | same | guest card and seven rows |
| ST-02 | same | same | Kapp signed in to a test server: name saved, email change to Check your new inbox, password changed, Sign out and Delete card; Fapp's words checked in its code (its release build can't reach that server) |
| ST-03 | repaired (67, 72, 80); open (74) | same | theme cards, accents, motion switches; also at 2× text and largest display size |
| ST-04 | told (36) | told (36) | permission card and What rings |
| ST-05 | same | same | Lock switch opens Android's own window; sign-in emails card, 2 devices, sign out one and all others, 5 newest events, Show all activity |
| ST-06 | same | repaired (90) | Synced, Offline and 1 change waiting; export opens the save window; import preview, Merge or Replace all with Confirm replace; refused changes not seen on screen (RefusedRowsTest) |
| ST-07 | same; open (85) | same, guest part only | Address, Copy, quick setup, key made, shown once and copied, listed with 5 switches, revoked with a question |
| ST-08 | repaired (14, 69) | same | About page top to bottom |
| AC-01 | same | same | Fresh test copy: preview playing, both buttons; compared with Fapp's code, since showing Fapp's means wiping its data |
| AC-02 | repaired (44); open (46) | same | Log in and Sign up side by side in both apps, Self-hosted field open; guest wording |
| AC-03 | same | same | Dead address: Can't reach the server; an address without the server: Not Found, the server's word as in Fapp's code |
| AC-04 | same | same | Email, code boxes, FAILED with 4 tries left, ACCEPT, new password twice, Password changed. |
| AC-05 | same | same | Welcome, then Welcome back with the count; Moving your phone's data for a guest; rule checked in Fapp's code |
| AC-06 | same | Not run: needs the owner's PIN | Lock switch opens Android's window; covered start and re-lock seen in the Stage D check. The unlock needs your finger or PIN: not seen |
| AC-07 | same; told (C14) | same; told (C14) | Signed out from this PC: the note on Log in, the unsent tick kept and uploaded after log in; account deleted: phone emptied |
| GU-01 | same | same | Guest on an emptied phone: Today, Journal (main journal made), Settings; 0 requests in the server's log |
| GU-02 | repaired (15, 48) | same | guest Account, Data & sync, Settings card |
| GU-03 | same; told (C14) | same; told (C14) | Sign up, Check your email, Log in to finish on Log in and Data & sync, An account already exists with Log in |
| GU-04 | same | same | Confirmed the address, logged in: Moving screen, history banner, 60 habits, Up to date |
| GU-05 | same | same | Bring this phone's data? with Add, Use only (asks again, offers a backup), Cancel; an empty phone signs straight in; same-name Groups by test |
| GU-06 | same | same | Both apps' save windows offer habits-pen-backup-2026-12-27.json |
| GU-07 | same; told (K8) | same | Both apps ask the same question of the same file; Kapp restored it: Backup restored. |

## Sync & reminders

| Row | A15 | A01 | How it was seen (A15) |
|---|---|---|---|
| SY-01 | same | same | A tick made cut off: kept through a sign-out, uploaded after |
| SY-02 | same | same | Sync now, after a change and a paged first download seen; timer, resume, 500-row uploads and lost replies by SyncRoundTest and SyncTimesTest |
| SY-03 | same; told (C17) | tests only | Not seen on screen: the server refused nothing. RefusedRowsTest |
| SY-04 | same | same (seen on the A15) | Not seen on screen. RoundsLiveTest: a server restored after it was lost |
| SY-05 | same | repaired (90) | Server answers 426 to an app with no version; the Update required card and the 429 wait by tests (SyncTimesTest) |
| SY-06 | same | tests only | The server refused this PC's request without the header; release build refusing http seen on the phone |
| SY-07 | same | tests only | No screen edits them; stored, synced, backed up and joined by tests |
| R-01 | same | same (Stage D's check) | Fapp's release build sets none, so both sources side by side: weekdays, due members, first 3 + N more |
| R-02 | same | same | both sources side by side: due days, title, the two lines of text |
| R-03 | same | same | channel ids and names in both sources, pruning; the small icon file is the same |
| R-04 | same | tests only | the 4 sound files are byte for byte the same; 5 patterns compared in code |
| R-05 | same | tests only | cap of 450 and what is kept first compared in code; exact, restart and clock changes: tests and Stage D's check |
