"""Do the pipeline's downloads survive a bad connection?

    python3 scripts/test_downloads.py

On Linux only, where the pipeline runs these scripts. On this PC, with Docker
Desktop:

    backend/.venv/Scripts/python scripts/test_like_github.py --times 1 -- python3 scripts/test_downloads.py

scripts/retry.sh and tool_images.download() decide whether a bad connection turns
the pipeline red. Here they meet commands that fail and hang, as real downloads
do, and one that never works: that must still stop the pipeline.
"""

import os
import subprocess
import sys
import tempfile
from pathlib import Path

import tool_images

SCRIPTS = Path(__file__).resolve().parent
results: list[tuple[bool, str]] = []


def check(ok: bool, what: str, said: str = "") -> None:
    results.append((ok, what))
    print(f"  {'PASS' if ok else 'FAIL'}  {what}", flush=True)
    if not ok and said:
        print("\n".join("      | " + line for line in said.strip().splitlines()), flush=True)


def bash(*command: str, **settings: str) -> tuple[int, str]:
    result = subprocess.run(
        ["bash", *command],
        cwd=SCRIPTS.parent,
        env={**os.environ, "RETRY_PAUSES": "0 0 0 0", **settings},
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        encoding="utf-8",
        errors="replace",
    )
    return result.returncode, result.stdout


def commands() -> None:
    # Each try leaves a line in a file, so they can be counted.
    trying = 'echo try >>"$COUNT"; tries=$(wc -l <"$COUNT"); '

    def tries(script: str, limits: str = "60 60 60 60 60") -> tuple[int, int, str]:
        with tempfile.TemporaryDirectory() as folder:
            count = Path(folder) / "count"
            status, said = bash("scripts/retry.sh", "bash", "-c", trying + script,
                                COUNT=count.as_posix(), RETRY_LIMITS=limits)
            return status, len(count.read_text().splitlines()), said

    print("\n=== Commands (scripts/retry.sh)", flush=True)
    status, tried, said = tries("true")
    check((status, tried) == (0, 1), "it works at once: one try", said)
    status, tried, said = tries('[ "$tries" = 3 ]')
    check((status, tried) == (0, 3), "refused twice: the third try counts", said)
    status, tried, said = tries('[ "$tries" = 2 ] || sleep 600', "2 60 60 60 60")
    check((status, tried) == (0, 2) and "no end after 2 seconds" in said, "it hangs: given up, tried again", said)
    status, tried, said = tries("exit 7")
    check((status, tried) == (7, 5), "it fails every time: red after five tries, with its own exit code", said)

    print("\n=== Commands (tool_images.download)", flush=True)
    for what, script, limit, expected in (
        ("refused twice: the third try counts", "sys.exit(tries < 3)", 60, (True, 3)),
        ("it hangs: given up, tried again", "tries > 1 or time.sleep(600)", 5, (True, 2)),
        ("it fails every time: red after five tries", "sys.exit(7)", 60, (False, 5)),
    ):
        with tempfile.TemporaryDirectory() as folder:
            count, program = Path(folder) / "count", Path(folder) / "download.py"
            program.write_text(
                "import sys, time\n"
                "count = open(sys.argv[1], 'a+')\n"
                "print('try', file=count, flush=True)\n"
                "count.seek(0)\n"
                "tries = len(count.readlines())\n"
                f"{script}\n"
            )
            tool_images.TRIES = ((limit, 0), (60, 0), (60, 0), (60, 0), (60, None))
            try:
                tool_images.download([sys.executable, str(program), str(count)])
                worked = True
            except SystemExit:
                worked = False
            check((worked, len(count.read_text().splitlines())) == expected, what)


def main() -> int:
    if os.name == "nt":  # Its "bash" and "tar" are others, and don't get along with these paths.
        raise SystemExit("This runs on Linux only. For this PC, see the top of the file.")
    commands()
    failed = [what for ok, what in results if not ok]
    print(f"\n=== {len(results) - len(failed)} of {len(results)} checks passed", flush=True)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
