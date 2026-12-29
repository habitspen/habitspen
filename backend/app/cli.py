"""Admin commands. Run from the backend folder:

    python -m app.cli create-user --email you@example.com --name "Your Name"
    python -m app.cli set-password --email you@example.com
    python -m app.cli housekeeping

The database must already be migrated. Backups of the PostgreSQL database are
not made by the app: production backs it up continuously (deploy/README.md).

The commands log in like the API (habits_app), so the database shows them only
the account they work on: they find it by its email address through the gate
(app/gate.py) and then act for it (app/db.py). The housekeeping command uses
the job's own login.
"""

import argparse
import getpass
import sys

from sqlalchemy import func, select, update

from . import ai_connections, gate, housekeeping, passwords
from .db import SessionLocal, act_as
from .models import LINK_NOT_ME, AuthSession, EmailLink, User
from .routers.account import BAD_EMAIL, _EMAIL
from .schemas import has_invisible_char, has_line_break
from .security import hash_password
from .services import store
from .services.store import now_ms


def _ask_password(given: str | None, email: str) -> str:
    if given is None:
        given = getpass.getpass("Password: ")
        if getpass.getpass("Repeat password: ") != given:
            sys.exit("Passwords do not match.")
    # The same rules as sign-up and the apps (app/passwords.py).
    if problem := passwords.problem(given, email):
        sys.exit(problem)
    return given


def create_user(email: str, name: str, password: str | None) -> None:
    email = email.strip(" ").lower()
    if has_invisible_char(email) or not _EMAIL.fullmatch(email):
        sys.exit(BAD_EMAIL)
    if "\x00" in name or has_line_break(name):
        sys.exit("Display name must be a single line without NUL characters.")
    name = name.strip()
    if len(name) > 100:
        sys.exit("Display name must be at most 100 characters.")
    with SessionLocal() as db:
        if gate.account_for_email(db, email) is not None:
            sys.exit(f"An account for {email} already exists.")
        password = _ask_password(password, email)
        new_id = db.scalar(select(func.nextval(func.pg_get_serial_sequence("users", "id"))))
        act_as(db, new_id)
        now = now_ms()
        db.add(
            User(
                id=new_id,
                email=email,
                password_hash=hash_password(password),
                display_name=name,
                created_at=now,
                rev=0,
                # Made by the server's owner: no confirmation email needed.
                email_verified=True,
            )
        )
        db.flush()
        store.ensure_main_journal(db, new_id, now=now)
        db.commit()
    print(f"Created account {email}.")


def set_password(email: str, password: str | None) -> None:
    email = email.strip().lower()
    with SessionLocal() as db:
        found = gate.account_for_email(db, email)
        if found is None:
            sys.exit(f"No account for {email}.")
        act_as(db, found.user_id)
        user = db.get(User, found.user_id)
        assert user is not None
        user.password_hash = hash_password(_ask_password(password, email))
        # Set by the server's owner, so the address counts as confirmed.
        user.email_verified = True
        user.choose_password = False
        # Sign every device out; they must log in with the new password. AI
        # apps and keys, and any emailed link still open (other than open
        # "This wasn't me" links), stop working too.
        now = now_ms()
        db.execute(
            update(AuthSession)
            .where(AuthSession.user_id == user.id, AuthSession.revoked_at.is_(None))
            .values(revoked_at=now)
        )
        ai_connections.end_all(db, user.id, now)
        db.execute(
            update(EmailLink)
            .where(
                EmailLink.user_id == user.id,
                EmailLink.used_at.is_(None),
                EmailLink.purpose != LINK_NOT_ME,
            )
            .values(used_at=now)
        )
        db.commit()
    print(f"Password updated for {email}. All devices were signed out, all AI apps and keys disconnected.")


def run_housekeeping() -> None:
    """Run the housekeeping job once now (app/housekeeping.py)."""
    counts = housekeeping.run()
    if counts is None:
        sys.exit("Another housekeeping run is going on; try again in a minute.")
    print(f"Housekeeping done: {counts}")


def main() -> None:
    parser = argparse.ArgumentParser(prog="python -m app.cli", description="Habit tracker admin")
    commands = parser.add_subparsers(dest="command", required=True)

    create = commands.add_parser("create-user", help="Create the account")
    create.add_argument("--email", required=True)
    create.add_argument("--name", default="")
    create.add_argument("--password", help="Omit to be asked for it")

    password = commands.add_parser("set-password", help="Reset an account's password")
    password.add_argument("--email", required=True)
    password.add_argument("--password", help="Omit to be asked for it")

    commands.add_parser("housekeeping", help="Remove old deletion markers, ended sessions, used links (once, now)")

    args = parser.parse_args()
    # The database must already be migrated (devdb.py does it locally, the
    # deploy's "migrate" step in production). The CLI never migrates: after a
    # rollback, an older version's CLI would fail on a newer layout.
    if args.command == "create-user":
        create_user(args.email, args.name, args.password)
    elif args.command == "set-password":
        set_password(args.email, args.password)
    elif args.command == "housekeeping":
        run_housekeeping()


if __name__ == "__main__":
    main()
