"""The full check's helper (README.md in this folder). Windows, standard library only.

    python docs/plans/full-check/check.py prepare
        The owner, once, in the main folder: makes a second copy of the project
        next to it (habitspen-check) and gets it ready for the five stages.

    python docs/plans/full-check/check.py run --stage 1 [--heavy [--minutes 5]] [--in backend] -- COMMAND ...
        An agent, in that copy: runs COMMAND (in the folder --in names) against
        the check's own throwaway database, never the owner's. With --heavy it
        first waits until no other stage runs something heavy: this PC can't
        carry two, and the big runners use the same container names. --minutes
        gives the turn back early, for a server that is only heavy at its start.
        "python" means the backend's Python, "bash" means Git Bash.

    python docs/plans/full-check/check.py end --stage 1
        An agent, in that copy: ends what its stage still runs, as Ctrl+C would,
        so that servers and tests tidy up after themselves.

    python docs/plans/full-check/check.py finish
        The owner, at the end, in the main folder: brings over what the agents
        wrote down, checks that every file arrived, then removes the copy and
        its database. It stops if the copy holds any other change.
"""

import argparse
import contextlib
import ctypes
import filecmp
import msvcrt
import os
import shutil
import stat
import struct
import subprocess
import sys
import threading
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
# A second copy (git worktree) has a file called .git, the main folder a folder.
IS_COPY = (ROOT / ".git").is_file()
COPY = ROOT if IS_COPY else ROOT.with_name(ROOT.name + "-check")
RESULTS = "full-check.local"  # git ignores every folder with this name
PLAN = HERE.relative_to(ROOT).as_posix()
SDK_FILE = Path("frontends/android/local.properties")
JAVA = Path(r"C:\Program Files\Android\Android Studio\jbr")
# Where the app looks for its database when nothing says otherwise is the owner's
# own data. Here that address leads nowhere: tests and runners set their own.
NOWHERE = dict.fromkeys(
    ("HABITS_DATABASE_URL", "HABITS_HOUSEKEEPING_DATABASE_URL", "HABITS_OWNER_DATABASE_URL",
     "HABITS_WATCHDOG_DATABASE_URL"),
    "postgresql+psycopg://use-devdb-temp@nowhere.invalid/none",
)
FREE_GB = 12
TIDY_SECONDS = 90


def say(message: str) -> None:
    with contextlib.suppress(OSError):
        print(f"[check] {message}", flush=True)


def stop(message: str) -> None:
    sys.exit(f"[check] STOPPED: {message}")


def ask(*command: str | Path, cwd: Path = ROOT) -> subprocess.CompletedProcess:
    return subprocess.run([str(part) for part in command], cwd=cwd, capture_output=True, text=True, encoding="utf-8")


def must(result: subprocess.CompletedProcess, what: str) -> str:
    if result.returncode != 0:
        stop(f"{what} failed:\n{(result.stderr or result.stdout).strip()}")
    return result.stdout.strip()


# ---------------------------------------------------------------- the check's own database


def compose(*arguments: str) -> subprocess.CompletedProcess:
    """The pipeline's throwaway PostgreSQL (in memory, a free port), under a name of its own."""
    files = ("-f", COPY / "backend/compose.dev.yml", "-f", COPY / "backend/compose.ci.yml")
    return ask("docker", "compose", "-p", "habitspen-check", *files, *arguments)


def database() -> str:
    started = compose("up", "--detach", "--wait")  # does nothing when it is running
    address = compose("port", "postgres", "5432").stdout.strip()
    if not address:
        must(started, "Starting the check's database (is Docker Desktop running?)")
        stop("the check's database has no address.")
    return f"postgresql://habits:habits@{address}/postgres"


# ---------------------------------------------------------------- prepare


