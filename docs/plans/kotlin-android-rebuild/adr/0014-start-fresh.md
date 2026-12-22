# The Kotlin app starts fresh: nothing is taken over from the Flutter app on the phone

Until 22 Dec 2026 the plan was that Google Play replaces Flutter `4.x` with Kotlin `5.0.0` and nobody notices: the same database file, the same sign-in, the same reminders ([ADR 0001](0001-directory-and-cutover.md), owner decision K3). That promise shaped a large part of the design: Flutter's nine schema steps, a reader for a plugin's encrypted token, a one-by-one exchange of alarms, safety copies, and tests against every older version. The owner then decided (K11): there are no users to protect yet, testers can start over, and smooth upgrades matter once there are real users. So the Kotlin app makes its own empty database, and none of that code is written.

Numbered with the rebuild plan's ADRs. This record supersedes ADR 0001 rules 4–12, the parts of [ADR 0007](0007-sql-ported-from-flutter.md) about opening Flutter's file (rule 2's schema steps, rules 5 and 6), the parts of [ADR 0008](0008-session-bound-to-its-account.md) about a token found in Flutter's store (rules 3 and 7, and `checked` in rule 1), and [ADR 0010](0010-upgrade-support-outlives-flutter.md) as a whole.

## Decision

1. **What stays from ADR 0001:** `frontends/android/` beside an untouched `frontends/mobile/` (rule 1), the app ID `com.habitspen.app`, signing and launcher class (rule 2), and version codes computed from the version name (rule 3), so the Play listing and its testers carry over.
2. **An own file, in Android's own folder.** The database is `context.getDatabasePath("habits.db")`. Flutter's file was `filesDir/habits.db`; the two never meet.
3. **An own schema, version 1.** The tables and columns of Flutter's version 9, made in one step and one transaction, with `NOT NULL` on every key. Same names and stored forms, so Flutter's SQL can still be copied and the two apps are easy to compare.
4. **Raw SQL stays** (ADR 0007 rules 1, 3 and 4). Room was ruled out because it couldn't open Flutter's file, which no longer matters. The rest of the design was built on plain SQL meanwhile: transactions that can't suspend ([ADR 0009](0009-write-gate.md)), exact change counts, files staged on disk and copied in one statement ([ADR 0011](0011-large-files-staged-on-disk.md)). Going back to Room would mean redesigning those parts for no gain a person would notice.
5. **How people carry their data over.** With an account: log in, and the first sync brings everything. Without one: save a backup file in the old app and restore it in the new one (the new app reads Flutter's version 1 and 2 files, [04b §3](../04b-backup-export-import.md#3-the-backup-file)).
6. **Installed over the old app, the new one clears the phone first** (choice C19). If `filesDir/habits.db` exists, the app calls `ActivityManager.clearApplicationUserData()`, the same as *Clear storage* in Android's settings, before it opens anything. That removes the old account's habits, its sign-in and its alarms, which otherwise would stay on the phone unseen and use up Android's limit of 500 alarms per app. Android closes the app when it does this; the next start is an ordinary first start.
7. **Test builds live beside the old app.** Until the release, builds use the app ID `com.habitspen.app.next` and the name **Habits Pen (new)**, so both apps can be open on one phone and compared.
8. **From the first real user on, this ends.** Every later version of the Kotlin app opens the files of earlier Kotlin versions (the numbered steps of [04 §5](../04-persistence-and-upgrade.md#5-opening-and-upgrading)). A file that can't be opened is still never replaced or emptied.

## Considered Options

- **Keep the in-place upgrade.** Safest for people, but there are none yet, and it was the largest and riskiest part of the work before the first screen.
- **Keep only the database takeover** (skip the sign-in and the alarms). Still needs Flutter's nine steps, nullable keys and a copy before each change, and leaves a phone half taken over.
- **A new app ID for good.** The Play listing, its testers and the signing setup would start again.
- **Tell testers to uninstall first and do nothing in the app.** Google Play updates by itself; a phone updated that way would keep up to 450 dead alarms and somebody's private data.

## Consequences

- Testers who use the app without an account and don't save a backup lose what they had. The release notes must say so.
- About a third of the persistence spec, one job, one receiver's worth of work and six test classes are gone.
- If real people start using the Flutter app before the switch, this decision has to be looked at again.

## Checks

| Invariant | Check |
|---|---|
| A new file has exactly the tables of [04 §3](../04-persistence-and-upgrade.md#3-the-schema) | `SchemaTest` |
| Nothing reads Flutter's files | only `OldAppCleanup` in `:app` names `filesDir/habits.db`, and only to see whether it exists; its test uses a fake `clearUserData` |
| Clearing really removes the alarms and the sign-in | a phone run on the A15 and the A01 in Stage F: today's app with reminders and an account, then the new one over it |
| Both apps stand side by side | the test build installs while `com.habitspen.app` is on the phone |
