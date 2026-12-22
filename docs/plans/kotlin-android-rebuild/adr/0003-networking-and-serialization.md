# OkHttp 5 and kotlinx.serialization, without Retrofit or Ktor

> **Partly replaced:** rule 6's server address and token by [ADR 0008](0008-session-bound-to-its-account.md); rule 4 for large answers by [ADR 0011](0011-large-files-staged-on-disk.md); rule 2's single class by [ADR 0013](0013-fewer-modules-cohesive-classes.md).

The app talks to one HTTP + JSON API (sync, sign-in, account pages, AI & MCP keys) and must keep the Flutter client's rules (`api_client.dart`): `X-Habits-Client: android/<version>` and the session token on every request; 20-second timeouts, 60 seconds for sync and import, 4 seconds for log-out; HTTPS only in release builds, self-hosted servers included; one place that understands `401`, `426` and `429`; replies over 64 KB decoded away from the UI thread. It must also be tested on the PC against a scripted server and add little to the APK. We chose OkHttp 5 with kotlinx.serialization, called from one hand-written class, in a JVM library.

## Decision

1. **`:core:network` is a JVM library** on OkHttp 5 and kotlinx.serialization JSON with its Okio reader (`kotlinx-serialization-json-okio`). Nothing in it needs Android, so it is tested on the PC in milliseconds.
2. **`HabitsApi` is one hand-written class** with one `suspend` function per endpoint (`sync(request): ApiResult<SyncReply>`), built on OkHttp's coroutine call (`executeAsync()`), so cancelling the coroutine cancels the request. No annotations, proxies or reflection.
3. **Shapes live in `:core:sync-protocol`** as `@Serializable` classes with generated serializers. Unknown fields are ignored and missing fields take their defaults, because the server only ever adds fields ([backend-data-and-sync.md](../../../architecture/backend-data-and-sync.md)); the exact JSON settings are fixed in the sync document.
4. **Every reply is decoded as a stream** (`Json.decodeFromBufferedSource`) on the injected `io` dispatcher. There is no 64 KB threshold because nothing is ever decoded on the main thread, and peak memory is the decoded objects alone (Flutter held the whole text as well).
5. **HTTPS in three layers.** (a) The release client allows only `ConnectionSpec.MODERN_TLS`, so OkHttp itself refuses any `http://` URL; debug builds add `CLEARTEXT`. (b) The release manifest's network security config sets `cleartextTrafficPermitted="false"`; a debug-only config allows `localhost`, `127.0.0.1` and `10.0.2.2` for local servers. (c) The **Self-hosted server** field refuses `http://` in release builds with Flutter's message (AC-03). No certificate pinning: self-hosted servers bring their own certificates, and Flutter doesn't pin either.
6. **One interceptor** adds `X-Habits-Client` and the token. Timeouts are set per call (`call.timeout()`): 20, 60 or 4 seconds, as Flutter. One `OkHttpClient` per process (one connection pool, HTTP/2), built in `AppGraph`; the server address is read per call, so switching to a self-hosted server needs no new client.
7. **Failures are mapped once.** `ApiResult.Ok(value)` or `ApiResult.Failed(ApiFailure)`, where `ApiFailure` is `Offline`, `Timeout`, `NotHttps`, `Unauthorized(accountDeleted)`, `UpdateRequired`, `RateLimited(retryAfter)`, `Refused(status, code, detail)`, `Server(status)` or `BadReply`. `IOException` and `SerializationException` never leave the module; what each failure means for the app is decided in `:core:data` ([02b §3.5](../02b-coding-standards-and-slop-ban.md#35-errors-and-results)).

## Considered Options

- **Ktor client.** Its strength is multiplatform, but the phone and the watch are both Android. On Android it runs on top of OkHttp or `HttpURLConnection` anyway, so it is a second layer (client core, I/O, HTTP, utilities, plugins) with its own exception types to map. Its mock engine skips the real wire; MockWebServer exercises headers, compression, timeouts and the HTTPS rule as they really happen.
- **Retrofit.** Endpoints declared as an annotated interface and resolved through dynamic proxies at run time: reflection on first use during cold start and R8 keep rules for generic types. About forty fixed endpoints don't need it, and the `401`/`426`/`429` handling would still be hand-written.
- **`HttpURLConnection`, no library.** The platform's implementation is an old OkHttp fork without HTTP/2, with awkward cancellation and per-connection TLS settings; we would rebuild OkHttp, worse.

## Consequences

- OkHttp, Okio and the serialization runtime add a few hundred KB after R8; all are Apache-2.0 and acceptable to F-Droid.
- Every endpoint is a hand-written function with its own test. The protocol is small and only grows by added fields.
- Android 8–9 have no TLS 1.3; `MODERN_TLS` accepts TLS 1.2 there, exactly as the Flutter app's connections do today.

## Checks

| Invariant | Check |
|---|---|
| Release builds refuse `http://` | JVM test: the release client against MockWebServer on `http://` returns `ApiFailure.NotHttps` and the server records no request; the debug client succeeds |
| No cleartext in the release manifest | G9 merged-manifest check |
| Header and token on every request | JVM test calls every `HabitsApi` function and asserts `X-Habits-Client: android/<versionName>` and the token on each recorded request |
| Decoding never on the main thread | JVM test: a 5 MB sync reply is decoded on the given `io` dispatcher while Main is a test dispatcher that fails if used; debug StrictMode with death penalty on devices ([02b §3.4](../02b-coding-standards-and-slop-ban.md#34-coroutines)) |
| Status mapping | table-driven JVM test: plain `401`, `401 account_deleted`, `426`, `429` with and without `Retry-After`, `5xx`, malformed JSON, timeout, reset connection |
| Timeouts as Flutter | JVM test with MockWebServer delaying replies past 20, 60 and 4 seconds under a virtual clock |
| No Retrofit, Ktor, Gson, Moshi, reflection | G5 banned dependencies |
