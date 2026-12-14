"""Health: the public check stays minimal; the detailed one is for the server.

- ``GET /api/health`` (main.py): ``{"status": "ok"}``, nothing else. Docker,
  nginx and outside uptime monitors use it.
- ``GET /api/health/details``: the database (and how long a query takes),
  free disk space, the newest backup and the last restore check (from the
  backup container's status files), when the clean-up job last ran, the
  watchdog's last check and open alerts, and the last 10 minutes' requests,
  errors and failed sign-ins. Reachable only from the server itself: nginx
  answers 404 for it (deploy/nginx-habits-api.conf), and the API refuses it
  (404, like an unknown address) to any request that came through nginx,
  which always sets X-Forwarded-For. The deploy uses it to decide that the
  new version is healthy (deploy/remote-deploy.sh) and prints its summary.
  Status 200 while the database answers (``status`` "ok" or "degraded",
  with the problems listed), 503 when it doesn't.

The watchdog (app/watchdog.py) uses the same functions for its alerts.
"""

import json
import shutil
import time
from dataclasses import dataclass
from datetime import datetime
from pathlib import Path
from typing import Any

from fastapi import APIRouter, HTTPException, Request, status
from fastapi.responses import JSONResponse
from sqlalchemy import text
from sqlalchemy.orm import Session

from .config import get_settings
from .db import SessionLocal

MINUTE_MS = 60_000
HOUR_MS = 60 * MINUTE_MS
DAY_MS = 24 * HOUR_MS


def now_ms() -> int:
    return int(time.time() * 1000)


def _iso_ms(value: Any) -> int | None:
    """Milliseconds from an ISO time ("2026-11-20T09:05:00Z"), or None."""
    if not isinstance(value, str) or not value:
        return None
    try:
        return int(datetime.fromisoformat(value.replace("Z", "+00:00")).timestamp() * 1000)
    except ValueError:
        return None


