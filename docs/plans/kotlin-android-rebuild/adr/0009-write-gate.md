# Writes are kept apart by a lock held over transaction and publication, not by a one-thread dispatcher

[02 §5](../02-system-architecture.md#5-run-time-architecture) and [ADR 0004](0004-dependency-injection.md) relied on `Dispatchers.IO.limitedParallelism(1)` to run writes one at a time. The Gate 1 audit ([C3](../gate-1-audit.md)) pointed out that this keeps threads apart, not operations. Kotlin's documentation promises order only for "sections of code between suspensions": a write that suspends half-way lets the next one start on the same connection. We checked the result with SQLite 3.50.4 on 22 Dec 2026: the second `BEGIN IMMEDIATE` fails with "cannot start a transaction within a transaction". Flutter never had this problem because its transaction bodies are synchronous.

Numbered with the rebuild plan's ADRs. This record replaces the exclusivity role of `writer` in ADR 0004 rule 2 and its code sample; injection by constructor stands. Details: [04c §4](../04c-accounts-writes-and-privacy.md).

## Decision

1. **`WriteGate`** (`:core:database`, used only by `HabitStore`) owns one `Mutex`. Every write holds it from before `BEGIN` until the new snapshot is published.
2. **Transaction bodies can't suspend.** `gate.turn { … }` takes an ordinary lambda, so calling a `suspend` function inside it doesn't compile. Write functions exist only on the `WriteTx` that a turn hands out.
3. **Long jobs hold the gate for their whole length:** opening and upgrading, restore, wipe, guest move and account change run in `gate.exclusive { … }`. They may suspend between transactions; nobody else gets in.
4. **The network is never called inside the gate.** A sync request reads its rows in one turn and applies the answer in another, after checking that the account and the store's `epoch` haven't changed.
5. **Lock order: gate, then reader.** Code holding the reader's `Mutex` never asks for the gate.
6. **Cancelling can't split a write.** Once a turn has the gate it finishes: committed and published, or rolled back and unpublished.

`writer` stays, as the thread the gate's work runs on.

## Considered Options

- **A command queue** (an actor over a `Channel`). Equally safe, but each write becomes a message class and a reply, and callers can no longer be read top to bottom.
- **A blocking lock** (`synchronized`). Would block a thread while a restore runs, and can't be held across a suspension.
- **Keep the dispatcher and forbid suspension by review.** The constitution asks for a check, not for care.

## Consequences

- `Mutex` is not re-entrant: a turn that asked for the gate again would wait for ever. Functions that need the gate already held take the turn as their receiver, so they can't be called without it and never ask again.
- A tick during a restore waits for the restore. The restore screen covers the app meanwhile.

## Checks

| Invariant | Check |
|---|---|
| No write outside the gate | the compiler: write functions are members of `WriteTx` |
| No suspension inside a transaction | the compiler: the block isn't `suspend` |
| Database, snapshot and cursor always agree | `WriteGateTest`: pause and cancel ticks, sync pages, restore, wipe, sign-out and trim at each step, in 1,000 seeded orders on virtual time |
| No deadlock | the same test fails if any job is still waiting when virtual time runs out |
