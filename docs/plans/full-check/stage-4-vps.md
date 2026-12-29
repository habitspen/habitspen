# Stage 4: The VPS, Deploys, Backups and GitHub

**Question:** can someone get in from outside or through the pipeline, is the server really set up as the documents say, and does everything come back after the worst day?

Rules, commands and the shape of your files: [README.md](README.md). **Read first:** [deploy/README.md](../../../deploy/README.md), [vps-hardening.md](../../operations/vps-hardening.md), [backups-and-restore.md](../../operations/backups-and-restore.md), [email-and-monitoring.md](../../operations/email-and-monitoring.md), [the pipeline's threat review](../../operations/pipeline-threat-review-2026-12.md), [known gaps](../../architecture/pipeline-gaps-and-tradeoffs.md). What those two already list is known: check only whether it is still so.

> [!CAUTION]
> **You never sign in to the server,** with any key, for any reason. Real people use this site, and the machine also carries another website that is not part of this check. What you may do from outside is the list in Step 1 and nothing else. What there is to see inside, the owner fetches in Step 2.

---

## Step 1: From Outside, Like Any Visitor

**Allowed on the live site, in this step only:**

| | At most |
|---|---|
| `GET` and `HEAD` to `habitspen.com`, `www.habitspen.com`, `web.habitspen.com`, one after another, one a second | 150 in all |
| One plain connection attempt to each of the ports 22, 80, 443, 2375, 2376, 3000, 5432, 8000, 8080, 9000, 13000, 13001, 18000, 18001 | 1 each |
| Encrypted greetings (`openssl s_client`) to see certificates and versions | 15 |
| Questions to public name servers | as needed |

**Never:** signing in or up, anything that sends an email, `POST`, `PUT`, `PATCH`, `DELETE`, scanners, lists of guessed addresses, password guessing, floods, broken requests. Those belong to Step 3, on your own copy.

1. **Doors:** which ports answer. Only 22 (or the owner's own SSH port), 80 and 443 may.
2. **Names and encryption:** each name with and without `https`, over IPv4 and IPv6 if there is one; where it leads; certificate names, end date and chain; versions and ciphers; what an unknown name or the bare address gets to see.
3. **Headers** of a page, a file, an API answer, an error and a redirect, against [nginx-habits-headers.conf](../../../deploy/nginx-habits-headers.conf); versions given away.
4. **What must not answer:** the list of routes, health details, `.env`, `.git/HEAD`, source maps, test pages, backups. About twenty addresses, no more.
5. **Private addresses without a sign-in:** each `GET` route of `backend/app` once. Every one that isn't meant to be public answers `401` and gives nothing away.
6. **Names and email:** forgotten subdomains, records that point nowhere, SPF, DKIM, DMARC, CAA, against [email-and-monitoring.md](../../operations/email-and-monitoring.md).

**Done when** `stage-4/outside.md` holds each request with its answer in one line, and their number.

## Step 2: From Inside: the Owner Looks, You Compare

Read [server-look.sh](server-look.sh) first: it only looks, hides addresses and prints no secret. Make the folder `full-check.local/stage-4`, then give the owner exactly this and go on with Step 3 until the file is there. If the owner doesn't want to, write that under *Not run*.

1. In PowerShell on the PC:
   ```powershell
   scp C:\Users\ammar\dev\habitspen\docs\plans\full-check\server-look.sh <user>@<server>:
   ssh <user>@<server>
   ```
2. On the server, in the window that just opened. Leave it open:
   ```bash
   sudo bash server-look.sh
   ```
3. In a second PowerShell window:
   ```powershell
   scp <user>@<server>:server-look.txt C:\Users\ammar\dev\habitspen-check\full-check.local\stage-4\
   ```
4. Back on the server:
   ```bash
   rm server-look.sh server-look.txt
   exit
   ```

**Compare each of its ten parts** with the documents, line by line: who can log in and with what; what `sudo` allows; SSH settings; open doors and the firewall, including doors Docker opens past it; kernel settings; security updates and a waiting restart; each container's rights; who can read `.env`, keys, logs and backups; whether the installed scripts and nginx files are the project's (checksums); how long logs are kept against what the privacy page says; row rules on every table with user data; the last backup and the last restore check.

**Done when** `stage-4/inside.md` has a line for each promise of the hardening guide: *so*, *not so*, or *can't be seen*.

## Step 3: Rehearse What Goes Wrong

On your own copies. Everything here is heavy, one after the other.

1. **The start line:** `scripts/test_production_stack.py`, `scripts/test_nginx.py`, `scripts/test_alerts.py`. Read what they check, then do what they don't:
2. **The deploy key is stolen.** With `test_production_stack.py --keep` you have a server and a key to it: other commands, tunnels, file copies, odd arguments, very old versions, images from elsewhere. And at least thirty hostile compose files against [compose-policy.py](../../../deploy/compose-policy.py): more rights, folders of the host, its network, devices, other images, included files, anchors, merged and doubled keys, open ports, changed users, commands in odd places. What is the worst that gets through?
3. **A deploy is cut off at every stage:** connection lost, two at once, registry gone, broken image, a migration that fails halfway, the disk full, memory short, the server restarted. Each time: does the site keep answering, does one whole version run, is anything left over, does the next deploy work?
4. **nginx:** wrong and doubled `Host`, huge headers, slow bodies, a faked `X-Forwarded-For`. Whose address do limits and logs see then, over IPv6 too?
5. **Backups:** follow [backups-and-restore.md](../../operations/backups-and-restore.md) word for word, to the newest state and to a moment in the past. Then damage things: a file missing, cut off or changed, the wrong key, the bucket unreachable. Does the restore check notice, does the alert come, and how many minutes of people's work are lost at most?
6. **Everything the alerts promise:** cause each one; and what happens that nobody would be told about?

**Done when** each case has its result in `stage-4/rehearsals.md`, and nothing of yours is left in `docker ps -a`.

## Step 4: GitHub, and What Goes Into the Product

1. **Settings,** only reading (`gh api <address>` without `-X`, `-f`, `-F` or `--input`; names of secrets, never values): who has access, rules for `main`, the `production` environment, where secrets live, the default token, deploy keys, webhooks, apps, who may start workflows from a fork, private reports of security holes. Say for each item of the threat review whether it has been done since.
2. **Workflows** as a stranger with a pull request, as a library that turned hostile, and as someone who runs an old run again: what could each reach, in caches, images and the deploy?
3. **The scans** (`bash`, heavy): `scripts/lint_pipeline.sh`; `scripts/scan_vulnerabilities.sh` for the three images and with `--android`; exceptions in `.trivyignore.yaml` that are too old or no longer true. The scan for leaked secrets also reads the history, which it can't find in a second copy: there it reads *0 commits* and still says that all is well. Run it in a clone, and look at the number of commits it names:
   ```powershell
   git clone --quiet . full-check.local\stage-4\clone
   python docs\plans\full-check\check.py run --stage 4 --heavy -- bash full-check.local/stage-4/clone/scripts/scan_secrets.sh
   ```
4. **What the public repository tells a stranger,** its whole history included: addresses, names, serial numbers, people's words, how to reach the server. And what is inside the published images.
5. **Other companies** the product depends on (domain, mail, backups, error reports, chat, code, app store): what would someone have who took over that one account, and what would end it? What only the owner knows becomes a question for the owner.

**Done when** each workflow, setting and outside company has its line in `stage-4/supply.md`.

## Step 5: The Worst Day

1. **The server is gone.** Build a new one in containers, using only the project's documents and what they say the owner has kept. Each step that is missing, wrong or only in someone's head is a finding. How long does it take?
2. **Someone was on the server.** Write down in order what the owner would have to do: which keys and passwords, where, how everyone gets signed out, what people are told. Which of these steps is described nowhere, or has never been tried?
3. **Someone hosts Habits Pen themselves:** follow [self-hosting.md](../../self-hosting.md) word for word on an empty machine. Does it work, and is what comes out safe without knowing more than the guide says?

**Done when** each of the three was carried out in containers as far as that goes, with the missing steps listed.

## Step 6: Write It Up

Findings in order, report complete, all containers, networks and images of yours gone, last message as in [README §5](README.md#5-when-a-stage-is-finished). For each finding say who has to act: a change in the project, or the owner on the server, on GitHub or with another company.
