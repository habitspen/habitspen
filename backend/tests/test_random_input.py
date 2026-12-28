"""Random input on every route, generated from the API description (Schemathesis).

For each route, Schemathesis builds requests from the API description, valid
and deliberately broken: wrong types, huge numbers, odd dates and text, missing
or extra fields. No reply may be a server error (5xx).

Each request is sent as a signed-in phone with a session of its own, so routes
that sign out (logout, revoking devices, a password change) don't stop the
rest. A failure prints the request as a curl command to repeat it.

The run here tries 50 requests per route, always the same ones: it turns red
because of the change being tested, never because this time the dice found
something older. New requests every time are for the long run, which sets
HABITS_FUZZ_EXAMPLES (deep-checks.yml every week; by hand e.g. 1000,
backend/AGENTS.md).
"""

import json
import os
import uuid
from datetime import date, timedelta

import pytest
import schemathesis
from hypothesis import HealthCheck, settings
from schemathesis.checks import not_a_server_error
from sqlalchemy import update

from app import models
from app.main import app
from app.services.store import now_ms

from .conftest import EMAIL, PHONE_APP, OwnerSession, client_for, user_id

LONG_RUN = "HABITS_FUZZ_EXAMPLES" in os.environ
EXAMPLES = int(os.environ.get("HABITS_FUZZ_EXAMPLES", "50"))

# The API description, built in-process: production doesn't serve
# /api/openapi.json (HABITS_API_DOCS=false), and this test must not depend on
# it being served. The JSON round trip gives exactly what the route would send.
schema = schemathesis.openapi.from_dict(json.loads(json.dumps(app.openapi())))
schema.app = app


@pytest.fixture(autouse=True)
def data():
    """An account with something in it, so statistics, the day view and the
    export have work to do: a category, a habit of each kind with three months
    of entries, and day notes. Seeded directly in one transaction so 69
    Schemathesis routes don't each pay for 149 HTTP sync upserts."""
    uid = user_id(EMAIL)
    first = date.today() - timedelta(days=90)
    stamp = now_ms()
    cat_id = str(uuid.uuid4())
    category = models.Category(
        id=cat_id,
        user_id=uid,
        name="Mind",
        updated_at=stamp,
        rev=1,
    )
    habits = [
        models.Habit(
            id=str(uuid.uuid4()),
            user_id=uid,
            category_id=cat_id,
            category_ids=[cat_id],
            name=kind.title(),
            kind=kind,
            schedule=[{"start": first.isoformat(), "weekdays": 127}],
            start_date=first,
            updated_at=stamp,
            rev=1,
        )
        for kind in ("check", "percent", "avoid")
    ]
    days = [first + timedelta(days=i) for i in range(0, 90, 2)]
    entries = [
        models.Entry(
            habit_id=h.id,
            day=day,
            user_id=uid,
            value=100 if h.kind != "percent" else 40,
            updated_at=stamp,
            rev=1,
        )
        for h in habits
        for day in days
    ]
    notes = [
        models.DayNote(user_id=uid, day=day, note="fine", updated_at=stamp, rev=1)
        for day in days[:10]
    ]
    with OwnerSession() as db:
        db.add(category)
        db.add_all(habits)
        db.flush()
        db.add_all(entries)
        db.add_all(notes)
        db.execute(update(models.User).where(models.User.id == uid).values(rev=1))
        db.commit()
    return uid, client_for(uid, browser=False)


@schema.parametrize()
@settings(
    max_examples=EXAMPLES,
    derandomize=not LONG_RUN,
    deadline=None,
    suppress_health_check=list(HealthCheck),
    database=None,
)
def test_no_input_makes_the_server_fail(case, data):
    uid, shared_client = data
    # Auth-mutating routes (logout, revoke, password change, delete, not-me)
    # can invalidate the session, so give each example its own session.
    if case.path.startswith("/api/auth/") and case.method.lower() != "get":
        signed_in = client_for(uid, browser=False)
    else:
        signed_in = shared_client
    case.call_and_validate(
        session=signed_in,
        headers={"Authorization": signed_in.headers["Authorization"], **PHONE_APP},
        checks=[not_a_server_error],
    )
