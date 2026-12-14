"""The API docs and description: served in development, not in production.

The production image sets HABITS_API_DOCS=false (backend/Dockerfile), so the
list of every route isn't public there. The setting is read when the app is
created, so each case starts a fresh Python process.
"""

import json
import os
import subprocess
import sys
from pathlib import Path

BACKEND = Path(__file__).resolve().parent.parent

PROBE = """
import json
from fastapi.testclient import TestClient
from app.main import app
client = TestClient(app)
print(json.dumps({
    "docs": client.get("/api/docs").status_code,
    "description": client.get("/api/openapi.json").status_code,
    "health": client.get("/api/health").status_code,
    "paths_in_process": len(app.openapi()["paths"]),
}))
"""


def probe(api_docs: str | None) -> dict:
    env = {key: value for key, value in os.environ.items() if key != "HABITS_API_DOCS"}
    if api_docs is not None:
        env["HABITS_API_DOCS"] = api_docs
    result = subprocess.run(
        [sys.executable, "-c", PROBE], cwd=BACKEND, env=env, capture_output=True, text=True, check=True
    )
    return json.loads(result.stdout.strip().splitlines()[-1])


def test_docs_are_served_in_development():
    seen = probe(None)
    assert seen["docs"] == 200 and seen["description"] == 200


def test_docs_are_hidden_in_production():
    seen = probe("false")
    assert seen["docs"] == 404 and seen["description"] == 404
    assert seen["health"] == 200
    # The random-input tests still get the full description, built in-process.
    assert seen["paths_in_process"] == probe(None)["paths_in_process"] > 10
