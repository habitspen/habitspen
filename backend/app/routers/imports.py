"""Bulk data import route."""

from fastapi import APIRouter, HTTPException, Request, status

from .. import limits
from ..activity import client_ip
from ..config import get_settings
from ..deps import DbDep, WriteAuthDep
from ..errors import Rejected
from ..services.importer import ImportOut, ImportPayload, run_import
from .stats import heavy_turn

router = APIRouter(tags=["import"])


@router.post("/import", response_model=ImportOut)
def import_data(
    payload: ImportPayload,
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
    db.commit()
    try:
        with heavy_turn():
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
    db.commit()
    return result
