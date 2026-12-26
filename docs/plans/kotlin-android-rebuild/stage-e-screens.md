# Stage E: What the Account Screens Do

Written 25 Dec 2026. The split and the shared names are in [stage-e.md](stage-e.md), requests and sync in [stage-e-sync.md](stage-e-sync.md). Chat 2 builds §1 to §7 in `:feature:auth`, chat 3 §8 to §11 in `:feature:settings`. Flutter files are under `frontends/mobile/lib/ui/`. Sizes in dp, text as *size / weight*. **What isn't written here is in the named file; copy it.**

---

## 1. The Parts All of Them Use (`account_screens.dart`)

- **`AuthScaffold`:** padding 20, 16 above; at most 420 wide; the logo with the wordmark (mark 52), with a round *Back* of 44 before it when opened on top of something; 36 below it the content; an optional footer at the bottom of the screen. Scrolls when the keyboard is open; dragging closes the keyboard.
- **`AuthField`:** at least 64 high, corners 20, the label 14 / 600 inside at the top, text 17 / 500. Focus: 2 dp accent line and a soft ring of 4. Wrong: the same in the colour for deleting. It grows with the text size.
- **`AuthPasswordField`:** dots (Outfit 20 / 600, 3.2 apart), hint `••••••••`, at the right a round eye of 44: *"Show password"* / *"Hide password"*. Autofill: *username*, *email*, *password*, *new password* as in Flutter, so that a password manager can fill and save.
- **`AuthMessage`:** one line of news under the fields, never two. A mistake in red 14 / 600, with links of 15 / 600 under it; else a note with an info mark in the accent. Opens in 240 ms; TalkBack reads it when it appears.
- **`AuthMainButton`** 60 high, reversed, an arrow at the right that turns into a spinner or a tick; grey while it can't be pressed. **`AuthSecondaryButton`** 48 high.
- **`Cooldown`** (`core/cooldown.dart`): counts to a **moment**, so leaving the app doesn't stop it. On buttons *"60s"*, *"1m 01s"*, *"1h 02m 05s"*; in sentences *"45 seconds"*. A server's *"Try again in 1 minute."* is replaced by the running time (`formatRateLimitMessage`). At its end: *"You can try again now."*
- **Never in the saved state:** passwords, codes, reset tickets, the guest's choice (C43). Email, name, server address and the mode are.
- A `Problem` with `retryAfter` starts the cooldown of the button that was pressed.

---

## 2. Log In and Sign Up (AC-02, AC-03, GU-03) · `login_screen.dart`

One screen, two modes; it opens as the first screen when signed out (Welcome only on a fresh install), or on top of Welcome and of the guest's Settings.

| | Log in | Sign up |
|---|---|---|
| Title and line | *"Welcome back."* / *"Pick up your streaks where you left them."* | *"Start fresh."* / *"One small habit a day."* |
| a guest | *"Log in."* / *"Your habits on this phone can come with you."* | *"Create an account."* / *"Free. Everything on this phone moves into it."* |
| a guest whose address waits | *"Log in to finish."* / *"Log in to the account you just created. This phone's data moves into it."* | — |
| Fields | Email, Password | *"Name (optional)"* / *"What should we call you?"* (100 characters), Email, Password |
| Below the fields | *"Forgot password?"*, right | *"At least 8 characters"* with an info mark, left |
| Button | **Log in** | **Create account** |
| Below the button | — | *"By signing up you agree to the Terms and Privacy Policy."*, both open in the browser |

