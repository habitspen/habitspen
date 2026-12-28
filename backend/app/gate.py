"""The narrow way in, for requests made before anyone is signed in.

The API's database login sees only the rows of the account a request names
(app/db.py, ``act_as``). But some requests must first find out which account
they are about: a device's session token, the email typed into sign-in or
"forgot password", or a link from an email. And the job that works imports off
(app/import_jobs.py) must find out whose turn it is. For those, migrations
0006, 0007, 0016 and 0025 add functions in the schema ``gate``. Each answers
one question about one row found by its exact key (or about the line of
waiting imports), and nothing else. They run with the owner's rights
(SECURITY DEFINER) and are the only thing the API may call in that schema.

Only once a request has proved who it is (the session token is valid, the
password matched, the link works) does it name the account with ``act_as``,
and from then on the database itself keeps it to that account's rows.
"""

from sqlalchemy import Row, text
from sqlalchemy.orm import Session

from .db import ACCOUNT_SETTING, remember_account


def session_account(db: Session, token_hash: str) -> int | None:
    """The account of the session with this token hash, without changing
    ``act_as`` on the current database session."""
    value = db.scalar(text("SELECT gate.session_account(:hash)"), {"hash": token_hash})
    return int(value) if value is not None else None


def act_as_session(db: Session, token_hash: str) -> int | None:
    """The account of the session with this token hash (any state; the caller
    checks it has not ended), named as the current account at once (one round
    trip, every request). None if there is no such session."""
    value = db.scalar(
        text(f"SELECT set_config('{ACCOUNT_SETTING}', coalesce(gate.session_account(:hash)::text, ''), true)"),
        {"hash": token_hash},
    )
    user_id = int(value) if value else None
    remember_account(db, user_id)
    return user_id


def sign_in_account(db: Session, email: str, address: str) -> Row | None:
    """For a sign-in: (user_id, password_hash, email_verified, known_address),
    or None if no account has this address. ``known_address``: the account has
    signed in from this network address before (app/limits.py)."""
    return db.execute(
        text("SELECT * FROM gate.sign_in_account(:email, :address)"), {"email": email, "address": address}
    ).one_or_none()


def account_for_email(db: Session, email: str) -> Row | None:
    """(user_id, email_verified) of the account with this address, or None."""
    return db.execute(text("SELECT * FROM gate.account_for_email(:email)"), {"email": email}).one_or_none()


def link_account(db: Session, token_hash: str) -> int | None:
    """The account an emailed link (by its hash) belongs to, in any state."""
    return db.scalar(text("SELECT gate.link_account(:hash)"), {"hash": token_hash})


def remove_unconfirmed(db: Session, email: str) -> bool:
    """Remove the account with this address if it was never confirmed (someone
    else just proved the address is theirs). False if it is confirmed by now,
    or gone."""
    return bool(db.scalar(text("SELECT gate.remove_unconfirmed(:email)"), {"email": email}))


def mcp_token_account(db: Session, token_hash: str) -> int | None:
    """The account owning an MCP access token or personal access key by its hash."""
    return db.scalar(text("SELECT gate.mcp_token_account(:hash)"), {"hash": token_hash})


def act_as_mcp_token(db: Session, token_hash: str) -> int | None:
    """Look up the account of an MCP Bearer token and scope the transaction to it."""
    value = db.scalar(
        text(f"SELECT set_config('{ACCOUNT_SETTING}', coalesce(gate.mcp_token_account(:hash)::text, ''), true)"),
        {"hash": token_hash},
    )
    user_id = int(value) if value else None
    remember_account(db, user_id)
    return user_id


def mcp_refresh_account(db: Session, refresh_hash: str) -> int | None:
    """The account owning an OAuth refresh token by its hash."""
    return db.scalar(text("SELECT gate.mcp_refresh_account(:hash)"), {"hash": refresh_hash})


def oauth_code_account(db: Session, code_hash: str) -> int | None:
    """The account owning an OAuth authorization code by its hash."""
    return db.scalar(text("SELECT gate.oauth_code_account(:hash)"), {"hash": code_hash})


def next_import(db: Session) -> tuple[int, str] | None:
    """(account, import id) of the unfinished import that arrived first, or None."""
    row = db.execute(text("SELECT user_id, import_id::text FROM gate.next_import()")).one_or_none()
    return (row.user_id, row.import_id) if row is not None else None


def imports_waiting(db: Session) -> int:
    """How many imports wait for their turn on the whole server."""
    return db.scalar(text("SELECT gate.imports_waiting()")) or 0
