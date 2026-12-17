# Habits Pen distribution, self-hosting and API access

17 December 2026 · Design direction and implementation brief

## Decisions to keep

- Support Google Play, F-Droid, direct APKs and builds from source. Keep one Android codebase and the same core features across channels.
- Keep local tracking and reminders usable offline without an account or Google services. Let users choose the official service or their own HTTPS server for sync.
- Allow independent self-hosting under the existing [AGPL-3.0 licence](../../LICENSE). An independent installation should work without approval, credentials or runtime services from habitspen.com.
- Enforce account access, data isolation, quotas and abuse controls on the server. Keep authorised scripts and optional MCP integrations working within their permissions. Installation source grants no extra privileges.
- Skip mandatory Play Integrity, installer checks, device certification and embedded app secrets. Check new dependencies for F-Droid compatibility.

These are goals. F-Droid acceptance and working releases from every channel still need verification.

## Prompt for Gemini Neon

Copy the block below into Gemini Neon with the Habits Pen repository open.

```text
Implement the distribution, self-hosting and API access decisions in docs/product/android-distribution-and-self-hosting.md. Work in this repository. Make and test the changes, then explain them in plain language.

Read the applicable AGENTS.md files first. Inspect the current implementation and preserve existing work. Identify which goals already pass, which need regression tests and which need code changes. Fix concrete gaps with the smallest maintainable changes. Keep the existing licence, scoring rules, account limits, package ID, user data and supported client compatibility.

1. Android and F-Droid
   Audit Flutter packages, transitive Android dependencies, native binaries, manifests and release build steps against the current F-Droid inclusion policy. Keep core functionality independent of Google Play Services, Play Integrity, Firebase and proprietary SDKs. Prefer one common build where practical.
   Inspect frontends/mobile/android/app/build.gradle.kts and .github/workflows/release-android.yml. The current release task expects the owner's upload key. Provide an explicit, documented way for an independent builder to produce an unsigned release APK for separate signing without that key. Preserve the normal Play signing checks. Never silently fall back to a debug key or publish an unsigned APK. Document how signing differences affect updates and how to protect guest data when switching channels.

2. Independent self-hosting
   Check docs/self-hosting.md and docker-compose.selfhost.yml against a clean local installation. Verify migrations, account setup, web access, Android server selection and two-way sync. Check for hard-coded official hosts in authentication, links, sync and optional MCP discovery. Use the configured instance where appropriate. Preserve the official default and HTTPS validation. Prevent credentials, session tokens and pending sync data from crossing servers or accounts. Keep guest reminders, tracking, journal and backups local. Document optional services and their configuration.

3. Server protection
   Verify that the server derives account identity from a valid session and checks ownership, permissions, input limits and quotas on every applicable operation. Preserve database row-level security, cookie protections, sign-in throttling and shared rate limits across API workers. Keep MCP permissions scoped. Do not trust a client-supplied account ID, app version, installer, user agent, CORS setting or bundled secret as proof of access. Preserve intentionally public routes. Add targeted protections only where a real gap exists.

4. Verification and handover
   Run relevant existing checks and add local regression tests for missing, expired and revoked sessions, cross-account isolation, quotas, guest offline use and switching servers. Verify the independent release build without a private key and the normal signing guard in an isolated checkout or test environment. Use only throwaway keys for local signed tests. Test without Google services where available. Separate verified results from untested assumptions and external F-Droid review.
   Update the relevant docs and work log. Report what already worked, changes and files, test results, remaining blockers and exact local build commands. Follow the repository's Android version and release-note rules if mobile code changes. Leave changes uncommitted. Never use production, real credentials, private signing keys or live user data. Do not push, deploy, publish or submit to any store.
```

## References

- [F-Droid inclusion policy](https://f-droid.org/en/docs/Inclusion_Policy/) and [signing process](https://f-droid.org/en/docs/Signing_Process/)
- [Google Play Integrity verdicts](https://developer.android.com/google/play/integrity/verdicts)
- [Self-hosting guide](../self-hosting.md) and [Android release guide](play-store-release.md)
