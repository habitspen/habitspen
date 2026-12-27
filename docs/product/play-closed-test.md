# Habits Pen on Google Play · Closed testing

> **On hold (owner, 22 Dec 2026, K12):** the closed test waits for the Kotlin app, `5.0.0`. The owner lifts this after using it for a while ([stage-f.md §6](../plans/kotlin-android-rebuild/stage-f.md#6-what-the-owner-decides), question 2).

The 17 December 2026 dashboard showed **0 of 11** setup tasks done, closed testing locked and **0** closed testers opted in. This is a planning snapshot. Check Play for current status. The prepared files on the owner's PC are in `screenshots/play-store/closed-test/` (ignored by Git). Open `Start here.html` in a browser. Nothing is submitted by the files.

## Dashboard checklist

Complete these in Play Console. Use the [listing and Data safety answers](play-store-listing.md). Confirm that the website, support inbox, privacy policy and deletion flow work from outside a signed-in session before submission.

1. **Privacy policy** · `https://habitspen.com/privacy`
2. **Sign-in details** · Some features require sign-in. Use the instructions below.
3. **Ads** · No ads. No advertising ID permission in the checked build.
4. **Content rating** · Provide `support@habitspen.com` for IARC correspondence. Pick All other app types. Check the [rating questionnaire](https://support.google.com/googleplay/android-developer/answer/9859655) and read the terms before accepting.
5. **Target audience** · 13–15, 16–17 and 18+. The app is designed for teens and adults. Under 13 is outside the intended audience. A content rating describes suitability and may differ from the intended audience.
6. **Data safety** · Review the six proposed data types in the [answer table](play-store-listing.md#data-safety-answers). Optionally import the local draft CSV into a blank form. Check every preview field. If Google changes the template or rejects it, use the table. Complete account creation, deletion links and other fields missing from the sample manually.
7. **Government apps** · No government affiliation.
8. **Financial features** · No financial features or services.
9. **Health** · Review journal mood labels and the habit-score comparison before certifying. Keep both forms consistent.
10. **Category and contact** · App › Productivity, `support@habitspen.com`, `https://habitspen.com`. Use relevant available tags only.
11. **Store listing** · Check the existing default language. The prepared copy uses British English. Upload the icon, graphic and eight numbered phone images. If Play requests other device screenshots, capture those layouts separately.

## Sign-in details

Use a dedicated, verified, reusable account with fictional sample entries. Test a fresh login from another device without needing email access, a one-time code or approval. Keep it available for future reviews. Enter credentials only in the Console fields. [Google's sign-in requirements](https://support.google.com/googleplay/android-developer/answer/15748846)

**Instruction name** · Habits Pen account and offline mode

```text
On first launch, tap “Log in or sign up”, choose “Log in” and enter the email and password provided above. Keep the default server. If already in guest mode, open Settings and tap “Log in”. Once signed in, open Settings to review Account, Data & sync and AI & MCP. To try local habits, routines, reminders, journal and stats without signing in, choose “Start without an account” on first launch.
```

## Closed test

1. Once setup unlocks the track, choose Testing › Closed testing › Manage track. Select **all available countries and regions** for this test. Select the existing **Habits Pen Testers** email list. Check the count there. Set feedback to `support@habitspen.com` once the inbox is confirmed.
2. Upload `5.0.0` (version code 5000000), built and checked as in [the release guide](play-store-release.md#each-google-play-upload), or a newer version if there is one by then. Use its notes in the track's language. Never upload the local kit or credentials as a bundle.
3. Review all changes in Publishing overview. The owner decides when to send for review and release to testers. Wait until the closed track is available. Copy its web joining link and verify it with a listed tester.
4. People already in internal testing must leave it before joining the closed test. If a switch would require uninstalling, sync or back up data first. Anyone on a higher build may need to wait for a newer closed release. [Google's testing guide](https://support.google.com/googleplay/android-developer/answer/9845334)
5. Google counts people who join, independently of the number on the list. If the reported 13 people all join, only one can leave without falling below 12. Recruiting a few extra genuine testers helps. Only Google can confirm eligibility. [Production access requirements](https://support.google.com/googleplay/android-developer/answer/14151465)

### Before 5.0.0 reaches a phone

`5.0.0` starts empty: it clears what an older version kept on the phone. Google Play often updates by itself, so **the owner sends this to everybody on the tester list some days before the release goes out.** Someone without an account whose phone updated first has lost what was there (owner decision K11); this message is what makes it fair.

```text
A new version of Habits Pen is coming in a few days. It has been rebuilt, and it starts empty on your phone. Please do one of these today:

• With an account: open Settings › Data & sync and tap Sync now until it says nothing is waiting. After the update, log in again and everything comes back.
• Without an account: open Settings › Data & sync and tap Save a backup file. After the update, restore that file in the same place.

If you skip this without an account, your habits on the phone will be gone after the update. Afterwards, please set your theme, reminder permission and fingerprint lock again. Thank you!
```

### Invitation to send after approval

```text
Could you try Habits Pen on Android for two weeks? Your feedback will help me get it ready for launch.

If you joined the internal test earlier, leave it first. Use the same invited Google account in your browser and the Play Store. Open [CLOSED TEST LINK], tap Become a tester, then install or update Habits Pen from Google Play. Version 5.0.0 starts empty: if you used an older version, tap Sync now (with an account) or save a backup file (without one) in Settings › Data & sync before you update. Please stay joined for at least 14 full days and until I confirm the test is complete.

Try a habit you care about, check it off on different days, set a reminder and try a journal entry with sample text. You can start without an account. If something feels confusing or breaks, email support@habitspen.com with your phone model, app version, what you tried and what happened. Please keep private entries, passwords and codes out of feedback. Thank you!
```

## Two-week plan

Use the dashboard count daily. Start planning from the twelfth qualifying opt-in. Each person needs their own continuous 14 days. The count alone cannot prove continuity when members change. Keep testing until the dashboard unlocks the application.

| Days | Try with sample data | Look for |
|---|---|---|
| 1–2 | Install from Play, start as guest, add a habit, tick it and reopen | Installation problems, unclear first steps, saved progress |
| 3–4 | Set up a routine, allow a reminder, change its time | Correct days and times, missing or duplicate notifications |
| 5–6 | Log a percentage, mark an avoid habit, change dates, check Stats | Correct display, understandable history and streaks |
| 7–8 | Write sample journal entries, filter them, try another theme | Readability, navigation, search and filters |
| 9–10 | Make offline changes, reopen, reconnect. Volunteers can test sync with their own accounts | Missing or duplicated entries |
| 11–12 | Try export with sample data, review feedback, retest any fixes | Usable backup and consistent results after an update |
| 13–14 | Repeat daily tasks and compare results across phones | Unresolved issues and reproducible evidence |

Keep private feedback outside this public repository. Record only what actually happened. Google sets no update quota in its published requirements. Ship fixes when useful.

| Date | Build | Opted in | Phone / Android | Task and steps | Expected / observed | Decision and fix build | Retest result |
|---|---|---|---|---|---|---|---|
| | | | | | | | |

## Production application after eligibility

- **Closed test** · Describe actual recruitment, engagement, differences from expected usage, collection methods and recurring feedback.
- **Audience** · Teens aged 13 and up and adults who want to plan routines, track progress and keep a private journal, including people who prefer offline use.
- **Value** · A person can plan a routine, get a reminder, log progress and reflect in a journal in one place. Tracking works offline without an account. Optional sync keeps a phone and the web app up to date.
- **First-year installs** · Use a realistic estimate based on your planned reach.
- **Readiness** · Identify observed issues, changes by build, follow-up checks, remaining risks and the evidence behind the release decision. Wait for real results before answering.
