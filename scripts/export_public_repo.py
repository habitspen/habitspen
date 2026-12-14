"""Export a clean single-commit public repository snapshot of Habits Pen.

Usage:
    python scripts/export_public_repo.py --out ../habitspen-public
"""

from __future__ import annotations

import argparse
import shutil
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

EXCLUDED_PREFIXES = (
    ".claude/",
    "docs/logs/",
    "docs/plans/",
    "docs/trackers/",
    "docs/operations/pre-launch-checklist.md",
    "docs/operations/google-play-billing.md",
    "docs/operations/security-nginx-and-limits.md",
    "docs/operations/server-setup-and-migrations.md",
    "docs/product/play-store-listing.md",
    "docs/product/play-store-release.md",
    "frontends/mobile/android/key.properties",
    "backend/.env",
    "frontends/browser/.env.local",
)


def is_excluded(rel: str) -> bool:
    norm = rel.replace("\\", "/")
    return any(norm == p.rstrip("/") or norm.startswith(p) for p in EXCLUDED_PREFIXES)


def main() -> int:
    parser = argparse.ArgumentParser(description="Export clean public repo snapshot")
    parser.add_argument("--out", required=True, help="Destination directory for the clean git repo")
    args = parser.parse_args()

    dest = Path(args.out).resolve()
    if dest.exists():
        raise SystemExit(f"Destination already exists: {dest}")

    tracked = subprocess.check_output(
        ["git", "ls-files", "-z"],
        cwd=ROOT,
    ).split(b"\x00")

    copied = 0
    for raw_path in tracked:
        if not raw_path:
            continue
        rel = raw_path.decode("utf-8")
        if is_excluded(rel):
            continue
        src_file = ROOT / rel
        if not src_file.is_file():
            continue
        dst_file = dest / rel
        dst_file.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(src_file, dst_file)
        copied += 1

    subprocess.run(["git", "init", "-b", "main"], cwd=dest, check=True)
    subprocess.run(["git", "add", "-A"], cwd=dest, check=True)
    print(f"Exported {copied} files to {dest}.")
    print("Next steps:")
    print(f"  cd {dest}")
    print('  git commit -m "feat: initial open-source release (AGPL-3.0)"')
    print("  git remote add origin https://github.com/habitspen/habitspen.git")
    print("  git push -u origin main")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
