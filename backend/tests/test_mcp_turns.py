"""AI calls of one account never hold up the others (app/mcp/server.py).

Everything here runs on one event loop, as in a server process: the ordinary
test client gives every request a loop of its own, where one call that blocks
the loop would go unnoticed. The account's lock is held in SQL, as a large
import holds it for many seconds.
"""

import asyncio
import time
from collections.abc import Callable

import httpx2 as httpx
import pytest
from sqlalchemy import select, text, update

from app import models
from app.db import POOL_OVERFLOW, POOL_SIZE
from app.main import app
from app.mcp import server
from app.security import SESSION_COOKIE, Busy
from app.services import store

from .conftest import EMAIL, WEB_APP, OwnerSession, add_account, client_for, user_id
from .test_mcp_protocol import _create_pat

CALL = {
    "jsonrpc": "2.0",
    "id": 1,
    "method": "tools/call",
    "params": {"name": "create_routines", "arguments": {"routines": [{"name": "By AI"}]}},
}


def client() -> httpx.AsyncClient:
    return httpx.AsyncClient(transport=httpx.ASGITransport(app=app), base_url="http://test")


async def until(happened: Callable[[], bool], seconds: float = 30) -> None:
    give_up = time.monotonic() + seconds
    while not happened():
        assert time.monotonic() < give_up, "it never happened"
        await asyncio.sleep(0.02)


def waiting_for_a_lock() -> int:
    """How many connections to this test's own database wait for a lock (other
    tests run beside it, each with a database of its own)."""
    with OwnerSession() as db:
        return db.scalar(text(
            "SELECT count(DISTINCT pid) FROM pg_locks WHERE NOT granted AND pid IN (SELECT pid FROM pg_locks"
            " WHERE database = (SELECT oid FROM pg_database WHERE datname = current_database()))"
        ))


def routines() -> int:
    with OwnerSession() as db:
        return db.scalar(text("SELECT count(*) FROM categories"))


@pytest.mark.parametrize("calls", [3, POOL_SIZE + POOL_OVERFLOW + 5], ids=["a few", "more than connections"])
def test_a_busy_account_holds_up_nobody_else(web, monkeypatch, calls):
    # Nothing gives up during the test, however slow the computer is: the
    # account stays busy until the other one has its answer.
    real = store.lock_user

    def patient(db, account_id):
        db.execute(text("SET LOCAL statement_timeout = '30s'"))
        return real(db, account_id)

    monkeypatch.setattr(store, "lock_user", patient)
    monkeypatch.setattr(server, "WAIT_SECONDS", 300)
    key, _ = _create_pat(web, "Busy")
    other = client_for(add_account("other@example.com", "correct horse battery"), browser=True)
    cookie = {"Cookie": f"{SESSION_COOKIE}={other.cookies[SESSION_COOKIE]}", **WEB_APP}
    too_many = max(0, calls - server.CALLS_AT_ONCE - server.CALLS_WAITING)

    async def play() -> list[int]:
        async with client() as http:
            with OwnerSession() as lock:
                lock.execute(select(models.User.id).where(models.User.email == EMAIL).with_for_update())
                busy = [
                    asyncio.create_task(http.post("/mcp", json=CALL, headers={"Authorization": f"Bearer {key}"}))
                    for _ in range(calls)
                ]
                # All there: at the account's lock, waiting for a turn or refused
                # (or, if nobody took turns, at every connection there is).
                await until(
                    lambda: waiting_for_a_lock()
                    + sum(server._waiting.values())
                    + sum(task.done() for task in busy)
                    >= min(calls, POOL_SIZE + POOL_OVERFLOW)
                )
                # Those over the limit are told at once; the others wait.
                await until(lambda: sum(task.done() for task in busy) >= too_many)
                me = await http.get("/api/auth/me", headers=cookie)
                assert me.status_code == 200, me.text
                assert sum(task.done() for task in busy) == too_many, "the other account waited for this one's calls"
                lock.rollback()
            return [reply.status_code for reply in await asyncio.gather(*busy)]

    replies = asyncio.run(play())
    assert sorted(replies) == [200] * (calls - too_many) + [503] * too_many
    assert routines() == calls - too_many
    assert not server._running and not server._waiting, "every place is given back"


def test_a_call_that_waited_stops_when_its_key_ended_meanwhile(web):
    key, connection = _create_pat(web, "Ends")

    async def play() -> httpx.Response:
        async with client() as http:
            with OwnerSession() as lock:
                lock.execute(select(models.User.id).where(models.User.id == user_id(EMAIL)).with_for_update())
                call = asyncio.create_task(http.post("/mcp", json=CALL, headers={"Authorization": f"Bearer {key}"}))
                await until(lambda: waiting_for_a_lock() == 1)
                lock.execute(update(models.McpConnection).where(models.McpConnection.id == connection).values(revoked_at=1))
                lock.commit()
            return await call

    assert asyncio.run(play()).status_code == 401
    assert routines() == 0


def test_waiting_for_a_turn_ends(monkeypatch):
    monkeypatch.setattr(server, "WAIT_SECONDS", 0)

    async def play() -> None:
        async with server._turn(1), server._turn(1):
            async with server._turn(2):
                pass  # another account has its own places
            with pytest.raises(Busy):
                async with server._turn(1):
                    pass
        async with server._turn(1):
            pass

    asyncio.run(play())
    assert not server._running and not server._waiting