- **The switch** *Log in | Sign up*: 56 high; missing when the server allows no sign-up (`features.signup = false`), which also leads back to Log in. *"Forgot password?"* is missing when it sends no email. Until the server has answered, both are there. Asked when the screen opens, when the address loses the focus, on returning to the app while unknown, and with **Log in**.
- **Movement:** the title, the lower line and the button's text leave in 190 ms and arrive in 420 / 560 ms with delays of 110, 190 and 70; the Name row opens in 300 / 420. Numbers in `_ModeSwap` and `_BlurReveal`; **no blur**. Reduce motion: fade of 120 ms.
- **Self-hosted server:** a round button of 44 at the bottom right (*"Self-hosted server"*; TalkBack *"Hide self-hosted server"*) opens *"Server URL (HTTPS)"*. With another address than the usual one its edge stays in the accent.
- **Start without an account** at the end, only when this screen is the first one, nobody is a guest and no account's data is on the phone.
- *"Android phone"* is the device's name in the list, as today.

**What stands in the message line,** the first that fits:

| When | Text |
|---|---|
| Log in, a field empty | *"Enter your email and password."* |
| Sign up, a field empty | *"Enter your email and a password."* |
| Sign up, fewer than 8 characters | *"Use at least 8 characters."* |
| `email_taken` | the server's text, for a guest *"An account already exists on this email. Log in to it, or choose another."*; links **Log in** and **Forgot password?** |
| `email_taken` for the guest's own waiting address | goes to Log in: *"Your account is confirmed. Log in to move this phone's data into it."* |
| `email_unverified` | the server's text as a note, link **Send a new link** (*"Sending…"*, *"Send a new link in 45s"*) |
| any other problem | its text |
| `sessionEnded` | *"You were signed out. Log in again to keep syncing."* · *"This account was deleted, so its data was removed from this phone."* · *"Your account was deleted."* · *"Log in to finish moving your phone's data."* with the email filled in (C14) |
| a guest's address waits | *"Waiting for you to confirm <email>. Open the emailed link, then log in."* |

Which field turns red: `_passwordOnlyError`, `_emailTaken` and `invalid` in the file. A change in any field clears the line, but not while a wait runs. While the button waits it says *"Try again in 45s"*.

---

## 3. Check Your Email · `_CheckEmailStep`

After **Create account**. The burst with an envelope (780 ms), *"Check your email."*, *"We sent a confirmation link to **<email>**. Open it to confirm your address, then log in here or on the web."*, for a guest *"… then log in here to move this phone's data into your account."* Below: *"The link works for 24 hours. Nothing there? Check your spam folder, or send it again."*

**Back to log in** fills in the address. **Send it again**: *"Sending…"*, *"Send it again in 45s"*; 60 s from the start.

The guest's address is now `guest_pending_email`: the index of Settings shows *"Waiting for you to confirm <email>"*, and Log in says *"Log in to finish."* The guest card and the Account, Data & sync and AI & MCP pages now have the single **Log in to finish** button. The Account page explains the emailed link. Log in reopens on the server where the guest signed up.

---

## 4. Welcome Back (AC-05) · `welcome_back_screen.dart`

After every log-in, over the tabs. Closes by itself, by a tap anywhere, or by Back.

| | Title | Line |
|---|---|---|
| an empty phone | *"Welcome,"* / *"Anna."* | *"Getting things ready."* |
| habits are there | *"Welcome back,"* / *"Anna."* | *"Downloading your data…"*, then *"Your habits are ready."* |
| a guest moving | *"Moving your phone's data to your account…"*, 30 instead of 38 | *"Your habits stay on this phone too."* |

- The first word of the name, if it has at most 18 characters; no name: *"Welcome back."*
- **1,550 ms** (550 with Reduce motion), one vibration at the start. If the sync still runs then, it waits up to **2.1 s**, when moving **12 s**, with a spinner, *"1,234 items downloaded"* and *"Tap anywhere to open while it finishes"*.
- The burst (`HpAuthSuccessBurst`): light, three rings, eight sparks, the mark springs up, a tick at its corner. Drawn while drawing, without recomposing. Standing still with Reduce motion.
- App Lock doesn't cover it: who has just logged in is not asked again until the app is left.

---

## 5. Password Reset (AC-04) · `account_screens.dart`, `reset_code_screen.dart`

