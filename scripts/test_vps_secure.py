"""Rehearses scripts/server/vps-secure.sh on a throwaway Ubuntu 24.04 with
systemd, set up like a neglected server: SSH on another port with passwords on,
an old key, a new key and GitHub's deploy key, a GitHub runner that controls
Docker, and neither a firewall nor fail2ban.

    python scripts/test_vps_secure.py

Run it after changing that script. Needs Docker and the internet (for apt), so
it is not part of the pipeline. About three minutes. It removes what it made.
"""

import subprocess
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SERVER = "vpssecure-server"
PORT = "51999"
PACKAGES = "systemd systemd-sysv dbus sudo openssh-server openssh-client procps iproute2 cron python3 nginx-light"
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


def secure(*args: str) -> tuple[int, str]:
    words = " ".join(f"'{a}'" for a in args)
    return root(f"SUDO_USER=anna bash /root/vps-secure.sh {words}", must=False)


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
        for key in old new deploy; do ssh-keygen -q -t ed25519 -N '' -C "$key key" -f /root/$key; done
        {{ cat old.pub; printf 'restrict,command="/bin/echo only-deploys" %s\\n' "$(cat deploy.pub)"; printf '%s' "$(cat new.pub)"; }} \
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
    root("tr -d '\\r' >/root/vps-secure.sh", (ROOT / "scripts/server/vps-secure.sh").read_bytes())


def steps() -> None:
    state = "cat /etc/ssh/sshd_config.d/* /home/anna/.ssh/authorized_keys /etc/passwd /etc/group; ls -R /etc/fail2ban /etc/ufw 2>&1 || true"
    before = root(state)[1]
    print("\n=== check, before", flush=True)
    code, said = secure("check")
    check(code == 0 and before == root(state)[1], "check runs to its end and changes nothing", said)
    for words in (f"answers on port {PORT}", "PasswordAuthentication is 'yes', should be 'no'", "anna has 2 keys that open a shell",
                  "'deploy key' may only run its one command", "a GitHub runner is still installed", "fail2ban isn't running",
                  "ufw is", "account 'github-runner' can log in too"):
        check(words in said, f"it reports: {words}", said)

    print("\n=== a key can't go before another one has logged in", flush=True)
    code, said = login("old")
    check(code == 0 and "a-shell" in said, "the old key opens a shell", said)
    code, said = secure("remove-key", "old key")
    check(code != 0 and "lock yourself out" in said and login("old")[0] == 0, "removing the old key is refused", said)

    print("\n=== apply", flush=True)
    code, said = secure("apply")
    check(code == 0 and "tried a ban: it reaches the firewall, on port " + PORT in said, "apply ends, and a ban on the real port works", said)
    check("should be" not in said and "its bans block the SSH port " + PORT in said and "recidive is off" not in said,
          "its own check afterwards is content with SSH, fail2ban and the kernel", said)
    code, said = login("new")
    check(code == 0 and "a-shell" in said, "the new key opens a shell afterwards", said)
    check("only-deploys" in login("deploy")[1], "the deploy key still does only its one thing")
    said = root(f"ssh -F none -p {PORT} -o PubkeyAuthentication=no -o BatchMode=yes anna@127.0.0.1 true", must=False)[1]
    check("(publickey)" in said, "a password isn't even asked for", said)
    rules = root("ufw status verbose")[1]
    check("Status: active" in rules and "deny (incoming)" in rules and PORT in rules and "80/tcp" in rules and "443" not in rules,
          "the firewall allows SSH and what nginx serves, nothing else", rules)
    code, said = secure("apply")
    check(code == 0, "a second apply works too", said)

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
    code, said = secure("remove-key", "deploy key")
    check(code != 0 and "GitHub's deploys use it" in said, "the deploy key can't go by its name", said)
    code, said = secure("remove-key", "old key")
    check(code == 0 and login("old")[0] != 0 and login("new")[0] == 0 and "only-deploys" in login("deploy")[1],
          "the old key is out; the new one and the deploy key work", said)
    check(root("stat -c '%U %a' /home/anna/.ssh/authorized_keys")[1].split() == ["anna", "600"], "the key file kept its owner and rights")
    code, said = secure("remove-key", "new key")
    check(code != 0 and login("new")[0] == 0, "the last key can't go", said)
    code, said = secure("retire-runner")
    alive = root("pgrep -u github-runner; systemctl list-unit-files 'actions.runner*' | grep -c '^actions'; id -nG github-runner; "
                 "getent passwd github-runner", must=False)[1]
    check(code == 0 and alive.split("\n")[0] == "0" and "docker" not in alive and "nologin" in alive, "the runner is stopped, locked and without Docker", said + alive)
    code, said = secure("check")
    check("anna has 2 keys" not in said and "none runs here" in said and "only anna controls Docker" in said, "check agrees", said)
    print(said)


def main() -> int:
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
