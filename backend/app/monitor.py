"""What the API counts for the watchdog, shared through PostgreSQL.

Each API process counts in memory, per minute: requests, server errors
(5xx), "busy" replies (503), failed sign-ins and sign-ins slowed down by the
limits. Every ``monitor_flush_seconds`` (10) a thread adds them to the
``monitor_counts`` table (an UNLOGGED table: cheap, never in the backups), so
both processes' numbers end up together and nothing is added to a request's
own work. A process that dies loses at most those few seconds of counts.
The watchdog (app/watchdog.py) reads the last minutes; the housekeeping job
removes rows older than two days.

Each process also records when it started (``process_starts``): many starts
in a short time mean the API keeps restarting.
"""

import logging
import multiprocessing
import os
import threading
import time
from collections import defaultdict

from sqlalchemy import text

from .config import get_settings
from .db import SessionLocal

log = logging.getLogger("habits")

REQUESTS = "requests"
SERVER_ERRORS = "server_errors"
BUSY = "busy"
SIGN_INS_FAILED = "sign_ins_failed"
SIGN_INS_LIMITED = "sign_ins_limited"

_lock = threading.Lock()
_pending: defaultdict[tuple[int, str], int] = defaultdict(int)


def _minute(at: float | None = None) -> int:
    return int((time.time() if at is None else at) // 60)


def count(name: str, n: int = 1) -> None:
    with _lock:
        _pending[(_minute(), name)] += n


def count_request(status: int) -> None:
    minute = _minute()
    with _lock:
        _pending[(minute, REQUESTS)] += 1
        if status >= 500:
            _pending[(minute, SERVER_ERRORS)] += 1
        if status == 503:
            _pending[(minute, BUSY)] += 1


_ADD = text(
    "INSERT INTO monitor_counts (minute, name, n) VALUES (:minute, :name, :n)"
    " ON CONFLICT (minute, name) DO UPDATE SET n = monitor_counts.n + EXCLUDED.n"
)


def flush() -> int:
    """Write what was counted so far. Returns how many rows it wrote."""
    with _lock:
        taken = dict(_pending)
        _pending.clear()
    if not taken:
        return 0
    try:
        with SessionLocal() as db:
            db.execute(_ADD, [{"minute": m, "name": name, "n": n} for (m, name), n in sorted(taken.items())])
            db.commit()
    except Exception as error:
        # Put them back for the next try (the database may be restarting).
        with _lock:
            for key, n in taken.items():
                _pending[key] += n
        log.warning("monitor counts not written: %s", type(error).__name__)
        return 0
    return len(taken)


def _started(pid: int) -> str:
    """When process ``pid`` started, as Linux counts it (clock ticks since the
    machine booted), or "" where there is no /proc (Windows)."""
    try:
        with open(f"/proc/{pid}/stat", encoding="ascii") as stat:
            return stat.read().rsplit(")", 1)[1].split()[19]
    except (OSError, IndexError):
        return ""


def start_instance() -> str:
    """What every process of this start shares, and no other start does:
    uvicorn's supervisor (the parent of its worker processes), or this process
    when it runs alone. In a container the supervisor is always process 1, so
    its start time tells one start from the next."""
    parent = multiprocessing.parent_process()
    pid = parent.pid if parent is not None and parent.pid is not None else os.getpid()
    return f"{pid}:{_started(pid)}"


def record_start(part: str) -> None:
    """Note that this process started now."""
    try:
        with SessionLocal() as db:
            db.execute(
                text("INSERT INTO process_starts (part, at, instance) VALUES (:part, :at, :instance)"),
                {"part": part, "at": int(time.time() * 1000), "instance": start_instance()},
            )
            db.commit()
    except Exception as error:
        log.warning("start of %s not recorded: %s", part, type(error).__name__)


# ---------------------------------------------------------------- the thread

_stop = threading.Event()


def _loop(every: int) -> None:
    while not _stop.wait(every):
        flush()
    flush()


def start() -> threading.Thread | None:
    """This process's flush thread (main.py), unless switched off (tests)."""
    every = get_settings().monitor_flush_seconds
    if every <= 0:
        return None
    _stop.clear()
    thread = threading.Thread(target=_loop, args=(every,), name="monitor", daemon=True)
    thread.start()
    return thread


def stop() -> None:
    _stop.set()
