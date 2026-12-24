# Stage C: the Journal

Written 24 Dec 2026. What the Journal does in Flutter `4.1.0+42`, for [Stage C](stage-c.md), slices C1, C4 and C5. Names shared between the chats are in [stage-c.md §3](stage-c.md#3-the-seams-named-exactly). Sources, all under `frontends/mobile/lib/`: `ui/journal_screen.dart`, `ui/journal_editor_sheet.dart`, `ui/journal_composer_sheet.dart`, `ui/journal_markdown.dart`, `ui/journal_mood.dart`, `core/journal_prompts.dart`. **Where this file gives no number or text, the source does; copy it, never invent it.**

---

## 1. For Every Screen

[stage-b-screens.md §1](stage-b-screens.md#1-for-every-screen) holds: shape, texts, refusals, 2× text on 360 × 640 dp, TalkBack, keyboard. [android `AGENTS.md`](../../../frontends/android/AGENTS.md) lists the habits that keep screens right. For the Journal in addition:

- **What people typed** (names, titles, bodies, prompts, tags) gets `.forName(...)` on its style.
- **States of the tab:** *reading* (the first `journalRows` isn't there yet: header only, no text), *empty*, *no matches*, *list*. There is no error state: a read that fails shows C23's sentence as a toast and keeps the old list.
- **Guest and account look the same.** *"Downloading your journal…"* and the rest of the first sync are Stage E.
- **An archived habit** stays linked and named on old entries; the filter and the writer offer active habits only, and in the writer the one already linked.

**Refusals of this stage,** all through `refusalText(problem)` (the texts exist since Stage B): 32 journals, stored journals, 128 entries a day, 50,000 entries, 100 prompts, empty or too long names, titles, bodies and prompts. Two are asked before saving and come as a toast: an empty body *"Write something first"*, and *"Keep entries under 50,000 characters (50,123/50,000)."* with the real number.

---

## 2. The Text of an Entry

An entry is stored as plain text with a few marks. **These and nothing else:** no headings, links, numbered lists or code.

| Typed or stored | Shown |
|---|---|
| `**text**` | bold (700) |
| `*text*` | italic |
| `__text__` | underlined |
| `- text` or `* text` at the start of a line, after spaces at most | a bullet, `•`, each its own block |
| `#tag` in running text (`INLINE_TAG`, [03 §6](03-domain-core-spec.md#6-journal-tags)) | the tag with its `#`, 600, accent text colour |
| a blank line | a new paragraph |

### 2.1 Reading (`parseJournalText`)

Port the block and inline readers of `journal_markdown.dart` line by line (K19 changed rule 2 in all three apps; `shared/journal-format-cases.json` holds the examples):

1. `\r\n` becomes `\n`. Lines without a blank one between them are one paragraph, joined with `\n`; a bullet ends the paragraph before it.
2. A mark opens only if a closing one follows after at least one character. If what stands between the marks is blank, the marks stay visible as typed. A mark without its partner is text. Asterisks side by side are shared out:
   - While looking for a closing `**`: a single `*` followed by a non-space opens italic inside, the next single `*` ends it; with italic open, the first asterisk of a run of three or more belongs to the italic.
   - While looking for a closing `*`: a `**` pair is bold inside and is stepped over. A run of three or more closes the italic, after the two that close a bold opened inside. A `**` with no spaces around it and `__` on one side only ends the italic (`*a**__b__*`).
   - A `***` whose next asterisks are exactly two opens italic first (`***a** b*`).
3. Marks can lie inside each other, in any order.
4. A tag keeps the style around it. `JournalSpan.tag` is the tag without `#`, in lowercase.

### 2.2 Showing

- `JournalBodyText`: weight 500; 8 dp between blocks, 4 dp between two bullets; bullet and text are two columns, so a second line starts under the first word. With `onTag`, a tag is a button with at least 48 dp around it: *"Filter by tag <tag>"*.
- `JournalPreviewText`: everything in one text, blocks joined with a line break, bullets with `  •  ` in front, cut with `…` at `maxLines`. Tags are coloured, not tappable.

### 2.3 Writing (`RichText`)

The field shows the text **without** marks and keeps a style for every UTF-16 unit: bold 1, italic 2, underline 4, added up.

- **`richTextOf(markdown)`** goes line by line. Blank lines and bullet prefixes stay in the text as typed.
- **A button** (`toggled`) with a selection: if all of it has the mark, it is removed, otherwise set for all; line breaks are skipped. With only a cursor: the mark is switched for what is typed next.
- **`typed(newText, typing)`** compares old and new text from both ends. What is new gets the marks being typed. If none are on and it replaces something, it gets the style of the first character it replaced: that is how autocorrect keeps bold words bold. A new line has no style and switches all marks off.
- **Moving the cursor** takes the marks of the character before it, none at the start of a line. The first time the field gets the focus, the marks stay as they were.
- **`toMarkdown()`** goes line by line, bullet prefix outside the marks. Neighbours with the same style form one run; spaces at its ends move outside the marks. Opening order `**`, `*`, `__`; closing `__`, `*`, `**`.
- **In the field:** `BasicTextField` with a `VisualTransformation` or output transformation that only adds styles, never characters, so cursor and selection need no translation. Text the keyboard is still composing is underlined. Tags are coloured while typing.
- **`#`** in the *More* panel inserts `#` at the cursor, with a space before it unless there is white space or nothing.

`applyMarkdown…` in the source is used by nothing: don't port it. Undo is the keyboard's own.

---

## 3. The Tab: Header, Search, Filter (J-01, J-02)

### 3.1 State and events

```kotlin
data class JournalUiState(
    val isReading: Boolean, val title: String, val scope: JournalId?, val count: Int,
    val days: List<JournalDay>,                 // day, label, score text or null, rows
    val search: SearchState, val filters: List<ActiveFilter>, val emptiness: Emptiness?,
    val sheet: JournalSheet?,                   // Journals, EditJournal, Filter, Entry(id)
    val notice: Noticed?)
```

Events: `PickJournal`, `OpenSheet`, `CloseSheet`, `Search(text)`, `OpenSearch`, `CloseSearch`, `ToggleMood`, `PickLink`, `ToggleTag`, `RemoveFilter`, `ClearFilters`, `OpenEntry`, `DeleteEntry`, `UndoDelete`, `MoveEntry(day)`, `NoticeShown`, and the journal editor's own. Search text, filters and the open sheet with its entry are in `SavedStateHandle`.

### 3.2 Header

Fixed above the list, padding 18 / tab top / 18 / 12. A 1 dp line appears under it once the list is scrolled more than 2 px (160 ms).

- **Title:** "Journal." for all journals, otherwise "<name>.", 40 sp, made smaller until it fits one line; behind it a chevron `DOWN` 22 dp. A tap opens the Journals sheet. TalkBack: *"<All journals or name>. Tap to switch journal"*.
- **Line below:** "All journals · 12 entries", with the number that is left after filters and search ("1 entry").
- **Right:** two circles of 44 dp, *"Search entries"* and *"Filter entries"*. While on, they are filled with `reverse`.

**The journal picked** is remembered on this phone (`DeviceSetting.LastJournal`). If it no longer exists, *All journals* is shown.

### 3.3 Search

- A 48 dp pill unfolds below the header (240 ms, closing 180 ms) and the keyboard opens. Hint *"Search entries, prompts, or #tags"*; × *"Clear search"*.
- It finds text in title, body, prompt and tags, without regard to capitals, spaces at the ends ignored. A leading `#` is ignored when comparing with tags.
- `searchJournal` runs 150 ms after the last key and cancels the search before it. Flutter searched at each key; nobody sees the difference, and 5,000 entries stay smooth.
- A tap outside or scrolling closes the keyboard, and the bar too if it is empty. Leaving the tab does the same without movement.

### 3.4 Filter sheet

"Filter", **Clear** (only when a filter is set; leaves the search alone), **Done**. Every tap counts at once.

| Group | Choices |
|---|---|
| Mood | the five, one at a time |
| Habit or routine | active habits, then Routines; one at a time |
| Tags | every tag of the entries in this journal, `#tag`, by alphabet, one at a time |

A second tap takes a choice back. Chips are at least 38 dp high inside 48 dp. Active filters stand under the header as chips with ×, *"Remove <label> filter"*, followed by **Clear** (*"Clear all filters"*). A day filter exists in the source's state and chips, but no control sets it: keep the state out.

### 3.5 Journals sheet and editor

- **Sheet:** "Journals" and **New journal**. Rows of at least 56 dp, radius 20: *All journals*, then each journal with a dot of its colour, name, number of entries, a check on the current one, and a pen *"Edit <name>"*. TalkBack: *"<name>, 12 entries"*, selected. Picking closes the sheet.
- **Editor** (`HpEditorHeader`, *New journal* / *Edit journal*, **Add** / **Save**): name (1–40, counter "7/40", hint *"Journal name"*), 9 colours, orange at first. For the main journal: *"Your main journal can be renamed but not deleted."* For others **Delete journal**, which asks *"Delete 'Work' and its 12 entries?"* (straight quotes) / *"This deletes the journal and all of its entries from this phone and your synced devices."* / **Delete** / **Keep**.
- Changed and not saved: the discard card with *journal*. A new one counts as changed when its name isn't blank.
- Toasts: *"<name> added"* · *"Journal saved"* · *"<name> deleted"*.

---

## 4. The Tab: List (J-03)

A `LazyColumn` whose items are single rows: a day header or an entry, each with its key and `contentType`. Padding 18, below the last one the bar's top + 84 dp.

**Day header:** `journalDayLabel` 19 sp; right *"80% · 4 of 5 done"* from that day's `DayTotals`, only when something was due. 24 dp before a day, 12 dp after its header, 1 dp lines between entries. The scores of all days shown come from one `snapshot.scores(first, last)`.

**Row** (padding 14 above and below, press 0.985):

- Left 54 dp: time without a leading zero (14 sp), below it the mood's dot 9 dp.
- **With a title:** title 18 sp, at most 2 lines; body 15.5 sp muted, at most 2.
- **Without:** prompt 14 sp bold in accent text, at most 2; body 16.5 sp, at most 4.
- Last line, parts 7 dp apart, only what exists: mood · habit · Routine · tags that aren't in the body · journal's name (only under *All journals*, with more than one journal, not for the main one) · accent dot with *"Added via Claude"*.
- TalkBack reads it as one button, in the order of the source's `semanticLabel`. A tap opens the entry sheet.

**Empty:** *"Your journal is empty"* with **New entry**; with a search or filter *"No matches"* with **Clear filters**.

**Scroll button** (48 dp, right 18, bottom = bar top + 84): appears with more than 10 entries after filtering, once the first 10 are scrolled past. It points up or down, against the last movement of more than 6 px; at the very top down, at the very end up. *"Scroll to top"* / *"Scroll to bottom"*, one haptic tick. Up to 1.8 screens it scrolls in 300 ms; further away the list fades out (110 ms), jumps, and fades in with a glide of 16 dp (220 ms). A finger on the list stops it. No motion: at once.

**Pen** (56 dp, right 14, bottom = bar top + 16, *"New journal entry"*): opens the writer for today, in the journal shown.

**Write about today** (T-15): *"Write about today · 2"*, TalkBack *"Write about today, 2 entries"*; no number at 0. The count is of the day shown on Today, and the writer opens for that day. On a future day the pill isn't there (as built in Stage B).

---

## 5. Deleting an Entry

From the entry sheet, without a question: the sheet closes, the row is gone, toast *"Entry deleted"* with **Undo** for 4.5 s. Several can be deleted one after the other; each toast brings back its own. The store deletes at once ([stage-c.md §3.2](stage-c.md#32-the-store)).

---

## 6. The Entry Sheet (J-04)

96 % of the height, no handle. Header: **Close** · pen *"Edit entry"* · trash *"Delete entry"*. Body scrolls, padding 20, 18, 20, 28:

1. Title 28 sp, if there is one.
2. Pill *"Today, 8 Dec · 09:54"*, TalkBack *"Entry date: Today, 8 Dec, 09:54. Tap to change date"*. A tap opens the day picker (below); a new day is saved at once: *"Date updated"*, or the refusal.
3. Chips: mood, and the journal's name.
4. Prompt, 15 sp, with a 3 dp accent bar on its left.
5. Body with `JournalBodyText`, 17.5 sp, line height 1.55. A tapped tag closes the sheet and filters the tab by it.
6. Chips: habit *"Open <name>"* (closes the sheet and opens the Habit page, *Back to journal*), Routine *"Filter by <name>"*, tags that aren't in the body.
7. *"Added via <source>"* with an accent dot.

The pen opens the writer above the sheet. After saving, the sheet shows the new text. If the entry was deleted meanwhile, the sheet closes.

**Day picker** (choice C29), a sheet with `MonthCalendar`: `earliest` January 2020, `latest` today, `selected` the entry's day. Later days are muted and don't react. A tap on a day closes the sheet and takes it. The writer uses the same one.

---

## 7. The Writer (J-05)

A sheet of 96 % with a guard, no handle.

### 7.1 State

`WriterUiState`: `isNew`, `day`, `entryTime`, `journal`, `title`, `body: RichText`, `selection`, `typing: Set<TextMark>`, `promptText`, `mood`, `link`, `extraTags`, `source`, `panel`, `prompts`, `promptIndex`, `asksToDiscard`, `isSaving`. The whole draft is in `SavedStateHandle`, the body as markdown.

### 7.2 Header and content

- **Cancel** · pill *"Journal: Work. Tap to switch"* · **Add** or **Save**. The button isn't greyed out when the body is empty; it answers with a toast.
- *"Added via …"* when editing such an entry.
- **Date row:** clock and *"Today, 8 Dec · now"* for a new entry today, only the day for another day, *"… · 09:54"* when editing. Opens the date panel.
- **Title:** 24 sp, 2 lines, hint *"Title"*, at most 120.
- **Prompt,** when chosen: quoted, × *"Remove prompt"*.
- **Body:** 19 sp, line height 1.5, at least 6 lines, hint *"What's on your mind?  Type #tag to tag it, - for a list."* (two spaces, as in the source).
- **Chips** with × (*"Remove <label>"*): mood, habit or Routine, stored tags that aren't in the body.
- At the bottom, above the keyboard: the open panel, then the toolbar.

### 7.3 Toolbar and panels

**Toolbar:** **B**, *I*, U (40 × 36, tinted while on), space, **…** (*"More options: mood, link, prompt, tag"*, with a dot when something is attached).

| Panel (at most 250 dp, scrolls) | Holds |
|---|---|
| More | Mood · Link · Prompt · Tag (*"Insert hashtag"*, closes the panel and keeps the keyboard) |
| Mood | the five, **Clear** |
| Link | None, active habits, Routines. One at a time |
| Prompt | **Shuffle**, **My prompts**, the list |
| Journal | pills, check on the current one |
| Date | Today · Yesterday · **Pick date…** |

Opening 260 ms, closing 200, changing 180. Choosing something closes the panel; the button that opened it closes it too.

### 7.4 Saving and leaving

1. Empty or too long: §1.
2. Tags are `mergeEntryTags(body, extraTags)`; body is `toMarkdown()`, trimmed.
3. Refused: the toast, and everything stays. Failed: C23. Saved: the sheet closes with *"Entry saved"* or *"Entry updated"*.
4. After a tap on **Add**, no second one counts until there is an answer.
5. **Changed** means: title, body, day, journal, mood, link, prompt or stored tags differ from the start. The preselected journal, day and habit don't count. Then Cancel, Back, swiping down and the scrim show the discard card with *journal entry*. Back closes the card first, then an open panel, then the sheet.
6. If the journal is deleted meanwhile, the main one takes its place; a deleted habit or Routine is unlinked.

---

## 8. Prompts (J-06)

- **The list:** own prompts first, then the 24 built-in ones (`BuiltInPrompt`). It opens at a random place; **Shuffle** (*"Shuffle prompt"*) goes on by one, round and round. A tap takes the prompt and closes the panel; a tap on the one already taken removes it. The entry keeps the prompt's text, so deleting a prompt changes no entry.
- **My prompts** (sheet above the writer): *"My prompts"*, **Done**; field *"Add a custom reflection prompt…"* with **Add**, also with the keyboard's button; a refusal stands under the field. Empty: *"No custom prompts yet. Add one above to include it when shuffling."* Rows with a trash *"Delete prompt"*, which deletes at once. Prompts can't be changed there, only deleted and added again.

---

## 9. Look Hardest At

| What | Why |
|---|---|
| Typing with a real keyboard: autocorrect of a bold word, a suggestion, swiping a word, an emoji in the middle, pasting several lines | styles are moved by comparing texts, and keyboards replace more than one sees |
| `*`, `**` and `__` typed by hand | they stay text while writing, and may become marks once saved. Flutter does the same: compare |
| An entry of 50,000 characters | opening, typing at its end, saving |
| The keyboard, a panel and the discard card at the same time, on 360 × 640 dp with 2× text | the least room of the whole app |
| A tag in Arabic or Urdu | isn't a tag by the rules ([03 §6](03-domain-core-spec.md#6-journal-tags)); it stays plain text |
| A filter that empties the list while the scroll button moves it | the list may be shorter than where it is going |
