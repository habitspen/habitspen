"""Should this pipeline run touch the production server?

The deploy job of .github/workflows/ci.yml asks this just before it connects to
the server. It deploys only when something that goes to the server differs from
what was last deployed successfully, and never a commit older than that:

- a push with only docs, the Android apps or test runners leaves the server alone;
- a change that failed to deploy (or whose checks failed) is still part of the
  difference, so the next good push takes it along;
- re-running an old run can't put an old version back on the server: it fails,
  so that GitHub doesn't record the old commit as the deployed one.

    python scripts/deploy_gate.py --head <commit>

asks GitHub for the last successful "production" deployment (GITHUB_REPOSITORY
and GITHUB_TOKEN), or takes it from --deployed <commit>. --force (a manual run
of the workflow) deploys even when nothing for the server changed. Writes
deploy=true|false to GITHUB_OUTPUT. It exits with 1, and the server stays as it
is, for a commit older than the deployed one or if GitHub can't be asked. Tests: scripts/test_deploy_gate.py.
"""

import argparse
import json
import os
import subprocess
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

# What a deploy is made from: the three images, the compose file, the root-owned
# scripts' checksum, and the workflow that builds and ships them.
SERVER_PATHS = ("backend/", "frontends/browser/", "deploy/", ".github/workflows/ci.yml")
# Inside those, what never reaches the server (the folders' .dockerignore files).
NOT_SHIPPED = ("backend/tests/", "frontends/browser/e2e/")
NOTES = ("AGENTS.md", "CLAUDE.md", "README.md")


def goes_to_server(path: str) -> bool:
    return (
        path.startswith(SERVER_PATHS)
        and not path.startswith(NOT_SHIPPED)
        and path.rsplit("/", 1)[-1] not in NOTES
    )


def git(repo: Path, *args: str) -> subprocess.CompletedProcess:
    return subprocess.run(["git", "-C", str(repo), *args], capture_output=True, text=True)


DEPLOY, SKIP, REFUSE = "deploy", "skip", "refuse"
RETRY_WAITS = (2, 5, 15, 30)


def decide(deployed: str | None, head: str, *, force: bool = False, repo: Path = ROOT) -> tuple[str, str]:
    """(DEPLOY, SKIP or REFUSE, why). ``deployed`` is the commit last deployed."""
    if not deployed:
        return DEPLOY, "No earlier successful deploy is recorded."
    if git(repo, "cat-file", "-e", f"{deployed}^{{commit}}").returncode != 0:
        return DEPLOY, f"The deployed commit {deployed[:7]} is not in this history."
    if deployed == head:
        return DEPLOY, "This is the deployed commit, run again."
    if git(repo, "merge-base", "--is-ancestor", head, deployed).returncode == 0:
        return REFUSE, f"{head[:7]} is older than {deployed[:7]}, which is already deployed."
    if force:
        return DEPLOY, "Started by hand."
    # --no-renames: a file moved out of a server folder must still count.
    diff = git(repo, "diff", "--name-only", "--no-renames", deployed, head)
    diff.check_returncode()
    changed = [path for path in diff.stdout.splitlines() if goes_to_server(path)]
    if not changed:
        return SKIP, f"Nothing for the server changed since {deployed[:7]}."
    shown = ", ".join(changed[:5]) + (f" and {len(changed) - 5} more" if len(changed) > 5 else "")
    return DEPLOY, f"Changed for the server since {deployed[:7]}: {shown}."


def last_deployed(repository: str, token: str, api: str = "https://api.github.com") -> str | None:
    """The commit of the newest production deployment that succeeded."""

    def get(url: str):
        request = urllib.request.Request(
            url,
            headers={"Authorization": f"Bearer {token}", "Accept": "application/vnd.github+json"},
        )
        for wait in (*RETRY_WAITS, None):
            try:
                with urllib.request.urlopen(request, timeout=30) as response:
                    return json.load(response)
            except OSError as error:
                # GitHub was not there for a moment. A refusal (4xx) is an answer.
                refused = isinstance(error, urllib.error.HTTPError) and error.code < 500 and error.code != 429
                if refused or wait is None:
                    raise
                time.sleep(wait)

    base = f"{api}/repos/{repository}/deployments"
    for deployment in get(f"{base}?environment=production&per_page=30"):
        # Newer successes turn older ones "inactive"; the history still says
        # "success" for each that worked.
        states = [status["state"] for status in get(f"{base}/{deployment['id']}/statuses")]
        if "success" in states:
            return deployment["sha"]
    return None


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.split("\n", 1)[0])
    parser.add_argument("--head", required=True, help="the commit this run would deploy")
    parser.add_argument("--deployed", help="the deployed commit (default: ask GitHub)")
    parser.add_argument("--force", action="store_true", help="deploy even when nothing for the server changed")
    args = parser.parse_args()

    deployed = args.deployed or last_deployed(os.environ["GITHUB_REPOSITORY"], os.environ["GITHUB_TOKEN"])
    head = git(ROOT, "rev-parse", "--verify", f"{args.head}^{{commit}}")
    head.check_returncode()
    verdict, why = decide(deployed, head.stdout.strip(), force=args.force)

    message = f"{'Deploying' if verdict == DEPLOY else 'Not deploying'}. {why}"
    level = "error" if verdict == REFUSE else "notice"
    print(f"::{level} title=Deploy::{message}" if os.environ.get("GITHUB_ACTIONS") else message)
    for name, line in (
        ("GITHUB_OUTPUT", f"deploy={'true' if verdict == DEPLOY else 'false'}"),
        ("GITHUB_STEP_SUMMARY", message),
    ):
        if os.environ.get(name):
            with open(os.environ[name], "a", encoding="utf-8") as file:
                file.write(line + "\n")
    return 1 if verdict == REFUSE else 0


if __name__ == "__main__":
    sys.exit(main())
