"""Run the phone app's live sync tests against a real, throwaway backend.

Starts the API on a free port with an empty temporary database and a test
account, runs `flutter test test/sync_live_test.dart` against it, then shuts
the API down and drops the database. Your real data is never touched.

The temporary database lives on the local PostgreSQL in Docker (started if
needed; Docker Desktop must be running), or on the server named by
HABITS_TEST_POSTGRES_URL (CI). See backend/devdb.py.

Run it from anywhere with the backend's Python:

    backend\\.venv\\Scripts\\python scripts\\test_live_sync.py      (Windows)
    backend/.venv/bin/python scripts/test_live_sync.py             (Linux/macOS)

Exit code 0 means every live test ran and passed.

    ... scripts/test_live_sync.py --app-at <commit>

runs the phone app as it was at that commit, with its own tests, against
today's server: what a phone that hasn't updated will do (CI: "Older phone
apps against the new server").

    ... scripts/test_live_sync.py --kotlin [--record]

runs the live tests of the Kotlin app (frontends/android) in place of
Flutter's. --record first writes the server's answers into its test files
(live_answers.py).

    ... scripts/test_live_sync.py --serve

only starts the server, prints its port and the test account, and waits for
Ctrl+C.

The phone tests simulate a restore from a backup through two commands of this
script, which they run themselves against the temporary database:

    python scripts/test_live_sync.py --simulate snapshot
        Remember the sync data as it is now (like a backup).
    python scripts/test_live_sync.py --simulate restore resend|discard
        Put that data back and give the database a new identity, as
        deploy/postgres/habits-backup.sh does after a real restore. Sessions
        are kept, so the test phones stay signed in.

and test the clean-up of deleted things with two more:

    python scripts/test_live_sync.py --simulate housekeeping DAYS
        Run the housekeeping job (backend/app/housekeeping.py) as if it were
        DAYS days from now: deletion markers older than the retention period
        then are removed, and so are sessions that will have ended by then.
    python scripts/test_live_sync.py --simulate scan WORD
        Fails if any text in the database contains WORD. Password hashes are left
        out: they are random letters, so a short WORD turns up in one by chance.

and read a confirmation link for a sign-up made in a test:

    python scripts/test_live_sync.py --simulate token EMAIL
        Prints the secret of the newest "Confirm your email" link sent to
        EMAIL. Emails go to a temporary folder (HABITS_MAIL_FOLDER), never out.
"""

import contextlib
import email
import email.policy
import io
import os
import re
import shutil
import subprocess
import sys
import tarfile
import tempfile
import time
import urllib.request
from collections.abc import Callable, Iterator
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
BACKEND = ROOT / "backend"
MOBILE = ROOT / "frontends" / "mobile"
ANDROID = ROOT / "frontends" / "android"

sys.path.insert(0, str(BACKEND))
import devdb  # noqa: E402
from devdb import free_port  # noqa: E402

EMAIL = "live-test@example.com"
PASSWORD = "live-test-password"


def wait_until_up(url: str, server: subprocess.Popen, seconds: float = 120) -> None:
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        if server.poll() is not None:
            sys.exit(f"The backend stopped unexpectedly (exit code {server.returncode}).")
        try:
            with urllib.request.urlopen(f"{url}/api/health", timeout=2) as response:
                if response.status == 200:
                    return
        except OSError:
            time.sleep(0.3)
    sys.exit("The backend did not start in time.")


SYNCED = ("categories", "habits", "entries", "day_notes", "journal_prompts", "journal_entries")


# The password of the throwaway accounts made with "--simulate account"
# (test/sync_live_test.dart: throwawayPassword).
THROWAWAY_PASSWORD = "throwaway-test-password"


