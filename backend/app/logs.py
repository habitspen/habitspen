"""Logs: one JSON object per line in production, and never anything secret.

Every line carries the request id of the request it belongs to (nginx makes
one per request and sends it as X-Request-ID; app/observe.py takes it, or
makes one, and keeps it in ``request_id`` for everything that request does,
background emails included). The same id is in every reply's X-Request-ID
header and in the body of every error reply, so a user's "reference" leads to
the right lines, and nginx's access log, which also records it, to the
visitor.

What must never reach a log line: passwords, session tokens, cookies, emailed
links, email addresses and the text people write (notes, names). The code
never logs request bodies, and logs only kinds of errors where an error's
message could quote data. ``scrub`` is the last line of defence: whatever a
line holds, address-like and token-like text is replaced before it is
written, and PostgreSQL's row details ("Failing row contains (...)") are cut
out of error messages. tests/test_logs.py runs real flows with planted
secrets and fails if any of them shows up in the output, or in what would be
sent to Sentry (app/errortracking.py, which uses ``scrub`` too).

Two formats (HABITS_LOG_FORMAT): "json" in production (backend/Dockerfile),
"text" for development, both scrubbed.
"""

import contextvars
import json
import logging
import re
import sys
import traceback
from datetime import UTC, datetime
from typing import Any

from .config import get_settings

# The current request's id (app/observe.py sets it for each request).
request_id: contextvars.ContextVar[str | None] = contextvars.ContextVar("request_id", default=None)

# ---------------------------------------------------------------- scrubbing

_SCRUB = [
    # PostgreSQL repeats a refused row, or a key's value, in its error details.
    (re.compile(r"Failing row contains \(.*?\)(?=\.?\s|\.?$|\.?\")", re.S), "Failing row contains (…)"),
    (re.compile(r"Key \(([^)]*)\)=\(.*?\)", re.S), r"Key (\1)=(…)"),
    # SQLAlchemy can repeat a statement's parameters (the engines hide them,
    # app/db.py, but nothing else may either).
    (re.compile(r"\[parameters: .*?\](?=\s*(\(|$|\n))", re.S), "[parameters: hidden]"),
    # Bearer tokens and cookies, whatever their form.
    (re.compile(r"(?i)\b(bearer)\s+[^\s,;\"']+"), r"\1 [secret]"),
    (re.compile(r"(?i)\b(habits_session|habits_device|cookie|set-cookie)(\"?\s*[:=]\s*\"?)[^\s,;\"]+"), r"\1\2[secret]"),
    # Habits Pen prefixed MCP/OAuth secrets (hp_pat_*, hp_mcp_*, hp_mrf_*, hp_oc_*).
    (re.compile(r"hp_(?:pat|mcp|mrf|oc)_[A-Za-z0-9_-]+"), "[secret]"),
    # Private keys, signed JWTs, bearer/token path segments, and long base64 blobs.
    (re.compile(r"-----BEGIN [A-Z ]*PRIVATE KEY-----.*?-----END [A-Z ]*PRIVATE KEY-----", re.S), "[secret]"),
    (re.compile(r"eyJ[A-Za-z0-9_-]*\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]*"), "[secret]"),
    (re.compile(r"\b[a-z]{16,}\.AO-J1O[A-Za-z0-9_-]+"), "[secret]"),
    (re.compile(r"(/tokens/)[^/\s:?\"'#]+"), r"\1[secret]"),
    (re.compile(r"[A-Za-z0-9+/]{80,}={0,2}"), "[secret]"),
    # Passwords and secrets written as key=value or "key": "value".
    (
        re.compile(
            r"(?i)\b(password|new_password|current_password|token|secret|api_key|dsn"
            r"|access_token|refresh_token|code_verifier|purchase_?token|private_key"
            r"|assertion)(\"?\s*[:=]\s*\"?)[^\s,;\"}&]+"
        ),
        r"\1\2[secret]",
    ),
    # A link with its secret after "#", or any long random-looking word
    # (session tokens and link secrets are 43 such characters).
    (re.compile(r"#[A-Za-z0-9_-]{20,}"), "#[secret]"),
    (re.compile(r"(?<![A-Za-z0-9_-])[A-Za-z0-9_-]{40,}(?![A-Za-z0-9_-])"), "[secret]"),
    # Email addresses.
    (re.compile(r"[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}"), "[email]"),
]


