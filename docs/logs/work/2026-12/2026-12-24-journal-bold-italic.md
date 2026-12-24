# Journal text: bold and italic together (K19)

## 1. Branch, date and status

`fix/journal-bold-italic` (from `main` at `355fab9`), 24 December 2026, laptopA (A15). Release version **`4.1.1+43`** (Android). Status: **built and checked**, not committed.

## 2. Owner decisions

K19: fix it in all three apps, as separate work. Added with the request: entries already saved must come right without being rewritten, and a changed way of saving would have to stay readable for older app versions.

Agent choice, told: **the way text is saved did not change.** `***Wow***` was a sound way to store it; only the reading was wrong.

## 3. What the app does now

In today's Android app, the website and the new Kotlin app:

- Words that are bold and italic (and underlined) show that way, with no stray asterisks.
- Italic directly followed by bold keeps the bold, and the other ways two styles can touch (also with underline) read as written.
- Hand-typed mixes on the website such as `**a sentence with its last *word***` read right.
- Entries already saved come right by themselves.

The new app has no Journal screen yet (Stage C, BUILD chats 2 and 3), so there the change shows only in its tests and in what it reads and saves.

How it reads: `shared/journal-format-cases.json` (29 examples, hand-written) is tested by all three. The rules in words: [stage-c-journal.md §2.1](../../../plans/kotlin-android-rebuild/stage-c-journal.md#21-reading-parsejournaltext).

## 4. What was checked

- **Same examples, three apps:** the 29 shared examples pass in each. Each also reads back all 4,096 mixes of bold, italic and underline over four stretches side by side (the two Android apps with their own writers, the website with a copy of the phone's way of saving).
- **Android app:** `flutter analyze` clean; `flutter test` 603 passed, 15 live sync skipped. Live sync against a real server: 15 passed.
- **Website:** lint clean, 518 unit tests, browser test on the production build 221 checks passed. A screenshot of five example entries on a throwaway server showed each as written.
- **On the A15:** release `4.1.1+43` installed; typed `Wow` in bold italic and italic `one` straight into bold `two`. The list, the entry and the editor showed them as typed. The test entry was deleted; the journal is empty again, as before.
- **Kotlin app:** the domain tests (210) pass, and `check` with `assemblePreview` passes except one test that was already failing on `main` (see *Follow-up*). With its module's tests left out, only that module's coverage line is red. Two tests that expected the fault were changed, and today's app's saved answers were saved again (88 of 808 strings of random marks read differently; the 100 writing sessions are unchanged).
- *Not run:* the A01 (not connected); the Kotlin app on a phone (it has no Journal screen yet).
- *Not proven:* hand-typed tangles no app's buttons can produce, such as nested bold glued to underline inside italic, may read differently from what the person meant.

## 5. Owner actions

Run the report's commands, push, then build and upload `4.1.1+43`.

```powershell
cd C:\Users\sharjeel\dev\habitspen-public\frontends\mobile; flutter build appbundle --release
```

```powershell
cd C:\Users\sharjeel\dev\habitspen-public\frontends\mobile; flutter build apk --release
```

Play release notes:

```text
<en-US>
Journal: words that are both bold and italic now show correctly, without stray asterisks. Bold that follows straight after italic is no longer lost. Entries you wrote before are fixed too.
</en-US>
```

## 6. Scope

`frontends/mobile/`, `frontends/browser/src/lib/`, the journal's reader in `frontends/android/core/domain/`, `shared/` (one new file) and `docs/`. Not a Kotlin rebuild chat.

Older phone apps (`4.1.0+42` and before) keep showing the stray asterisks until updated; the stored text is the same, so nothing gets worse for them.

## 7. Follow-up

- **Entries re-saved by an older app.** If someone on `4.1.0` or before edits and saves an entry that has all three of bold, italic and underline on the same words (or a few other underline mixes that touch without a space), that app writes extra asterisks into it, and they stay. Bold with italic, and italic followed by bold, survive such a re-save.
- **Website: taking italic off bold italic words.** Pressing *I* again on `***Wow***` in the website's writer adds asterisks instead of removing italic (`applyItalic` in `markdown.ts`). Not changed here.
- **Marks across two lines** are read by the phone apps as one stretch and by the website as plain text. Not changed here; no app writes such text with its buttons.
- **GitHub's *Kotlin app checks* job is red on `main`** since the Stage C, BUILD chat 1 push, and stays red after this one: `FlutterImportAnswersTest`. The sample CSV files lost their mixed line endings when they were committed. It doesn't stop a deploy.
- **The *Phone sync* job failed once by chance** on that same push: its test searches the database for the text `Qzv`, and a scrambled password contained it. That failure also skips the deploy; running the job again clears it.

Both pipeline faults were repaired the same day: [2026-12-24-pipeline-sample-files.md](2026-12-24-pipeline-sample-files.md).

## 8. Files changed

- `frontends/mobile/`: `lib/ui/journal_markdown.dart`, `lib/core/version.dart`, `pubspec.yaml`, `test/journal_markdown_test.dart`, `AGENTS.md`.
- `frontends/browser/src/lib/`: `markdown.ts`, `markdown.test.ts`.
- `frontends/android/`: `core/domain/.../journal/JournalText.kt` and its three tests, `core/testing/.../flutter-answers/journal-text.json`, `tooling/flutter-answers/save_answers.dart`, `config/test-counts.properties`.
- `shared/journal-format-cases.json` (new).
- `AGENTS.md`, `docs/`: testing counts, `stage-c-journal.md`, the K19 row, this log.
