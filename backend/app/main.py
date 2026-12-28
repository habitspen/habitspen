import json
import logging
import math
import sys
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

from fastapi import APIRouter, FastAPI, Request
from fastapi.encoders import jsonable_encoder
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from psycopg import errors as pg_errors
from sqlalchemy.exc import OperationalError
from sqlalchemy.exc import TimeoutError as PoolTimeout
from starlette.exceptions import HTTPException as StarletteHTTPException

from . import errortracking, health, housekeeping, import_jobs, logs, monitor
from .config import get_settings
from .errors import Refused
from .mcp.server import router as mcp_router
from .observe import RequestObserver
from .routers import account, auth, groups, habits, imports, journal, mcp_settings, oauth, stats, sync
from .security import Busy
from .versions import AppOutdated, outdated_reply

# JSON lines with the request id, scrubbed (app/logs.py); crashes to Sentry
# when it is set up (app/errortracking.py). Each API process does this.
logs.setup()
errortracking.init("api")

# Requests run in threads of one Python process, which runs Python code in one
# thread at a time. By default a busy request (heavy statistics) keeps it for
# 5 ms before another may run, and a quick request needs many turns, so it
# waited 0.6-0.7 s behind a 2.5 s statistics request. At 0.5 ms it waits about
# 0.03 s, and the heavy request is no slower (scripts/measure_blocking.py).
sys.setswitchinterval(0.0005)

# The server never changes the database layout. Migrations are a separate step
# that runs before a new version starts: the deploy's one-off "migrate"
# container in production, devdb.py locally and in tests (backend/AGENTS.md).

# The docs and the API description are served only when api_docs is on
# (development); production turns it off (app/config.py). app.openapi() still
# builds the description in-process, which is what tests/test_random_input.py uses.
_docs = get_settings().api_docs


@asynccontextmanager
async def _lifespan(_: FastAPI) -> AsyncIterator[None]:
    # The housekeeping job's thread (app/housekeeping.py): every process has
    # one, and they take turns through the database.
    housekeeping.start()
    # Works the imports off (app/import_jobs.py), one at a time on the whole server.
    import_jobs.start()
    # What this process counts for the watchdog, and that it started (app/monitor.py).
    monitor.record_start("api")
    monitor.start()
    yield
    import_jobs.stop()
    housekeeping.stop()
    monitor.stop()
    monitor.flush()


app = FastAPI(
    lifespan=_lifespan,
    title="Habit Tracker API",
    version="0.1.0",
    docs_url="/api/docs" if _docs else None,
    redoc_url=None,
    openapi_url="/api/openapi.json" if _docs else None,
)
# Every request gets its id, its log line and its counts (app/observe.py).
app.add_middleware(RequestObserver)


def request_id(request: Request | None) -> str | None:
    return getattr(getattr(request, "state", None), "request_id", None) or logs.request_id.get()


def _reply(request: Request, body: dict, status: int, headers=None, response=JSONResponse) -> JSONResponse:
    """An error reply: what it says, plus the request id (in the body as well
    as the X-Request-ID header), so a person reporting it can quote it."""
    return response({**body, "request_id": request_id(request)}, status_code=status, headers=headers)


@app.exception_handler(StarletteHTTPException)
def _http_error(request: Request, error: StarletteHTTPException) -> JSONResponse:
    return _reply(request, {"detail": error.detail}, error.status_code, getattr(error, "headers", None))


@app.exception_handler(AppOutdated)
def _outdated(request: Request, error: AppOutdated) -> JSONResponse:
    reply = outdated_reply(request, error)
    return _reply(request, json.loads(reply.body), reply.status_code)


@app.exception_handler(Refused)
def _refused_with_code(request: Request, error: Refused) -> JSONResponse:
    return _reply(request, {"detail": error.detail, "code": error.code, **error.extra}, error.status, error.headers)

# Heavy work that ran out of time (the statement time limit, app/db.py), no
# free database connection (the pool, or the API's own connection limit in the
# database, app/db_roles.py), or too many password checks waiting: "busy, try
# again shortly", never a bare 500. Both apps show the message.
BUSY = "The server is busy. Try again in a moment."
_TIMEOUTS = (pg_errors.QueryCanceled, pg_errors.IdleInTransactionSessionTimeout)
# A connection refused at login carries the reason only as its SQLSTATE.
TOO_MANY_CONNECTIONS = "53300"


def _busy(request: Request) -> JSONResponse:
    return _reply(request, {"detail": BUSY}, 503, {"Retry-After": "5"})


@app.exception_handler(OperationalError)
def _database_error(request: Request, error: OperationalError) -> JSONResponse:
    if isinstance(error.orig, _TIMEOUTS):
        # The kind of cancellation only: the message can quote the statement.
        logging.getLogger("habits").warning("database statement cancelled: %s", type(error.orig).__name__)
        return _busy(request)
    if getattr(error.orig, "sqlstate", None) == TOO_MANY_CONNECTIONS:
        logging.getLogger("habits").warning("database connection refused: the API's connection limit is reached")
        return _busy(request)
    raise error


@app.exception_handler(PoolTimeout)
@app.exception_handler(Busy)
def _no_capacity(request: Request, __: Exception) -> JSONResponse:
    return _busy(request)


# A refused request (422) is answered with what was sent, as FastAPI does. But
# Python's JSON reader accepts values that JSON can't carry back out: an unpaired
# surrogate, written as an escape such as \ud800 (it has no UTF-8 form), and NaN,
# Infinity or a number too big for a float. FastAPI's own reply then fails, and
# the caller gets a 500. This sends the same reply with such numbers as text and,
# only when needed, non-ASCII characters as JSON escapes; both apps read it as
# before. tests/test_validation.py sends each of them to every route.
_NOT_FINITE = {"nan": "NaN", "inf": "Infinity", "-inf": "-Infinity"}


def _writable(value: object) -> object:
    if isinstance(value, float) and not math.isfinite(value):
        return _NOT_FINITE[repr(value)]
    if isinstance(value, dict):
        return {key: _writable(item) for key, item in value.items()}
    if isinstance(value, list):
        return [_writable(item) for item in value]
    return value


class _WritableJSON(JSONResponse):
    def render(self, content: object) -> bytes:
        try:
            return super().render(content)
        except UnicodeEncodeError:
            return json.dumps(content, ensure_ascii=True, allow_nan=False, separators=(",", ":")).encode("ascii")


@app.exception_handler(RequestValidationError)
def _refused(request: Request, error: RequestValidationError) -> JSONResponse:
    return _reply(request, {"detail": _writable(jsonable_encoder(error.errors()))}, 422, response=_WritableJSON)


api = APIRouter(prefix="/api")
api.include_router(auth.router)
api.include_router(account.router)
api.include_router(habits.router)
api.include_router(groups.router)
api.include_router(imports.router)
api.include_router(journal.router)
api.include_router(mcp_settings.router)
api.include_router(oauth.router)
api.include_router(stats.router)
api.include_router(sync.router)
# The detailed check, for the server itself only (app/health.py).
api.include_router(health.router)


@api.get("/health", tags=["meta"])
def health() -> dict[str, str]:
    return {"status": "ok"}


app.include_router(oauth.well_known_router)
app.include_router(mcp_router)
app.include_router(api)
