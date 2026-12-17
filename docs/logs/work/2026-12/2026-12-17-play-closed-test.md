# Google Play setup and closed testing · local kit

## 1. Branch, date and status

17 December 2026 · `codex/play-closed-test-setup` from `main` at `f3b63e0`. Local preparation complete. Nothing saved, uploaded, submitted or released in Play Console. No messages sent.

## 2. Owner decisions

Prepare everything locally. The owner will enter dedicated reviewer credentials directly in Play Console. Plan for all available countries on the closed track with the existing Habits Pen Testers list. The public checkout lacks the referenced tracker files and log index, so these choices are recorded here and in the checklist.

## 3. What changed

Prepared a local browser checklist for all 11 setup items with copy buttons, sample artwork, listing text, sign-in instructions, a Data safety CSV, notes for builds 28 and 29, an invitation, daily and issue logs and production application prompts. Updated the public guide to distinguish optional sign-in, structured mood labels and recorded account security actions.

## 4. What was checked

- Read the signed-in dashboard. It showed 0 of 11 setup tasks complete, closed-test tasks locked and 0 closed opt-ins. The 12-person, 14-day requirement applies. Build 28 on internal testing and the 13-person list came from the owner's pasted summary and need a fresh check when setting up the track.
- Checked the release manifest inside the existing local bundle. Package `com.habitspen.app`, version `4.0.10+29`, target API 36. Java verified the signature, reporting a self-signed chain and no timestamp. No known debug or throwaway label found. No comparison against the registered Play upload certificate.
- Checked Android dependencies, guest and login flows, imports, debugging restrictions, account activity, data retention, mood and connection features. Reviewed Google's [Data safety guidance](https://support.google.com/googleplay/android-developer/answer/10787469), [Health declaration](https://support.google.com/googleplay/android-developer/answer/14738291), [reviewer access](https://support.google.com/googleplay/android-developer/answer/15748846) and [testing requirements](https://support.google.com/googleplay/android-developer/answer/14151465).
- Read the 10 PNG dimensions and inspected a contact sheet. Counted 25, 79 and 2,307 characters in the three listing fields. Compared all 763 rows against the public Google sample, preserving the template except for response values. Checked the six selected types and their purposes.
- Ran the local checklist offline in isolated Edge at 320, 390, 768 and 1380 px widths. Checked all 15 copy values with a test clipboard, progress after reload, invitation substitution and all images. Checked ZIP integrity, relative links, original image bytes, absence of private addresses and identifiers in text, Markdown lengths and whitespace.

## 5. Owner actions

Open the local checklist beside Play Console. Enter the verified reviewer login directly there. Verify public links and the support inbox. Review the two classification questions below, confirm IARC answers and check all fields after any draft import. Send for review only once satisfied.

## 6. Scope

Documentation and local materials only. No Android, web, API, production server or release changes. No app version bump. No credentials included. The draft uses Google's public sample format. Import acceptance, live URLs and account access were not tested.

## 7. Follow-up

Review mood classification and the sharing exemption for ongoing user-authorised connections. Confirm the track, selected countries, list size and release. After availability, check the joining link and remind existing internal testers to leave that test first. Keep real feedback and tester identities outside the public repository. Apply when Play shows eligibility.

## 8. Files changed

- `docs/README.md`
- `docs/product/play-store-listing.md`
- `docs/product/play-store-release.md`
- `docs/product/play-closed-test.md`
- `docs/logs/work/2026-12/2026-12-17-play-closed-test.md`
- Local only, ignored by Git · `screenshots/play-store/closed-test/` (18 files) and `screenshots/play-store/Habits Pen - Play setup.zip`
