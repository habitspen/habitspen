# VPS Host & Network Hardening

Plain-language checklist for keeping the Ubuntu VPS running **Habits Pen** (`habitspen.com` and `web.habitspen.com`) locked down at the operating-system and network level.

The application stack already runs in read-only, capability-free Docker containers with `127.0.0.1`-only ports, least-privilege PostgreSQL roles, and nginx rate limits. This guide covers the **host OS layer** around it.

> [!NOTE]
> **What a single VPS can and cannot stop:** These steps block password-guessing bots, SSH brute force, Slowloris slow-connection attacks, IPv6 subnet rotation, and single-IP floods. A large volumetric DDoS flood aimed at your server's IP address must be absorbed *before* it reaches the VPS — either by your VPS provider's network DDoS shield or by placing Cloudflare in front of the domain (see [Volumetric DDoS & Cloudflare](#8-volumetric-ddos--cloudflare)).

---

## The Short Way: One Script for Every Server

[scripts/server/vps.sh](../../scripts/server/vps.sh) looks after any of the owner's Ubuntu servers. It finds out by itself whether it is on Habits Pen's server or on one with other websites (Docker, PM2), and on which port SSH answers. Copy it with `scp scripts\server\vps.sh <server>:vps`, log in, and run it without `sudo`:

| Command | What it does |
|---|---|
| `./vps audit` | Looks at everything and changes nothing: updates, disk, ports, SSH, `fail2ban`, websites, apps, attacks, errors, signs of a break-in |
| `./vps logs [HOURS]` | Only the attacks and errors |
| `./vps keys` | Who can log in, with which key, and when it was last used |
| `./vps update` | Ubuntu's updates, certificates, nginx, old Docker images, PM2. Asks before anything that restarts a site or deletes images |
| `./vps baseline` | Records what normal looks like, so that audits show what changed. Run it after changes of your own |
| `./vps secure` | Does sections 1 to 5 below, then bans a test address to prove that a ban reaches the firewall on the real SSH port |
| `./vps remove-key <name>` | Removes an old key. Works only while you are logged in with another key of yours; keeps a copy of the file |
| `./vps retire-runner` | Stops a GitHub runner for good and locks its account |

`secure` adds firewall rules and never removes one. Every workflow runs on GitHub's own computers, so no server needs a runner. After changing the script, run its rehearsal: `scripts/test_vps.py`.

The sections below explain the same settings, for doing them by hand.

---

## 1. Firewall (`ufw`) & Open-Port Check

Only SSH (`22` or your custom SSH port), HTTP (`80`), and HTTPS (`443`) should be reachable from the internet. PostgreSQL (`5432`) and the blue/green app ports (`18000`, `18001`, `13000`, `13001`) must listen on `127.0.0.1` only.

```bash
sudo ufw default deny incoming
sudo ufw default allow outgoing
sudo ufw allow OpenSSH
sudo ufw allow 80/tcp
sudo ufw allow 443/tcp
sudo ufw enable
sudo ufw status verbose
```

Verify listening sockets on the server:

```bash
sudo ss -tulpn
```

Only `sshd` (`22`) and `nginx` (`80`, `443`) should appear on `0.0.0.0` or `[::]`.

---

## 2. SSH Hardening & Deploy-Key Check

Disable password logins and direct `root` SSH login so only your SSH keys can connect. **Always test a new SSH login in a second terminal window before closing your current session.**

Create `/etc/ssh/sshd_config.d/99-hardening.conf`:

```text
PermitRootLogin no
PasswordAuthentication no
KbdInteractiveAuthentication no
PubkeyAuthentication yes
MaxAuthTries 3
X11Forwarding no
AllowAgentForwarding no
AllowTcpForwarding no
```

Validate and reload SSH:

```bash
sudo sshd -t && sudo systemctl reload ssh
```

Confirm from your PC that GitHub's deploy key is still locked to `habits-deploy` only (it must print `[deploy] REFUSED:` and never open a shell):

```powershell
ssh -i $HOME\.ssh\habits_deploy <user>@<server> "whoami"
```

---

## 3. Automatic Security Updates

Keep Ubuntu security patches applied automatically:

```bash
sudo apt-get update
sudo apt-get install -y unattended-upgrades apt-listchanges
sudo dpkg-reconfigure -plow unattended-upgrades
```

Some updates wait for a restart (`ls /var/run/reboot-required`). Do it with `sudo habits-reboot`, which waits for a running deploy.

---

## 4. `fail2ban` for SSH & Repeated Auth Abuse

`fail2ban` watches logs and temporarily bans repeat offenders at the firewall level.

```bash
sudo apt-get install -y fail2ban
```

Create `/etc/fail2ban/jail.d/habits.local` (replace `<your-home-ip>` if you have a static IP you never want banned):

```ini
[DEFAULT]
bantime = 1h
findtime = 10m
maxretry = 5
ignoreip = 127.0.0.1/8 ::1

[sshd]
enabled = true
port = <your SSH port>

[nginx-limit-req]
enabled = true
port = http,https
logpath = /var/log/nginx/error.log
findtime = 2m
maxretry = 15
bantime = 30m
```

Without `port`, bans block port 22 only, which does nothing for SSH on another port.

(`nginx-limit-req` reads nginx's error log. Refused journal searches aren't written there, because the line would hold the searched words; nginx refuses them all the same.)

Enable and check status:

```bash
sudo systemctl enable --now fail2ban
sudo fail2ban-client status
```

---

## 5. Kernel Network Settings (`sysctl`)

Enable SYN-flood protection and ignore bogus ICMP/source-routed packets. Use `rp_filter = 2` (loose mode) so Docker bridge routing keeps working cleanly.

Create `/etc/sysctl.d/99-habits-hardening.conf`:

```ini
net.ipv4.tcp_syncookies = 1
net.ipv4.conf.all.rp_filter = 2
net.ipv4.conf.default.rp_filter = 2
net.ipv4.conf.all.accept_redirects = 0
net.ipv4.conf.default.accept_redirects = 0
net.ipv6.conf.all.accept_redirects = 0
net.ipv6.conf.default.accept_redirects = 0
net.ipv4.conf.all.send_redirects = 0
net.ipv4.conf.default.send_redirects = 0
net.ipv4.conf.all.accept_source_route = 0
net.ipv6.conf.all.accept_source_route = 0
```

Apply immediately:

```bash
sudo sysctl --system
```

---

## 6. Swap Space (OOM Protection)

If your VPS has 2–4 GB RAM, a 2 GB swap file prevents a brief memory spike from causing the Linux kernel to kill PostgreSQL:

```bash
swapon --show
```

If empty, create a 2 GB swap file:

```bash
sudo fallocate -l 2G /swapfile
sudo chmod 600 /swapfile
sudo mkswap /swapfile
sudo swapon /swapfile
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab
```

---

## 7. Unknown-Host Catch-All in nginx

Bots routinely scan raw IP addresses or send random `Host:` headers. Check whether your server already has a `default_server` block:

```bash
sudo grep -rn "default_server" /etc/nginx/
```

If none is present (and your other hosted site doesn't expect unmatched hosts), add a minimal `/etc/nginx/sites-available/00-default-drop` that returns `444` (drops the connection) for unmatched `Host:` headers on port 80 and 443. Do **not** add `default_server` inside `nginx-habits.conf` if multiple independent sites share the VPS without coordination.

---

## 8. Volumetric DDoS & Cloudflare

If you ever put Cloudflare (orange cloud) in front of `habitspen.com` / `web.habitspen.com` for volumetric DDoS absorption:

- **Critical warning:** Without `ngx_http_realip_module` (`set_real_ip_from` for Cloudflare's published IP ranges + `real_ip_header CF-Connecting-IP`), nginx and the API will see **Cloudflare's edge IP** as `$remote_addr` for every visitor — meaning one rate-limited bot would lock out *all* users.
- Also keep **origin firewall rules** allowing ports `80`/`443` **only** from Cloudflare IPs so attackers cannot bypass Cloudflare by hitting the VPS IP directly.

---

## 9. Routine Health, Backups & Test Accounts

- **Secrets file permissions:** `chmod 600 ~/habit-tracker/.env` (never commit or share).
- **Watchdog & backups check:**
  ```bash
  cd ~/habit-tracker
  docker compose exec watchdog python -m app.watchdog once
  bash ~/habit-tracker/backups.sh status
  ```
- **DNS check:** Keep only one `_dmarc` TXT record on `habitspen.com`, with Resend's DKIM/SPF on `send.habitspen.com` and Purelymail's MX/SPF for your inbox.
- **Creating test accounts without hitting sign-up rate limits or Resend quota:**
  ```bash
  cd ~/habit-tracker
  docker compose exec api-$(sed -n 's/^COMPOSE_PROFILES=//p' .env) python -m app.cli create-user --email test@habitspen.com --name "Test"
  ```
