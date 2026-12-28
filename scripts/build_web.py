"""Builds the web app, and tries again when Google Fonts did not answer.

    python scripts/build_web.py        (in the pipeline; `pnpm build` on a PC)

The build downloads the app's two fonts and gives up after about a second.
That is the only failure tried again here: any other one is a fault in the app
and ends the build at once.
"""

import os
import re
import shutil
import subprocess
import sys
import time
from pathlib import Path

BROWSER = Path(__file__).resolve().parent.parent / "frontends" / "browser"
NO_FONTS = re.compile(r"Failed to fetch|Google Fonts|fonts\.(googleapis|gstatic)\.com")
WAITS = (5, 15, 30, 60)


def build(env: dict[str, str] | None = None, *, quiet: bool = False) -> int:
    """The exit code of `next build`. ``quiet``: says something only when it fails."""
    node = shutil.which("node")
    if node is None:
        sys.exit("node was not found on PATH.")
    command = [node, str(BROWSER / "node_modules" / "next" / "dist" / "bin" / "next"), "build"]
    for wait in (*WAITS, None):
        result = subprocess.run(
            command,
            cwd=BROWSER,
            env=env,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            encoding="utf-8",
            errors="replace",
        )
        if result.returncode or not quiet:
            print(result.stdout, flush=True)
        if result.returncode == 0 or wait is None or not NO_FONTS.search(result.stdout):
            return result.returncode
        print(f"Google Fonts did not answer. Building again in {wait} seconds.", flush=True)
        time.sleep(wait)
    raise AssertionError("not reached")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    sys.exit(build(dict(os.environ)))
