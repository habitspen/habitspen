**Start with the [README](README.md):** the stages, the rules for every session and what each chat (PLAN, up to three BUILD chats, CHECK + FIX) must do. **Two laptops work at the same time (K16):** which modules this one may write, and what comes before the branch and before the report, is in `two-laptops.md`.

Two owner decisions of 22 Dec 2026 override any older prompt or document that says otherwise (both in `01-charter-and-parity.md` §1):

- **K10:** the first Kotlin version does exactly what Flutter `4.1.0+42` does. No widgets, no watch, no new features or polishing: don't plan, specify or build them until the owner has run and tested the Kotlin build. What was taken out is in `after-the-first-version.md`.
- **K11:** it starts fresh. Nothing is taken over from the Flutter app on the phone, except backup files a person restores themselves (`adr/0014-start-fresh.md`).

The Gate 1 audit (`gate-1-audit.md`) describes the first draft. Every finding is answered, under the same ID, in the file below; read an audit finding together with its answer.

@README.md
@gate-1-resolution.md
