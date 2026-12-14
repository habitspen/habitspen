"""Every request: its id, one log line, the counts for the watchdog, and a
proper reply when something breaks.

- **The request id** comes from nginx (X-Request-ID, its $request_id: 32 hex
  characters) or, for a request that didn't pass through nginx, is made here.
  It goes into every log line of the request (app/logs.py), the reply's
  X-Request-ID header, the body of every error reply (main.py's handlers add
  ``request_id``), and the error report sent to Sentry.
- **One log line per request**: method, path (never the query string), status
  and duration. Never the body, the address or any header. The health checks
  are left out: Docker and the watchdog ask every minute.
- **Counts** for the watchdog (app/monitor.py): requests, server errors, and
  "busy" replies, per minute.
- **A crash** (an exception no handler turned into a reply) is logged with its
  stack, reported to Sentry, and answered with a 500 whose sentence names the
  request id, so a person who reports it gives the owner something to look
  up. Both apps show ``detail`` as it is.
- **Never cached**: every reply says ``Cache-Control: no-store`` (unless a
  route set its own), so no browser, shared computer or proxy keeps a copy of
  an account's data (prompt 10's attack pass).

A plain ASGI middleware, not Starlette's BaseHTTPMiddleware, so streamed
replies (the exports) pass through untouched.
"""

import json
import logging
import re
import time
import uuid

from . import errortracking, monitor
from .logs import DATA, request_id

log = logging.getLogger("habits")

HEADER = b"x-request-id"
NO_STORE = (b"cache-control", b"no-store")
# What nginx sends: 32 hex characters. Anything else that looks harmless is
# taken too (a caller of its own); anything else is replaced.
_VALID = re.compile(r"[A-Za-z0-9-]{8,64}")
QUIET_PATHS = ("/api/health", "/api/health/details")


def crash_reply(rid: str) -> bytes:
    return json.dumps(
        {"detail": f"Something went wrong on the server. Reference: {rid[:8]}.", "request_id": rid}
    ).encode()


class RequestObserver:
    """ASGI middleware around every request: gives it an id (nginx's, or a new
    one), sets `Cache-Control: no-store` unless the reply chose its own, logs
    one line and counts it, and turns an unhandled exception into a logged,
    reported 500 that names the id. Plain ASGI (not BaseHTTPMiddleware), so
    streamed exports pass straight through."""

    def __init__(self, app) -> None:
        self.app = app

    async def __call__(self, scope, receive, send) -> None:
        if scope["type"] != "http":
            await self.app(scope, receive, send)
            return
        incoming = next((value for name, value in scope.get("headers", []) if name == HEADER), b"").decode(
            "latin-1"
        )
        rid = incoming if _VALID.fullmatch(incoming) else uuid.uuid4().hex
        scope.setdefault("state", {})["request_id"] = rid
        # Stays set for the rest of this request's task (uvicorn runs each
        # request in a task of its own, so it can't reach another request).
        request_id.set(rid)
        errortracking.tag_request(rid)

        started = time.perf_counter()
        status = 500
        replied = False

        async def send_with_id(message) -> None:
            nonlocal status, replied
            if message["type"] == "http.response.start":
                status = message["status"]
                replied = True
                headers = [*message.get("headers", []), (HEADER, rid.encode())]
                if not any(name.lower() == NO_STORE[0] for name, _ in headers):
                    headers.append(NO_STORE)
                message["headers"] = headers
            await send(message)

        try:
            await self.app(scope, receive, send_with_id)
        except Exception as error:
            status = 500
            log.error("unhandled error: %s", type(error).__name__, exc_info=True)
            errortracking.capture(error)
            if not replied:
                body = crash_reply(rid)
                await send(
                    {
                        "type": "http.response.start",
                        "status": 500,
                        "headers": [
                            (b"content-type", b"application/json"),
                            (b"content-length", str(len(body)).encode()),
                            (HEADER, rid.encode()),
                            NO_STORE,
                        ],
                    }
                )
                await send({"type": "http.response.body", "body": body})
        finally:
            path = scope.get("path", "")
            if path not in QUIET_PATHS:
                monitor.count_request(status)
                # A crash already has its own error line (above); the request
                # line stays a warning, so Sentry gets one report per crash.
                level = logging.WARNING if status >= 500 else logging.INFO
                log.log(
                    level,
                    "request",
                    extra={
                        DATA: {
                            "method": scope.get("method", ""),
                            "path": path,
                            "status": status,
                            "ms": round((time.perf_counter() - started) * 1000, 1),
                        }
                    },
                )
