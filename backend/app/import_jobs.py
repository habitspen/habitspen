"""Imports in the background: the job that works them off, one at a time.

A file is stored as it arrives (``receive``), and a thread of the API imports
it, so nobody has to keep a connection open for it and closing the page
doesn't matter. The states of an import are in models.IMPORT_STATES; the apps
ask for them (routers/imports.py).

An import may be the server's biggest work: a file of up to 16 MB, and half a
minute for an account at its limits. So that it doesn't slow down anyone else:

- **One at a time on the whole server**, whichever process has it, and only a
  few files may wait (``WAITING_AT_MOST``). The turn is a lock in the database
  (``LOCK``) on a connection of its own, so a process that stops can't leave it
  behind. Its number is the one releases before this used, so that during a
  deploy the old and the new version run one import between them.
- **Apart from the statistics**, which have turns of their own
  (routers/stats.py, ``beside_an_import``).
- **Unread while it waits.** The file is taken apart only once it is its turn
  (that takes up to ten times its size in memory).
- **The account is locked only while its rows are saved** (services/importer.py,
  ``prepare`` and ``save``).

**Exactly once, or not at all.** The rows, Recent activity and the state
"done" are one transaction: either all of it exists or none. A process that
stops halfway leaves an unfinished import and its file; another process begins
it again within about a minute. Every beginning counts up ``attempts``, and
each later step only happens if the import is still in that very attempt, so
even two processes that both believe it is theirs can't both save it. Whoever
holds ``LOCK`` therefore knows: an import that isn't finished is nobody else's.

The thread writes only when there is an import to work on; while idle it asks
one question a minute (backend/AGENTS.md, "No idle timer writes"). Logged are
states, sizes and times, never a message: it may name a habit.
"""

import json
import logging
import threading
import time
import traceback
from collections.abc import Iterator
from contextlib import contextmanager
from dataclasses import dataclass
from pathlib import Path
from typing import Any

from fastapi.encoders import jsonable_encoder
from pydantic import ValidationError
from sqlalchemy import func, select, update
from sqlalchemy import delete as sql_delete
from sqlalchemy.dialects.postgresql import insert
from sqlalchemy.exc import OperationalError
from sqlalchemy.exc import TimeoutError as PoolTimeout
from sqlalchemy.orm import Session

from . import gate
from .db import SessionLocal, act_as, engine
from .errors import Refused, Rejected
from .models import Import, ImportFile
from .routers.stats import beside_an_import
from .schemas import describe
from .security import Busy
from .services import importer
from .services.importer import ImportPayload
from .services.store import now_ms

log = logging.getLogger("habits")

# The database lock held for the whole of an import. Never change the number:
# during a deploy the previous release takes the same one.
LOCK = 72_026_117_008
# Files waiting for their turn on the whole server; more are told it is busy.
WAITING_AT_MOST = 10
# How often each process looks for an import another one left behind.
LOOK_EVERY_S = 60.0
# How often it asks for the turn while another process has it.
TURN_EVERY_S = 0.5
# An import that was begun this often without coming to an end isn't begun again:
# a file that brings the server down can't do so for ever.
ATTEMPTS = 3
# An import this old isn't begun any more: nobody's old file may suddenly run.
TOO_OLD_MS = 60 * 60 * 1000
# How long an app without an import id waits for its answer (nginx: 60 s).
ANSWER_WITHIN_S = 50.0
ASK_EVERY_S = 0.25

UNFINISHED = ("waiting", "running", "saving")

INTERRUPTED = "The import was interrupted"
WAITED_TOO_LONG = "The import waited too long for its turn"
SERVER_BUSY = "The server is busy. Try again in a moment"
WENT_WRONG = "Something went wrong on the server"
UNREADABLE = "This file can't be read"
ALREADY_RUNNING = "An import is already running."
_PARSE_ERROR = "There was an error parsing the body"
# Problems listed of a file that isn't one; a broken one could have a million.
PROBLEMS_AT_MOST = 100
_HERE = str(Path(__file__).parent)


# ---------------------------------------------------------------- the requests


def _named(user_id: int, import_id: str):
    return (Import.user_id == user_id) & (Import.id == import_id)


def find(db: Session, user_id: int, import_id: str) -> Import | None:
    """The account's import as it is now."""
    return db.scalar(select(Import).where(_named(user_id, import_id)).execution_options(populate_existing=True))


def newest(db: Session, user_id: int, since: int) -> Import | None:
    return db.scalar(
        select(Import)
        .where(Import.user_id == user_id, Import.created_at >= since)
        .order_by(Import.created_at.desc(), Import.id)
        .limit(1)
    )