def prepare() -> None:
    if IS_COPY:
        stop("this is the copy. Run it in the main folder.")
    if ask("git", "cat-file", "-e", f"main:{PLAN}/check.py").returncode != 0:
        stop("the plan isn't on main yet. Run the commit block first, then this again.")
    if ask("docker", "info").returncode != 0:
        stop("Docker Desktop isn't running. Start it, wait until it is ready, then run this again.")
    if any((ROOT / RESULTS).glob("stage-*-report.md")):
        stop(f"{ROOT / RESULTS} holds the reports of an earlier check. Rename that folder first.")
    if not COPY.exists():
        free = shutil.disk_usage(ROOT).free / 1024**3
        if free < FREE_GB:
            stop(f"only {free:.0f} GB are free; the copy and its builds need about {FREE_GB}.")
        must(ask("git", "worktree", "add", "--detach", COPY, "main"), "Making the copy")
    elif not (COPY / ".git").is_file():
        stop(f"{COPY} exists and isn't a copy made by this script.")
    version = must(ask("git", "log", "-1", "--format=%h, %s", cwd=COPY), "Reading the copy's version")
    say(f"the copy: {COPY} ({version})")

    (COPY / RESULTS).mkdir(exist_ok=True)
    if (ROOT / RESULTS).exists():  # notes to start from
        shutil.copytree(ROOT / RESULTS, COPY / RESULTS, dirs_exist_ok=True)
    if (ROOT / SDK_FILE).exists():
        shutil.copy2(ROOT / SDK_FILE, COPY / SDK_FILE)
    else:
        say(f"{SDK_FILE} is missing here, so Stage 3 can't build the Android app.")

    say("installing the packages of the server and the website (a few minutes the first time)")
    installs = [
        subprocess.Popen([tool(program, folder), *arguments], cwd=folder)
        for program, arguments, folder in (
            ("uv", ("sync", "--locked"), COPY / "backend"),
            ("pnpm", ("install", "--frozen-lockfile"), COPY / "frontends/browser"),
        )
    ]
    if any([install.wait() for install in installs]):
        stop("installing the packages failed (above). Run this again once that is solved.")
    database()
    say(f"Ready. Open {COPY} in Astra or Gemini and paste a stage's line from {PLAN}/README.md.")


# ---------------------------------------------------------------- run


def tool(program: str, folder: Path) -> str:
    """Where a program is, so that Windows also finds .bat and .cmd files."""
    if program == "python":
        return str(COPY / "backend/.venv/Scripts/python.exe")
    if program == "bash":  # not the one of Windows' own Linux
        git = Path(must(ask("git", "--exec-path"), "Finding Git"))
        return next(str(up / "bin/bash.exe") for up in git.parents if (up / "bin/bash.exe").exists())
    if (folder / program).is_file():
        return str(folder / program)
    return shutil.which(program) or stop(f"{program} was not found.")


def locked(lock) -> bool:
    """Take the turn if it is free. Windows frees it by itself when the process that has it dies."""
    lock.seek(0)
    try:
        msvcrt.locking(lock.fileno(), msvcrt.LK_NBLCK, 1)
    except OSError:
        return False
    return True


def holder() -> str:
    note = COPY / RESULTS / ".turn.txt"
    return note.read_text(encoding="utf-8") if note.exists() else "another stage is about to start"


@contextlib.contextmanager
def turn(stage: int, what: str, minutes: float | None):
    """One heavy thing at a time, over all stages."""
    with open(COPY / RESULTS / ".turn", "a+b") as lock:
        told = None
        while not locked(lock):
            time.sleep(2)
            if holder().startswith(f"Stage {stage} "):
                say("this stage already has the turn; going on")
                yield
                return
            if told is None or time.monotonic() - told > 300:
                say(f"waiting for its turn: {holder()}")
                told = time.monotonic()
        note = COPY / RESULTS / ".turn.txt"
        note.write_text(f"Stage {stage} runs {what} since {time.strftime('%H:%M')}", encoding="utf-8")
        given_back = threading.Lock()

        def give_back() -> None:
            if given_back.acquire(blocking=False):
                note.unlink(missing_ok=True)
                lock.seek(0)
                msvcrt.locking(lock.fileno(), msvcrt.LK_UNLCK, 1)

        if minutes:
            early = threading.Timer(minutes * 60, give_back)
            early.daemon = True
            early.start()
        try:
            yield
        finally:
            give_back()