def simulate(action: str, mode: str | None) -> int:
    """The restore simulation (see the top of this file), or "account EMAIL",
    which creates a throwaway account for a test that deletes it. Runs with
    the HABITS_*DATABASE_URL settings of the test's temporary database: the
    account through the app's command line, the clean-up as its own login, and
    the rest as the tables' owner, which sees every account."""
    if action == "account" and mode:
        subprocess.run(
            [sys.executable, "-m", "app.cli", "create-user", "--email", mode, "--password", THROWAWAY_PASSWORD],
            cwd=BACKEND,
            check=True,
        )
        return 0
    if action == "ai_journal" and mode:
        import json as _json
        import psycopg

        url = os.environ["HABITS_OWNER_DATABASE_URL"].replace("postgresql+psycopg://", "postgresql://")
        with psycopg.connect(url) as conn:
            row = conn.execute("SELECT id, rev FROM users WHERE email = %s", (mode,)).fetchone()
            if row is None:
                sys.exit(f"user not found: {mode}")
            user_id, rev = row
            next_rev = rev + 1
            now_ms = int(time.time() * 1000)
            today = time.strftime("%Y-%m-%d")
            conn.execute("UPDATE users SET rev = %s WHERE id = %s", (next_rev, user_id))
            conn.execute(
                """
                INSERT INTO journal_entries
                    (id, user_id, day, entry_at, body, mood, tags, habit_id, category_id,
                     prompt_text, source_label, updated_at, rev, deleted)
                VALUES (%s, %s, %s, %s, %s, %s, %s::jsonb, NULL, NULL, '', 'Claude', %s, %s, false)
                """,
                (
                    "a0000000-0000-4000-8000-00000000cafe",
                    user_id,
                    today,
                    now_ms,
                    "AI-assisted evening check-in",
                    "good",
                    _json.dumps(["ai", "evening"]),
                    now_ms,
                    next_rev,
                ),
            )
        return 0
    if action == "token" and mode:
        return print_confirmation_token(mode)
    if action == "housekeeping" and mode:
        sys.path.insert(0, str(BACKEND))
        from app import housekeeping
        from app.services.store import now_ms

        counts = housekeeping.run(now=now_ms() + int(mode) * 24 * 3600 * 1000)
        print(f"housekeeping {mode} days ahead: {counts}")
        return 0 if counts is not None else 1
    import psycopg

    url = os.environ["HABITS_OWNER_DATABASE_URL"].replace("postgresql+psycopg://", "postgresql://")
    with psycopg.connect(url) as conn:
        if action == "scan" and mode:
            columns = conn.execute(
                "SELECT table_name, column_name FROM information_schema.columns WHERE table_schema = 'public'"
                " AND data_type IN ('text', 'character varying', 'jsonb')"
                " AND column_name <> 'password_hash'"
            ).fetchall()
            found = []
            for table, column in columns:
                [(n,)] = conn.execute(
                    f'SELECT count(*) FROM "{table}" WHERE "{column}"::text LIKE %s', (f"%{mode}%",)
                ).fetchall()
                if n:
                    found.append(f"{table}.{column}: {n}")
            print("found: " + (", ".join(found) or "nothing"))
            return 1 if found else 0
        if action == "snapshot":
            conn.execute("DROP SCHEMA IF EXISTS snapshot CASCADE")
            conn.execute("CREATE SCHEMA snapshot")
            for table in ("users", *SYNCED):
                conn.execute(f"CREATE TABLE snapshot.{table} AS TABLE public.{table}")
        elif action == "restore" and mode in ("resend", "discard"):
            # Children first when emptying, parents first when filling.
            for table in reversed(SYNCED):
                conn.execute(f"DELETE FROM public.{table}")
            for table in SYNCED:
                conn.execute(f"INSERT INTO public.{table} SELECT * FROM snapshot.{table}")
            conn.execute("UPDATE public.users u SET rev = s.rev FROM snapshot.users s WHERE s.id = u.id")
            conn.execute("UPDATE database_identity SET id = gen_random_uuid(), after_restore = %s", (mode,))
        else:
            sys.exit(f"unknown: {action} {mode}")
    return 0


def print_confirmation_token(address: str) -> int:
    """The secret of the newest sign-up confirmation link sent to this address
    (backend/app/emails.py: verify), read from the temporary mail folder.
    The server sends it just after it has answered the app: wait for it."""
    folder = Path(os.environ["HABITS_MAIL_FOLDER"])
    deadline = time.monotonic() + 60
    while time.monotonic() < deadline:
        for path in sorted(folder.glob("*.eml"), reverse=True):
            message = email.message_from_bytes(path.read_bytes(), policy=email.policy.default)
            if message["To"] != address or not str(message["Subject"]).startswith("Confirm your email"):
                continue
            body = message.get_body(preferencelist=("plain",))
            match = body and re.search(r"/verify-email#([A-Za-z0-9_-]+)", body.get_content())
            if match:
                print(match.group(1))
                return 0
        time.sleep(0.1)
    sys.exit(f"no confirmation email to {address}")


def download(command: list[str], folder: Path) -> None:
    """Runs a command that downloads something, again when the site refuses."""
    for wait in (5, 15, 30, 60):
        if subprocess.run(command, cwd=folder).returncode == 0:
            return
        print(f"Failed: {' '.join(command)}. Trying again in {wait} seconds.", flush=True)
        time.sleep(wait)
    subprocess.run(command, cwd=folder, check=True)


def unpack_app(commit: str, folder: Path) -> Path:
    """The phone app (and the shared files it reads) as committed at ``commit``."""
    if subprocess.run(["git", "cat-file", "-e", f"{commit}^{{commit}}"], cwd=ROOT).returncode != 0:
        # CI checks out one commit only.
        download(["git", "fetch", "--quiet", "--depth=1", "origin", commit], ROOT)
    archive = subprocess.run(
        ["git", "archive", "--format=tar", commit, "frontends/mobile", "shared"],
        cwd=ROOT,
        check=True,
        capture_output=True,
    )
    with tarfile.open(fileobj=io.BytesIO(archive.stdout)) as files:
        files.extractall(folder, filter="data")
    return folder / "frontends" / "mobile"


