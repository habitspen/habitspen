"""Tests of scripts/deploy_gate.py on a small throwaway git repository.

    python scripts/test_deploy_gate.py

Needs only git and Python. CI runs it in the "Server tests" job.
"""

import subprocess
import tempfile
import unittest
from pathlib import Path

import deploy_gate


class DeployGate(unittest.TestCase):
    def setUp(self) -> None:
        folder = tempfile.TemporaryDirectory(ignore_cleanup_errors=True)
        self.addCleanup(folder.cleanup)
        self.repo = Path(folder.name)
        self.git("init", "--quiet")
        self.start = self.commit("backend/app/main.py", "README.md")

    def git(self, *args: str) -> str:
        identity = ["-c", "user.name=t", "-c", "user.email=t@example.com", "-c", "commit.gpgsign=false"]
        done = subprocess.run(
            ["git", "-C", str(self.repo), *identity, *args], capture_output=True, text=True, check=True
        )
        return done.stdout.strip()

    def commit(self, *paths: str) -> str:
        for path in paths:
            file = self.repo / path
            file.parent.mkdir(parents=True, exist_ok=True)
            with file.open("a", encoding="utf-8") as out:
                out.write("change\n")
        self.git("add", "-A")
        self.git("commit", "--quiet", "-m", "change")
        return self.git("rev-parse", "HEAD")

    def verdict(self, deployed: str | None, head: str, **kwargs) -> str:
        return deploy_gate.decide(deployed, head, repo=self.repo, **kwargs)[0]

    def deploys(self, deployed: str | None, head: str, **kwargs) -> bool:
        return self.verdict(deployed, head, **kwargs) == deploy_gate.DEPLOY

    def test_docs_android_and_tests_leave_the_server_alone(self) -> None:
        head = self.commit(
            "docs/logs/a.md",
            "frontends/android/app/A.kt",
            "frontends/mobile/lib/a.dart",
            "scripts/a.py",
            "shared/scoring-cases.json",
            "backend/tests/test_a.py",
            "backend/AGENTS.md",
            "deploy/README.md",
            "frontends/browser/e2e/a.mjs",
        )
        self.assertEqual(self.verdict(self.start, head), deploy_gate.SKIP)

    def test_server_web_and_deploy_changes_deploy(self) -> None:
        for path in (
            "backend/app/a.py",
            "backend/alembic/versions/0099_a.py",
            "frontends/browser/src/a.tsx",
            "frontends/browser/src/content/terms.md",
            "deploy/docker-compose.yml",
            ".github/workflows/ci.yml",
        ):
            with self.subTest(path=path):
                before = self.git("rev-parse", "HEAD")
                self.assertTrue(self.deploys(before, self.commit(path)))

    def test_a_change_that_never_deployed_goes_with_the_next_push(self) -> None:
        self.commit("backend/app/a.py")  # its deploy failed
        head = self.commit("docs/a.md")
        self.assertTrue(self.deploys(self.start, head))

    def test_moving_a_file_out_of_a_server_folder_counts(self) -> None:
        (self.repo / "docs").mkdir()
        self.git("mv", "backend/app/main.py", "docs/main.py")
        self.git("commit", "--quiet", "-m", "move")
        self.assertTrue(self.deploys(self.start, self.git("rev-parse", "HEAD")))

    def test_an_old_run_never_replaces_a_newer_version(self) -> None:
        newer = self.commit("backend/app/a.py")
        self.assertEqual(self.verdict(newer, self.start), deploy_gate.REFUSE)
        self.assertEqual(self.verdict(newer, self.start, force=True), deploy_gate.REFUSE)

    def test_by_hand_again_or_unknown(self) -> None:
        head = self.commit("docs/a.md")
        self.assertTrue(self.deploys(self.start, head, force=True))
        self.assertTrue(self.deploys(head, head))
        self.assertTrue(self.deploys(None, head))
        self.assertTrue(self.deploys("0" * 40, head))


if __name__ == "__main__":
    unittest.main()