1. ***"Forgot password?"*** *"Enter your email and we'll send you a 6-digit code to choose a new one."* **Send reset code**, **Back to log in**. Empty: *"Enter your email."*
2. ***"Enter the code."*** *"If **<email>** has a Habits Pen account, we sent it a 6-digit code. It works for 15 minutes."*
   - Six boxes, at least 64 high, 8 apart, over **one** invisible number field (*"6-digit code"*, autofill of codes, digits only, at most six). The box that comes next has a 2 dp accent line and a cursor. Each digit drops in, 380 ms.
   - The sixth digit checks by itself after 120 ms. **Right:** ACCEPT, a letter every 62 ms from below on reversed boxes; 900 ms later the next page **replaces** this one. **Wrong** (`code_wrong` or `422`): FAILED every 44 ms, red, a shake of 460 ms; 1,100 ms later the boxes are empty and the server's text stands below. **Any other problem:** boxes empty, the text, no FAILED.
   - Fewer than six and the button: *"Enter the 6-digit code from your email."*
   - *"Didn't get it?"* **Resend code** (60 s from the start; *"Resend in 45s"*, *"Sending…"*) → *"A fresh 6-digit code was sent."* **Use a different email** goes back.
   - The blur of today's falling digits is left out like every other ([README §1](README.md#1-what-changed-from-the-12-steps)); the stretch stays.
3. ***"Choose a new password."*** *"For **<email>**."* Twice; *"At least 8 characters."* Mistakes: *"Enter a new password."*, *"The passwords don't match."*, else the server's. **Set new password** → ***"Password changed."*** *"Log in with your new password. Every device was signed out, so log in on the web again too."* **Log in**; Back does the same.
   - `link_gone` → ***"The code ran out."*** *"That took longer than 30 minutes, so the code no longer works. We can send you a new one."* **Request a new code**.

---

## 6. A Guest's Question (GU-05, C14) · `guest_login_sheet.dart`

A card at the bottom of the screen, corners 28, 18 from the edges; not to be closed while it works. Closing it = **Cancel**.

| Step | Text | Buttons |
|---|---|---|
| 1 | *"Bring this phone's data?"* / *"This phone has <summary>. Add them to <email>, or use only what is already in that account."* | **Add them to my account** (*"Checking your account…"*) · **Use only my account's data** · **Cancel** |
| 2, after *Use only…* | *"Remove this phone's data?"* / *"Everything on this phone (<summary>) is deleted, and the data in <email> downloads instead. Save a backup file first if you may want it."* | **Save a backup file** · **Remove and log in** in red (*"Logging in…"*) · **Back** |

`DoesNotFit` and every problem stand in red between text and buttons; the card stays open. Unforeseen: *"Couldn't reach your account. Check your connection and try again."* After **Cancel** the phone is as before.