# Files are stored one after the other in each process: on its way into the
# database a file is in memory more than once.
_storing = threading.Lock()


def receive(
    db: Session,
    user_id: int,
    import_id: str,
    content: bytes | bytearray,
    *,
    device: str,
    platform: str,
    ip: str,
    give_up_at: int | None = None,
) -> Import:
    """Store the file, to be imported when it is its turn (Busy: too many wait).

    An id the account used before: that import, and the file is ignored. So an
    app that lost the connection may send the same again without importing twice.
    """
    with _storing:  # (taken before a connection is)
        if gate.imports_waiting(db) >= WAITING_AT_MOST:
            raise Busy()
        new = db.scalar(
            insert(Import)
            .values(
                user_id=user_id,
                id=import_id,
                state="waiting",
                size=len(content),
                created_at=now_ms(),
                give_up_at=give_up_at,
                device=device,
                platform=platform,
                ip=ip,
            )
            # The id is known, or the account has an unfinished import (uq_imports_unfinished).
            .on_conflict_do_nothing()
            .returning(Import.id)
        )
        if new is not None:
            db.execute(insert(ImportFile).values(user_id=user_id, import_id=import_id, content=content))
        db.commit()
    job = find(db, user_id, import_id)
    if job is None:
        raise Refused(409, ALREADY_RUNNING, "import_running")
    if new is not None:
        _wake.set()
    return job


def cancel(db: Session, user_id: int, import_id: str) -> Import | None:
    """Cancel the import, unless its rows are being saved or it is over. Either
    this or the job's step to "saving" finds the import as it needs it, never
    both. Returns it as it is afterwards."""
    _end(db, _named(user_id, import_id) & Import.state.in_(("waiting", "running")), user_id, import_id, "cancelled")
    db.commit()
    return find(db, user_id, import_id)


def wait_for(db: Session, user_id: int, import_id: str) -> Import:
    """The finished import, for an app that only knows one answer (older ones).

    After ``ANSWER_WITHIN_S`` it is cancelled and the answer is "busy" (Busy),
    which is then true: nothing changed. If its rows are being saved by then,
    the answer is worth waiting for. Holds no connection while it waits."""
    give_up = time.monotonic() + ANSWER_WITHIN_S
    while True:
        job = find(db, user_id, import_id)
        db.commit()
        if job is not None and job.state in ("waiting", "running") and time.monotonic() >= give_up:
            job = cancel(db, user_id, import_id)
            db.commit()
        if job is None or job.state == "cancelled":
            raise Busy()
        if job.state not in UNFINISHED:
            return job
        with _ended:
            _ended.wait(ASK_EVERY_S)


def _end(db: Session, which, user_id: int, import_id: str, state: str, **values: Any) -> bool:
    """The import is over, if it is as ``which`` says: its file goes at the
    same moment (the caller commits)."""
    ended = db.execute(
        update(Import).where(which).values(state=state, finished_at=now_ms(), **values),
        execution_options={"synchronize_session": False},
    ).rowcount  # type: ignore[attr-defined]
    if ended:
        db.execute(
            sql_delete(ImportFile).where(ImportFile.user_id == user_id, ImportFile.import_id == import_id),
            execution_options={"synchronize_session": False},
        )
    return bool(ended)


# ---------------------------------------------------------------- one import


class _Stopped(Exception):
    """The import was cancelled, its account deleted, or this process is stopping."""


class _NoFile(Exception):
    """What arrived isn't a file that can be imported."""

    def __init__(self, reason: str, status: int, detail: Any) -> None:
        super().__init__(reason)
        self.reason, self.status, self.detail = reason, status, detail


@dataclass
class _Job:
    """One attempt at an import."""

    user_id: int
    id: str
    attempt: int
    device: str
    platform: str
    ip: str
    content: bytes

    def is_mine(self, *states: str):
        """The import, if it is still in this attempt and in one of these states."""
        return _named(self.user_id, self.id) & (Import.attempts == self.attempt) & Import.state.in_(states)


@contextmanager
def _session(user_id: int) -> Iterator[Session]:
    with SessionLocal() as db:
        act_as(db, user_id)
        yield db


def _storable(message: str) -> str:
    """A refusal may repeat a name from the file, which can hold anything."""
    return message.replace("\x00", "").encode("utf-8", "replace").decode("utf-8")


