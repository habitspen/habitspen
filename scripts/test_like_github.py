"""Runs a check of the pipeline many times in a row on a computer like GitHub's.

    backend/.venv/Scripts/python scripts/test_like_github.py [options] -- <command>

      --times 20     how many times; every one has to pass
      --cpus 4       processors (GitHub's computers have 4; 1 is a very bad day)
      --image NAME   a Docker image of this PC that the command needs (repeatable)
      --commit SHA   a commit the command takes files from: the computer has
                     today's files, but no history without this
      --keep         leave the computer running and use it again next time: only
                     the first run then waits for downloads (a call without
                     --keep removes it)

For the nginx check, with the images its last run on this PC built:

    backend/.venv/Scripts/python scripts/test_like_github.py \
        --image habits-nginxtest-api --image habits-nginxtest-web \
        -- python3 scripts/test_nginx.py --skip-build

On this PC every connection to a container takes a detour through Windows. On
GitHub's Linux computers there is none and everything answers sooner, so a check
that asks a moment too early passes here and fails there: the nginx check, new
in the pipeline on 28 December 2026, turned two runs out of two red. So a check
has to pass here twenty times in a row before it becomes part of the pipeline
(docs/architecture/testing-without-chance.md).

The computer is a Linux container with a Docker of its own and this project's
files as they are now, with Linux line endings. It has Python (without packages),
bash, git and curl. Needs Docker Desktop; removes what it made.
"""

import argparse
import io
import subprocess
import sys
import tarfile
import tempfile
import time
from pathlib import Path

from tool_images import pull, tool_image

ROOT = Path(__file__).resolve().parent.parent
COMPUTER = "habits-like-github"
TOOLS = "bash coreutils curl findutils git grep python3 sed tar xz"


def docker(*args: str, **options) -> subprocess.CompletedProcess:
    return subprocess.run(["docker", *args], check=True, **options)


def project() -> bytes:
    """Every file git knows or would add, with the line endings GitHub's computers have."""
    listed = subprocess.run(
        ["git", "ls-files", "-z", "--cached", "--others", "--exclude-standard"],
        cwd=ROOT,
        capture_output=True,
        check=True,
    ).stdout.decode()
    packed = io.BytesIO()
    with tarfile.open(fileobj=packed, mode="w") as archive:
        for name in filter(None, listed.split("\0")):
            path = ROOT / name
            if not path.is_file():
                continue
            content = path.read_bytes()
            if b"\0" not in content:
                content = content.replace(b"\r\n", b"\n")
            entry = tarfile.TarInfo(name)
            entry.size, entry.mode = len(content), 0o755
            archive.addfile(entry, io.BytesIO(content))
    return packed.getvalue()


def start(cpus: int) -> None:
    pull(tool_image("dind"))
    docker("run", "-d", "--label", "project=habit-tracker", "--name", COMPUTER, "--privileged",
           "--cpuset-cpus", f"0-{cpus - 1}", "-e", "DOCKER_TLS_CERTDIR=", tool_image("dind"),
           stdout=subprocess.DEVNULL)  # fmt: skip
    until = time.monotonic() + 120
    while subprocess.run(["docker", "exec", COMPUTER, "docker", "info"], capture_output=True).returncode != 0:
        if time.monotonic() > until:
            raise SystemExit("the Docker inside never started")
        time.sleep(0.5)
    docker("exec", COMPUTER, "sh", "-c", f"apk add --no-cache {TOOLS} >/dev/null")


def history(commit: str) -> bytes:
    """A .git folder that knows one commit, as GitHub's computers have after fetching it."""
    with tempfile.TemporaryDirectory(prefix="habits-one-commit-") as folder:
        subprocess.run(["git", "init", "--quiet", folder], check=True)
        # The full name, because a commit isn't handed out by its short one; and where the history
        # really is, because a second working folder (git worktree) has none of its own.
        full, here = subprocess.run(
            ["git", "rev-parse", f"{commit}^{{commit}}", "--path-format=absolute", "--git-common-dir"],
            cwd=ROOT, capture_output=True, text=True, check=True,
        ).stdout.split("\n")[:2]  # fmt: skip
        subprocess.run(["git", "fetch", "--quiet", "--depth=1", Path(here).as_uri(), full], cwd=folder, check=True)
        packed = io.BytesIO()
        with tarfile.open(fileobj=packed, mode="w") as archive:
            archive.add(Path(folder) / ".git", ".git")
        return packed.getvalue()


def fill(images: list[str], commit: str | None) -> None:
    """Puts today's files and images on the computer."""
    docker("exec", COMPUTER, "sh", "-c", "rm -rf /project && mkdir /project")
    docker("exec", "-i", COMPUTER, "tar", "-xf", "-", "-C", "/project", input=project())
    if commit:
        docker("exec", "-i", COMPUTER, "tar", "-xf", "-", "-C", "/project", input=history(commit))
    if images:
        with subprocess.Popen(["docker", "save", *images], stdout=subprocess.PIPE) as saved:
            docker("exec", "-i", COMPUTER, "docker", "load", "-q", stdin=saved.stdout, stdout=subprocess.DEVNULL)


def main() -> int:
    parser = argparse.ArgumentParser(
        description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter
    )
    parser.add_argument("--times", type=int, default=20)
    parser.add_argument("--cpus", type=int, default=4)
    parser.add_argument("--image", action="append", default=[])
    parser.add_argument("--commit")
    parser.add_argument("--keep", action="store_true")
    parser.add_argument("command", nargs="+")
    args = parser.parse_args()

    def remove() -> None:
        subprocess.run(["docker", "rm", "-fv", COMPUTER], capture_output=True)

    there = subprocess.run(["docker", "exec", COMPUTER, "docker", "info"], capture_output=True).returncode == 0
    try:
        if args.keep and there:
            docker("update", "--cpuset-cpus", f"0-{args.cpus - 1}", COMPUTER, stdout=subprocess.DEVNULL)
        else:
            remove()
            start(args.cpus)
        fill(args.image, args.commit)
        many = ["bash", "scripts/run_many_times.sh", str(args.times), *args.command]
        return subprocess.run(["docker", "exec", "-w", "/project", COMPUTER, *many]).returncode
    finally:
        if not args.keep:
            remove()


if __name__ == "__main__":
    sys.exit(main())
