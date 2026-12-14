"""The watchdog: checks the server every minute and tells the owner when
something is wrong (the owner's choice: in a Discord channel and by email).

It runs in a container of its own (deploy/docker-compose.yml, "watchdog"),
from the API's image, so it keeps watching when the API is broken. It has no
access to Docker (that would be root on the server) and no account's data:
its database login, habits_watchdog, reads only what the API counted, when
the parts started, when the clean-up job ran, and its own alerts.

What it watches, each a "problem" with a key:

    database       the database hasn't answered for 3 minutes
    api, web       the API or the web app hasn't answered for 3 minutes
    errors         server errors jumped: at least alert_errors (10) in 10
                   minutes, and at least alert_error_percent (5%) of requests
    sign_ins       failed (and slowed-down) sign-ins spiked: alert_failed_sign_ins
                   (30) in 10 minutes, all accounts together
    disk           the database's disk is over alert_disk_percent (80%) full
    backup         the newest backup (the newest restorable moment, or the
                   newest daily base backup) is older than alert_backup_hours
                   (26), or the backup container stopped writing its status
    restore_check  the monthly restore check failed, or is overdue
    housekeeping   the clean-up job hasn't finished a run for 3 hours
    signup_emails_low, signup_emails_out
                   today's sign-up emails (signup_emails_per_day, 60) are 80%
                   used, or used up: new people then can't sign up until
                   00:00 UTC (app/email_guard.py). Fixed when the day turns.
    emails_failing at least one email was dropped after its tries in the
                   last hour (the provider refused or couldn't be reached)
    restarts       a part keeps restarting: alert_restarts (3) starts of the
                   same part in alert_restart_minutes (15). The API's processes record their
                   own starts (app/monitor.py); for PostgreSQL the watchdog
                   records each new start time it sees, for the backup
                   container the start time in its status file; the web app
                   shows up as "web" above when it keeps going down.

**No floods:** each problem is told once when it starts, and once more when
it's fixed. While it lasts, nothing is repeated. The state is kept in the
``alerts`` table, so a restarted watchdog doesn't tell again; if the database
itself is down it keeps the state in memory and writes it back later. Each
check uses its own thresholds to clear (a bit below the one that opened it),
so a value hovering at the line doesn't open and close all day. A problem
whose message couldn't be sent anywhere is tried again next minute.

    python -m app.watchdog run     the container's loop
    python -m app.watchdog once    one check now, printed (changes nothing it
                                   wouldn't change anyway)
    python -m app.watchdog test    send a test message on every channel

Logs: one line per problem opened or fixed and per message sent or failed,
never a secret (a Discord webhook's address is its secret, so addresses are
never logged).
"""

import json
import logging
import math
import os
import re
import signal
import sys
import threading
import time
import urllib.error
import urllib.request
from collections.abc import Callable
from dataclasses import dataclass, field
from datetime import UTC, datetime
from typing import Any
from urllib.parse import urlsplit

from sqlalchemy import Connection, Engine, text

from . import emails, errortracking, health, logs, mail
from .config import Settings, get_settings
from .db import watchdog_engine

log = logging.getLogger("watchdog")

MINUTE_MS = 60_000
HOUR_MS = 60 * MINUTE_MS
# A probe, or the database, must fail this many checks in a row (one a minute)
# to count. A deploy restarts PostgreSQL, the api and web for a few seconds,
# and replaces the watchdog too: an alert opened then would never get its
# "fixed" message (the new watchdog can't know about it, since the old one
# couldn't save it while the database was away).
PROBE_FAILURES = 3
# The time of the last check is saved at most this often, or with a changed
# alert. Any saved change, even to an UNLOGGED table, makes the database
# finish a WAL file within a minute (archive_timeout) and send it to the
# backups, and the backups' requests count against the daily allowance of a
# Backblaze account without a card (deploy/README.md, "Backups"): saving every minute would send
# 1,440 files a day while nobody uses the app. Nothing alerts on this time;
# the detailed health check and the deploy's summary show it.
SAVE_EVERY_MS = 10 * MINUTE_MS