# Attached to the command's own hidden console, this presses Ctrl+C in it.
CTRL_C = """
import ctypes, sys, time
kernel = ctypes.windll.kernel32
kernel.AttachConsole(int(sys.argv[1]))
kernel.SetConsoleCtrlHandler(None, True)
kernel.GenerateConsoleCtrlEvent(0, 0)
time.sleep(1)
"""


class Together:
    """A command and all it starts. If this script is killed, Windows ends them too."""

    def __init__(self, words: list[str], where: Path, environment: dict[str, str]) -> None:
        self.kernel = ctypes.WinDLL("kernel32")
        self.kernel.CreateJobObjectW.restype = ctypes.c_void_p
        self.kernel.SetConsoleCtrlHandler(None, False)  # some tools start their commands deaf to Ctrl+C
        self.job = ctypes.c_void_p(self.kernel.CreateJobObjectW(None, None))
        self.ends_with_us(True)
        self.child = subprocess.Popen(
            words, cwd=where, env=environment, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT, creationflags=subprocess.CREATE_NO_WINDOW,
        )
        self.kernel.AssignProcessToJobObject(self.job, ctypes.c_void_p(int(self.child._handle)))
        self.output = threading.Thread(target=self.pass_on, daemon=True)
        self.output.start()

    def ends_with_us(self, yes: bool) -> None:
        # JOBOBJECT_EXTENDED_LIMIT_INFORMATION, all empty but its flag KILL_ON_JOB_CLOSE.
        limits = struct.pack("<16xI124x", 0x2000 if yes else 0)
        self.kernel.SetInformationJobObject(self.job, 9, limits, len(limits))

    def pass_on(self) -> None:
        while block := self.child.stdout.read1(65536):
            with contextlib.suppress(OSError):  # nobody reads it any more (| head), but it must go on
                sys.stdout.buffer.write(block)
                sys.stdout.buffer.flush()

    def wait(self, told_to_end) -> int:
        """Its exit code. Told to end, it gets time to tidy up."""
        try:
            while self.child.poll() is None and not told_to_end():
                time.sleep(0.3)
        except KeyboardInterrupt:
            pass
        if self.child.poll() is None:
            say("ending it")
            subprocess.run([sys.executable, "-c", CTRL_C, str(self.child.pid)], creationflags=subprocess.DETACHED_PROCESS)
            with contextlib.suppress(subprocess.TimeoutExpired):
                self.child.wait(TIDY_SECONDS)
        else:
            self.ends_with_us(False)  # Gradle's or adb's helper may stay a while
        self.kernel.CloseHandle(self.job)
        self.output.join(5)
        return self.child.wait()


def end_mark(stage: int) -> Path:
    return COPY / RESULTS / f".end-{stage}"


def run(stage: int, heavy: bool, minutes: float | None, folder: str, command: list[str]) -> int:
    if not IS_COPY:
        stop(f"this is the owner's folder. Work in {COPY} (the owner makes it with: check.py prepare).")
    where = (ROOT / folder).resolve()
    environment = {**os.environ, **NOWHERE, "HABITS_TEST_POSTGRES_URL": database()}
    if JAVA.exists():
        environment["JAVA_HOME"] = str(JAVA)
    # After a build Gradle keeps over 1 GB for three hours; here for one minute.
    environment["GRADLE_OPTS"] = f"{os.environ.get('GRADLE_OPTS', '')} -Dorg.gradle.daemon.idletimeout=60000".strip()
    environment |= {"PYTHONUNBUFFERED": "1", "PYTHONIOENCODING": "utf-8"}  # its output goes through a pipe
    words = [tool(command[0], where), *command[1:]]
    with turn(stage, " ".join(command), minutes) if heavy else contextlib.nullcontext():
        began = time.time()
        mark = end_mark(stage)
        code = Together(words, where, environment).wait(lambda: mark.exists() and mark.stat().st_mtime > began)
    say(f"ended with code {code} after {(time.time() - began) / 60:.1f} minutes")
    return code


