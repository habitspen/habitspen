"""What a new password must be: sign-up, password reset, change password, and
the command line (app/cli.py).

At least MIN_LENGTH characters, not one of the common passwords in
wordlists/common-passwords.txt (an offline list: nothing is sent anywhere),
and not the account's own email address. Hashing (Argon2) is in security.py.
"""

from functools import lru_cache
from pathlib import Path

MIN_LENGTH = 8
MAX_LENGTH = 200
_LIST = Path(__file__).resolve().parent / "wordlists" / "common-passwords.txt"

TOO_SHORT = f"Use at least {MIN_LENGTH} characters."
TOO_COMMON = "That password is too common: it's one of the first that attackers try. Choose another."
IS_EMAIL = "Don't use your email address as your password."


@lru_cache(maxsize=1)
def _common() -> frozenset[str]:
    with _LIST.open(encoding="utf-8") as lines:
        return frozenset(line.rstrip("\n") for line in lines if line.strip() and not line.startswith("# "))


def problem(password: str, email: str = "") -> str | None:
    """Why this password can't be used, in words for people, or None if it's fine."""
    if len(password) < MIN_LENGTH:
        return TOO_SHORT
    folded = password.strip().lower()
    if folded in _common():
        return TOO_COMMON
    email = email.strip().lower()
    if email and folded in (email, email.split("@", 1)[0]):
        return IS_EMAIL
    return None