**The unfinished move** (`UnfinishedMove`, C14) is the same card with the sentence and the three buttons of [04c §2.3](04c-accounts-writes-and-privacy.md#23-recovery-guest_move--1-and-no-usable-session). It comes before any other log-in, before **Start without an account**, and, with **Log out anyway**, before signing out.

---

## 7. The First Download, and Update Required (T-19)

**While `firstDownload`:**

- **`DownloadBanner`** (`HpSyncingBanner` in `hp_skeleton.dart`), at the top of the list on Today, Tiles, Journal and Stats: a card with corners 18, a spinner of 18, the tab's own title (it stands at each call, for example `today_screen.dart:1171`) with *"1,234 items loaded so far"*, at 0 *"Bringing your habits, routines and journal onto this phone."* The number counts up.
- **Placeholders** in the shape of the real rows as long as a tab has nothing to show yet. As soon as something is there, it stands in their place; nothing jumps when the banner goes. Which shapes: `TodaySyncSkeleton`, `TilesHabitsSyncSkeleton`, `TilesRoutinesSyncSkeleton`, `JournalSyncSkeleton`, `StatsSyncSkeleton`.
- Everything can be used meanwhile. A tick on a habit that is already there holds.
- **The words of an empty tab** don't show before the download has ended: an account isn't empty only because it hasn't arrived.

**Update required** (`HpUpdateRequiredCard`): a card on Today with *"Update required"* / *"Install the latest version of Habits Pen to keep syncing."*, as long as `updateRequired`. It opens nothing and can't be dismissed; everything else works.

---

## 8. Settings › Account (ST-02) · `settings_cards.dart`, `settings_sheets.dart`

**The index:** the card shows the name, or the email if there is none, the first letter in the circle, and the email below. Values: *Data & sync* → the first that fits of *"Update required"* (as a warning), *"Downloading…"*, *"Syncing…"*, *"Offline"*, *"3 pending"*, *"Up to date"*; *AI & MCP* → *"Enabled"*; *Privacy & security* → *"Locked"* as in Stage D; the others as for a guest. The *Server* row of *About* shows only with another server than the usual one.

**The page** asks for `account.refresh()` when it opens. Sections with these lines:

| Section | Line | Content |
|---|---|---|
| Profile | *"Your display name and the email address linked to your Habits Pen account."* | circle 52, name 21 / 600, email; *Name* (*"Your name"*, 100 characters) with **Save** (*"Saving…"*, grey while nothing changed) → *"Name saved"*; **Change email** |
| Password | *"Update your password at any time. Changing it signs out every other device."* | **Change password** |
| Session | *"End your session on this phone."* | **Sign out**, red |
| Danger zone | *"Permanently remove your account, habits, logs and notes from Habits Pen."* | the text of `_DeleteCard`, **Delete account** |

**The sheets and the card:**

- **Change email:** new address and password; *"That doesn’t look like an email address."* after leaving the field, or at once with a space or a second `@` (`_emailValid`, `_emailLooksWrong`); **Send the link** (*"Sending…"*) → *"Check your new inbox"* / *"We sent a link to **<new>**. Open it within 24 hours to switch. Until then you log in with <old>."* **Done**.
- **Change password:** current, new, repeated; *"Use at least 8 characters."*, *"The passwords don't match."* once a field was left; → *"Password changed. Your other devices were signed out."*
- **Delete your account?** the text with *"Copies in the server's encrypted backups disappear within 32 days."*, the password, **Delete my account**, **Keep my account**. Then Log in with *"Your account was deleted."*
- **Sign out of this phone?** With changes that wait: *"Habits Pen’s data is removed from this phone. **3 changes** haven’t synced yet and would be lost."* Without: *"Your data is removed from this phone. It stays on the server and comes back when you log in again."* **Sign out** (*"Signing out…"*), **Stay signed in**. With an unfinished move: §6.

---

## 9. Settings › Data & sync (ST-06) · `settings_cards.dart:1310`, `settings_screen.dart:600`

*"How your changes stay up to date between this phone and the web."* The card, first that fits:

| `SyncStatus` | Title | Icon |
|---|---|---|
| `running`, `firstDownload` | *"Downloading your data…"* | spinner |
| `running` | *"Syncing…"* | spinner |
| `updateRequired` | *"Update required. "* and its message | info, red |
| `offline` | *"Offline."* | offline, red |
| `problem` | the text | info, red |
| `lastSyncedAt` | *"Synced 2 minutes ago."* | cloud with tick, green |
| nothing yet | *"Not synced yet."* | cloud, muted |

Second line: while downloading *"1,234 items loaded so far"* or *"Downloading from your account…"*; while sending *"Uploading your changes"*; else *"Nothing waiting to upload."* / *"3 changes waiting to upload."* Then `refused` and C17's line with a × (*"Dismiss sync note"*). **Sync now** → *"Everything is synced."* or the problem, *"Could not sync."* without one. Below: *"Everything you do is saved on this phone first, so the app works offline and syncs when you reconnect."*

**Export & import:** the three exports and **Import data** of the guest's page. The JSON export of an account is made by the phone from what is on it, as today. **No Restore and no Delete guest data for an account.** The import sheet's three outcomes are in [04c §6](04c-accounts-writes-and-privacy.md#6-imports-into-an-account-three-outcomes): on `Unknown` the sheet closes. Below, with a screen icon: *"You can also export or import from **web.habitspen.com** in any browser under Settings › Data & sync."* Toasts here: *"File saved."*, *"Could not save the file."*

---

## 10. Settings › Privacy & security (ST-05) · `settings_cards.dart:1100`, `activity.dart`

1. **The lock's section** of Stage D.
2. **New sign-in emails** / *"Get an email when a device that never signed in before signs in to your account."* The switch *"Email me about new sign-ins"*, the text about *“This wasn’t me”*. Toasts *"We’ll email you about new sign-ins"* / *"New sign-in emails off"*. `signInEmails = null` → *"Connect to the internet to see this setting."* with **Try again**.
3. **Signed-in devices · 2 of 16** (C41; without numbers until known) / *"A device stays signed in until you sign it out or it goes unused for 14 days. Up to 16 signed-in devices."* This device first (*" · this device"*, no button), then by last use: *"Active 5 minutes ago"*, **Sign out** → *"<name> signed out"*. **Sign out all other devices** → *"1 other device signed out"* / *"3 devices signed out"*. The list is asked for again after each. Offline: *"Connect to the internet to see your devices."* with **Try again**; while loading, grey rows.
4. **Recent activity:** the newest five, **Show all activity** opens a tall sheet: 50 at a time, **Show older** (*"Loading…"*), *"Nothing yet."* Row: icon by `kind` (`activityIcon`), the server's `title`, *"Dec 25, 14:05 · Pixel 7 · 203.0.113.9"*; `sign_in_failed` and `deletion_requested` in red. Asked for again after a device was signed out.

---

## 11. Settings › AI & MCP (ST-07) · `settings_ai.dart`

1. **Server URL:** the address the server names, first `https://web.habitspen.com/mcp`; **Copy URL** → *"Server URL copied"*.
2. **Quick setup:** five tabs, Claude, ChatGPT, Cursor, Antigravity, Other MCP apps; line and three steps each (`_mcpGuides`, lines 24 to 86, with the address from **Copy URL** in each guide).
3. **Connected apps & keys:** *"2 of 20 active"*, **New access key**. Card: name, *"OAuth app"* or *"Access key"*, *"hp_pat_ab… · Created Dec 25, 14:05 · Last used 2 hours ago"* / *"Never used"*; *"Read habits, routines & stats"* — *"Always on"*; the five switches (`_mcpPermMetas`); *"Permanent deletion is never allowed."*; **Revoke**.
   - A switch changes at once and sends **only itself**; refused → it goes back, with the text as a toast; else *"Permissions updated"*. Two quick changes of one connection go one after the other.
   - None: *"No AI apps or access keys connected yet. …"* Offline: *"Connect to the internet to manage AI & MCP connections."* with **Try again**.
4. **New access key** (tall sheet): *"Key name"* / *"e.g. Claude Desktop"*, the switches (first two on), **Create key** (*"Creating…"*; not to be closed meanwhile) → *"Save your access key"*, *"Key created for <name>. Save this key now — you won’t be able to see it again."*, the key, **Copy key** → *"Access key copied"*, **Done**. The copy is marked as sensitive (`EXTRA_IS_SENSITIVE`), so Android doesn't show it in its little preview; the window is secure while the sheet is open (C45).
5. **Revoke <name>?** *"This app or key will lose access to your Habits Pen account immediately."* **Revoke access**, **Cancel** → *"<name> revoked"*.

The guest's page *"Needs an account"* stays as Stage C built it.
