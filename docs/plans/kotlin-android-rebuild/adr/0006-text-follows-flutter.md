# Text is trimmed, folded, measured and sorted the way Flutter does it

Names, tags, journal text and limits all depend on four small text operations: removing spaces at the ends, ignoring capitals, counting characters and sorting. Kotlin's defaults do each of them differently from Dart, and the server (Python) and the web (JavaScript) differ from Dart and from each other in a few rare characters. We checked all four by running them on 20 Dec 2026 (Kotlin through the Java `Character` and `String` rules its functions use, on Java 25). The Kotlin app replaces 4.1.0+42 in place and reads its database, so we chose Dart's behaviour, written as small functions in `:core:model` ([03 §5](../03-domain-core-spec.md#5-text)), and banned the Kotlin defaults in main sources.

## Decision

1. **Trimming** is `trimWhiteSpace()`: Dart's set (U+0009–000D, 0020, 0085, 00A0, 1680, 2000–200A, 2028, 2029, 202F, 205F, 3000, FEFF). Kotlin's `trim()` also removes U+001C–001F and keeps U+0085 and U+FEFF.
2. **Ignoring capitals** is `foldCase()`: each code point through `Character.toLowerCase(int)`, which gives Dart's results (`İstanbul` → `istanbul`, `ΟΔΟΣ` → `οδοσ`). Kotlin's `lowercase()` gives `i̇stanbul` (two code points for `İ`) and a word-final `ς`.
3. **Lengths are code points** (`codePointLength()`, `takeCodePoints(n)`), as the server's limits (Python `len`) and Flutter's `runes` count them; never `String.length`, which counts 👍🏽 as 4. Typing caps cut at whole characters (03 §7.4).
4. **Sorting names** is `compareCodePoints()`, the order Flutter gets from SQLite's `BINARY` collation; `String.compareTo` puts emoji before U+E000–U+FFFF.
5. **Bans:** rule F28 rejects `trim()`, `trimStart()`, `trimEnd()`, `isBlank()`, `isNotBlank()`, `lowercase()` and `equals(…, ignoreCase = true)` in main sources; Lint HP13 flags `String.length` compared with a `MAX_*` limit ([02b](../02b-coding-standards-and-slop-ban.md)), in every module.

## Considered Options

- **Kotlin's defaults.** Shortest code, but a Group or tag that 4.1.0 treated as one name could become two after the upgrade (or the reverse), a habit name with a trailing U+0085 would gain or lose it, and an emoji-heavy entry under the server's 50,000 limit would be refused on the phone.
- **The server's Python rules.** The server is the record of truth for accounts, but guests never reach it, and 4.1.0's database (which the upgrade reads) was written with Dart's rules. Python also differs from Dart in only a handful of rare characters, so matching it would move the phone away from the reference for no visible gain.
- **The web's JavaScript rules.** Same problem; JavaScript's `trim` keeps U+0085, which Dart removes, and its `toLowerCase` matches Python's, not Dart's.
- **ICU (`android.icu`) case folding.** Full Unicode folding, but `android.icu` is not on the plain JVM where `:core:model` is tested (02 §2), and its results differ from Dart's too.

## Consequences

- An upgraded phone compares, joins and sorts names exactly as 4.1.0 did: same Groups joined, same tags, same order.
- The differences already present between the phone and the server (a Turkish `İ`, a Greek final `Σ` or, on the server only, a German `ß` in a Group name; U+FEFF at the end of a name) stay as they are in 4.1.0; they are recorded in the step-3 log, not fixed here.
- Every module that touches text calls the `:core:model` functions; a reviewer sees `trimWhiteSpace()` where Kotlin code usually says `trim()`.

## Checks

| Invariant | Check |
|---|---|
| The four functions give Dart's results | `TextTest` in `:core:model` (03 §8): the trim set, both case examples, 👍🏽 = 2 code points, no split surrogate pair, emoji against U+E000 |
| No Kotlin trimming, blank checks or case changes in main sources | detekt `ForbiddenMethodCall` (F28) |
| Limits are measured in code points | Lint HP13 |
| Tags and limits equal the server's | `TagsTest` and `LimitsMatchServerTest` (03 §8) |