def scrub(text: str) -> str:
    """The text with anything secret-looking replaced."""
    for pattern, replacement in _SCRUB:
        text = pattern.sub(replacement, text)
    return text


def scrub_value(value: Any) -> Any:
    """``scrub`` applied to every string inside a JSON-like value."""
    if isinstance(value, str):
        return scrub(value)
    if isinstance(value, dict):
        return {key: scrub_value(item) for key, item in value.items()}
    if isinstance(value, list | tuple):
        return [scrub_value(item) for item in value]
    return value


# ---------------------------------------------------------------- formatting

# Fields a log call may add with extra={"data": {...}} (numbers, statuses,
# paths: never anything a person typed).
DATA = "data"


def _exception(record: logging.LogRecord) -> str | None:
    if not record.exc_info:
        return None
    return "".join(traceback.format_exception(*record.exc_info)).rstrip()


class JsonFormatter(logging.Formatter):
    """One JSON object per line: time, level, logger, message, request_id,
    any extra data, and the error with its stack when there is one."""

    def format(self, record: logging.LogRecord) -> str:
        line: dict[str, Any] = {
            "time": datetime.fromtimestamp(record.created, UTC).isoformat(timespec="milliseconds"),
            "level": record.levelname.lower(),
            "logger": record.name,
            "message": record.getMessage(),
        }
        rid = getattr(record, "request_id", None) or request_id.get()
        if rid:
            line["request_id"] = rid
        data = getattr(record, DATA, None)
        if isinstance(data, dict):
            line.update({key: value for key, value in data.items() if key not in line})
        if (error := _exception(record)) is not None:
            line["error"] = error
        return scrub(json.dumps(scrub_value(line), ensure_ascii=False, default=str))


class TextFormatter(logging.Formatter):
    """Readable lines for development, scrubbed like the JSON ones."""

    def format(self, record: logging.LogRecord) -> str:
        stamp = datetime.fromtimestamp(record.created).strftime("%H:%M:%S")
        rid = getattr(record, "request_id", None) or request_id.get()
        text = f"{stamp} {record.levelname:<7} {record.name}: {record.getMessage()}"
        data = getattr(record, DATA, None)
        if isinstance(data, dict) and data:
            text += " " + " ".join(f"{key}={value}" for key, value in data.items())
        if rid:
            text += f" [{rid}]"
        if (error := _exception(record)) is not None:
            text += "\n" + error
        return scrub(text)


def formatter() -> logging.Formatter:
    return JsonFormatter() if get_settings().log_format == "json" else TextFormatter()


# Loggers whose lines go through the same handler: the app's own, uvicorn's,
# and anything else that logs (SQLAlchemy, the Sentry SDK) through the root.
_LOGGERS = ("habits", "uvicorn", "uvicorn.error", "uvicorn.access", "watchdog")


def setup() -> None:
    """One handler, on the root logger, writing scrubbed lines to stderr.
    Safe to call more than once (each API process imports the app)."""
    root = logging.getLogger()
    handler = next((h for h in root.handlers if getattr(h, "_habits", False)), None)
    if handler is None:
        handler = logging.StreamHandler(sys.stderr)
        handler._habits = True  # type: ignore[attr-defined]
        for old in list(root.handlers):
            root.removeHandler(old)
        root.addHandler(handler)
    handler.setFormatter(formatter())
    root.setLevel(logging.WARNING)
    for name in _LOGGERS:
        logger = logging.getLogger(name)
        logger.handlers.clear()
        logger.propagate = True
    logging.getLogger("habits").setLevel(logging.INFO)
    logging.getLogger("watchdog").setLevel(logging.INFO)
    logging.getLogger("uvicorn").setLevel(logging.INFO)
    logging.getLogger("uvicorn.error").setLevel(logging.INFO)
    # Requests are logged once, by app/observe.py, with their request id
    # and without the visitor's address (nginx's log has it, with the same id).
    logging.getLogger("uvicorn.access").disabled = True
