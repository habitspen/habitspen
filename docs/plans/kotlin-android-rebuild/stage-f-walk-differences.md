# Stage F: the differences the walk found

Each difference between **Kapp** (5.0.0, this branch) and **Fapp** (4.1.2 on the A15) a person could notice, from [stage-f-walk.md](stage-f-walk.md). *Repaired* means a test failed first and the phone was looked at again. *Told* names why it differs on purpose. *Open* is still there.

## Repaired (A15, Light)

| # | Rows | Kapp did | Fapp does | Where it was repaired |
|---|---|---|---|---|
| 1 | SH-08 | Lines of text closer together | Line height 1.43 unless replaced | `HpType.kt` |
| 2 | SH-08 | Letters rounded to whole pixels, so lines broke elsewhere | Measured unrounded | `HpType.kt` |
| 3 | S-01, H-02, J-04 | Headings set looser | Tighter letter spacing | Stats, Habit page, entry sheet, Routine preview |
| 4 | S-01 | Number boxes' words 1 dp off | Stand 1 dp further in | `StatsParts.kt` |
| 5 | J-01, J-03, J-05, S-02 | Text fields, month title, day header, cut entry, writer's top bar placed otherwise | | each screen |
| 6 | all cards | What is in a bordered box not moved in by the border | Moved in | `hpInsideEdge` |
| 7 | SH-02 | Tab bar's labels and height; a tap under a tab did nothing | Bar 81 dp; the tab takes the tap | `HpBottomBar.kt` |
| 8 | SH-11 | Low pill buttons shorter | 40 dp, 15 × 8 | `HpButtons.kt` |
| 9 | J-03 | Empty Journal placed otherwise | | `JournalList.kt` |
| 10 | H-01, H-05 | Habit page's head, card headings and the entries button | | Habit page |
| 11 | E-02 | An editor's last row hid under the system's buttons | Ends above them | `hpSheetListEnd` |
| 12 | S-01 | Counting numbers cut down | Rounded | `rememberCountUp` |
| 13 | ST-01 | Outline pills of Settings had a shadow | One border, no shadow | `SettingsParts.kt` |
| 14 | ST-08 | About said *"HabitsPen"* | *"Habits Pen"* | settings `strings.xml` |
| 15 | GU-02 | The guest explanation larger | 14 sp | `GuestPages.kt` |
| 16 | E-01 | No gap between a picked colour and its ring | A gap | `HpColorSwatches.kt` |
| 17 | E-01 | The open icon group not brought to the middle | Glides to the middle | `HpIconPicker.kt` |
| 18 | SH-11 | A sheet that fits its content could reach the top | Stops at 85 % | `HpSheet.kt` |
| 19 | J-06 | *Prompts* sheet lower | 92 % | `PromptsSheet.kt` |
| 20 | J-02 | The search keyboard's key said *Search* | *Done* | `JournalSearchBar.kt` |
| 21 | SH-11 | Round buttons' icons sized otherwise | 22 dp from 44 dp up, else 20 | `HpButtons.kt` |
| 22 | J-04 | *Close* stood further out | As far in as Fapp's | `EntrySheet.kt` |
| 23 | E-06, TL-05 | Question cards: another veil, buttons and system-bar icons | | `HpDialogs.kt` |
| 24 | SH-11 | Dialogs dimmed the page to another depth | The scrim's | `HpDialogShade` |
| 25 | S-05, H-05 | Mood labels on Stats and the Habit page as large as an entry's, in a darker shade | Two smaller forms in the mood's colour | `MoodLook.kt` |
| 26 | S-04 | The card of habits ended 11 dp lower | 12 dp under the last line | `StatsContent.kt` |
| 27 | S-04 | A habit's percentage at the right edge (as on the web) | Starts in the middle of the line | `CompletionRows.kt` |
| 28 | S-05 | Mood rows 1 dp further apart | Divider takes 20 dp | `MoodCard.kt` |
| 29 | J-05 | The writer's chips: rows touched, 4 dp less above and below | 8 dp between rows; 12 above, 14 below | `WriterPanels.kt` |
| 30 | J-05, J-06 | The writer 2 dp high; *My prompts* stopped above the system's buttons, with a line under it | Reaches the screen's edge | `WriterScreen.kt` |
| 31 | J-06 | *My prompts*: rows 12 dp lower, an outlined box, a 15 sp hint set 4 dp left | | `PromptsSheet.kt` |
| 32 | J-01 | *New journal*: header 18 dp further out, small name box, no colour name | | `JournalEditorSheet.kt` |
| 33 | E-02, E-05 | Routine editor wrote *"every day"*; a Routine's chip had no tinted disc, smaller name, dark time | *"Every day"*; tinted disc, 15 sp, grey time | `RoutineRingOptions.kt`, `HabitChips.kt` |
| 34 | E-01, E-04 | Editors' sheets 3 dp shorter | 92 % with the handle | `HpSheet.kt`, `EditorSheet.kt` |
| 43 | H-02 | Habit page's tiles 4 dp taller, the line under the number looser and lighter | Lines at 1.25, medium weight | `HabitHead.kt` |
| 44 | AC-02, GU-03 | *"Create an account."* on two lines, which pushed the page and its server button down | One line | `LogInScreen.kt` |
| 45 | GU-03 | *"Privacy Policy"* broken over two lines | The link stays whole | auth `strings.xml` |
| 47 | E-04 | A habit's name in the Routine editor's tiles set looser; with very large text the tiles of another height | Lines at 1.15; room for two | `RoutineHabitPicker.kt` |
| 48 | GU-02 | Guest **Account**: *Cloud sync* card 14 dp lower | 12 dp under the explanation | `GuestPages.kt` |
| 42 | E-04 | The time stepper's small time drawn 48 dp high, stretched by its touch area | 45 dp, touched at 48 | `HpTimeStepper.kt` |
| 50 | J-01 | *Journals* sheet: each row 2 dp short | 56 dp inside its edge | `JournalsSheet.kt` |
| 51 | H-05 | Habit page's linked entries: lines closer together, *"Added via …"* slanted | Lines at 1.5, upright | `HabitCards.kt` |
| 52 | H-04 | Picked day under the calendar: its line 16 sp, a larger square, a saved note below the button's row, *Add note* closer | 14 sp; the note indented under the words; 12 dp to the button | `PickedDay.kt` |
| 53 | H-04 | Note field: white, bold, set otherwise; the keyboard covered its lower half | Grey field, 15 sp, two lines; whole above the keyboard | `NoteField.kt` |
| 54 | SH-11 | A toast lay flat on the page | A shadow under it | `HpToastHost.kt` |
| 56 | TL-03 | A row held in Reorder cast only a faint shadow | The same heavy shadow, over the gap under it too | `ReorderList.kt` |
| 57 | TL-04 | A ticked row in Group mode was 2 dp lower | As high as Fapp's | `HabitRows.kt` |
| 59 | SH-11 | The toast's *Undo* pill 48 dp high, filling the toast | 36 dp, as in Fapp; still 48 to touch | `HpToastHost.kt` |
| 60 | E-03 | Editor's foot: 12 under the line, 16 between the hint and *Delete habit* | 16 and 12 | `HabitEditorScreen.kt` |
| 61 | E-04 | Routine editor: *Delete routine* 24 dp under the line | 8 dp, as in Fapp | `RoutineEditorScreen.kt` |
| 62 | S-03 | Trends chart: legend 10 dp lower, shorter keys, a darker daily line | As Fapp | `TrendCard.kt` |
| 64 | SH-07 | A theme or accent change fades slowly at both ends | As Fapp: the old look was three-quarters gone after a quarter of the time | `ThemeCrossDissolve.kt` |
| 65 | S-03 | With large text the chart's labels grew and ran into each other | One size at every text setting | `TrendCard.kt` |
| 66 | SH-08 | With large text the letters stood further apart, so lines broke a word earlier and a timeline chip was cut | The same spacing at every text setting | `HpType.kt` |
| 67 | ST-03 | With large text one theme card in a row | Two by two at every size | `ThemeCards.kt` |
| 68 | SH-11 | With large text the low pill buttons (*Edit layout*, **Back**, *Clear*) grew taller | Tight lines, nothing above or below | `HpButtons.kt` and its labels |
| 69 | ST-08 | About's rows kept 12 before the arrow, so their words had 4 less room | 8 | `AboutPage.kt` |
| 72 | ST-03 | On a narrow screen *Magenta* broke in two; with large text the two rows of accents touched | One line, cut with *…*; 6 between the rows | `AccentCard.kt` |
| 73 | SH-11 | Every bottom sheet had a grey hairline all round, also on Light | None on Light; on the dark themes along the top and sides only | `HpSheet.kt` |
| 75 | SH-11, E-01 | Turned sideways, a sheet ran the whole width of the screen | 640 wide at most, centred | `HpSheet.kt` |
| 77 | SH-02, SH-12 | TalkBack said each tab of the bar twice | Once | `HpBottomBar.kt` |
| 78 | SH-12 | TalkBack met a Tile's name, streak and percent as three stops | One stop | `HabitTile.kt`, `PercentBar.kt` |
| 80 | ST-03 | The Motion switch was the large one: white chosen pill, no edge, 56 high, dividers running to the card's right edge | A small switch 48 high with an edge and a dark chosen pill; dividers stop short on both sides | `FeelCard.kt` |
| 81 | T-05, SH-10 | A ticked Tile's fading copy slid under the Tiles that took its place | It fades out on top of them | `GridLayout.kt` |
| 86 | SH-11 | A slow drag closed an editor only past a quarter of its height, and a slower flick closed any sheet | An editor closes after 120 dp, another sheet past half its height, either after a flick of 700 a second | `HpSheet.kt` |