def _failed(reason: str, status: int, detail: Any = None) -> dict[str, Any]:
    """What a failed import says: to people, and to an app that waits (as
    before imports ran in the background, routers/imports.py)."""
    reason = _storable(reason)
    message = f"{reason.rstrip('.')}. Nothing changed."
    return {"message": message, "answer": json.dumps([status, reason if detail is None else detail])}


def _fail(job: _Job, reason: str, status: int, detail: Any = None) -> None:
    with _session(job.user_id) as db:
        mine = job.is_mine("running", "saving")
        if _end(db, mine, job.user_id, job.id, "failed", **_failed(reason, status, detail)):
            log.info("import failed: %s", status)
        db.commit()


def _begin(user_id: int, import_id: str) -> _Job | None:
    """Begin the import: a new attempt, with its file. None: it is over instead.
    Only call it while holding the turn."""
    with _session(user_id) as db:
        found = db.scalar(select(Import).where(_named(user_id, import_id)).with_for_update())
        if found is None or found.state not in UNFINISHED:
            return None
        content = db.scalar(
            select(ImportFile.content).where(ImportFile.user_id == user_id, ImportFile.import_id == import_id)
        )
        now = now_ms()
        if found.give_up_at is not None and now >= found.give_up_at:
            # Nobody waits for it any more, and it was told that nothing changes.
            over: tuple[str, dict[str, Any]] | None = ("cancelled", {})
        elif found.attempts >= ATTEMPTS or content is None:
            over = "failed", _failed(INTERRUPTED, 500)
        elif now - found.created_at > TOO_OLD_MS:
            over = "failed", _failed(WAITED_TOO_LONG, 503)
        else:
            over = None
        if over is not None:
            state, says = over
            _end(db, _named(user_id, import_id), user_id, import_id, state, **says)
            db.commit()
            log.info("import not begun: %s after %d attempts", state, found.attempts)
            return None
        attempt = found.attempts + 1
        db.execute(
            update(Import)
            .where(_named(user_id, import_id))
            .values(state="running", attempts=attempt, started_at=now),
            execution_options={"synchronize_session": False},
        )
        db.commit()
        return _Job(user_id, import_id, attempt, found.device, found.platform, found.ip, content)


def read_payload(content: bytes) -> ImportPayload:
    """The file, or ``_NoFile`` with what FastAPI answers to such a body."""
    try:
        parsed = json.loads(content)
    except json.JSONDecodeError as error:
        problem = {
            "type": "json_invalid",
            "loc": ["body", error.pos],
            "msg": "JSON decode error",
            "ctx": {"error": error.msg},
        }
        raise _NoFile(UNREADABLE, 422, [problem]) from None
    except Exception:  # not text, or nested too deeply
        raise _NoFile(UNREADABLE, 400, _PARSE_ERROR) from None
    try:
        return ImportPayload.model_validate(parsed, from_attributes=True)
    except ValidationError as error:
        problems = error.errors(include_url=False, include_input=False)[:PROBLEMS_AT_MOST]
        detail = jsonable_encoder([{**one, "loc": ["body", *one["loc"]]} for one in problems])
        raise _NoFile(f"{UNREADABLE}: {describe(error)}", 422, detail) from None


def _look(job: _Job) -> None:
    """Stop preparing an import that was cancelled meanwhile."""
    if _stop.is_set():
        raise _Stopped()
    with _session(job.user_id) as db:
        if db.scalar(select(Import.id).where(job.is_mine("running"))) is None:
            raise _Stopped()


def _prepare(job: _Job) -> importer.Prepared:
    payload = read_payload(job.content)
    job.content = b""  # it isn't needed any more, and may be 16 MB
    with _session(job.user_id) as db:
        db.execute(
            update(Import).where(job.is_mine("running")).values(mode=payload.mode),
            execution_options={"synchronize_session": False},
        )
        db.commit()
        return importer.prepare(db, job.user_id, payload, lambda: _look(job))


def _start_saving(job: _Job) -> None:
    """From here on it can't be cancelled. In a transaction of its own, so that it shows."""
    with _session(job.user_id) as db:
        in_time = Import.give_up_at.is_(None) | (Import.give_up_at > now_ms())
        moved = db.execute(
            update(Import).where(job.is_mine("running") & in_time).values(state="saving"),
            execution_options={"synchronize_session": False},
        ).rowcount  # type: ignore[attr-defined]
        if not moved:
            _end(db, job.is_mine("running"), job.user_id, job.id, "cancelled")
        db.commit()
    if not moved:
        raise _Stopped()