def end(stage: int) -> None:
    if not IS_COPY:
        stop("this is the owner's folder.")
    end_mark(stage).write_bytes(b"")
    say(f"told Stage {stage}'s commands to end; each has up to {TIDY_SECONDS} seconds to tidy up")


# ---------------------------------------------------------------- finish


def same(source: Path, target: Path) -> bool:
    files = [path for path in source.rglob("*") if path.is_file()]
    return all(filecmp.cmp(path, target / path.relative_to(source), shallow=False) for path in files)


def bring_over(source: Path, target: Path) -> None:
    shutil.copytree(source, target, dirs_exist_ok=True, ignore=shutil.ignore_patterns(".turn*", ".end-*"))
    for leftover in (*source.glob(".turn*"), *source.glob(".end-*")):
        leftover.unlink()
    if not same(source, target):
        stop(f"not every file of {source} arrived in {target}. Nothing was removed.")


def remove(path: Path) -> None:
    def writable(function, name, _):  # Windows refuses to delete read-only files
        os.chmod(name, stat.S_IWRITE)
        function(name)

    if path.is_dir() and not path.is_junction():
        shutil.rmtree(path, onexc=writable)
    else:
        path.unlink()


def finish(discard: bool) -> None:
    if IS_COPY:
        stop("this is the copy. Run it in the main folder.")
    if not (COPY / ".git").is_file():
        stop(f"there is no copy at {COPY}.")
    if (COPY / RESULTS / ".turn").exists():
        with open(COPY / RESULTS / ".turn", "a+b") as lock:
            if not locked(lock):
                stop(f"still at work: {holder()}")
    listed = must(ask("git", "status", "--porcelain", "--ignored", cwd=COPY), "Looking through the copy").splitlines()
    # " D": gone already, when this runs again after a file was still in use.
    changes = [line for line in listed if not line.startswith(("!!", " D"))]
    if changes and not discard:
        stop("the copy holds changes outside the agents' own files:\n  " + "\n  ".join(changes)
             + "\nLook at them first. To remove them with the copy: check.py finish --discard")

    for line in listed:  # what an agent left inside the code, and the results themselves
        name = line[3:].strip('"').rstrip("/")
        if line.startswith("!!") and Path(name).name == RESULTS:
            bring_over(COPY / name, ROOT / RESULTS / ("" if name == RESULTS else f"left-in-the-code/{Path(name).parent}"))
    say(f"everything the agents wrote down is in {ROOT / RESULTS}")

    compose("down", "--volumes", "--remove-orphans")
    try:
        # Its .git file goes last, so that this can be repeated if something is still in use.
        for path in sorted(Path(rf"\\?\{COPY}").iterdir(), key=lambda path: path.name == ".git"):
            remove(path)
        COPY.rmdir()
    except OSError as error:
        stop(f"a file of the copy is still in use: {error.filename}\n"
             "Close the agents' windows (or restart the PC), then run this again.")
    must(ask("git", "worktree", "prune"), "Tidying up")
    say("the copy and its database are gone.")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    jobs = parser.add_subparsers(dest="job", required=True)
    jobs.add_parser("prepare")
    runner = jobs.add_parser("run")
    runner.add_argument("--stage", type=int, required=True, choices=range(1, 6))
    runner.add_argument("--heavy", action="store_true")
    runner.add_argument("--minutes", type=float)
    runner.add_argument("--in", dest="folder", default=".")
    runner.add_argument("command", nargs="+")
    jobs.add_parser("end").add_argument("--stage", type=int, required=True, choices=range(1, 6))
    jobs.add_parser("finish").add_argument("--discard", action="store_true")
    options = parser.parse_args()
    if options.job == "prepare":
        prepare()
    elif options.job == "end":
        end(options.stage)
    elif options.job == "finish":
        finish(options.discard)
    else:
        return run(options.stage, options.heavy, options.minutes, options.folder, options.command)
    return 0


if __name__ == "__main__":
    sys.exit(main())
