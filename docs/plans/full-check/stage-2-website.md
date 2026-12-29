# Stage 2: The Website

**Question:** can a hostile text, link or page do something in someone's browser, does anything private stay behind in it, and does every screen do what it says, also on a bad day?

Rules, commands and the shape of your files: [README.md](README.md). **Read first:** [frontends/browser/AGENTS.md](../../../frontends/browser/AGENTS.md), [web-architecture.md](../../architecture/web-architecture.md), [web-verification-and-gotchas.md](../../architecture/web-verification-and-gotchas.md), [behaviour.md](../../product/behaviour.md), [privacy-and-retention.md](../../product/privacy-and-retention.md).

**The owner is changing the look at this moment.** Colours, sizes, spacing and wording are no findings unless something can't be read or used.

**Your own website with a server behind it,** the way it is deployed. It prints its address, accounts and password; its emails land in the newest `%TEMP%\habits-e2e-mail-*` folder. Start it in the background and end it with the second command:

```powershell
python docs\plans\full-check\check.py run --stage 2 --heavy --minutes 6 -- python scripts/test_web_e2e.py --built --serve
python docs\plans\full-check\check.py end --stage 2
```

Fill one of its accounts (`--preset` starter, year or heavy; the port is the backend's):

```powershell
$env:TEST_PASSWORD = 'e2e-test-password'
python scripts\seed_test_account.py --url http://127.0.0.1:<port> --email e2e-test@example.com --password-env TEST_PASSWORD --preset heavy
```

**Drive the browser** with a script in `full-check.local/stage-2/`; the project has everything it needs:

```js
import { createRequire } from "node:module";
const { chromium } = createRequire(new URL("../../frontends/browser/package.json", import.meta.url))("playwright-core");
const browser = await chromium.launch({ channel: "msedge" });
```

**A test of one function** goes to `frontends/browser/src/full-check.local/x.test.ts` and runs with `--in frontends/browser -- pnpm exec vitest run src/full-check.local`. Move it to `full-check.local/stage-2/` afterwards.

---

## Step 1: Start Line and Map

1. In `frontends/browser`: `pnpm lint`, `pnpm test`, `pnpm build`; then `python scripts/test_web_e2e.py --built`. All heavy. Note the numbers.
2. **Map into `stage-2/map.md`:** every page (public, signed out, signed in, and any that answers in the finished build without being meant for visitors); every place that shows text written by a person, an AI app or a file; every place that reads the address bar; every place that stores something in the browser; every other host a page talks to.

**Done when** the map is complete enough that each later step can walk down it and tick places off.

## Step 2: Hostile Words, Links and Pages

- **Every text field gets hostile content,** through the website, the server's routes, sync, an import and an AI connection: HTML and script in all its spellings, `javascript:` and `data:` links, broken and nested Markdown, very long words, invisible characters, text that turns the reading direction. Then look at **every** place of your map that shows it: lists, titles, toasts, the search's highlights, Recent activity, device names, the consent page, the page title, both CSV files, emails.
- **The address bar:** every parameter and every `#…` with another website, `//other.example`, a script, double encoding. Does any log-in, confirmation or consent lead away from the app? Is anything done just by opening a link?
- **If a script did get in,** what would still stop it? Try it: put one into the page by hand and see what the content security policy lets it load, send and read.
- **Another website against ours:** a page of your own that frames each page, sends forms, images and requests to each changing route, opens and is opened by the app. Serve it from `http://127.0.0.1:<port>` while the app runs on `localhost`: browsers count another port alone as the same website and send the cookies along.
- **The AI consent page:** can a name, a picture or an address make it look like something else? Does it say in plain words what the app will be able to do?

**Done when** every place of the map that shows or reads foreign text was tried with at least five kinds of hostile content, each result noted.

## Step 3: What Stays in the Browser

1. **List what is stored** while using every page: cookies with their settings, local and session storage, databases, caches, history entries, page titles, downloads, what the browser offers to fill in.
2. **Then end the session in every way:** Sign out, signed out from another device, expired, password changed elsewhere, account deleted, another person signs in, in the same tab and in a second one that stayed open. After each: the Back button, a reload, the second tab, a page opened from history. Record it in pictures frame by frame: **nothing of the first person may show for even a moment**, and nothing may be saved into the wrong account.
3. **Answers with private content,** exports included: may the browser or anything on the way keep them?
4. **Unfinished writing** (entry, note, editor): kept or thrown away as [behaviour.md](../../product/behaviour.md) says, and never shown to the next person.
5. Private words in addresses, in what is sent to other hosts, in the console and in error reports.

**Done when** `stage-2/stays-behind.md` shows each kind of storage × each way of ending.

## Step 4: Every Screen, Also on a Bad Day

1. **Walk through [behaviour.md](../../product/behaviour.md) sentence by sentence.** Each one about the website: tried, and *true*, *not true* or *can't be tried*. At 360, 768 and 1280 px, in the four themes; with the keyboard alone; at 200% zoom; with Reduce motion; and what a screen reader is told (names, order, focus after closing something).
2. **A bad connection:** offline in the middle of saving; answers late, in the wrong order, twice, cut off, or HTML instead of data; each of `401`, `403`, `409`, `413`, `422`, `426`, `429`, `500`, `503`. Does the screen say the truth: is what looks saved really saved?
3. **Impatience and two tabs:** double clicks, leaving at once, the same habit or entry changed in two tabs, on the phone and the web.
4. **Time:** midnight passing with the page open, a computer woken after a night, the change to summer time, time zones from −11 to +14, a clock that is wrong.
5. **Nothing typed gets lost** without a question: every editor, every way of leaving it.
6. **At the limits:** an account with everything at its maximum. Can every single thing still be found, opened and changed? Longest names, fullest day, empty account.

**Done when** each sentence about the website has its mark in `stage-2/behaviour.md` and each fault has a picture.

## Step 5: The Same Numbers and the Same Files

- **Scores, streaks and statistics** for thousands of made-up habits and days: what the website works out itself (`src/lib/habits.ts`) against what the server answers. Then on the screen: Today, Stats and the Habit page say the same about the same day.
- **There and back:** export, import into an empty account, export again: the same content. *Merge* twice doesn't double anything; *Replace all* leaves exactly the file.
- **Files from elsewhere:** each kind in `shared/import-cases/`, and broken, huge, empty, wrongly encoded and hostile ones. What does the page say, and is the account untouched after a refusal?
- **The CSV files** opened as a spreadsheet would read them: commas, quotes, line breaks, emoji, formulas.

**Done when** the report says how many habits and days were compared, and which files went there and back.

## Step 6: The Public Pages and What Visitors Download

1. **Every page of the main website, help, terms, privacy, support, sitemap, robots, not found:** each link works, each picture loads, on a phone too, and with scripts switched off as far as it is meant to.
2. **Every claim on them:** true today? Compare with the code and the documents, above all the privacy page: what is stored, for how long, who else gets data, which cookies.
3. **Record every request** of a full visit, signed out and signed in. Each other host must be one the privacy page names.
4. **What the finished build contains:** passwords, keys, internal addresses, source maps, notes for developers, pages meant for tests. Search the files under `.next`, not the source.

**Done when** `stage-2/claims.md` lists each claim with *true*, *not true* or *nobody can check*, and all hosts are named.

## Step 7: Write It Up

Findings in order, report complete, your server ended, test files moved out of `src/`, last message as in [README §5](README.md#5-when-a-stage-is-finished). Add which of your scripts would make a good permanent test.
