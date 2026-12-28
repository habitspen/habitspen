"""Builds the web app, and tries again when Google Fonts did not answer.

    python scripts/build_web.py        (in the pipeline; `pnpm build` on a PC)

The build downloads the app's two fonts. When they are refused it gives up
after about a second; when nothing comes at all it waits for ever, so a build
that takes twenty times as long as usual is ended here. Only these two are
tried again: any other failure is a fault in the app and ends the build at once.
"""

import os
import re
import shutil
import subprocess
import sys
import tempfile
import time
from pathlib import Path

BROWSER = Path(__file__).resolve().parent.parent / "frontends" / "browser"
NO_FONTS = re.compile(r"Failed to fetch|Google Fonts|fonts\.(googleapis|gstatic)\.com")
WAITS = (5, 15, 30, 60)
LIMIT = 300  # seconds; a build takes 12 to 18 on GitHub's computers


def build(env: dict[str, str] | None = None, *, quiet: bool = False) -> int:
    """The exit code of `next build`. ``quiet``: says something only when it fails."""
    node = shutil.which("node")
    if node is None:
        sys.exit("node was not found on PATH.")
    command = [node, str(BROWSER / "node_modules" / "next" / "dist" / "bin" / "next"), "build"]
    for wait in (*WAITS, None):
        # Into a file: a pipe would stay open as long as any helper of an ended build.
        with tempfile.TemporaryFile() as said:
            try:
                status = subprocess.run(
                    command, cwd=BROWSER, env=env, stdout=said, stderr=subprocess.STDOUT, timeout=LIMIT
                ).returncode
            except subprocess.TimeoutExpired:
                status = None
            said.seek(0)
            text = said.read().decode("utf-8", "replace")
        if status != 0 or not quiet:
            print(text, flush=True)
        if status is not None and (status == 0 or not NO_FONTS.search(text)):
            return status
        why = "Google Fonts did not answer." if status else f"The build did not end within {LIMIT} seconds."
        if wait is None:
            print(why, flush=True)
            return status or 1
        print(f"{why} Building again in {wait} seconds.", flush=True)
        time.sleep(wait)
    raise AssertionError("not reached")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    sys.exit(build(dict(os.environ)))
