"""The pinned images the scripts/ runners use, from one place each.

- Tools (nginx, Docker-in-Docker, MinIO, Trivy...): scripts/images/Dockerfile,
  by stage name. Dependabot keeps those pins current.
- PostgreSQL for throwaway databases: the image of backend/compose.dev.yml,
  the same one local development and CI use.
"""

import re
import subprocess
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
# How long each try of a download may take and the pause after it, in seconds
# (scripts/retry.sh says why).
TRIES = ((180, 5), (300, 15), (600, 30), (900, 60), (1200, None))


def tool_image(stage: str) -> str:
    """The image of 'FROM <image> AS <stage>' in scripts/images/Dockerfile."""
    text = (ROOT / "scripts" / "images" / "Dockerfile").read_text(encoding="utf-8")
    found = re.search(rf"^FROM\s+(\S+)\s+AS\s+{re.escape(stage)}\s*$", text, re.MULTILINE | re.IGNORECASE)
    if not found:
        raise SystemExit(f"scripts/images/Dockerfile names no image for '{stage}'")
    return found.group(1)


def dev_postgres_image() -> str:
    """The PostgreSQL image of backend/compose.dev.yml."""
    text = (ROOT / "backend" / "compose.dev.yml").read_text(encoding="utf-8")
    found = re.search(r"^\s+image:\s*(postgres:\S+)\s*$", text, re.MULTILINE)
    if not found:
        raise SystemExit("backend/compose.dev.yml names no postgres image")
    return found.group(1)


def pull(image: str) -> None:
    """Downloads an image."""
    download(["docker", "pull", "-q", image], stdout=subprocess.DEVNULL)


def download(command: list[str], folder: Path = ROOT, **options) -> None:
    """Runs a command that downloads something: again when it is refused, or doesn't end."""
    for limit, pause in TRIES:
        try:
            status = subprocess.run(command, cwd=folder, timeout=limit, **options).returncode
            why = f"exit {status}"
        except subprocess.TimeoutExpired:
            status, why = None, f"no end after {limit} seconds"
        if status == 0:
            return
        if pause is None:
            raise SystemExit(f"Failed {len(TRIES)} times (the last time: {why}): {' '.join(command)}")
        print(f"Failed ({why}): {' '.join(command)}. Trying again in {pause} seconds.", flush=True)
        time.sleep(pause)
