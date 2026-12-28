"""Bulk data import: sending a file, and asking how it is going.

The work itself is done in the background (app/import_jobs.py).

- An app that names its import (``X-Import-Id``) gets "202" at once and asks
  for the state afterwards. The same id sent again is the same import.
- An app that doesn't (all before these requests existed) waits for the end
  and gets the counts or the refusal, as it always did. If that takes too long
  the import is cancelled and the answer is "busy" (503): nothing changed.

None of these requests takes the account's lock: while the rows of an import
are saved, it would keep them waiting (tests/test_concurrency.py).
"""

import json
import uuid
from email.message import Message
from typing import Annotated, Any, Literal

from fastapi import APIRouter, Depends, Header, HTTPException, Request, Response, status
from fastapi.exceptions import RequestValidationError
from pydantic import BaseModel
from starlette.requests import ClientDisconnect

from .. import import_jobs, limits
from ..activity import client_ip
from ..config import get_settings
from ..deps import AuthDep, DbDep
from ..housekeeping import DAY_MS, IMPORTS_KEPT_DAYS
from ..models import Import
from ..schemas import Uuid, is_uuid
from ..services.importer import ImportCounts, ImportOut, ImportPayload
from ..services.store import now_ms

router = APIRouter(tags=["import"])

# ``/imports/current`` knows an import this long: then it is removed.
SHOWN_MS = IMPORTS_KEPT_DAYS * DAY_MS

_UNREADABLE = "There was an error parsing the body"
_NOT_FOUND = "Import not found"


class ImportState(BaseModel):
    """Where an import stands (models.IMPORT_STATES)."""

    id: str
    state: Literal["waiting", "running", "saving", "done", "failed", "cancelled"]
    mode: Literal["merge", "replace"] | None
    size: int
    created_at: int
    started_at: int | None
    finished_at: int | None
    counts: ImportCounts | None
    message: str | None


def _state(job: Import) -> ImportState:
    return ImportState.model_validate(job, from_attributes=True)


async def _unread_body(request: Request) -> bytearray:
    """The request's body as it arrived: it is taken apart when it is its turn."""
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


def _refuse_what_is_no_file(request: Request, body: bytearray) -> None:
    """In FastAPI's words for a body (422), before anything is stored."""
    if not body:
        raise RequestValidationError([{"type": "missing", "loc": ("body",), "msg": "Field required", "input": None}])
    if not _is_json(request):
        # A page of another site could send this without asking first.
        raise RequestValidationError(
            [{"type": "model_attributes_type", "loc": ("body",),
              "msg": "Input should be a valid dictionary or object to extract fields from"}]
        )


def _refuse_a_large_one(request: Request, body: bytearray) -> None:
    max_bytes = get_settings().max_import_bytes
    size = len(body)
    try:
        size = max(size, int(request.headers.get("content-length", "0")))
    except ValueError:
        pass
    if size > max_bytes:
        raise HTTPException(status.HTTP_413_CONTENT_TOO_LARGE, "That request is too large.")


def _answer(job: Import) -> ImportOut:
    """What an app that waited is told."""
    if job.state == "done":
        return ImportOut.model_validate({"mode": job.mode, "imported": job.counts})
    code, detail = json.loads(job.answer or "[500, null]")
    if isinstance(detail, list):
        raise RequestValidationError(detail)
    if code == status.HTTP_503_SERVICE_UNAVAILABLE:
        raise import_jobs.Busy()
    raise HTTPException(code, detail if code < 500 else job.message)


# What the API description says of the body, now that no parameter does.
_BODY = {
    "requestBody": {"required": True, "content": {"application/json": {"schema": ImportPayload.model_json_schema()}}},
}


@router.post(
    "/import",
    response_model=ImportOut,
    openapi_extra=_BODY,
    responses={
        202: {"model": ImportState, "description": "Received; ask for its state"},
        409: {"description": "Another import of the account isn't finished"},
    },
)
def import_data(
    body: Annotated[bytearray, Depends(_unread_body)],
    auth: AuthDep,
    request: Request,
    db: DbDep,
    x_import_id: Annotated[Uuid | None, Header()] = None,
) -> Any:
    _refuse_a_large_one(request, body)
    user_id = auth.user.id
    if x_import_id is not None and (known := import_jobs.find(db, user_id, x_import_id)) is not None:
        return _accepted(known)  # sent again: whatever it holds, it is the same import
    limits.count_request(
        db,
        limits.IMPORTS_PER_MINUTE,
        str(user_id),
        sentence="Too many imports. Try again in {wait}.",
    )
    db.commit()
    _refuse_what_is_no_file(request, body)
    waits = x_import_id is None
    job = import_jobs.receive(
        db,
        user_id,
        x_import_id or str(uuid.uuid4()),
        body,
        device=auth.session.device_name,
        platform=auth.session.platform,
        ip=client_ip(request),
        give_up_at=now_ms() + int(import_jobs.ANSWER_WITHIN_S * 1000) if waits else None,
    )
    if not waits:
        return _accepted(job)
    body.clear()
    return _answer(import_jobs.wait_for(db, user_id, job.id))


def _accepted(job: Import) -> Response:
    return Response(_state(job).model_dump_json(), status.HTTP_202_ACCEPTED, media_type="application/json")


@router.get("/imports/current", response_model=ImportState | None)
def current_import(auth: AuthDep, db: DbDep) -> ImportState | None:
    """The account's newest import of the last days, from whichever device."""
    job = import_jobs.newest(db, auth.user.id, now_ms() - SHOWN_MS)
    return _state(job) if job is not None else None


def _found(job: Import | None) -> ImportState:
    if job is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, _NOT_FOUND)
    return _state(job)


@router.get("/imports/{import_id}", response_model=ImportState)
def one_import(import_id: str, auth: AuthDep, db: DbDep) -> ImportState:
    return _found(import_jobs.find(db, auth.user.id, import_id) if is_uuid(import_id) else None)


@router.post("/imports/{import_id}/cancel", response_model=ImportState)
def cancel_import(import_id: str, auth: AuthDep, db: DbDep) -> ImportState:
    """Cancel it, if nothing was saved yet. The answer says what became of it."""
    return _found(import_jobs.cancel(db, auth.user.id, import_id) if is_uuid(import_id) else None)
