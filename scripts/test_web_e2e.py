"""Run the web app's end-to-end test in a real browser against a throwaway backend.

Starts the API with an empty temporary database and a test account, starts
the web app pointed at it (both on free ports), drives a browser through
every screen, then shuts everything down and drops the database. Your real
data is never touched.

The temporary database lives on the local PostgreSQL in Docker (started if
needed; Docker Desktop must be running), or on the server named by
HABITS_TEST_POSTGRES_URL (CI). See backend/devdb.py.

Run it from anywhere with the backend's Python:

    backend\\.venv\\Scripts\\python scripts\\test_web_e2e.py      (Windows)
    backend/.venv/bin/python scripts/test_web_e2e.py             (Linux/macOS)

Needs Node.js, the web app's packages (`pnpm install` in frontends/browser)
and Edge or Chrome. Stop any `pnpm dev` you have running for the web app
first: two dev servers cannot share the project folder.

Add `--built` to test the app as it is deployed instead: it is built
(`next build`) and served (`next start`), not run by the dev server. That
takes a minute longer, works while `pnpm dev` is open, and is the only way
to catch faults that the dev server hides (it never prefetches pages, for
one). The build it leaves behind points at the temporary backend, so run
`pnpm build` again before using `pnpm start` yourself.

Add `--serve` to start the same throwaway backend and web app (with
`--built`, the built one) and leave them running until Ctrl+C, without the
browser test: for screenshots and design checks by hand
(`node e2e/design.mjs`, with the addresses it prints). Nothing is seeded
until a script signs in as one of the accounts. Stop it with Ctrl+C: killed
any other way, it leaves its database behind (the next run drops it once it
is six hours old).

Add `--slow 6` to give every page only a sixth of the computer: a check that
passes by being quick enough fails there every time, instead of now and then
in the pipeline (e2e/steady.mjs). Run it after changing these tests.

Add `--only imports` to run just the checks of imports in the background
(e2e/imports.mjs, section 26), and set E2E_LARGE_IMPORT=1 to have them send
the largest file too (about a minute more).

Exit code 0 means every check passed. Screenshots land in
frontends/browser/e2e/shots/. The backend writes its emails (sign-up,
password reset, ...) to a temporary folder, which the browser test reads the
links from (section 20) and which is removed afterwards.
"""

import os
import shutil
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
BACKEND = ROOT / "backend"
BROWSER = ROOT / "frontends" / "browser"

sys.path.insert(0, str(BACKEND))
import build_web  # noqa: E402
import devdb  # noqa: E402
from devdb import free_port  # noqa: E402

EMAIL = "e2e-test@example.com"
# A second account for the day as a routine (e2e/routine.mjs, section 17b).
ROUTINE_EMAIL = "e2e-routine@example.com"
# A third with the design's sample-like data, for the design check
# (e2e/design.mjs: six habits, one archived, three routines).
DESIGN_EMAIL = "e2e-design@example.com"
# A fourth, fresh account for what every account gets: AI & MCP keys and the
# signed-in devices count (section 25).
DEFAULTS_EMAIL = "e2e-defaults@example.com"
# A fifth that takes its own exports back in (section 26): an account may send
# only six imports a minute, and the fourth one's are used up there.
IMPORTS_EMAIL = "e2e-imports@example.com"
PASSWORD = "e2e-test-password"


def wait_until_up(url: str, process: subprocess.Popen, name: str, seconds: float = 180) -> None:
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        if process.poll() is not None:
            sys.exit(f"The {name} stopped unexpectedly (exit code {process.returncode}).")
        try:
            with urllib.request.urlopen(url, timeout=5):
                return
        except urllib.error.HTTPError:
            return  # it answered, which is all we need
        except OSError:
            time.sleep(0.5)
    sys.exit(f"The {name} did not start in time.")


def stop(process: subprocess.Popen | None) -> None:
    if process is None or process.poll() is not None:
        return
    if os.name == "nt":
        # next and its helpers start child processes; take the whole tree down.
        subprocess.run(
            ["taskkill", "/PID", str(process.pid), "/T", "/F"],
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
        )
    else:
        process.terminate()
    try:
        process.wait(timeout=10)
    except subprocess.TimeoutExpired:
        process.kill()


def option(name: str) -> str | None:
    """What follows ``name`` on the command line."""
    words = sys.argv[1:]
    return words[words.index(name) + 1] if name in words[:-1] else None


def main() -> int:
    built = "--built" in sys.argv[1:]
    serve = "--serve" in sys.argv[1:]
    if "--only" in sys.argv[1:] and option("--only") != "imports":
        sys.exit("The one part that runs alone is: --only imports")
    if "--slow" in sys.argv[1:] and not (option("--slow") or "").isdigit():
        sys.exit("How many times slower? For example: --slow 6")
    node = shutil.which("node")
    if node is None:
        sys.exit("node was not found on PATH.")
    next_cli = BROWSER / "node_modules" / "next" / "dist" / "bin" / "next"
    if not next_cli.exists():
        sys.exit("Run `pnpm install` in frontends/browser first.")

    with (
        devdb.temporary_database("e2e", migrated=True) as database,
        tempfile.TemporaryDirectory(prefix="habits-e2e-mail-") as mail_folder,
    ):
        return run(built, node, next_cli, {**os.environ, **database.env}, mail_folder, serve)