def _save(job: _Job, ready: importer.Prepared) -> None:
    """The rows and the state "done", in one transaction."""
    with _session(job.user_id) as db:
        # Held to the end: another process that took the import over waits here.
        if db.scalar(select(Import.id).where(job.is_mine("saving")).with_for_update()) is None:
            raise _Stopped()
        result = importer.save(
            db, job.user_id, ready, device=job.device, platform=job.platform, ip=job.ip
        )
        _end(db, job.is_mine("saving"), job.user_id, job.id, "done", counts=result.imported.model_dump())
        db.commit()


def _again(job: _Job) -> None:
    """The database had no time for it: once more, or that was the last attempt."""
    if job.attempt >= ATTEMPTS:
        _fail(job, SERVER_BUSY, 503)
        return
    with _session(job.user_id) as db:
        # (A commit whose answer was lost may have made it "done": then this does nothing.)
        db.execute(
            update(Import).where(job.is_mine("running", "saving")).values(state="waiting"),
            execution_options={"synchronize_session": False},
        )
        db.commit()


def _import(user_id: int, import_id: str) -> None:
    job = _begin(user_id, import_id)
    if job is None:
        return
    size, began = len(job.content), time.monotonic()
    try:
        ready = _prepare(job)
        _look(job)
        _start_saving(job)
        saving = time.monotonic()
        _save(job, ready)
        log.info(
            "import done: %d bytes, attempt %d, prepared in %.1f s, saved in %.1f s",
            size, job.attempt, saving - began, time.monotonic() - saving,
        )
    except _Stopped:
        log.info("import stopped")
    except _NoFile as error:
        _fail(job, error.reason, error.status, error.detail)
    except Rejected as error:
        _fail(job, error.message, 422)
    except (OperationalError, PoolTimeout) as error:
        log.warning("import: the database had no time: %s", type(getattr(error, "orig", None) or error).__name__)
        _again(job)
    except Exception as error:
        # Where, and which kind of error, but not its text: that could quote the
        # file. (This line is also what error tracking gets, app/errortracking.py.)
        ours = [at for at in traceback.extract_tb(error.__traceback__) if _HERE in at.filename]
        log.error("import failed: %s in %s", type(error).__name__, " > ".join(f"{at.name}:{at.lineno}" for at in ours))
        _fail(job, WENT_WRONG, 500)


# ---------------------------------------------------------------- one at a time


@contextmanager
def _turn() -> Iterator[bool]:
    """The server's one import, if no other process is at it: a lock that ends
    with its connection, on one of its own. Yields whether this process got it."""
    with engine.connect() as connection:
        got = bool(connection.scalar(select(func.pg_try_advisory_lock(LOCK))))
        connection.commit()
        try:
            yield got
        finally:
            if got:
                try:
                    connection.execute(select(func.pg_advisory_unlock(LOCK)))
                    connection.commit()
                except Exception:
                    # Never back into the pool with the lock still on it.
                    connection.invalidate()


def _next() -> tuple[int, str] | None:
    with SessionLocal() as db:
        return gate.next_import(db)


def work(*, patient: bool = False) -> None:
    """Import what waits or was left behind, until nothing is. If another
    process is at it, leave it to that one, or (``patient``) wait for the turn:
    a release before this one doesn't look for files that wait here."""
    while not _stop.is_set() and _next() is not None:
        with _turn() as mine:
            if mine:
                # Asked again: before the turn, it may have been the other process's.
                if (found := _next()) is not None:
                    with beside_an_import():
                        _import(*found)
                    with _ended:
                        _ended.notify_all()
                continue
        if not patient:
            return
        _stop.wait(TURN_EVERY_S)


# ---------------------------------------------------------------- the thread

_stop = threading.Event()
_wake = threading.Event()  # a file arrived in this process
_idle = threading.Event()  # the thread is waiting (for the tests)
_idle.set()
_ended = threading.Condition()  # an import of this process is over
_thread: threading.Thread | None = None


def _loop() -> None:
    while True:
        arrived = _wake.wait(LOOK_EVERY_S)
        if _stop.is_set():
            return
        _idle.clear()
        _wake.clear()
        try:
            work(patient=arrived)
        except Exception as error:  # what it left behind is found at the next look
            log.error("imports: %s", type(error).__name__)
        finally:
            _idle.set()


def start() -> threading.Thread:
    """Start this process's import thread (main.py)."""
    global _thread
    _stop.clear()
    _thread = threading.Thread(target=_loop, name="imports", daemon=True)
    _thread.start()
    return _thread


def stop() -> None:
    """Stop it. An import under way is given up unless its rows are nearly
    saved: its file stays, and another process begins it again."""
    _stop.set()
    _wake.set()
    if _thread is not None:
        _thread.join(5)
