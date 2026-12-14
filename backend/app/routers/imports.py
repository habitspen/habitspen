"""Bulk data import route."""

from fastapi import APIRouter, HTTPException, Request, status

from ..activity import client_ip
from ..deps import DbDep, WriteAuthDep
from ..errors import Rejected
from ..services.importer import ImportOut, ImportPayload, run_import

router = APIRouter(tags=["import"])


@router.post("/import", response_model=ImportOut)
def import_data(
    payload: ImportPayload,
    auth: WriteAuthDep,
    request: Request,
    db: DbDep,
) -> ImportOut:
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
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, error.message) from None
    db.commit()
    return result
