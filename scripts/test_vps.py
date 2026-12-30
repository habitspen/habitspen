"""Rehearses scripts/server/vps.sh on a throwaway Ubuntu 24.04 with systemd,
set up like a neglected server: SSH on another port with passwords on, an old
key, a new key and GitHub's deploy key, a GitHub runner that controls Docker,
neither a firewall nor fail2ban, a website that gives away its .env file, and
PM2 with an app that is down. Later the same server plays Habits Pen's.

    python scripts/test_vps.py          (--show prints the first audit)

Docker and PM2 are stand-ins that answer like the real ones and write down what
they are told to delete. Run it after changing that script. Needs Docker and
the internet (for apt), so it is not part of the pipeline. About four minutes.
It removes what it made.
"""

import subprocess
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SERVER = "vpssecure-server"
PORT = "51999"
PACKAGES = "systemd systemd-sysv dbus sudo openssh-server openssh-client procps iproute2 cron python3 nginx-light openssl curl ca-certificates"
IMAGES = "ghcr.io/habitspen/habitspen"
# Which answers it gives depends on the question's words, as with the real one.
DOCKER = r"""#!/bin/bash
all="$*"
case "$all" in
    *SecurityOptions*) echo "name=apparmor name=seccomp" ;;
    "ps -a --format {{.Image}}") echo "IMAGES-api:v5"; echo "IMAGES-postgres:v1"; echo "used-elsewhere:1" ;;
    "ps -aq") echo c1; echo c2; echo c3 ;;
    "ps -q") echo c1 ;;
    "ps --format {{.Names}}: {{.Status}}") echo "shop: Up 3 hours (healthy)" ;;
    "ps --format {{.Names}}") echo shop ;;
    *RestartPolicy*) echo "/shop|running|healthy|0|false|unless-stopped"; echo "/blog|exited|-|0|false|always"; echo "/once|exited|-|0|false|no" ;;
    *Privileged*) echo "/shop|false|bridge||/var/run/docker.sock,|[]" ;;
    "logs --since"*) echo "all fine"; echo "TypeError: x is not a function"; echo "INFO uvicorn.error Shutting down" ;;
    "images --format {{.CreatedAt}}|{{.Tag}} IMAGES-api") for n in 5 4 3 2 1; do echo "2026-12-0$n|v$n"; done ;;
    "images --format {{.Repository}}:{{.Tag}}") for n in 1 2 3 4 5; do for r in api web postgres; do echo "IMAGES-$r:v$n"; done; done
        echo "ghcr.io/old/name-api:x1"; echo "node:24"; echo "used-elsewhere:1"; echo "<none>:<none>" ;;
    "system df --format"*) echo "Images|20GB"; echo "Build Cache|14.6GB" ;;
    "volume ls -qf"*) echo v1 ;;
    rmi* | "builder prune"* | *volume*rm* | "system prune"*) echo "$all" >>/var/tmp/deleted ;;
esac
exit 0
""".replace("IMAGES", IMAGES)
PM2 = """#!/bin/bash
[ "$1" = jlist ] && echo '>>>> a line of noise' && echo '[{"name":"shopfront","monit":{"memory":73400320},"pm2_env":{"status":"online","restart_time":2,"SECRET":"dont-print-me"}},{"name":"broken","monit":{"memory":0},"pm2_env":{"status":"errored","restart_time":15}}]'
[ "$1" = -v ] && echo 5.0.0
exit 0
"""
SITE = """
server { listen 80; server_name site.test; return 301 https://site.test$request_uri; }
server { listen 443 ssl; server_name site.test; root /srv/site;
  ssl_certificate /etc/letsencrypt/live/site.test/fullchain.pem; ssl_certificate_key /etc/letsencrypt/live/site.test/privkey.pem; }
"""
results: list[bool] = []


def check(good: bool, what: str, said: str = "") -> None:
    results.append(good)
    print(f"  {'PASS' if good else 'FAIL'}  {what}" + ("" if good else "\n    | " + said.replace("\n", "\n    | ")), flush=True)


