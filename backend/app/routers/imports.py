"""Bulk data import route.

An import may be the server's biggest request: a file of up to 16 MB, read into
memory, and half a minute of work for an account at its limits. So that it
doesn't slow down anyone else:

- **One at a time on the whole server**, whichever process it reached, and
  only a few more may wait for their turn; the others are told the server is
  busy (503). The turn is a lock in the database that ends with the import's
  transaction, so it can't be left behind by a process that stops.
- **Apart from the statistics.** Statistics and exports have turns of their own
  (routers/stats.py), so other people's go on while an import runs. It does slow
  down those in its own process, where more of them may wait meanwhile.
- **Unread while it waits.** The file is taken apart only once it is its turn
  (that takes up to ten times its size in memory), so what waits is small.
"""

import json
import threading
import time
from email.message import Message
from typing import Annotated, Any

from fastapi import APIRouter, Depends, HTTPException, Request, status
from fastapi.exceptions import RequestValidationError
from pydantic import ValidationError
from sqlalchemy import func, select
from sqlalchemy.orm import Session
from starlette.requests import ClientDisconnect

from .. import limits
from ..activity import client_ip
from ..config import get_settings
from ..deps import DbDep, WriteAuthDep
from ..errors import Rejected
from ..security import Busy
from ..services.importer import ImportOut, ImportPayload, run_import
from .stats import beside_an_import

router = APIRouter(tags=["import"])

# ---------------------------------------------------------------- one at a time

# The database lock an import holds until its transaction ends.
LOCK = 72_026_117_008
# Imports waiting for their turn in this process; more get 503 at once.
WAITING_AT_MOST = 2
# nginx waits a minute for a reply, the import itself included.
TURN_WAIT_SECONDS = 20
LOOK_EVERY_SECONDS = 0.25
_waiting = 0
_waiting_lock = threading.Lock()


def _take_turn(db: Session) -> None:
    """Make ``db``'s transaction the server's one import (or Busy: 503). While
    it waits it holds no database connection."""
    global _waiting
    with _waiting_lock:
        if _waiting >= WAITING_AT_MOST:
            raise Busy()
        _waiting += 1
    try:
        give_up = time.monotonic() + TURN_WAIT_SECONDS
        while not db.scalar(select(func.pg_try_advisory_xact_lock(LOCK))):
            db.commit()
            if time.monotonic() >= give_up:
                raise Busy()
            time.sleep(LOOK_EVERY_SECONDS)
    finally:
        with _waiting_lock:
            _waiting -= 1


# ---------------------------------------------------------------- the file

_UNREADABLE = "There was an error parsing the body"


async def _unread_body(request: Request) -> bytearray:
    """The request's body as it arrived. (Declared as the route's parameter,
    FastAPI would take it apart before the route could wait for its turn.)"""
    body = bytearray()
    try:
        async for chunk in request.stream():
            body += chunk
    except ClientDisconnect:
        raise HTTPException(status.HTTP_400_BAD_REQUEST, _UNREADABLE) from None
    return body


def _is_json(request: Request) -> bool:
    message = Message()
    message["content-type"] = request.headers.get("content-type", "")
    subtype = message.get_content_subtype()
    return message.get_content_maintype() == "application" and (subtype == "json" or subtype.endswith("+json"))


def _read(request: Request, body: bytearray) -> ImportPayload:
    """The file, refused in FastAPI's words for a body (422) when it isn't one.
    Empties ``body``, which isn't needed any more."""
    if not body:
        raise RequestValidationError([{"type": "missing", "loc": ("body",), "msg": "Field required", "input": None}])
    try:
        content: Any = json.loads(body) if _is_json(request) else bytes(body)
    except json.JSONDecodeError as error:
        raise RequestValidationError(
            [{"type": "json_invalid", "loc": ("body", error.pos), "msg": "JSON decode error", "input": {},
              "ctx": {"error": error.msg}}]
        ) from None
    except Exception:  # not text, or nested too deeply
        raise HTTPException(status.HTTP_400_BAD_REQUEST, _UNREADABLE) from None
    body.clear()
    try:
        return ImportPayload.model_validate(content, from_attributes=True)
    except ValidationError as error:
        raise RequestValidationError(
            [{**one, "loc": ("body", *one["loc"])} for one in error.errors(include_url=False)]
        ) from None


# What the API description says of the body, now that no parameter does.
_BODY = {
    "requestBody": {"required": True, "content": {"application/json": {"schema": ImportPayload.model_json_schema()}}},
    "responses": {
        "422": {
            "description": "Validation Error",
            "content": {"application/json": {"schema": {"$ref": "#/components/schemas/HTTPValidationError"}}},
        }
    },
}


@router.post("/import", response_model=ImportOut, openapi_extra=_BODY)
def import_data(
    body: Annotated[bytearray, Depends(_unread_body)],
    auth: WriteAuthDep,
    request: Request,
    db: DbDep,
) -> ImportOut:
    max_bytes = get_settings().max_import_bytes
    content_length = request.headers.get("content-length")
    if content_length is not None:
        try:
            if int(content_length) > max_bytes:
                raise HTTPException(status.HTTP_413_CONTENT_TOO_LARGE, "That request is too large.")
        except ValueError:
            pass
    limits.count_request(
        db,
        limits.IMPORTS_PER_MINUTE,
        str(auth.user.id),
        sentence="Too many imports. Try again in {wait}.",
    )
    db.commit()  # nothing held while waiting for the turn
    _take_turn(db)
    with beside_an_import():
        payload = _read(request, body)
        try:
            result = run_import(
                db,
                auth.user.id,
                payload,
                device=auth.session.device_name,
                platform=auth.session.platform,
                ip=client_ip(request),
            )
        except Rejected as error:
            raise HTTPException(status.HTTP_422_UNPROCESSABLE_CONTENT, error.message) from None
    # Ends the turn, so the next import can't begin while this one still counts as running.
    db.commit()
    return result