@dataclass
class Finding:
    key: str
    # True: there is a problem; False: there isn't; None: can't tell now
    # (an open problem stays open, a closed one stays closed).
    problem: bool | None
    title: str = ""
    text: str = ""


# What to look at first, per problem (deploy/README.md, "Monitoring and alerts").
HINTS = {
    "database": "On the server: cd ~/habit-tracker && docker compose ps; docker compose logs --tail 50 postgres",
    "api": "On the server: cd ~/habit-tracker && docker compose ps; docker compose logs --tail 50 api-blue api-green",
    "web": "On the server: cd ~/habit-tracker && docker compose ps; docker compose logs --tail 50 web-blue web-green",
    "errors": "Sentry shows each error with its details. On the server: cd ~/habit-tracker && "
    "docker compose logs --tail 200 api-blue api-green | grep '\"level\": \"error\"'",
    "sign_ins": "Someone may be guessing passwords; the limits slow them down. On the server: "
    "sudo grep ' /api/auth/login ' /var/log/nginx/access.log | tail -50",
    "disk": "On the server: df -h; docker system df. Old images: docker image prune -a",
    "backup": "On the server: bash ~/habit-tracker/backups.sh status; docker compose logs --tail 50 backup",
    "restore_check": "On the server: bash ~/habit-tracker/backups.sh status; cat ~/habit-tracker/backup/status/restore-check.json",
    "housekeeping": "On the server: cd ~/habit-tracker && docker compose logs api-blue api-green | grep housekeeping | tail",
    "restarts": "On the server: cd ~/habit-tracker && docker compose ps (how long each has been up); "
    "docker compose logs --tail 100 <part> (the api and web app: api-blue api-green, web-blue web-green)",
    "signup_emails_low": "Many sign-ups today, or someone is making sign-ups for other people's addresses. "
    "On the server: sudo grep ' /api/auth/signup ' /var/log/nginx/access.log | tail -50. "
    "The day's numbers are HABITS_SIGNUP_EMAILS_PER_DAY and HABITS_EMAILS_PER_DAY in .env (deploy/README.md, Email)",
    "signup_emails_out": "New people can't sign up until 00:00 UTC (5 AM in Pakistan). On the server: "
    "sudo grep ' /api/auth/signup ' /var/log/nginx/access.log | tail -50. A bigger plan with the email provider "
    "allows higher HABITS_SIGNUP_EMAILS_PER_DAY and HABITS_EMAILS_PER_DAY in .env (deploy/README.md, Email)",
    "emails_failing": "The email provider's dashboard (is the daily allowance used up? Is the account paused?). "
    "On the server: cd ~/habit-tracker && docker compose logs --tail 200 api-blue api-green | grep 'email'",
}

# Sign-up emails used, of the day's, that count as running low.
EMAILS_LOW_SHARE = 0.8


def _utc(ms: int) -> str:
    when = datetime.fromtimestamp(ms / 1000, UTC)
    return f"{when.day} {when:%B %Y}, {when:%H:%M} UTC"


def _duration(ms: int) -> str:
    minutes = max(1, round(ms / MINUTE_MS))
    if minutes < 120:
        return f"{minutes} minute{'' if minutes == 1 else 's'}"
    hours = round(minutes / 60, 1)
    return f"{hours:g} hours"


# ---------------------------------------------------------------- telling the owner

USER_AGENT = "habits-watchdog/1.0"
SUPPRESS_EMBEDS = 1 << 2
DISCORD_LIMIT = 2000  # characters in one message
# What Discord would read as formatting (bold, italics, strike, code, spoilers).
_DISCORD_MARKUP = re.compile(r"([\\*_~`|])")


def discord_content(subject: str, body: str) -> str:
    """The subject in bold, then the body, as Discord shows them: characters
    it would read as formatting are escaped, and it fits one message."""

    def plain(text_: str) -> str:
        return _DISCORD_MARKUP.sub(r"\\\1", text_)

    content = f"**{plain(subject)}**\n{plain(body)}"
    if len(content) > DISCORD_LIMIT:
        content = content[: DISCORD_LIMIT - 1] + "…"
    return content


