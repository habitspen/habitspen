"""Ending an account's AI connections: connected AI apps and access keys.

A new password, however it was set (Settings, the emailed code, the server's
command line), and "This wasn't me" put everybody else out of the account. An
AI app or key opens the account as a signed-in device does, so it ends with
them and has to be connected again (the owner's choice, 29 December 2026).
"""

from sqlalchemy import update
from sqlalchemy.orm import Session

from .models import McpConnection, OAuthCode


def end_all(db: Session, user_id: int, now: int) -> None:
    """Every AI app and key of this account stops working, and so does a
    consent not yet exchanged for a connection. The caller holds the account's
    lock, acts for the account and commits."""
    db.execute(
        update(McpConnection)
        .where(McpConnection.user_id == user_id, McpConnection.revoked_at.is_(None))
        .values(revoked_at=now)
    )
    db.execute(
        update(OAuthCode).where(OAuthCode.user_id == user_id, OAuthCode.used_at.is_(None)).values(used_at=now)
    )