def docker(*args: str, input: bytes | None = None) -> tuple[int, str]:
    done = subprocess.run(["docker", *args], input=input, capture_output=True)
    return done.returncode, (done.stdout + done.stderr).decode("utf-8", "replace")


def root(command: str, input: bytes | None = None, must: bool = True) -> tuple[int, str]:
    code, said = docker("exec", "-i", SERVER, "bash", "-c", command, input=input)
    if must and code != 0:
        raise SystemExit(f"failed: {command}\n{said}")
    return code, said


def vps(*args: str, key: str = "new") -> tuple[int, str]:
    """As the owner does it: logged in over SSH as anna, with her own copy."""
    words = " ".join(f'"{a}"' for a in args)
    code, said = root(f"ssh -F none -n -i /root/{key} -p {PORT} -o IdentitiesOnly=yes -o BatchMode=yes -o LogLevel=ERROR "
                      f"-o StrictHostKeyChecking=accept-new anna@127.0.0.1 './vps {words}'", must=False)
    # A fault of bash itself, such as an unset variable, ends no report. So look.
    check("vps: line" not in said and "command not found" not in said, f"vps {' '.join(args)}: no fault in the script itself", said)
    return code, said


def login(key: str, options: str = "") -> tuple[int, str]:
    return root(f"ssh -F none -i /root/{key} -p {PORT} -o IdentitiesOnly=yes -o BatchMode=yes {options} "
                "-o StrictHostKeyChecking=accept-new anna@127.0.0.1 echo a-shell", must=False)


def start() -> None:
    code, said = docker(
        "run", "-d", "--privileged", "--cgroupns=private", "--label", "project=habit-tracker", "--name", SERVER,
        "ubuntu:24.04", "bash", "-c",
        "[ -e /ready ] || { for try in 1 2 3 4 5; do apt-get update -qq && DEBIAN_FRONTEND=noninteractive "
        f"apt-get install -y -qq {PACKAGES} && touch /ready && break; sleep $((try * 5)); done; }}; "
        "exec /lib/systemd/systemd")
    if code != 0:
        raise SystemExit(said)
    until = time.monotonic() + 300
    while root("test -e /ready && systemctl is-active nginx", must=False)[0] != 0:
        if time.monotonic() > until:
            raise SystemExit("the server never came up")
        time.sleep(1)
    root(f"""
        useradd -m -s /bin/bash anna; groupadd docker; usermod -aG docker anna
        useradd -m -s /bin/bash github-runner; usermod -aG docker github-runner
        install -d -m 700 -o anna -g anna /home/anna/.ssh; cd /root
        for key in old new theirs deploy; do ssh-keygen -q -t ed25519 -N '' -C "$key key" -f /root/$key; done
        {{ cat old.pub; printf 'restrict,command="/bin/echo only-deploys" %s\\n' "$(cat deploy.pub)"; printf '%s\\r\\n' "$(cat theirs.pub)"; printf '%s' "$(cat new.pub)"; }} \
            >/home/anna/.ssh/authorized_keys
        chown anna:anna /home/anna/.ssh/authorized_keys; chmod 600 /home/anna/.ssh/authorized_keys
        printf 'PasswordAuthentication yes\\n' >/etc/ssh/sshd_config.d/50-cloud-init.conf
        printf 'Port {PORT}\\n' >/etc/ssh/sshd_config.d/port.conf
        cat >/etc/systemd/system/actions.runner.test.service <<'UNIT'
[Service]
User=github-runner
ExecStart=/bin/bash -c 'exec -a "/home/github-runner/bin/Runner.Listener run" sleep infinity'
[Install]
WantedBy=multi-user.target
UNIT
        systemctl daemon-reload; systemctl enable -q --now actions.runner.test; systemctl restart ssh.socket
    """)
    root("tr -d '\\r' >/home/anna/vps; chmod +x /home/anna/vps; chown anna:anna /home/anna/vps", (ROOT / "scripts/server/vps.sh").read_bytes())
    root("cat >/usr/local/bin/docker; chmod +x /usr/local/bin/docker", DOCKER.encode())
    root("install -d /home/anna/.nvm/versions/node/v24/bin /home/anna/.pm2; cat >/home/anna/.nvm/versions/node/v24/bin/pm2; "
         "chmod +x /home/anna/.nvm/versions/node/v24/bin/pm2; chown -R anna:anna /home/anna/.nvm /home/anna/.pm2", PM2.encode())
    root("cat >/etc/nginx/conf.d/site.conf", SITE.encode())
    root("""
        echo 'anna ALL=(ALL) NOPASSWD: ALL' >/etc/sudoers.d/anna
        su anna -c "exec -a 'PM2 v5.0.0: God Daemon (/home/anna/.pm2)' sleep infinity" >/dev/null 2>&1 &
        install -d /srv/site /etc/letsencrypt/live/site.test; echo hello >/srv/site/index.html; echo 'DB_PASSWORD=x' >/srv/site/.env
        cd /etc/letsencrypt/live/site.test
        openssl req -x509 -newkey rsa:2048 -nodes -days 60 -subj /CN=site.test -addext subjectAltName=DNS:site.test,DNS:moved.test \\
            -keyout privkey.pem -out fullchain.pem 2>/dev/null
        cp fullchain.pem /usr/local/share/ca-certificates/site.crt; update-ca-certificates >/dev/null 2>&1
        echo "$(ip -4 route get 1.1.1.1 | sed -nE 's/.* src ([0-9.]+).*/\\1/p') site.test" >>/etc/hosts
        echo '203.0.113.9 moved.test' >>/etc/hosts
        nginx -t -q && systemctl reload nginx
    """)