class Notifier:
    """Sends a message on every channel that is set up. True if at least one
    took it (or none is set up: then the log line is the message)."""

    def __init__(self, settings: Settings) -> None:
        self.settings = settings
        self.sent: list[tuple[str, str]] = []  # (subject, body), for the tests and `once`

    def channels(self) -> list[str]:
        found = []
        if self.settings.discord_webhook_url:
            found.append("discord")
        if self.settings.alert_email and mail.available():
            found.append("email")
        return found

    def _discord(self, subject: str, body: str) -> bool:
        """Posts in the owner's Discord channel through its webhook."""
        payload = {
            "content": discord_content(subject, body),
            "allowed_mentions": {"parse": []},  # never pings anyone, whatever the text says
            "flags": SUPPRESS_EMBEDS,  # no link previews
        }
        request = urllib.request.Request(
            self.settings.discord_webhook_url,
            json.dumps(payload).encode(),
            # Discord's front door refuses Python's default User-Agent.
            {"Content-Type": "application/json", "User-Agent": USER_AGENT},
            method="POST",
        )
        try:
            with urllib.request.urlopen(request, timeout=10) as reply:
                return 200 <= reply.status < 300
        except urllib.error.HTTPError as error:
            # 429 (too many messages) or a deleted webhook (404): tried again next round.
            log.warning("discord refused the message", extra={logs.DATA: {"status": error.code}})
            return False
        except (OSError, ValueError) as error:
            log.warning("discord not reached: %s", type(error).__name__)
            return False

    def _email(self, subject: str, body: str) -> bool:
        return mail.send(emails.alert(self.settings.alert_email, subject, body))

    def send(self, subject: str, body: str) -> bool:
        self.sent.append((subject, body))
        channels = self.channels()
        if not channels:
            log.warning("alert (no channel set up): %s", subject)
            return True
        results = {}
        if "discord" in channels:
            results["discord"] = self._discord(subject, body)
        if "email" in channels:
            results["email"] = self._email(subject, body)
        log.info("alert sent", extra={logs.DATA: {"subject": subject, **results}})
        return any(results.values())


# ---------------------------------------------------------------- the checks


def _probe(url: str) -> str | None:
    """None if ``url`` answers (any status below 500), else what went wrong."""
    try:
        with urllib.request.urlopen(urllib.request.Request(url, method="GET"), timeout=5) as reply:
            return None if reply.status < 500 else f"HTTP {reply.status}"
    except urllib.error.HTTPError as error:
        return None if error.code < 500 else f"HTTP {error.code}"
    except (OSError, ValueError) as error:
        return type(error).__name__


