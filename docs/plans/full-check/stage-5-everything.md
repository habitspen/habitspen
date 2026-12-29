# Stage 5: Everything Together

**Question:** are the findings of Stages 1 to 4 right, what do they add up to, and what does nobody see who looks at one part only? You also write the one page the owner reads.

Rules, commands and the shape of your files: [README.md](README.md). **Start only when** the four reports `stage-1-report.md` to `stage-4-report.md` say *Finished*. If one doesn't, tell the owner which and what is missing, and ask whether to go on without it. **Read first:** all findings and reports, [behaviour.md](../../product/behaviour.md), [accounts-and-limits.md](../../product/accounts-and-limits.md), [privacy-and-retention.md](../../product/privacy-and-retention.md).

You are alone on the PC now, but keep using `--heavy`. How to start each part is at the top of the other stages' files: [server](stage-1-server.md), [website](stage-2-website.md), [Android](stage-3-android.md). For all of it on one server, start the website's (`test_web_e2e.py --built --serve`): a real phone (never an emulator, [Stage 3](stage-3-android.md) says how to keep it off the live site) reaches it at `http://127.0.0.1:<the website's port>` after `adb reverse tcp:<port> tcp:<port>`. An AI app needs the backend's port, `http://127.0.0.1:<the backend's port>/mcp`: on the real server nginx passes that address on, and here there is none.

---

## Step 1: Check Every Finding Again

1. **Each Serious and Medium one:** prove it once more **in your own way**, from the outside if the first proof was inside, without using the other agent's file. What you can't repeat, mark *not confirmed* with the reason; don't delete it.
2. **Put doubles together,** and set the levels so that the same kind of thing has the same level everywhere.
3. **Look for brothers:** where else in the project could the same mistake have been made? Try those places.
4. **Repaired meanwhile?** The copy stands still while the owner's `main` moves on: `git log --oneline HEAD..main`. Say so with the finding; it still belongs in the result.
5. **Pick up what was left lying:** everything under *Not proven*, *Not run* and *For other stages*. Prove what can be proven now.

**Done when** each finding says *confirmed*, *not confirmed* or *same as …*, and each leftover has an answer.

## Step 2: One Person's Whole Life

One person, a marker word in everything they write, on one server with the website, the app on a real phone and an AI connection:

1. Starts as a guest on the phone, writes for "two weeks", then makes an account and moves in.
2. Uses the website and the phone in turns, one of them offline for a while; adds a second phone (if only one is connected: Habits Pen (new) removed and installed again counts as one); connects an AI app that reads and writes; imports an old file on the website; exports everything.
3. Reaches limits; travels across time zones; changes email and password; forgets the password; loses a phone and presses *This wasn't me*.
4. Signs out here and there, comes back after months, deletes the account.

**After each station compare the three:** the same habits, days, scores and texts everywhere; nothing doubled, nothing missing; each screen says the truth about what is saved. **At the end** search database, logs, emails, exports, the phone's files and the browser for the marker words, and hold what is left against the privacy page.

**Done when** `stage-5/one-life.md` shows station × (website, phone, AI, server) without an empty cell.

## Step 3: Two People and a Crowd

1. `scripts/test_attacks.py` and `scripts/test_flood.py`. Compare what they try with today's list of routes from Stage 1: what has been added since and is missing in them? Try that by hand.
2. **A and B share something:** the same phone, the same browser, the same home connection, the same AI app, a file one sends the other. Does either ever see, change or slow down the other?
3. **A crowd at once:** many people signing up, importing, exporting, using AI connections. Look only for wrong answers, lost data and mixed-up people, not for speed.

**Done when** both runners' results are in the report and each shared thing was tried in both directions.

## Step 4: Small Faults Joined Together

For each of these people: what do they have, what do they want, and **which small faults, notes and allowed things together get them there?** Play it through on your copies from beginning to end.

| Who | Has |
|---|---|
| Finder | someone's old or lost phone |
| Colleague | five minutes at an open computer |
| Mail thief | a look into the mailbox for a few minutes |
| Ex-partner | knows the old password and the person's habits |
| Neighbour | the same wireless network |
| AI app maker | a connection the person allowed in good faith |
| Sender | a file the person will import, or a link they will open |
| Spammer | a thousand email addresses and as many internet addresses |
| Key thief | the deploy key, or the owner's GitHub session |
| Contributor | a pull request, or a library the project uses |

For each: how far do they get, how would the person notice, and **what can the person do to get rid of them for good?** If what one would naturally do isn't enough, that is a finding of its own.

**Done when** `stage-5/chains.md` has a paragraph for each of the ten, also where nothing was possible.

## Step 5: Promises and Facts

- **Every promise made to people,** against what the five stages saw: privacy page, terms, help, main website, app texts, [Play listing with its data safety answers](../../product/play-store-listing.md), `README.md`, `SECURITY.md`, [self-hosting](../../self-hosting.md). True, not true, or nobody can check.
- **What the project itself calls open** (logs, *Not proven*, known gaps): which of it matters for leaks, security or lost data? The rest needs no word.

**Done when** `stage-5/promises.md` lists each promise with its answer and where the evidence is.

## Step 6: The Page for the Owner

Write `full-check.local/RESULT.md`, for someone who doesn't read code, at most two pages before the lists:

```markdown
# Result of the full check, <date>
<Three sentences: can people trust it with their private notes today, what is the worst thing found, what to do first.>

## Repair first
| | Level | What can happen, in one sentence | Live now? | Work | Repair together with |
|---|---|---|---|---|---|

## Then
<the same table for the Medium ones>

## Small things
<one line each>

## For you to decide
<each with the choices and which one you recommend>

## Only you can do
<server, GitHub, other companies: what, where, how long>

## What was tried without finding anything
<the good news, with numbers>

## What nobody tested
<and what it would take>
```

*Work* is small (an hour), medium (a day) or large. The numbers are those of the findings files, so that `repair 1-03` leads to the right one. Put together what touches the same place, so that it is repaired once.

**Done when** each confirmed finding is in exactly one list, `git status --short` shows nothing, everything is stopped, and your last message repeats the three sentences, the *Repair first* list in plain words, and the owner's next step: read `RESULT.md`, then run `check.py finish` in the main folder.
