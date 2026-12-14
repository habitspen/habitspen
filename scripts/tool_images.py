"""The pinned images the scripts/ runners use, from one place each.

- Tools (nginx, Docker-in-Docker, MinIO, Trivy...): scripts/images/Dockerfile,
  by stage name. Dependabot keeps those pins current.
- PostgreSQL for throwaway databases: the image of backend/compose.dev.yml,
  the same one local development and CI use.
"""

import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent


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