@dataclass
class Watchdog:
    settings: Settings = field(default_factory=get_settings)
    engine: Engine | None = None
    notifier: Notifier | None = None
    clock: Callable[[], float] = time.time
    probe: Callable[[str], str | None] = _probe

    def __post_init__(self) -> None:
        if self.engine is None:
            self.engine = watchdog_engine()
        if self.notifier is None:
            self.notifier = Notifier(self.settings)
        self.failures: dict[str, int] = {"api": 0, "web": 0, "database": 0}
        self.last_error: dict[str, str] = {}
        self.state: dict[str, dict[str, Any]] = {}
        self.unsaved: set[str] = set()
        self.saved_at: int | None = None  # when the last check's time was last saved
        self.start_recorded = False

    def now(self) -> int:
        return int(self.clock() * 1000)

    # ------------------------------------------------ the database

    def _connect(self) -> Connection | None:
        assert self.engine is not None
        try:
            conn = self.engine.connect()
            conn.execute(text("SELECT 1"))
            return conn
        except Exception as error:
            self.last_error["database"] = type(error).__name__
            return None

    def _load(self, conn: Connection) -> None:
        for row in conn.execute(text("SELECT key, opened_at, notified_at, resolved_at, summary FROM alerts")):
            if row.key not in self.unsaved:
                self.state[row.key] = {
                    "opened_at": row.opened_at,
                    "notified_at": row.notified_at,
                    "resolved_at": row.resolved_at,
                    "summary": row.summary,
                }

    def _save(self, conn: Connection, now: int) -> None:
        due = self.saved_at is None or not 0 <= now - self.saved_at < SAVE_EVERY_MS
        if not self.unsaved and not due:
            return  # nothing changed: no write, so no WAL file for the backups
        for key in sorted(self.unsaved):
            conn.execute(
                text(
                    "INSERT INTO alerts (key, opened_at, notified_at, resolved_at, summary)"
                    " VALUES (:key, :opened_at, :notified_at, :resolved_at, :summary)"
                    " ON CONFLICT (key) DO UPDATE SET opened_at = EXCLUDED.opened_at,"
                    " notified_at = EXCLUDED.notified_at, resolved_at = EXCLUDED.resolved_at,"
                    " summary = EXCLUDED.summary"
                ),
                {"key": key, **self.state[key]},
            )
        conn.execute(
            text(
                "INSERT INTO watchdog (id, last_check_at) VALUES (1, :now)"
                " ON CONFLICT (id) DO UPDATE SET last_check_at = EXCLUDED.last_check_at"
            ),
            {"now": now},
        )
        conn.commit()
        self.saved_at = now
        self.unsaved.clear()

    def _record_starts(self, conn: Connection, now: int, backup: dict[str, Any] | None) -> None:
        """This watchdog's own start (once), PostgreSQL's and the backup
        container's, each start time once."""
        if not self.start_recorded:
            conn.execute(
                text("INSERT INTO process_starts (part, at, instance) VALUES ('watchdog', :at, :instance)"),
                {"at": now, "instance": f"{os.getpid()}:{now}"},
            )
            self.start_recorded = True
        seen = {"postgres": conn.scalar(text("SELECT (extract(epoch FROM pg_postmaster_start_time()) * 1000)::bigint"))}
        if backup and backup.get("found") and backup.get("started_at"):
            seen["backup"] = backup["started_at"]
        for part, at in seen.items():
            if at is not None:
                conn.execute(
                    text(
                        "INSERT INTO process_starts (part, at, instance)"
                        " SELECT CAST(:part AS varchar), CAST(:at AS bigint), CAST(:at AS varchar)"
                        " WHERE NOT EXISTS (SELECT 1 FROM process_starts"
                        " WHERE part = CAST(:part AS varchar) AND at = CAST(:at AS bigint))"
                    ),
                    {"part": part, "at": int(at)},
                )
        conn.commit()

    # ------------------------------------------------ each problem

    def is_open(self, key: str) -> bool:
        found = self.state.get(key)
        return found is not None and found["resolved_at"] is None

    def _check_database(self, conn: Connection | None) -> Finding:
        if conn is not None:
            self.failures["database"] = 0
            return Finding("database", False, "The database answers again")
        self.failures["database"] += 1
        if self.failures["database"] >= PROBE_FAILURES:
            return Finding(
                "database",
                True,
                "The database isn't answering",
                f"The watchdog hasn't reached the database for {self.failures['database']} minutes in a row"
                f" ({self.last_error.get('database', 'no answer')}).",
            )
        return Finding("database", None)

    def _check_probe(self, key: str, url: str, name: str) -> Finding:
        if not url:
            return Finding(key, None)
        problem = self.probe(url)
        if problem is None:
            self.failures[key] = 0
            return Finding(key, False, f"{name} answers again")
        self.failures[key] += 1
        self.last_error[key] = problem
        if self.failures[key] >= PROBE_FAILURES:
            return Finding(
                key,
                True,
                f"{name} isn't answering",
                f"{name} hasn't answered for {self.failures[key]} minutes in a row (last: {problem}).",
            )
        return Finding(key, None)

    def _check_counts(self, conn: Connection, now: int) -> list[Finding]:
        settings = self.settings
        counted = health.counts(conn, now)  # type: ignore[arg-type]
        requests, errors, busy = counted["requests"], counted["server_errors"], counted["busy"]
        percent = 100 * errors / requests if requests else (100.0 if errors else 0.0)
        if self.is_open("errors"):
            errors_problem = errors >= settings.alert_errors / 2 and percent >= settings.alert_error_percent / 2
        else:
            errors_problem = errors >= settings.alert_errors and percent >= settings.alert_error_percent
        failed = counted["sign_ins_failed"] + counted["sign_ins_limited"]
        limit = settings.alert_failed_sign_ins
        sign_ins_problem = failed >= (limit / 2 if self.is_open("sign_ins") else limit)
        return [
            Finding(
                "errors",
                errors_problem,
                "Server errors jumped",
                f"{errors} server errors in the last 10 minutes, {percent:.1f}% of {requests} requests"
                f" ({busy} of them \"busy\": the server was too loaded to answer, the rest failed).",
            ),
            Finding(
                "sign_ins",
                sign_ins_problem,
                "Failed sign-ins spiked",
                f"{failed} failed sign-ins in the last 10 minutes, all accounts together "
                f"({counted['sign_ins_limited']} of them slowed down by the limits).",
            ),
        ]

    def _check_emails(self, conn: Connection, now: int) -> list[Finding]:
        """Today's sign-up emails (since 00:00 UTC) and emails dropped in the
        last hour, as the API counted them (app/email_guard.py)."""
        minute = now // MINUTE_MS
        today = minute - minute % (24 * 60)
        total = text("SELECT coalesce(sum(n), 0)::int FROM monitor_counts WHERE name = :name AND minute >= :since")
        signup = int(conn.execute(total, {"name": "emails_signup", "since": today}).scalar_one())
        failed = int(conn.execute(total, {"name": "emails_failed", "since": minute - 59}).scalar_one())
        limit = self.settings.signup_emails_per_day
        low_line = math.ceil(limit * EMAILS_LOW_SHARE)
        reset = "New people can't sign up until 00:00 UTC (5 AM in Pakistan), when the day's emails start again."
        return [
            Finding(
                "signup_emails_low",
                signup >= low_line,
                "Sign-up emails 80% used",
                f"{signup} of today's {limit} sign-up emails are used. When they run out, new people can't "
                "sign up until 00:00 UTC (5 AM in Pakistan).",
            ),
            Finding(
                "signup_emails_out",
                signup >= limit,
                "Sign-up emails used up",
                f"All {limit} of today's sign-up emails are used ({signup} sent). {reset}",
            ),
            Finding(
                "emails_failing",
                failed > 0,
                "Emails failing to send",
                f"{failed} email{'' if failed == 1 else 's'} couldn't be sent in the last hour, even after "
                "trying again. People asked for them and didn't get them.",
            ),
        ]

    def _check_disk(self) -> Finding:
        space = health.disk(self.settings.status_dir)
        if space is None:
            return Finding("disk", None)
        line = self.settings.alert_disk_percent - (2 if self.is_open("disk") else 0)
        return Finding(
            "disk",
            space["used_percent"] > line,
            f"Disk {space['used_percent']:g}% full",
            f"The server's disk is {space['used_percent']:g}% full ({space['free_gb']:g} GB free of "
            f"{space['total_gb']:g} GB). The database stops when it is full.",
        )

    def _check_backup(self, backup: dict[str, Any] | None, now: int) -> Finding:
        if backup is None:
            return Finding("backup", None)
        if not backup["found"]:
            return Finding("backup", True, "No backup status", "The backup container hasn't written its status file.")
        hours = self.settings.alert_backup_hours
        reasons = []
        for label, age in (("newest backup", backup["last_good_hours"]), ("newest base backup", backup["newest_base_hours"])):
            if age is None:
                reasons.append(f"there is no {label} yet")
            elif age > hours:
                reasons.append(f"the {label} is {age:g} hours old")
        if backup["status_minutes"] is not None and backup["status_minutes"] > 30:
            reasons.append(
                f"the backup container hasn't written its status for {backup['status_minutes']:g} minutes"
                " (it may have stopped)"
            )
        problems = "; ".join(backup["problems"])
        return Finding(
            "backup",
            bool(reasons),
            "Backups are behind",
            "; ".join(reasons).capitalize() + "." + (f" The backup container says: {problems}." if problems else ""),
        )

    def _check_restore(self, now: int) -> Finding:
        check = health.restore_check(self.settings.status_dir, now)
        if check is None or not check["found"]:
            return Finding("restore_check", None)
        if not check["ok"]:
            return Finding(
                "restore_check",
                True,
                "The monthly restore check failed",
                f"The restore check of {_utc(check['checked_at'])} failed: {check['message'] or 'see its file'}.",
            )
        days = check["days"]
        return Finding(
            "restore_check",
            days is not None and days > 33,
            "The monthly restore check is overdue",
            f"The last restore check was {days:g} days ago (it runs every 30 days)." if days is not None else "",
        )

    def _check_housekeeping(self, conn: Connection, now: int) -> Finding:
        job = health.housekeeping(conn, now)  # type: ignore[arg-type]
        if job["hours"] is None:
            return Finding("housekeeping", None)
        return Finding(
            "housekeeping",
            job["hours"] > self.settings.alert_housekeeping_hours,
            "The clean-up job isn't running",
            f"The hourly clean-up job last finished a run {job['hours']:g} hours ago. Until it runs, deleted "
            "things stay longer than the privacy facts promise.",
        )

    def _check_restarts(self, conn: Connection, now: int) -> Finding:
        minutes = self.settings.alert_restart_minutes
        # Starts, not processes: the API's processes of one start share an
        # instance (app/monitor.py).
        starts = dict(
            conn.execute(
                text(
                    "SELECT part, count(DISTINCT instance) FROM process_starts WHERE at > :since GROUP BY part"
                ),
                {"since": now - minutes * MINUTE_MS},
            ).all()
        )
        limit = self.settings.alert_restarts
        busy = {part: n for part, n in starts.items() if n >= limit}
        if not busy and self.is_open("restarts"):
            # Stays open while any part started more than once lately.
            busy = {part: n for part, n in starts.items() if n >= 2}
        listed = ", ".join(f"{part} {n} times" for part, n in sorted(busy.items()))
        return Finding(
            "restarts",
            bool(busy),
            "A part keeps restarting",
            f"Started in the last {minutes} minutes: {listed}." if busy else "",
        )

    def findings(self, conn: Connection | None, now: int) -> list[Finding]:
        settings = self.settings
        backup = health.backups(settings.status_dir, now)
        found = [
            self._check_database(conn),
            self._check_probe("api", settings.watchdog_api_url, "The API"),
            self._check_probe("web", settings.watchdog_web_url, "The web app"),
            self._check_disk(),
            self._check_backup(backup, now),
            self._check_restore(now),
        ]
        if conn is not None:
            self._record_starts(conn, now, backup)
            found += self._check_counts(conn, now)
            found += self._check_emails(conn, now)
            found.append(self._check_housekeeping(conn, now))
            found.append(self._check_restarts(conn, now))
            conn.commit()
        else:
            found += [
                Finding(key, None)
                for key in (
                    "errors",
                    "sign_ins",
                    "signup_emails_low",
                    "signup_emails_out",
                    "emails_failing",
                    "housekeeping",
                    "restarts",
                )
            ]
        return found

    # ------------------------------------------------ alerts

    def _label(self) -> str:
        return urlsplit(self.settings.public_url).netloc or "Habits"

    def _apply(self, finding: Finding, now: int) -> None:
        assert self.notifier is not None
        key = finding.key
        current = self.state.get(key)
        if finding.problem is True:
            if not self.is_open(key):
                current = {"opened_at": now, "notified_at": None, "resolved_at": None, "summary": finding.title}
                self.state[key] = current
                self.unsaved.add(key)
                log.warning("problem: %s", finding.title, extra={logs.DATA: {"key": key}})
            assert current is not None
            if current["notified_at"] is None:
                subject = f"Habits problem: {finding.title}"
                body = (
                    f"{finding.text}\n\nWhat to check: {HINTS.get(key, 'deploy/README.md, Monitoring')}\n\n"
                    f"Since {_utc(current['opened_at'])}, on {self._label()}. You'll get one more message "
                    "when it's fixed."
                )
                if self.notifier.send(subject, body):
                    current["notified_at"] = now
                    self.unsaved.add(key)
        elif finding.problem is False and self.is_open(key):
            assert current is not None
            current["resolved_at"] = now
            self.unsaved.add(key)
            log.info("fixed: %s", current["summary"], extra={logs.DATA: {"key": key}})
            if current["notified_at"] is not None:
                self.notifier.send(
                    f"Habits fixed: {current['summary']}",
                    f"Fixed at {_utc(now)}, after {_duration(now - current['opened_at'])}, on {self._label()}.",
                )

    def check(self) -> list[Finding]:
        """One round: look at everything, open and close problems, tell the owner."""
        now = self.now()
        conn = self._connect()
        try:
            if conn is not None:
                self._load(conn)
            found = self.findings(conn, now)
            for finding in found:
                self._apply(finding, now)
            if conn is not None:
                self._save(conn, now)
            return found
        finally:
            if conn is not None:
                conn.close()

    def open_problems(self) -> list[str]:
        return sorted(key for key in self.state if self.is_open(key))


