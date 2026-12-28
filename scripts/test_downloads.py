"""Do the pipeline's downloads survive a bad connection?

    python3 scripts/test_downloads.py

On Linux only, where the pipeline runs these scripts. On this PC, with Docker
Desktop:

    backend/.venv/Scripts/python scripts/test_like_github.py --times 1 -- python3 scripts/test_downloads.py

scripts/retry.sh, scripts/install_flutter.sh and tool_images.download() decide
whether a bad connection turns the pipeline red. Here they meet a made-up site
that refuses, hangs, crawls and hangs up halfway, as real ones do, and one that
is really down or sends something wrong: that must still stop the pipeline.
"""

import hashlib
import http.server
import io
import os
import random
import re
import subprocess
import sys
import tarfile
import tempfile
import threading
import time
from pathlib import Path

import tool_images

SCRIPTS = Path(__file__).resolve().parent
results: list[tuple[bool, str]] = []


def check(ok: bool, what: str, said: str = "") -> None:
    results.append((ok, what))
    print(f"  {'PASS' if ok else 'FAIL'}  {what}", flush=True)
    if not ok and said:
        print("\n".join("      | " + line for line in said.strip().splitlines()), flush=True)


def flutter_archive() -> bytes:
    """Something like Flutter's archive: 3 MB that can't be packed any smaller."""
    packed = io.BytesIO()
    with tarfile.open(fileobj=packed, mode="w:xz") as archive:
        for name, content in (
            ("flutter/bin/flutter", b"#!/bin/sh\necho made-up Flutter\n"),
            ("flutter/filler", random.Random(1).randbytes(3_000_000)),
        ):
            entry = tarfile.TarInfo(name)
            entry.size, entry.mode = len(content), 0o755
            archive.addfile(entry, io.BytesIO(content))
    return packed.getvalue()


class Site:
    """Treats each new connection as the next word of ``manners`` says, later ones well."""

    def __init__(self, content: bytes, *manners: str, always: str = "well") -> None:
        self.starts: list[int] = []  # where each connection asked to begin
        manners_left = list(manners)
        site = self

        class Visit(http.server.BaseHTTPRequestHandler):
            def log_message(self, *args) -> None:
                pass

            def do_GET(self) -> None:
                self.close_connection = True
                start = int((re.search(r"\d+", self.headers.get("Range", "")) or ["0"])[0])
                site.starts.append(start)
                manner = manners_left.pop(0) if manners_left else always
                rest = content[start:]
                if manner == "refuses":
                    return self.send_error(503)
                if not rest:
                    return self.send_error(416)
                self.send_response(206 if start else 200)
                if start:
                    self.send_header("Content-Range", f"bytes {start}-{len(content) - 1}/{len(content)}")
                if manner == "never says it was all":
                    # Everything arrives, and then the connection breaks.
                    self.send_header("Transfer-Encoding", "chunked")
                    self.end_headers()
                    return self.wfile.write(b"%x\r\n%s\r\n" % (len(rest), rest))
                self.send_header("Content-Length", str(len(rest)))
                self.end_headers()
                try:
                    if manner == "well":
                        self.wfile.write(rest)
                    elif manner == "hangs up":
                        self.wfile.write(rest[:500_000])
                    elif manner == "hangs":
                        self.wfile.write(rest[:500_000])
                        self.wfile.flush()
                        self.connection.settimeout(60)
                        self.rfile.read(1)  # until the other side gives up
                    elif manner == "crawls":
                        for at in range(0, len(rest), 100):
                            self.wfile.write(rest[at : at + 100])
                            time.sleep(0.05)
                except OSError:
                    pass  # The other side has left, as it should.

        self.server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Visit)
        self.server.daemon_threads = True
        self.address = f"http://127.0.0.1:{self.server.server_address[1]}"

    def __enter__(self) -> "Site":
        threading.Thread(target=self.server.serve_forever, daemon=True).start()
        return self

    def __exit__(self, *_) -> None:
        self.server.shutdown()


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


def flutter() -> None:
    print("\n=== Flutter (scripts/install_flutter.sh)", flush=True)
    archive = flutter_archive()
    right = hashlib.sha256(archive).hexdigest()

    def install(site: Site, checksum: str = right) -> tuple[int, str, bool]:
        with tempfile.TemporaryDirectory() as folder:
            status, said = bash(
                "scripts/install_flutter.sh", "9.9.9", checksum,
                FLUTTER_SITE=site.address, FLUTTER_SLOWEST="200000", FLUTTER_PATIENCE="2",
                RUNNER_TEMP=folder.replace("\\", "/"), GITHUB_PATH="/dev/null",
            )  # fmt: skip
            return status, said, (Path(folder) / "flutter" / "bin" / "flutter").is_file()

    with Site(archive) as site:
        status, said, there = install(site)
    check(status == 0 and there, "a good connection: installed", said)

    with Site(archive, "refuses", "hangs", "refuses", "crawls", "hangs up") as site:
        status, said, there = install(site)
    onwards = site.starts == sorted(site.starts) and site.starts[-1] > 0
    check(status == 0 and there, "refused, hanging, crawling and broken connections: installed all the same", said)
    check(onwards, f"each new connection goes on where the last one stopped ({site.starts})", said)

    with Site(archive, "never says it was all") as site:
        status, said, there = install(site)
    check(status == 0 and there, "everything came, but not its end: installed", said)

    with Site(archive, always="refuses") as site:
        status, said, there = install(site)
    check(status == 1 and not there and said.count("Nothing came.") == 4 and "::error::" in said,
          "a site that is down: red after five tries", said)

    with Site(archive) as site:
        status, said, there = install(site, hashlib.sha256(b"another one").hexdigest())
    check(status == 1 and not there and "checksum differs" in said, "another file than the one chosen: red", said)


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
    flutter()
    commands()
    failed = [what for ok, what in results if not ok]
    print(f"\n=== {len(results) - len(failed)} of {len(results)} checks passed", flush=True)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
