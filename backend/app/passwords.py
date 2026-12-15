"""What a new password must be: sign-up, password reset, change password, and
the command line (app/cli.py).

At least MIN_LENGTH characters, and not the account's own email address (or
the part before the @). There is no list of common passwords to refuse (the
owner's choice, 15 December 2026). Hashing (Argon2) is in security.py.
"""

MIN_LENGTH = 8
MAX_LENGTH = 200

TOO_SHORT = f"Use at least {MIN_LENGTH} characters."
IS_EMAIL = "Don't use your email address as your password."


def problem(password: str, email: str = "") -> str | None:
    """Why this password can't be used, in words for people, or None if it's fine."""
    if len(password) < MIN_LENGTH:
        return TOO_SHORT
    folded = password.strip().lower()
    email = email.strip().lower()
    if email and folded in (email, email.split("@", 1)[0]):
        return IS_EMAIL
    return None