def ago(ms: int | None, now: int) -> str:
    """'3 minutes ago', '5 hours ago', '2 days ago'."""
    if ms is None:
        return "never"
    seconds = max(0, (now - ms) // 1000)
    for size, unit in ((86400, "day"), (3600, "hour"), (60, "minute")):
        if seconds >= size:
            n = seconds // size
            return f"{n} {unit}{'' if n == 1 else 's'} ago"
    return "just now"


# ---------------------------------------------------------------- the parts


def database(db: Session) -> dict[str, Any]:
    started = time.perf_counter()
    try:
        db.execute(text("SELECT 1"))
        return {"ok": True, "ms": round((time.perf_counter() - started) * 1000, 1)}
    except Exception as error:
        return {"ok": False, "error": type(error).__name__}


def disk(folder: str) -> dict[str, Any] | None:
    """How full the disk holding ``folder`` is (the database's disk on the
    server: the backup status folder sits next to the database's)."""
    if not folder:
        return None
    try:
        total, used, free = shutil.disk_usage(folder)
    except OSError:
        return None
    if total <= 0:
        return None
    # As df counts it: used, out of what ordinary users can have (the root
    # reserve left out).
    usable = used + free
    return {
        "used_percent": round(100 * used / usable, 1) if usable else 100.0,
        "free_gb": round(free / 1e9, 1),
        "total_gb": round(total / 1e9, 1),
    }


def _read_json(path: Path) -> dict[str, Any] | None:
    try:
        value = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return None
    return value if isinstance(value, dict) else None


def backups(folder: str, now: int) -> dict[str, Any] | None:
    """The backup container's status file (deploy/postgres/habits-backup.sh,
    write_status): the newest moment a restore can reach, the newest base
    backup, any problem, and when the file was last written."""
    if not folder:
        return None
    found = _read_json(Path(folder) / "backup.json")
    if found is None:
        return {"found": False}
    last_good = _iso_ms(found.get("last_good_backup_at"))
    newest = _iso_ms((found.get("newest_base_backup") or {}).get("finished_at"))
    updated = _iso_ms(found.get("updated_at"))
    return {
        "found": True,
        "ok": bool(found.get("ok")),
        "problems": [str(p) for p in found.get("problems") or []],
        "last_good_backup_at": last_good,
        "newest_base_backup_at": newest,
        "status_written_at": updated,
        "started_at": _iso_ms(found.get("started_at")),
        "last_good_hours": None if last_good is None else round((now - last_good) / HOUR_MS, 1),
        "newest_base_hours": None if newest is None else round((now - newest) / HOUR_MS, 1),
        "status_minutes": None if updated is None else round((now - updated) / MINUTE_MS, 1),
    }


def restore_check(folder: str, now: int) -> dict[str, Any] | None:
    """The last monthly restore check (restore-check.json)."""
    if not folder:
        return None
    found = _read_json(Path(folder) / "restore-check.json")
    if found is None:
        return {"found": False}
    at = _iso_ms(found.get("checked_at"))
    return {
        "found": True,
        "ok": bool(found.get("ok")),
        "checked_at": at,
        "days": None if at is None else round((now - at) / DAY_MS, 1),
        "message": str(found.get("message") or "")[:300],
    }


def housekeeping(db: Session, now: int) -> dict[str, Any]:
    # One row (its id is always 1); this login may read only these two columns.
    last = db.execute(text("SELECT last_started_at, last_finished_at FROM housekeeping LIMIT 1")).one_or_none()
    started, finished = (last.last_started_at, last.last_finished_at) if last else (None, None)
    return {
        "last_started_at": started,
        "last_finished_at": finished,
        "hours": None if finished is None else round((now - finished) / HOUR_MS, 1),
    }


def counts(db: Session, now: int, minutes: int = 10) -> dict[str, int]:
    """What the API processes counted in the last ``minutes`` (app/monitor.py)."""
    since = now // MINUTE_MS - minutes + 1
    found = dict(
        db.execute(
            text("SELECT name, sum(n)::int FROM monitor_counts WHERE minute >= :since GROUP BY name"),
            {"since": since},
        ).all()
    )
    return {
        name: int(found.get(name) or 0)
        for name in ("requests", "server_errors", "busy", "sign_ins_failed", "sign_ins_limited")
    }


def watchdog(db: Session, now: int) -> dict[str, Any]:
    last = db.scalar(text("SELECT last_check_at FROM watchdog WHERE id = 1"))
    alerts = db.execute(
        text("SELECT key, opened_at, summary FROM alerts WHERE resolved_at IS NULL ORDER BY opened_at")
    ).all()
    return {
        "last_check_at": last,
        "minutes": None if last is None else round((now - last) / MINUTE_MS, 1),
        "open_alerts": [{"key": a.key, "since": a.opened_at, "summary": a.summary} for a in alerts],
    }


# ---------------------------------------------------------------- the detailed check


@dataclass
class Details:
    status: str  # "ok", "degraded", "down"
    body: dict[str, Any]


def details(now: int | None = None) -> Details:
    """Everything /api/health/details reports: the database, the clean-up,
    the watchdog, 10 minutes of counts, the disk, the backup and restore-check
    files, and the `summary` sentences the deploy prints. The status is 503
    only when the database doesn't answer."""
    now = now_ms() if now is None else now
    settings = get_settings()
    body: dict[str, Any] = {"version": settings.release or None}
    problems: list[str] = []
    summary: list[str] = []
    with SessionLocal() as db:
        body["database"] = database(db)
        if body["database"]["ok"]:
            summary.append(f"database ok ({body['database']['ms']} ms)")
            body["housekeeping"] = housekeeping(db, now)
            body["watchdog"] = watchdog(db, now)
            body["last_10_minutes"] = counts(db, now)
            db.commit()
        else:
            summary.append(f"database NOT answering ({body['database']['error']})")
            problems.append("database")
    body["disk"] = disk(settings.status_dir)
    body["backups"] = backups(settings.status_dir, now)
    body["restore_check"] = restore_check(settings.status_dir, now)

    if (space := body["disk"]) is not None:
        summary.append(f"disk {space['used_percent']}% used ({space['free_gb']} GB free)")
        if space["used_percent"] > settings.alert_disk_percent:
            problems.append("disk")
    if (backup := body["backups"]) is not None:
        if not backup["found"]:
            summary.append("no backup status yet")
            problems.append("backups")
        else:
            summary.append(
                f"newest backup {ago(backup['last_good_backup_at'], now)}, "
                f"base backup {ago(backup['newest_base_backup_at'], now)}"
                + ("" if backup["ok"] else f" (PROBLEM: {'; '.join(backup['problems']) or 'see backups.sh status'})")
            )
            stale = [h for h in (backup["last_good_hours"], backup["newest_base_hours"]) if h is not None]
            if not backup["ok"] or not stale or max(stale) > settings.alert_backup_hours:
                problems.append("backups")
    if (check := body["restore_check"]) is not None and check["found"]:
        summary.append(f"restore check {ago(check['checked_at'], now)}, {'ok' if check['ok'] else 'FAILED'}")
        if not check["ok"]:
            problems.append("restore_check")
    if (job := body.get("housekeeping")) is not None:
        summary.append(f"clean-up job ran {ago(job['last_finished_at'], now)}")
        if job["hours"] is not None and job["hours"] > settings.alert_housekeeping_hours:
            problems.append("housekeeping")
    if (dog := body.get("watchdog")) is not None:
        open_alerts = dog["open_alerts"]
        summary.append(
            f"watchdog checked {ago(dog['last_check_at'], now)}, "
            + (f"open alerts: {', '.join(a['key'] for a in open_alerts)}" if open_alerts else "no open alerts")
        )
        if open_alerts:
            problems.append("alerts")
    if (recent := body.get("last_10_minutes")) is not None:
        summary.append(
            f"last 10 minutes: {recent['requests']} requests, {recent['server_errors']} server errors, "
            f"{recent['sign_ins_failed']} failed sign-ins"
        )

    state = "down" if "database" in problems else ("degraded" if problems else "ok")
    body = {"status": state, "problems": problems, "summary": summary, **body}
    return Details(state, body)


router = APIRouter(tags=["meta"])

# Set by nginx on every request it passes on (deploy/nginx-habits-api.conf).
THROUGH_NGINX = ("x-forwarded-for", "x-real-ip")


@router.get("/health/details", include_in_schema=False)
def health_details(request: Request) -> JSONResponse:
    if any(name in request.headers for name in THROUGH_NGINX):
        raise HTTPException(status.HTTP_404_NOT_FOUND, "Not Found")
    found = details()
    return JSONResponse(found.body, status_code=503 if found.status == "down" else 200)
