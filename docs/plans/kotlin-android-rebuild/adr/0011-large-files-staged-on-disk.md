# Big files and big sync pages pass through a temporary database, not through memory

The backup format is fine, but its limit isn't: a full account's 365,000 ticks alone make 70,080,000 bytes in Flutter's layout, and both apps refuse a file above 52,428,800. The app could say "Backup file saved" about a file nobody can restore (Gate 1 audit [C5](../gate-1-audit.md)). A limit on bytes doesn't limit memory either (H8): short CSV rows, long header lines, deep JSON or an exponent such as `1e999999999` cost far more than their size. We read every file row by row into a throw-away SQLite file, let SQLite do the checks that need the whole file, and copy the result into `habits.db` in one transaction.

Numbered with the rebuild plan's ADRs. This record adds to [ADR 0003](0003-networking-and-serialization.md) rule 4 for large sync answers. Details: [04b](../04b-backup-export-import.md).

## Decision

1. **`StageDb`** (`:core:database`) is a second file, `noBackupFilesDir/stage/stage.db`, with the tables of `habits.db`. Restores and imports write each checked row there. It is deleted when the sheet closes, after use, on a wipe and at every process start.
2. **SQLite finds duplicates and missing links:** keys by its primary keys, links by joins. No set of 365,000 keys is held in memory.
3. **Applying is one transaction:** `ATTACH` the stage, then `INSERT INTO main.… SELECT … FROM stage.…`. A failure leaves `habits.db` as it was.
4. **A backup has no byte limit.** Its limits are one row's size and the phone's free space. CSV and ZIP files keep the 50 MB limit.
5. **"Saved" means checked.** While writing, every row passes the reader's own rules; afterwards the saved file is read back and compared.
6. **Our own JSON reader** (`JsonPull`), with limits applied before memory is taken. `kotlinx.serialization` stays for server messages.
7. **A large sync answer goes to a temporary file first** and is applied row by row.

## Considered Options

- **Compact JSON.** 365,000 rows would fit under 50 MB, but not with notes and journals, and the file would no longer equal Flutter's.
- **A ZIP around the JSON.** Smaller, but neither Flutter nor the website could read it.
- **Raise the limit to 200 MB.** Moves the same failure further away, and a longer journal finds it.
- **Two passes over a cached copy** (the first draft). Needs the space of the whole file as well, and still holds every key in memory for the duplicate check.

## Consequences

- A restore needs free space of about twice the data for a short time. The app checks first and says so.
- Measured on the PC (SQLite 3.50.4, 22 Dec 2026): 365,000 rows staged in 4.4 s and copied in 0.5 s, stage file 47 MB; a failed copy left the old rows. The A01 will be slower; its numbers belong to the performance document.
- Flutter still refuses a Kotlin backup above 50 MB, as it refuses its own.

## Checks

| Invariant | Check |
|---|---|
| A full phone's backup restores completely | `MaximumBackupTest` (04b §6), on the PC and the A01 |
| Memory doesn't grow with the file | the same test with a heap ceiling, including cancelled and broken files |
| Every limit works before memory is taken | `HostileFileTest`: one file per row of 04b §3.4 |
| Nothing is left behind | `StageCleanupTest`: closed, finished, failed, killed, wiped |