# ---------------------------------------------------------------- the command line


def _run(dog: Watchdog, stop: threading.Event | None = None) -> None:
    every = dog.settings.watchdog_every_seconds
    stopped = stop if stop is not None else threading.Event()
    if stop is None:
        # Exit immediately on SIGTERM/SIGINT (container stop during deploys)
        # rather than hanging for Docker's 10-second SIGKILL grace period.
        def _handle_signal(_signum: int, _frame: Any) -> None:
            stopped.set()

        for sig in (signal.SIGTERM, signal.SIGINT):
            try:
                signal.signal(sig, _handle_signal)
            except (OSError, ValueError):
                pass
    log.info(
        "watchdog started",
        extra={logs.DATA: {"every_seconds": every, "channels": ",".join(dog.notifier.channels()) or "none"}},  # type: ignore[union-attr]
    )
    while not stopped.is_set():
        started = time.monotonic()
        try:
            dog.check()
        except Exception as error:  # the next round tries again
            log.error("watchdog round failed: %s", type(error).__name__, exc_info=True)
            errortracking.capture(error)
        stopped.wait(max(1.0, every - (time.monotonic() - started)))
    log.info("watchdog stopped")


def main(argv: list[str]) -> int:
    logs.setup()
    errortracking.init("watchdog")
    command = argv[1] if len(argv) > 1 else "run"
    dog = Watchdog()
    if command == "run":
        _run(dog)
        return 0
    if command == "once":
        for finding in dog.check():
            state = {True: "PROBLEM", False: "ok", None: "-"}[finding.problem]
            print(f"{finding.key:14} {state:8} {finding.text if finding.problem else ''}".rstrip())
        print(f"open: {', '.join(dog.open_problems()) or 'none'}")
        return 0
    if command == "test":
        notifier = dog.notifier
        assert notifier is not None
        channels = notifier.channels()
        if not channels:
            print("No channel is set up: set HABITS_DISCORD_WEBHOOK_URL and/or HABITS_ALERT_EMAIL in .env (deploy/README.md).")
            return 1
        ok = notifier.send(
            "Habits test alert",
            f"This is a test from the watchdog on {dog._label()}, at {_utc(dog.now())}. "
            "If you can read it, alerts reach you here.",
        )
        print(f"Sent through: {', '.join(channels)}. {'At least one took it.' if ok else 'None took it: see the log.'}")
        return 0 if ok else 1
    print(__doc__.split("\n\n")[-2])
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv))