def steps() -> None:
    state = "cat /etc/ssh/sshd_config.d/* /home/anna/.ssh/authorized_keys /etc/passwd /etc/group; ls -R /etc/fail2ban /etc/ufw 2>&1 || true"
    before = root(state)[1]
    print("\n=== audit, before", flush=True)
    code, said = vps("audit")
    check(code == 2 and "SUMMARY" in said and "Audit finished" in said, "the audit runs to its end", said)
    check(before == root(state)[1], "it changes nothing")
    for words in ("SSH accepts passwords (PasswordAuthentication yes)", "3 keys can open a shell as anna: old key, theirs key, new key", "Key 'deploy key'", "tied to a command",
                  "A GitHub runner is installed or running", "fail2ban is not installed", "UFW", "anna that can log in: ubuntu github-runner",
                  "These accounts control Docker too, which is as good as root: github-runner",
                  "https://site.test answers (200)", "https://site.test/.env serves what looks like a secrets", "moved.test points to '203.0.113.9'",
                  "site.test: certificate valid for", "PM2 app shopfront: online, 70 MB, 2 restart(s)", "PM2 app broken is errored",
                  "PM2 doesn't start with the server", "blog is exited", "once is exited (it isn't set to start by itself)",
                  "shop holds the Docker socket", "shop: 1 error line(s)", "No baseline yet"):
        check(words in said, f"it reports: {words}", said)
    check("dont-print-me" not in said and "Habits Pen" not in said.replace("HABITS PEN", "Habits Pen") and "habit-tracker" not in said,
          "it prints no secret of an app, and nothing about Habits Pen", said)

    if "--show" in sys.argv:
        print(said)

    print("\n=== a key can't go before another one has logged in", flush=True)
    code, said = login("old")
    check(code == 0 and "a-shell" in said, "the old key opens a shell", said)
    check(login("theirs")[0] == 0 and login("new")[0] == 0, "so do two others")
    code, said = vps("remove-key", "old key", key="old")
    check(code != 0 and "with this very key" in said and login("old")[0] == 0, "removing the key in use is refused, whoever else logged in before", said)
    code, said = root("su - anna -c './vps remove-key \"old key\"; ./vps secure'", must=False)
    check(said.count("lock yourself out") == 2 and login("old")[0] == 0, "without a login by key, neither remove-key nor secure does anything", said)

    print("\n=== secure", flush=True)
    code, said = vps("secure")
    check("Tried a ban: it reaches the firewall, on port " + PORT in said and "SECOND window" in said, "secure ends, and a ban on the real port works", said)
    check("Password logins are off" in said and f"Its bans block SSH port {PORT}" in said and "is banned for longer (recidive)" in said
          and "[\u2717]" not in said, "its own check afterwards finds no problem", said)
    code, said = login("new")
    check(code == 0 and "a-shell" in said, "the new key opens a shell afterwards", said)
    check("only-deploys" in login("deploy")[1], "the deploy key still does only its one thing")
    said = root(f"ssh -F none -p {PORT} -o PubkeyAuthentication=no -o BatchMode=yes anna@127.0.0.1 true", must=False)[1]
    check("(publickey)" in said, "a password isn't even asked for", said)
    rules = root("ufw status verbose")[1]
    check("Status: active" in rules and "deny (incoming)" in rules and 
          sorted({line.split()[0] for line in rules.splitlines() if "ALLOW IN" in line}) == ["443/tcp", f"{PORT}/tcp", "80/tcp"],
          "the firewall allows SSH and what nginx serves, nothing else", rules)
    code, said = vps("secure")
    check("Tried a ban" in said and "STOPPED" not in said, "a second time works too", said)

    print("\n=== a real attacker, from another address", flush=True)
    root("ip netns add bad; ip link add v0 type veth peer name v1 netns bad; ip addr add 10.77.0.1/24 dev v0; ip link set v0 up; "
         "ip -n bad addr add 10.77.0.2/24 dev v1; ip -n bad link set v1 up")
    bad = (f"ip netns exec bad ssh -F none -p {PORT} -o ConnectTimeout=4 -o BatchMode=yes -o PubkeyAuthentication=no "
           "-o StrictHostKeyChecking=accept-new nobody-here@10.77.0.1 true")
    said = root(bad, must=False)[1]
    check("(publickey)" in said, "it reaches SSH at first", said)
    for _ in range(7):
        root(bad, must=False)
    until = time.monotonic() + 60
    while "10.77.0.2" not in root("fail2ban-client status sshd")[1] and time.monotonic() < until:
        time.sleep(0.5)
    time.sleep(1)
    said = root(bad, must=False)[1]
    check("(publickey)" not in said and ("refused" in said or "timed out" in said), "after guessing it is shut out by itself", said)
    check(login("new")[0] == 0, "the owner still gets in")
    for _ in range(3):
        root("fail2ban-client set sshd unbanip 10.77.0.2; sleep 1.5; fail2ban-client set sshd banip 10.77.0.2; sleep 1.5")
    until = time.monotonic() + 60
    while "10.77.0.2" not in root("fail2ban-client status recidive")[1] and time.monotonic() < until:
        time.sleep(0.5)
    said = root("fail2ban-client status recidive; fail2ban-client get recidive bantime")[1]
    check("10.77.0.2" in said and "604800" in said, "after three bans it is shut out for a week", said)

    print("\n=== the old key and the runner go", flush=True)
    code, said = vps("remove-key", "deploy key")
    check(code != 0 and "GitHub's deploys use it" in said, "the deploy key can't go by its name", said)
    code, said = vps("remove-key", "old key")
    check(code == 0 and login("old")[0] != 0 and login("new")[0] == 0 and "only-deploys" in login("deploy")[1],
          "the old key is out; the new one and the deploy key work", said)
    code, said = vps("remove-key", "theirs key")
    check(code == 0 and login("theirs")[0] != 0 and login("new")[0] == 0, "a key whose line came from Windows goes by its name too", said)
    check(root("stat -c '%U %a' /home/anna/.ssh/authorized_keys")[1].split() == ["anna", "600"], "the key file kept its owner and rights")
    code, said = vps("remove-key", "new key")
    check(code != 0 and login("new")[0] == 0, "the last key can't go", said)
    # A container's program with the runner's user number: another process namespace.
    root("(setsid unshare --pid --fork setpriv --reuid github-runner --clear-groups sleep 7777 >/dev/null 2>&1 &) ; sleep 1; pgrep -u github-runner -f 'sleep 7777'")
    code, said = vps("retire-runner")
    check(root("pgrep -f '^sleep 7777'", must=False)[0] == 0, "a container's program with the runner's user number lives on", said)
    root("pkill -KILL -f 'sleep 7777'; sleep 0.5", must=False)
    alive = root("pgrep -u github-runner; systemctl list-unit-files 'actions.runner*' | grep -c '^actions'; id -nG github-runner; "
                 "getent passwd github-runner", must=False)[1]
    check(code == 0 and alive.split("\n")[0] == "0" and "docker" not in alive and "nologin" in alive, "the runner is stopped, locked and without Docker", said + alive)
    code, said = vps("keys")
    check("anna: 'new key' opens a shell; last used: 20" in said and "(you are logged in with it now)" in said and "'deploy key' may only run its one command" in said and "old key" not in said,
          "keys lists who is left", said)

    print("\n=== baseline", flush=True)
    code, said = vps("baseline")
    check(code == 0 and "Baseline saved" in said, "it is recorded", said)
    code, said = vps("audit")
    check("Nothing changed since the baseline" in said and "No GitHub" not in said and "retire-runner" not in said
          and "Exactly one key can open a shell" in said, "the audit is content with keys, runner and baseline", said)
    root("cat /root/old.pub >>/home/anna/.ssh/authorized_keys")
    code, said = vps("audit")
    check("Changed since the baseline: SSH keys" in said and "old key" in said, "a key that sneaks in is reported", said)
    root("sed -i '/old key/d' /home/anna/.ssh/authorized_keys")

    print("\n=== update, on a server with websites", flush=True)
    code, said = vps("update", "--yes")
    gone = root("cat /var/tmp/deleted")[1].split("\n")
    check(("Packages updated" in said or "Everything is up to date" in said) and "config is valid; reloaded" in said, "packages and nginx are done", said)
    check(gone == ["builder prune --filter until=168h -f", ""], "only week-old build leftovers go; images and volumes stay", str(gone))
    check(login("new")[0] == 0, "the owner still gets in")

    print("\n=== the same on Habits Pen's server", flush=True)
    root("rm /var/tmp/deleted; install -d -o anna -g anna /home/anna/habit-tracker; echo IMAGE_TAG=v5 >/home/anna/habit-tracker/.env; "
         "chmod 600 /home/anna/habit-tracker/.env; chown anna:anna /home/anna/habit-tracker/.env")
    code, said = vps("audit")
    check("7. THE HABITS PEN STACK" in said and "SUMMARY" in said and "No certificate on this server covers habitspen.com" in said
          and ".env is private" in said and "WEBSITES & APPS" not in said, "the audit looks at the Habits Pen stack instead", said)
    root("sed -i 's/seq 1 30/seq 1 1/' /home/anna/vps")  # don't wait for an app that isn't here
    # Without a terminal and without --yes, every question counts as a no.
    code, said = vps("update")
    check(root("cat /var/tmp/deleted 2>/dev/null", must=False)[1] == "" and "Kept them" in said, "without a yes nothing is deleted", said)
    code, said = vps("update", "--yes")
    gone = root("cat /var/tmp/deleted")[1].split("\n")
    old = {f"{IMAGES}-{r}:v{n}" for n in (1, 2) for r in ("api", "web", "postgres")} - {f"{IMAGES}-postgres:v1"}
    check(set(gone[0].split()[1:]) == old, "of the app's versions, the running one, two older ones and postgres's image in use stay", str(gone))
    check(set(gone[1].split()[1:]) == {"ghcr.io/old/name-api:x1", "node:24"}, "of the others, only unused ones go", str(gone))
    check(gone[2:] == ["builder prune -af", ""], "then the build cache, and no volume", str(gone))


def main() -> int:
    sys.stdout.reconfigure(encoding="utf-8")  # the script's signs, on a Windows console too
    docker("rm", "-fv", SERVER)
    try:
        start()
        steps()
    finally:
        docker("rm", "-fv", SERVER)
    print(f"\n{results.count(True)} passed, {results.count(False)} failed")
    return 0 if all(results) else 1


if __name__ == "__main__":
    sys.exit(main())