def main() -> int:
    if sys.argv[1:2] == ["--simulate"]:
        return simulate(sys.argv[2], sys.argv[3] if len(sys.argv) > 3 else None)
    options = sys.argv[1:]
    if options in (["--kotlin"], ["--kotlin", "--record"], ["--serve"]):
        return with_throwaway_server(lambda env: run_new_app(options, env))
    flutter = shutil.which("flutter")
    if flutter is None:
        sys.exit("flutter was not found on PATH.")

    commit = None
    if sys.argv[1:]:
        if len(sys.argv) != 3 or sys.argv[1] != "--app-at":
            sys.exit("usage: test_live_sync.py [--app-at <commit> | --kotlin [--record] | --serve]")
        commit = sys.argv[2]
    with tempfile.TemporaryDirectory(prefix="habits-old-app-", ignore_cleanup_errors=True) as folder:
        app = MOBILE
        if commit is not None:
            app = unpack_app(commit, Path(folder))
            download([flutter, "pub", "get"], app)
        return with_throwaway_server(lambda env: run(flutter, app, env))


def with_throwaway_server(job: Callable[[dict], int]) -> int:
    with (
        devdb.temporary_database("livesync", migrated=True) as database,
        tempfile.TemporaryDirectory(prefix="habits-livesync-mail-") as mail_folder,
    ):
        # Emails (a guest's sign-up confirmation, say) are written to a
        # temporary folder that is removed afterwards; nothing is sent.
        mail = {"HABITS_MAIL_PROVIDER": "folder", "HABITS_MAIL_FOLDER": mail_folder}
        return job({**os.environ, **database.env, **mail})


@contextlib.contextmanager
def running_server(env: dict) -> Iterator[str]:
    """The real server on a free port, with the test account in it."""
    url = f"http://127.0.0.1:{free_port()}"
    server = None
    try:
        subprocess.run(
            [sys.executable, "-m", "app.cli", "create-user", "--email", EMAIL, "--password", PASSWORD],
            cwd=BACKEND,
            env=env,
            check=True,
        )
        server = subprocess.Popen(
            [sys.executable, "-m", "uvicorn", "app.main:app", "--host", "127.0.0.1",
             "--port", url.rsplit(":", 1)[1], "--log-level", "warning"],
            cwd=BACKEND,
            env=env,
        )
        wait_until_up(url, server)
        yield url
    finally:
        if server is not None:
            server.terminate()
            try:
                server.wait(timeout=10)
            except subprocess.TimeoutExpired:
                server.kill()


def values_for_tests(url: str, env: dict) -> dict[str, str]:
    """What the tests of either app need to know."""
    return {
        "API": url,
        "EMAIL": EMAIL,
        "PASSWORD": PASSWORD,
        # For the restore simulation (see the top of this file).
        "PYTHON": sys.executable,
        "SCRIPT": str(Path(__file__).resolve()),
        "DATABASE": env["HABITS_DATABASE_URL"],
    }


def run(flutter: str, app: Path, env: dict) -> int:
    with running_server(env) as url:
        print(f"Backend running at {url}; running the live sync tests...\n", flush=True)
        values = values_for_tests(url, env)
        tests = subprocess.run(
            [
                flutter, "test", "test/sync_live_test.dart",
                *(f"--dart-define=HABITS_TEST_{name}={value}" for name, value in values.items()),
            ],
            cwd=app,
            # The simulations it starts (simulate() above) need the other logins too.
            env=env,
        )
        return tests.returncode


def run_new_app(options: list[str], env: dict) -> int:
    """The Kotlin app (frontends/android) against the same server, or the server alone."""
    with running_server(env) as url:
        if options == ["--serve"]:
            print(f"port {url.rsplit(':', 1)[1]}\nemail {EMAIL}\npassword {PASSWORD}\nCtrl+C ends it.", flush=True)
            with contextlib.suppress(KeyboardInterrupt):
                while True:
                    time.sleep(1)
            return 0
        if "--record" in options:
            import live_answers

            live_answers.record(url, EMAIL, PASSWORD, ANDROID / "core/sync-protocol/src/test/resources/answers")
        print(f"Backend running at {url}; running the Kotlin app's live tests...\n", flush=True)
        # Git keeps gradlew without the mark that would let Linux start it by itself.
        gradle = [str(ANDROID / "gradlew.bat")] if os.name == "nt" else ["sh", str(ANDROID / "gradlew")]
        values = values_for_tests(url, env)
        tests = subprocess.run(
            [*gradle, ":core:data:liveSyncTest"],
            cwd=ANDROID,
            env={**env, **{f"HABITS_TEST_{name}": value for name, value in values.items()}},
        )
        return tests.returncode


if __name__ == "__main__":
    sys.exit(main())
