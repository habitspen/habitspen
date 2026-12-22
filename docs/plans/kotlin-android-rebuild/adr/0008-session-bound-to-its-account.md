# A sign-in is stored with its server and account, and nothing uploads until both match the phone's data

> **Partly replaced:** rules 3 and 7, and `checked` in rule 1, by [ADR 0014](0014-start-fresh.md).

[ADR 0001](0001-directory-and-cutover.md) moves Flutter's session token once and says a later return to Flutter only costs a new log-in. The Gate 1 audit ([C1, C2, H4](../gate-1-audit.md)) showed what that leaves open. Flutter can't see Kotlin's token, so after Kotlin → Flutter → Kotlin the phone can hold Bob's data beside Alice's token, and `sync_service.dart` uploads whatever is unsent with whatever token is set. A guest's move into an account also writes its parts one by one (`app_controller.dart` `_startGuestMove`, then `_finishLogin`), so Android can stop it between them and the next log-in wipes the guest's records. We store the token, server and account as one value, compare it with `habits.db` before any use, and write a guest move so that it either happened or didn't.

Numbered with the rebuild plan's ADRs. This record replaces the token-only parts of ADR 0001 rules 8 and 12 and the "server address is read per call" and token parts of [ADR 0003](0003-networking-and-serialization.md) rule 6. Details and tables: [04c §1–§3](../04c-accounts-writes-and-privacy.md).

## Decision

1. **One stored value.** `StoredSession(server, userId, token, checked)` is encrypted and saved as a single entry. A token can't be read without the server and account it belongs to.
2. **The database says whose data this is; the session must agree.** At every open, the session is used only when its server and account equal `meta.server_url` and `meta.user_id`. Otherwise it is dropped, the phone is signed out and every row stays.
3. **A token found in Flutter's store is only a candidate.** It carries no identity, so Kotlin first asks its server who it belongs to (`GET /api/auth/me`). Until the answer matches `meta.user_id`, no other request is sent with it: no upload, no download.
4. **Requests take the session as a parameter.** The address and the token of a request come from the same `StoredSession`; there is no settable base URL or token. The client follows no redirects.
5. **Saving order: session first, then the database.** Log-in and guest move save the session, then change `habits.db` in one transaction that also writes the identity. A stop between the two leaves a session that doesn't match, which rule 2 drops.
6. **An unfinished guest move is recognised before anything can wipe.** With none of the account's data on the phone it becomes a guest phone again; otherwise it stays tied to that account, and going elsewhere asks first.
7. **Temporary failures stay temporary.** Flutter's encrypted token is deleted only after a verified move, a later successful log-in, a definite answer that it isn't this account's, or when the database itself says nobody is signed in. There is no count of attempts.

## Considered Options

- **Compare only when both stores hold a token.** Misses the audit's case: Flutter's store can be empty while Kotlin's is stale.
- **Give Kotlin's token to Flutter's store too**, so Flutter could clear it. The plugin's format would become ours to maintain for ever, and a rollback build can't be changed for phones that already have it.
- **Always sign out after the upgrade.** Safe and simple, but it breaks K3: people stay signed in.
- **Wipe when anything disagrees.** Unsent changes and guest records are the only copy.

## Consequences

- One extra small request after the upgrade. Offline, the app opens as usual and syncs once the answer has come.
- After a return to Flutter and forward again with a different account, that person logs in once more. Nothing is lost.
- A stop between rule 5's two steps leaves an unused session in the account's **Signed-in devices** until it is signed out or expires (14 days).

## Checks

| Invariant | Check |
|---|---|
| No request carries one account's token for another's data | `IdentityMatrixTest`: every row of 04c §1.2; `FakeHabitsServer` records the address, token and rows of each request |
| Flutter → Kotlin → Flutter → Kotlin with two accounts, two servers and unsent rows | the same test on the PC, and a phone run on the A15 (G10) |
| A guest move survives a stop at every point | `GuestMoveCrashTest` (04c §2.4) |
| Address and token come from one object | the compiler: authenticated `HabitsApi` functions take a `StoredSession` |
| Flutter's entries outlive a temporary failure | device tests of 04 §6.2 |
