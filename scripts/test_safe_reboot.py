"""deploy/habits-reboot and the deploy's lock, on an Ubuntu 24.04 that really restarts.

    backend/.venv/Scripts/python scripts/test_safe_reboot.py [--keep]

In a throwaway container with systemd and nginx, set up by deploy-install.sh:

  1. a second deploy at the same time stops before changing anything;
  2. "sudo habits-reboot" during a deploy waits for it, new deploys are refused
     meanwhile, and the server restarts only after the deploy has ended;
  3. afterwards deploys work again;
  4. called off (Ctrl+C) or killed, it leaves nothing that stops a deploy;
  5. it refuses to restart a server whose nginx would not come back.

The deploy itself is a stand-in that takes some seconds: what a deploy does is
the matter of scripts/test_production_stack.py. Needs Docker Desktop and the
internet (Ubuntu packages); about a minute. Removes what it made.
"""

import argparse
import subprocess
import sys
import time
from collections.abc import Callable
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SERVER = "reboottest-server"
IMAGE = "ubuntu:24.04"
FILES = ("deploy-install.sh", "habits-deploy", "remote-deploy.sh", "compose-policy.py", "backups.sh",
         "habits-switch-slot", "habits-reboot")
SCRIPTS = "habits-deploy remote-deploy.sh compose-policy.py backups.sh habits-switch-slot"
LIB = "/usr/local/lib/habits-deploy"
PACKAGES = "systemd systemd-sysv dbus nginx sudo python3 openssh-client procps"
# The real one runs docker compose. This one ends when the test says so.
STAND_IN = """#!/usr/bin/env bash
echo "[deploy] stand-in begins"; touch /tmp/deploying
until [ -e /tmp/finish ]; do sleep 0.2; done
date +%s.%N >/var/tmp/deploy-ended; rm -f /tmp/deploying; echo "[deploy] stand-in ends"
"""
DOCKER_UNIT = "[Service]\nType=oneshot\nRemainAfterExit=yes\nExecStart=/bin/true\n[Install]\nWantedBy=multi-user.target\n"
DEPLOY = (f"printf 'no-registry-login\\nservices: {{}}\\n' | habits-deploy test "
          f"$(cd {LIB} && cat {SCRIPTS} | sha256sum | cut -d' ' -f1) github-actions 2>&1")

results: list[tuple[bool, str]] = []


def check(ok: bool, what: str, said: str = "") -> None:
    results.append((ok, what))
    print(f"  {'PASS' if ok else 'FAIL'}  {what}" + ("" if ok else f"\n    | {said}"), flush=True)


def docker(*args: str, input: bytes | None = None) -> subprocess.CompletedProcess:
    result = subprocess.run(["docker", *args], input=input, capture_output=True)
    result.stdout = (result.stdout + result.stderr).decode("utf-8", "replace")
    return result


def root(command: str, input: bytes | None = None, must: bool = True) -> subprocess.CompletedProcess:
    result = docker("exec", "-i", SERVER, "bash", "-c", command, input=input)
    if must and result.returncode != 0:
        raise SystemExit(f"failed: {command}\n{result.stdout}")
    return result


def begin(user: str, command: str) -> subprocess.Popen:
    return subprocess.Popen(["docker", "exec", "-u", user, "-e", f"HOME=/home/{user}", SERVER, "bash", "-c", command],
                            stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)


def deploy() -> subprocess.CompletedProcess:
    return docker("exec", "-u", "deploy", "-e", "HOME=/home/deploy", SERVER, "bash", "-c", DEPLOY)


def eventually(happened: Callable[[], bool], what: str, seconds: int = 120) -> None:
    """The limit is for "never", not a measure of speed."""
    until = time.monotonic() + seconds
    while not happened():
        if time.monotonic() > until:
            raise SystemExit(f"never happened: {what}")
        time.sleep(0.2)


def there(path: str) -> bool:
    return root(f"test -e {path}", must=False).returncode == 0


def running() -> bool:
    return docker("inspect", "-f", "{{.State.Running}}", SERVER).stdout.strip() == "true"


def waiting() -> bool:
    return root("! flock -n -s /run/habits-reboot true", must=False).returncode == 0 and there("/run/habits-reboot")


def up() -> None:
    eventually(lambda: there("/ready") and root("systemctl is-active nginx", must=False).returncode == 0,
               "the server is up", 300)