def run(
    built: bool, node: str, next_cli: Path, backend_env: dict, mail_folder: str, serve: bool = False
) -> int:
    api_url = f"http://127.0.0.1:{free_port()}"
    web_port = free_port()
    web_url = f"http://localhost:{web_port}"
    # Emails as files, with links to this web app (backend/app/mail.py).
    backend_env = {
        **backend_env,
        "HABITS_MAIL_PROVIDER": "folder",
        "HABITS_MAIL_FOLDER": mail_folder,
        "HABITS_PUBLIC_URL": web_url,
        "HABITS_SIGNUP_OPEN": "true",
    }
    api = web = web_stderr = None
    try:
        for email in (EMAIL, ROUTINE_EMAIL, DESIGN_EMAIL, DEFAULTS_EMAIL, IMPORTS_EMAIL):
            subprocess.run(
                [sys.executable, "-m", "app.cli", "create-user", "--email", email, "--password", PASSWORD],
                cwd=BACKEND,
                env=backend_env,
                check=True,
            )
        api = subprocess.Popen(
            [sys.executable, "-m", "uvicorn", "app.main:app", "--host", "127.0.0.1",
             "--port", api_url.rsplit(":", 1)[1], "--log-level", "warning",
             # Next.js rewrites() pools upstream sockets in a LIFO http.Agent
             # with no idle eviction; keep Uvicorn's keep-alive longer than the
             # E2E run so Uvicorn never closes a socket mid-reuse (ECONNRESET -> 500).
             "--timeout-keep-alive", "1800"],
            cwd=BACKEND,
            env=backend_env,
        )
        wait_until_up(f"{api_url}/api/health", api, "backend")

        web_env = {**os.environ, "API_URL": api_url}
        if built:
            # The backend's address is fixed into the app when it is built.
            print("Building the web app...", flush=True)
            if build_web.build(web_env, quiet=True) != 0:
                sys.exit("The web app could not be built.")
        if built:
            web_stderr = tempfile.TemporaryFile(mode="w+", encoding="utf-8", errors="replace")
        web = subprocess.Popen(
            [node, str(next_cli), "start" if built else "dev", "--port", str(web_port)],
            cwd=BROWSER,
            env=web_env,
            stdout=subprocess.DEVNULL,
            # `next start` warns that the Docker image starts the app another way;
            # capture stderr so real proxy/SSR errors are printed if the run fails.
            stderr=web_stderr if built else None,
        )
        wait_until_up(f"{web_url}/login", web, "web app")
        if serve:
            print(
                f"Backend at {api_url}, web app at {web_url}.\n"
                f"Accounts {EMAIL}, {ROUTINE_EMAIL} and {DESIGN_EMAIL}, password {PASSWORD}.\n"
                f"Design check: E2E_BASE_URL={web_url} E2E_DESIGN_EMAIL={DESIGN_EMAIL} "
                f"E2E_PASSWORD={PASSWORD} node e2e/design.mjs\n"
                "Press Ctrl+C to stop and drop the database.",
                flush=True,
            )
            try:
                while web.poll() is None and api.poll() is None:
                    time.sleep(1)
            except KeyboardInterrupt:
                pass
            return 0
        print(f"Backend at {api_url}, web app at {web_url}; running the browser test...\n", flush=True)

        test = subprocess.run(
            [node, "e2e/imports.mjs" if "--only" in sys.argv[1:] else "e2e/web.mjs"],
            cwd=BROWSER,
            env={
                **os.environ,
                "E2E_BASE_URL": web_url,
                "E2E_SLOW": option("--slow") or "1",
                "E2E_EMAIL": EMAIL,
                "E2E_ROUTINE_EMAIL": ROUTINE_EMAIL,
                "E2E_DESIGN_EMAIL": DESIGN_EMAIL,
                "E2E_DEFAULTS_EMAIL": DEFAULTS_EMAIL,
                "E2E_IMPORTS_EMAIL": IMPORTS_EMAIL,
                "E2E_PYTHON": sys.executable,
                "E2E_BACKEND_DIR": str(BACKEND),
                "HABITS_DATABASE_URL": backend_env.get("HABITS_DATABASE_URL", ""),
                "HABITS_OWNER_DATABASE_URL": backend_env.get("HABITS_OWNER_DATABASE_URL", ""),
                "E2E_PASSWORD": PASSWORD,
                "E2E_MAIL_DIR": mail_folder,
            },
        )
        if test.returncode != 0 and web_stderr is not None:
            web_stderr.flush()
            web_stderr.seek(0)
            lines = [
                line for line in web_stderr.read().splitlines()
                if "output: standalone" not in line
            ]
            if lines:
                print("\nWeb server stderr:\n" + "\n".join(lines), file=sys.stderr, flush=True)
        return test.returncode
    finally:
        stop(web)
        stop(api)
        if web_stderr is not None:
            web_stderr.close()


if __name__ == "__main__":
    sys.exit(main())
