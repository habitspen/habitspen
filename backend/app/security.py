import hashlib
import secrets
import threading

from argon2 import PasswordHasher
from argon2.exceptions import InvalidHashError, VerificationError

_hasher = PasswordHasher()
# Verified against when the email is unknown, so both cases take the same time.
_DUMMY_HASH = _hasher.hash("not-a-real-password")

# Each password check or hash takes 64 MB of memory for about 0.1 s. At most
# this many run at once per API process; the others wait their turn, so a burst
# of sign-ins can't run the container out of memory (and the rate limits in
# app/limits.py refuse most of such a burst before it gets here).
HASHES_AT_ONCE = 1
# A request that can't get its turn within this many seconds is told the
# server is busy (503) instead of waiting longer.
HASH_WAIT_SECONDS = 15
_hashing = threading.BoundedSemaphore(HASHES_AT_ONCE)


class Busy(Exception):
    """Too many password checks waiting, or too many of one account's AI calls
    (app/mcp/server.py); answered with 503 (app/main.py)."""


class _Turn:
    def __enter__(self) -> None:
        if not _hashing.acquire(timeout=HASH_WAIT_SECONDS):
            raise Busy()

    def __exit__(self, *_) -> None:
        _hashing.release()

SESSION_COOKIE = "habits_session"
# Browsers cannot add this header to a cross-site request without a CORS
# preflight (which this API never approves), so requiring it on cookie-authenticated
# writes blocks cross-site request forgery.
CSRF_HEADER = "x-requested-with"
CSRF_VALUE = "habits"


def hash_password(password: str) -> str:
    with _Turn():
        return _hasher.hash(password)


def verify_password(password_hash: str | None, password: str) -> bool:
    with _Turn():
        try:
            return _hasher.verify(password_hash or _DUMMY_HASH, password) and password_hash is not None
        except (VerificationError, InvalidHashError):
            return False


def password_needs_rehash(password_hash: str) -> bool:
    return _hasher.check_needs_rehash(password_hash)


PREFIX_PAT = "hp_pat_"
PREFIX_ACCESS = "hp_mcp_"
PREFIX_REFRESH = "hp_mrf_"
PREFIX_CODE = "hp_oc_"


def new_session_token() -> tuple[str, str]:
    """Return (token to hand to the device, hash to store)."""
    token = secrets.token_urlsafe(32)
    return token, hash_token(token)


def new_prefixed_token(prefix: str) -> tuple[str, str, str]:
    """Return (raw_token, token_hash, token_prefix) for MCP/OAuth secrets."""
    raw = f"{prefix}{secrets.token_urlsafe(32)}"
    return raw, hash_token(raw), raw[:11]


def hash_token(token: str) -> str:
    return hashlib.sha256(token.encode()).hexdigest()
