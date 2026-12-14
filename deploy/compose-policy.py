#!/usr/bin/env python3
"""Checks a new docker-compose.yml before a deploy uses it (deploy/README.md,
"The deploy key").

    python3 compose-policy.py <compose file> <project folder> <image tag>

The deploy key can only run the deploy, but the deploy uses the compose file
CI sends, and a compose file can do anything the docker group can, which is
everything (mount /, run privileged, join another app's network). So before
the deploy touches anything, this allows only what this app's stack needs:

  - images: this app's own three (ghcr.io/habitspen/habitspen-api, -web,
    -postgres), at exactly the tag being deployed;
  - files from the server: only the folders postgres/, backup/ and data/ of
    the project folder, and backup/status read-only (the backup status
    files, for the api's health check and the watchdog), nothing else (no
    env_file, no configs or secrets);
  - no privileges: every service drops every capability and sets
    no-new-privileges, nothing privileged, no devices, no host network,
    process or user namespace, no lifecycle hooks;
  - ports only on 127.0.0.1; networks only its own, plain bridge networks;
  - container logs only through Docker's own log files.

Anything else, including a Compose setting this list doesn't know yet, stops
the deploy with the service and setting named. It never prints values (the
file holds the server's passwords once .env is filled in).

Python's standard library only: it runs with the server's own python3.
Exit codes: 0 allowed, 1 refused, 2 the file couldn't be read.
"""

import json
import os
import subprocess
import sys

IMAGES = {f"ghcr.io/habitspen/habitspen-{name}" for name in ("api", "web", "postgres")}
DATA_FOLDERS = ("postgres", "backup", "data")
# Folders inside those that a service may mount only read-only.
READ_ONLY_FOLDERS = ("backup/status",)
TOP_LEVEL = {"name", "services", "networks"}
# Service settings this stack may use. A new one must be added here, and to
# the server, deliberately (deploy/README.md, "Updating the deploy scripts").
SERVICE = {
    "image", "command", "entrypoint", "environment", "user", "working_dir", "restart", "init",
    "depends_on", "profiles", "healthcheck", "networks", "ports", "expose", "volumes", "tmpfs",
    "read_only", "cap_drop", "security_opt", "mem_limit", "memswap_limit", "mem_reservation",
    "pids_limit", "cpus", "shm_size", "stop_grace_period", "stop_signal", "ulimits", "logging",
    "labels", "pull_policy", "hostname", "stdin_open", "tty",
}
NETWORK = {"name", "ipam", "driver"}
LOG_DRIVERS = {"json-file", "local"}


def compose(compose_file: str, folder: str, tag: str, *flags: str) -> dict:
    env = {**os.environ, "IMAGE_TAG": tag}
    result = subprocess.run(
        ["docker", "compose", "--project-directory", folder, "-f", compose_file, "--profile", "*",
         "config", "--format", "json", *flags],
        env=env, capture_output=True, text=True, stdin=subprocess.DEVNULL,
    )
    if result.returncode != 0:
        # The message can quote the file; it holds no .env values unless
        # interpolated, and the raw form below is not interpolated.
        print("[policy] docker compose could not read the new compose file:", file=sys.stderr)
        print(result.stderr.strip()[-2000:], file=sys.stderr)
        sys.exit(2)
    return json.loads(result.stdout)


def empty(value: object) -> bool:
    return value in (None, False, "", [], {})


def check_keys(where: str, settings: dict, allowed: set, problems: list) -> None:
    for key, value in settings.items():
        if key not in allowed and not key.startswith("x-") and not empty(value):
            problems.append(f"{where}: '{key}' is not allowed")


def check_service(name: str, service: dict, folder: str, tag: str, networks: set, problems: list) -> None:
    where = f"service {name}"
    check_keys(where, service, SERVICE, problems)

    image = str(service.get("image", ""))
    repository, _, image_tag = image.rpartition(":")
    if repository not in IMAGES or image_tag != tag:
        problems.append(f"{where}: image '{image}' is not one of this app's images at tag {tag}")
    if service.get("pull_policy") == "build":
        problems.append(f"{where}: images are never built on the server")

    if "ALL" not in [str(c).upper() for c in service.get("cap_drop") or []]:
        problems.append(f"{where}: must drop every capability (cap_drop: [ALL])")
    if [str(o).replace("=", ":") for o in service.get("security_opt") or []] != ["no-new-privileges:true"]:
        problems.append(f"{where}: security_opt must be exactly no-new-privileges:true")

    allowed_sources = {os.path.realpath(os.path.join(folder, sub)) for sub in DATA_FOLDERS}
    read_only_sources = {os.path.realpath(os.path.join(folder, sub)) for sub in READ_ONLY_FOLDERS}
    for volume in service.get("volumes") or []:
        kind = volume.get("type")
        if kind == "tmpfs":
            continue
        source = volume.get("source") or ""
        real = os.path.realpath(source)
        allowed = real in allowed_sources or (real in read_only_sources and volume.get("read_only") is True)
        if kind != "bind" or not allowed or os.path.islink(source):
            problems.append(f"{where}: may only mount the folders {', '.join(DATA_FOLDERS)} of {folder}, "
                            f"and {', '.join(READ_ONLY_FOLDERS)} read-only (found a {kind} mount of '{source}')")
        propagation = (volume.get("bind") or {}).get("propagation")
        if propagation not in (None, "", "rprivate", "private"):
            problems.append(f"{where}: mount propagation '{propagation}' is not allowed")

    for port in service.get("ports") or []:
        if port.get("host_ip") != "127.0.0.1":
            problems.append(f"{where}: ports may only be published on 127.0.0.1")

    joined = service.get("networks") or {}
    for network in joined:
        if network not in networks:
            problems.append(f"{where}: network '{network}' is not one of the stack's own")
        elif isinstance(joined, dict) and isinstance(joined[network], dict):
            check_keys(f"{where} network {network}", joined[network], {"aliases"}, problems)

    logging = service.get("logging") or {}
    if logging.get("driver") not in (None, *LOG_DRIVERS):
        problems.append(f"{where}: log driver '{logging.get('driver')}' is not allowed")


def main() -> int:
    if len(sys.argv) != 4:
        print(__doc__.split("\n\n")[1], file=sys.stderr)
        return 2
    compose_file, folder, tag = sys.argv[1], os.path.realpath(sys.argv[2]), sys.argv[3]
    problems: list[str] = []

    # As written, before Compose fills anything in: env_file and label_file
    # disappear into the environment and labels once normalized.
    raw = compose(compose_file, folder, tag, "--no-normalize", "--no-interpolate", "--no-path-resolution",
                  "--no-env-resolution")
    check_keys("the file", raw, TOP_LEVEL, problems)
    for name, service in (raw.get("services") or {}).items():
        check_keys(f"service {name}", service, SERVICE, problems)

    # As it will run: paths resolved, .env filled in, profiles included.
    full = compose(compose_file, folder, tag)
    check_keys("the file", full, TOP_LEVEL, problems)
    networks = {}
    for name, network in (full.get("networks") or {}).items():
        check_keys(f"network {name}", network, NETWORK, problems)
        if network.get("driver") not in (None, "bridge"):
            problems.append(f"network {name}: only bridge networks are allowed")
        networks[name] = network
    for name, service in (full.get("services") or {}).items():
        check_service(name, service, folder, tag, set(networks), problems)
    if not full.get("services"):
        problems.append("the file has no services")

    for problem in sorted(set(problems)):
        print(f"[policy] {problem}", file=sys.stderr)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