## Told (differs on purpose)

| # | Rows | Kapp does | Fapp does | Why |
|---|---|---|---|---|
| 35 | J-05 | *Pick date…* opens the app's own month calendar | Android's grey date window | C29 |
| 36 | ST-04, R-01 | Says notifications are off and offers to allow them | *"Reminders unavailable"* | Fapp's release build sets no reminders ([log](../../logs/work/2026-12/2026-12-25-kotlin-stage-d-chat-1.md)) |
| 84 | AC-07, GU-03 | When a guest's move was cut short, asks before anything not yet uploaded is deleted (*Log out anyway*, *Delete from this phone*, *Log in to finish moving your phone's data.*) | Deletes it without asking | C14 |

## Open

| # | Rows | Kapp does | Fapp does | Why it is still open |
|---|---|---|---|---|
| 37 | TL-05 | The *delete group* card is whole | Its *Keep it* button is cut off at the sheet's foot | Fapp's fault; copying it isn't sensible. Owner may say otherwise |
| 38 | J-06 | Under *My prompts* the strip beside the clock isn't dimmed a second time | Dimmed twice | A sheet inside a sheet is drawn inside it; a window of its own is needed |
| 39 | ST-05 | One card's text wraps a word earlier | | Sub-pixel rounding of the same text in the same width |
| 40 | SH-05 | Dark, Black and Liquid Glass keep the three system buttons on a dark ground | A light ground under them | Owner's taste to decide; recommended: keep Kapp's |
| 41 | E-02 | Behind the system's buttons the editor is washed out a little by Android | Not washed | Android's contrast veil, on for the whole app |
| 49 | H-03 | *"19 of 25 due days with progress"* whole, on two lines | Cut to *"…with progre…"* | Fapp's fault; recommended: keep Kapp's |
| 46 | AC-02 | *"Your habits on this phone can come with you."* on one line | The last word on a second line | Sub-pixel: Android measures this text a hair narrower than Flutter |
| 55 | SH-11 | A toast fades in while it rises a little | Grows up from its lower edge | Seen only frame by frame, about a fifth of a second |
| 58 | SH-04 | **Back** in Reorder or Group mode ends the mode | Goes to Today. (*Edit layout* ends on **Back** in both) | Kept: Stage B's check asked for it (S1). The owner chooses |
| 63 | T-11 | A folded Group's Tiles fade out (a fifth of a second) and the arrow turns | Both happen at once, though its code means them to fade | Kept: it is what Fapp's code asks for. The owner chooses |
| 70 | S-01, ST-01 | With large text *"0 pts vs prior 7 days"*, the calendar's month and line, and *"Guest on this phone"* are whole | Cut with *…* | Fapp's fault; recommended: keep Kapp's |
| 71 | E-01 | With large text the editor's three types shrink to fit side by side | Their words run into each other | Fapp's fault; recommended: keep Kapp's |
| 74 | TL-02, ST-03 | At the phone's largest display size a second line breaks one word earlier or later (a habit's row, a theme card) | | Sub-pixel: the same space and type in both, measured a hair differently |
| 76 | T-16 | Turned sideways, Today's **+** stays beside the system's buttons | It lies partly under them and is washed out | Fapp's fault; recommended: keep Kapp's |
| 79 | SH-12 | TalkBack says *not selected* or *not checked* on a choice that is off (a day, an icon, a colour, Bold), and *tab* after a tab | Says *selected* on the chosen one only | Android's own wording, the same in other apps; recommended: keep Kapp's |
| 82 | SH-10 | Under **Reduce motion** a ticked Tile's fading copy turns the done colour while it fades | It is the done colour at once; both last about 0.12 s | Too small to see on the phone; recommended: keep Kapp's |
| 83 | SH-04 | With gesture navigation, a page follows the finger during the swipe back | The page stands still until the finger lifts | Fapp's fault, the plan asks for it to follow ([stage-b.md](stage-b.md)); recommended: keep Kapp's |
| 85 | ST-07 | The AI setup steps name the address of the server you are signed in to | Always name `https://web.habitspen.com/mcp`, also for a self-hosted server | Alike on the live site. [stage-e-screens.md](stage-e-screens.md) asks for Kapp's; recommended: keep it |
| 87 | E-06 | With unsaved changes a swipe down is held back (at most 56 dp), then asks | The sheet follows the finger, springs back, then asks | [stage-b.md §5.1](stage-b.md#51-sheets-hpsheet-and-hpdialog) asks for Kapp's; recommended: keep it |
| 88 | SH-02 | While a swipe between tabs is held, animations in the two tabs run (on a first drag to Stats its numbers count up under the finger) | They wait until the finger lets go, and show 0 until then | Seen only on a first visit by drag; recommended: keep |

## Found on the A01

| # | Rows | Kapp did | Fapp does | Outcome |
|---|---|---|---|---|
| 89 | SH-05 | Liquid Glass: the 1 dp light line along a box's top was one pixel thin, lay under a coloured edge, and was missing on Tiles, Archived and Routine rows, theme cards, long Stats cards, the filled number tile, the two-way switch, the lock button and the server button | 1 dp, over the edge, on all of these | **Repaired** (`HpTokens.kt` and each box; `TopHighlightTest`, `Glass*Test`) |
| 90 | SY-05, ST-06 | With an app too old for the server, **Data & sync** said *"Update required. Update required. Install the latest version…"* | Says it once | **Repaired** (`SyncCard.kt`; `SyncCardTest`) |
| 91 | E-04 | The new routine's preview wrote *AM* or *PM* and the space before it in the heading font, farther from the time | The small text font, close to the time | **Repaired** (`RoutinePreview.kt`; `RoutinePreviewTest`) |
| 93 | TL-02, S-04 and other rows with two lines of text | A line of small text, or the space around it, is up to 1 dp taller, so a long list ends a few dp lower | | Open, tiny: rounding to the screen's pixels |
| 95 | TL-08 | A long name cut in a timeline chip ends one letter earlier (*Stretch for ten minutes …*) | *…minutes b…* | Open, tiny |
| 97 | J-05 | The writer's toolbar sits about 4 dp higher | | Open, tiny |
| 99 | E-02 | Under **Importance**, the unlit bar of a choice that isn't picked is as dark as on the picked one, and the three bars are a hair wider | That bar is a shade lighter | Open, tiny |
| 101 | SH-08 | On Android 12 with large text, big text grew much less than in Fapp: tab titles stayed near their normal size | Every size grows by the same share before Android 14, as Fapp | **Repaired** (`HpType.sp` and every place that sets a size; `TextScaleTest`) |
| 103 | E-01, J-05 | With large text and the largest display size, **Cancel** in the editor and the writer read *"Cance"* | **Cancel** shrinks until it fits | **Repaired** (`HpEditorHeader.kt`, `WriterHeader.kt`; `ControlsBehaviorTest`, `WriterContentTest`) |
| 105 | TL-01 | With large text the **Habits / Routines** switch stands a few dp taller in Kapp | | Open: tiny |
| 107 | SH-05 | Turned sideways, draws to the edge beside the camera | Leaves a black strip there | Fapp's fault; recommended: keep Kapp's |

Fapp on the A01 is 4.1.0. Difference 40 doesn't show there: on Android 12 both apps put a dark ground under the buttons in the dark themes.