def start() -> None:
    print("\n=== Starting an Ubuntu 24.04 with systemd and nginx, and installing the deploy scripts", flush=True)
    made = docker("run", "-d", "--privileged", "--cgroupns=private", "--label", "project=habit-tracker", "--name", SERVER,
                  IMAGE, "bash", "-c",
                  "[ -e /ready ] || { for try in 1 2 3 4 5; do apt-get update -qq && DEBIAN_FRONTEND=noninteractive "
                  f"apt-get install -y -qq {PACKAGES} && touch /ready && break; sleep $((try * 5)); done; }}; "
                  "exec /lib/systemd/systemd")
    if made.returncode != 0:
        raise SystemExit(made.stdout)
    up()
    root("useradd -m -s /bin/bash deploy && install -d -o deploy /home/deploy/.ssh && cd /home/deploy/.ssh && "
         "for key in owner habits-deploy; do ssh-keygen -q -t ed25519 -N '' -C $key -f /root/$key; "
         "cat /root/$key.pub >>authorized_keys; done; chown deploy authorized_keys; mkdir /root/files")
    root("cat >/etc/systemd/system/docker.service && systemctl enable --now docker", DOCKER_UNIT.encode())
    for name in FILES:
        # As copied from Windows: the installer removes its line endings.
        text = (ROOT / "deploy" / name).read_bytes().replace(b"\r\n", b"\n")
        root(f"cat >/root/files/{name}", text if name == "deploy-install.sh" else text.replace(b"\n", b"\r\n"))
    installed = root("bash /root/files/deploy-install.sh --user deploy", must=False)
    check(installed.returncode == 0 and "habits-reboot" in installed.stdout
          and root("stat -Lc '%U %a' /usr/local/sbin/habits-reboot /var/lib/habits-deploy/lock").stdout.split()
          == ["root", "755", "root", "644"], "deploy-install.sh installs habits-reboot and the lock, owned by root",
          installed.stdout)
    root(f"cat >{LIB}/remote-deploy.sh", STAND_IN.encode())


def steps() -> None:
    print("\n=== Two deploys at once", flush=True)
    first = begin("deploy", DEPLOY)
    eventually(lambda: there("/tmp/deploying"), "the first deploy begins")
    second = deploy()
    check(second.returncode != 0 and "another deploy is still running" in second.stdout
          and "STOPPED before changing anything" in second.stdout, "the second one stops, and says why", second.stdout)

    print("\n=== habits-reboot, called off or killed while it waits", flush=True)
    for how, signal in (("Ctrl+C", "INT"), ("killed", "KILL")):
        reboot = begin("root", "exec sudo habits-reboot")
        eventually(waiting, "habits-reboot waits")
        # As a terminal does: to the command and what it has started.
        root(f"kill -{signal} -- $(pgrep -f '^bash /usr/local/sbin/habits-reboot|^/usr/bin/env bash .*habits-reboot' "
             "| head -1 | xargs -I% ps -o pid= --ppid % -p % | tr -d ' ' | tr '\\n' ' ')")
        reboot.communicate(timeout=60)
        eventually(lambda: not waiting(), "its lock is gone")
        check(running() and "another deploy" in deploy().stdout, f"{how}: the server runs on, and no restart is announced")

    print("\n=== habits-reboot during a deploy", flush=True)
    reboot = begin("root", "sudo habits-reboot")
    eventually(waiting, "habits-reboot waits")
    late = deploy()
    check(late.returncode != 0 and "about to restart" in late.stdout and "STOPPED before changing anything" in late.stdout,
          "a new deploy is refused, and told why", late.stdout)
    again = root("sudo habits-reboot", must=False)
    check(again.returncode != 0 and "already waiting" in again.stdout, "a second habits-reboot is refused", again.stdout)
    time.sleep(3)
    check(running() and first.poll() is None, "the server waits as long as the deploy runs")
    root("touch /tmp/finish")
    said = first.communicate(timeout=60)[0]
    check(first.returncode == 0 and "stand-in ends" in said, "the running deploy ends undisturbed", said)
    eventually(lambda: not running(), "the server goes down")
    said = reboot.communicate(timeout=60)[0]
    check("A deploy is running" in said and "The deploy has ended" in said and "Restarting now" in said,
          "then the server restarts", said)

    docker("start", SERVER)
    up()
    root("touch /tmp/finish")
    after = deploy()
    check(after.returncode == 0 and "stand-in ends" in after.stdout, "after the restart deploys work again", after.stdout)

    print("\n=== A server that would not come back", flush=True)
    root("echo 'broken' >/etc/nginx/conf.d/broken.conf")
    refused = root("sudo habits-reboot", must=False)
    check(refused.returncode != 0 and "NOT RESTARTED" in refused.stdout and "nginx" in refused.stdout and running(),
          "with an error in nginx's settings it doesn't restart", refused.stdout)
    root("rm /etc/nginx/conf.d/broken.conf && systemctl disable -q docker")
    refused = root("sudo habits-reboot", must=False)
    check(refused.returncode != 0 and "docker doesn't start with the server" in refused.stdout and running(),
          "nor if Docker doesn't start with the server", refused.stdout)
    root("systemctl enable -q docker")

    print("\n=== Without a deploy", flush=True)
    said = begin("root", "sudo habits-reboot").communicate(timeout=120)[0]
    eventually(lambda: not running(), "the server goes down")
    check("Restarting now" in said and "A deploy is running" not in said, "it restarts at once", said)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--keep", action="store_true", help="leave the container afterwards")
    args = parser.parse_args()
    docker("rm", "-fv", SERVER)
    began = time.monotonic()
    try:
        start()
        steps()
    finally:
        if not args.keep:
            docker("rm", "-fv", SERVER)
    failed = [what for ok, what in results if not ok]
    print(f"\n=== {len(results) - len(failed)} of {len(results)} checks passed in {time.monotonic() - began:.0f} s")
    for what in failed:
        print(f"  FAILED: {what}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
