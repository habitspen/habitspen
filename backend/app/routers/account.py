"""Self-service accounts: sign-up, confirming the address, password reset,
email change and account deletion (the owner's choices: README.md, "Accounts").

Rules every route here keeps:

- **Privacy on emailed-link routes, direct feedback on sign-up.** "Send the
  confirmation again", "forgot password", email change and the deletion page
  answer the same sentence either way, so they don't reveal whether an address
  has an account. Sign-up (the owner's choice, 25 November 2026) tells a
  confirmed address directly (409 ``email_taken``, no email sent) so real users
  aren't confused and Resend emails aren't wasted; unconfirmed sign-ups are
  still replaced, and per-IP sign-up limits (4 before delays, 8/day) apply to
  every attempt. Emails go out after the reply (app/mail.py).
- **Only the person who opens the emailed link decides the password** (the
  owner's choice, 29 December 2026). Anyone can sign up with someone else's
  address, so once a second sign-up has replaced the password of an
  unconfirmed account (``users.choose_password``), every confirmation link of
  that account asks for the password (409 ``password_needed``).
- **Links** carry 256 random bits after "#" (never sent to a server by the
  browser), are stored only as SHA-256 hashes (models.EmailLink), work once, and
  run out (app/config.py). Using one uses up the account's other open links of
  that kind; a new password or a new address uses up every other open link
  except "This wasn't me" links, which keep working for their 7 days until
  pressed.
- **Password reset codes** (the owner's choice, 24 November 2026): "Forgot
  password?" and "This wasn't me" email six digits instead of a link. Only the
  newest code of an account works, for ``reset_code_minutes``; wrong tries are
  counted per typed address (account or not, so the answers are the same) and
  the code stops working after ``reset_code_tries``. The right code is swapped
  for a reset link's secret, which the app sends back with the new password.
- **Rate limits** (app/limits.py): sign-ups and link requests per network
  address (with growing delays, and per day), emails per recipient (likewise),
  wrong links per address, the password check per account for the signed-in
  requests, and email changes per account per day and month.
- **Email misuse** (app/email_guard.py): the day's email budget, addresses
  that said "I didn't sign up", and internet addresses blocked after reports
  from different inboxes. Emails to an address not yet confirmed don't carry
  the account's name, which anyone can type in.
- An account whose address isn't confirmed can't sign in (routers/auth.py),
  and is removed ``unverified_account_days`` after signing up (the housekeeping
  job). Signing up again with its address replaces it.
- **The database shows a request only its own account's rows** (app/db.py).
  These routes start with nobody signed in, so they find the account through
  the gate (app/gate.py: by email address, or by a link's hash) and name it
  with ``act_as`` only once the request has shown it may act for it: the link
  works, or it is the account being created or replaced by a sign-up.
"""

import hashlib
import hmac
import re
import secrets

from fastapi import APIRouter, BackgroundTasks, HTTPException, Request, Response, status
from sqlalchemy import BigInteger, delete, func, insert, literal, select, update
from sqlalchemy.orm import Session

from .. import activity, ai_connections, email_guard, emails, gate, limits, mail, passwords
from ..config import get_settings
from ..db import act_as
from ..deps import DbDep, WriteAuthDep, client_ip
from ..errors import Refused
from ..models import (
    LINK_DELETE,
    LINK_EMAIL_CHANGE,
    LINK_NOT_ME,
    LINK_RESET,
    LINK_RESET_CODE,
    LINK_VERIFY,
    AuthSession,
    DeletedAccountSession,
    EmailLink,
    User,
)
from ..schemas import (
    EmailChangeIn,
    EmailIn,
    FeaturesOut,
    LinkOut,
    NotMeOut,
    PasswordIn,
    RefusedSignUpOut,
    ResetCodeIn,
    ResetCodeOut,
    ResetIn,
    SignUpIn,
    TokenIn,
    VerifyIn,
    has_invisible_char,
)
from ..security import SESSION_COOKIE, hash_password, hash_token, new_session_token, verify_password
from ..services import store
from ..services.store import lock_user, now_ms
from ..versions import check as check_version
from .auth import clear_cookie

router = APIRouter(prefix="/auth", tags=["account"])

HOUR_MS = 60 * 60 * 1000
MINUTE_MS = 60 * 1000

CHECK_EMAIL = "Check your email: we sent you a link to confirm your address."
CHECK_EMAIL_EXISTING = "Check your email: we already sent you a link to confirm your address."
RESENT = "If that address is waiting to be confirmed, we sent it a new link. Check your email."
RESET_SENT = "If that address has an account, we sent it a 6-digit code to choose a new password. Check your email."
CODE_GONE = "This code was tried too many times. Ask for a new code."
CODE_LAST = "That code isn't right, and that was the last try. Ask for a new code."
DELETE_SENT = "If that address has an account, we sent it a link to delete the account. Check your email."
LINK_GONE = "This link has expired or was already used. Ask for a new one."
BAD_EMAIL = "Enter a valid email address, like name@example.com."
WRONG_PASSWORD = "Password is incorrect"
SIGNUP_CLOSED = "Sign-up is closed on this server for now."
ACCOUNT_EXISTS = "An account with this email already exists."
ADDRESS_TAKEN = "That address already has its own Habits Pen account, so nothing was changed."
OLD_ADDRESS_TAKEN = (
    "The address this email was sent to now has its own Habits Pen account, so nothing was changed. "
    "Delete that account or change its email address, then open this link again."
)
PASSWORD_NEEDED = "This address was signed up more than once. Choose your password to confirm it."
SAME_EMAIL = "That's already your email address."

_EMAIL = re.compile(r"[^@\s]+@[^@\s.][^@\s]*\.[^@\s.]+")


# ---------------------------------------------------------------- helpers


def _email(value: str) -> str:
    email = value.strip(" ").lower()
    if has_invisible_char(email) or not _EMAIL.fullmatch(email):
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_CONTENT, BAD_EMAIL)
    return email


def _need_mail() -> None:
    if not mail.available():
        raise Refused(status.HTTP_503_SERVICE_UNAVAILABLE, mail.MAIL_OFF, "mail_off")


def _check_password(password: str, email: str) -> None:
    if problem := passwords.problem(password, email):
        raise Refused(status.HTTP_422_UNPROCESSABLE_CONTENT, problem, "weak_password")


def _cookie_owner(db: Session, request: Request) -> int | None:
    """The account of the browser's current session cookie, if any."""
    cookie = request.cookies.get(SESSION_COOKIE)
    return gate.session_account(db, hash_token(cookie)) if cookie else None


def _clear_cookie_if_owner(response: Response, cookie_owner: int | None, user_id: int) -> None:
    """Clear the browser's session cookie only when it belongs to ``user_id``."""
    if cookie_owner == user_id:
        clear_cookie(response)


def _limit(
    db: Session,
    keys: list[tuple[limits.Policy, str]],
    sentence: str,
    ceilings: tuple[tuple[limits.Ceiling, str, str], ...] = (),
) -> dict[str, int]:
    """Count this request on every key and ceiling (ceiling, subject,
    sentence), or refuse it (429) and count nothing."""
    wait, stamps = limits.attempt_stamped(db, keys)
    if wait:
        db.commit()
        raise limits.too_many(wait, sentence)
    try:
        for ceiling, subject, refusal in ceilings:
            limits.count_request(db, ceiling, subject, sentence=refusal)
    except HTTPException:
        db.rollback()  # the attempt above isn't counted either
        raise
    db.commit()  # counted before anything else happens, as sign-in does
    return stamps


def _to_address(email: str) -> tuple[limits.Ceiling, str, str]:
    return (limits.EMAILS_TO_PER_DAY, email, "Too many emails to that address today. Try again in {wait}.")


def _password_check(db: Session, user: User, password: str) -> None:
    """The current password, for a signed-in change, with growing delays."""
    key = [(limits.PASSWORD_CHECK, str(user.id))]
    _limit(db, key, "Too many wrong passwords. Try again in {wait}.")
    lock_user(db, user.id)  # the commit above ended the route's lock
    if not verify_password(user.password_hash, password):
        raise HTTPException(status.HTTP_400_BAD_REQUEST, WRONG_PASSWORD)
    limits.forget(db, key)


def _lock_email(db: Session, email: str) -> None:
    """One request at a time per address, until the transaction ends, so two
    sign-ups (or a sign-up and an email change) for one address can't collide."""
    db.execute(select(func.pg_advisory_xact_lock(func.hashtextextended(f"email:{email}", 0))))


def _new_link(
    db: Session,
    user: User,
    purpose: str,
    lifetime_ms: int,
    new_email: str | None = None,
    requested_from: str | None = None,
) -> str:
    token, token_hash = new_session_token()
    now = now_ms()
    db.add(
        EmailLink(
            token_hash=token_hash,
            user_id=user.id,
            purpose=purpose,
            new_email=new_email,
            created_at=now,
            expires_at=now + lifetime_ms,
            requested_from=requested_from,
        )
    )
    return token


def _code_hash(user_id: int, created_at: int, code: str) -> str:
    """What a reset code's row stores. The account and the time make it unique
    (it is the table's key); the code alone has only a million values."""
    return hashlib.sha256(f"reset-code\0{user_id}\0{created_at}\0{code}".encode()).hexdigest()


def _new_reset_code(db: Session, user: User) -> str:
    """A fresh 6-digit code for this account (the caller emails it). Its older
    open codes and any reset already begun from an older code stop working, and
    the wrong tries on its address start again."""
    _use_up(db, user.id, LINK_RESET_CODE)
    _use_up(db, user.id, LINK_RESET)
    code = f"{secrets.randbelow(1_000_000):06d}"
    now = now_ms()
    db.add(
        EmailLink(
            token_hash=_code_hash(user.id, now, code),
            user_id=user.id,
            purpose=LINK_RESET_CODE,
            created_at=now,
            expires_at=now + get_settings().reset_code_minutes * MINUTE_MS,
        )
    )
    limits.forget(db, [(limits.RESET_CODE_TRIES, user.email)])
    return code


def _use_up(db: Session, user_id: int, purpose: str | None = None) -> None:
    """Every open link of this account (of one kind, if given) stops working.

    With ``purpose`` omitted, open ``not_me`` links are left untouched so a
    later password or email change cannot cancel a 7-day "This wasn't me" link.
    """
    condition = [EmailLink.user_id == user_id, EmailLink.used_at.is_(None)]
    if purpose is not None:
        condition.append(EmailLink.purpose == purpose)
    else:
        condition.append(EmailLink.purpose != LINK_NOT_ME)
    db.execute(update(EmailLink).where(*condition).values(used_at=now_ms()))


def _find_link(db: Session, request: Request, token: str, purpose: str) -> tuple[EmailLink, User]:
    """The open link with this secret and purpose, and its account (locked).

    Anything else (unknown, other purpose, used, expired) is LINK_GONE (410).
    Each miss counts against the caller's address; a working link is given back.
    The request then acts for the link's account (whoever holds a working link
    may do what it is for).
    """
    key = [(limits.LINK_TRIES, limits.address(client_ip(request)))]
    stamps = _limit(db, key, "Too many links that didn't work. Try again in {wait}.")
    token_hash = hash_token(token)
    link = None
    if (owner := gate.link_account(db, token_hash)) is not None:
        act_as(db, owner)
        link = db.scalar(select(EmailLink).where(EmailLink.token_hash == token_hash).with_for_update())
    if link is None or link.purpose != purpose or link.used_at is not None or link.expires_at <= now_ms():
        raise Refused(status.HTTP_410_GONE, LINK_GONE, "link_gone")
    limits.give_back(db, key, stamps)
    lock_user(db, link.user_id)
    user = db.get(User, link.user_id)
    assert user is not None  # the link would have gone with the account
    return link, user


def delete_account(db: Session, user: User) -> None:
    """Remove the account and everything in it (the caller commits).

    The tables that hold the account's data all go with it (ON DELETE CASCADE:
    sessions, categories, habits, entries, day notes, email links). The hashes
    of its devices' tokens are kept, alone, so a phone that was signed in learns
    the account is gone and removes its copy (deps.get_auth); the housekeeping
    job removes them after 90 days. The request acts for this account already.
    """
    now = now_ms()
    db.execute(
        insert(DeletedAccountSession).from_select(
            ["token_hash", "deleted_at"],
            select(AuthSession.token_hash, literal(now, BigInteger)).where(
                AuthSession.user_id == user.id, AuthSession.revoked_at.is_(None)
            ),
        )
    )
    db.execute(delete(User).where(User.id == user.id))
    limits.forget(db, [(limits.EMAILS_TO, user.email)])


def _still_unconfirmed(user: User | None) -> None:
    """Asked once the account's row is locked: it may have been confirmed
    since it was looked up, and a confirmed account is never replaced."""
    if user is not None and user.email_verified:
        raise Refused(status.HTTP_409_CONFLICT, ACCOUNT_EXISTS, "email_taken")


def _replace_sign_up(db: Session, user: User, body: SignUpIn, password_hash: str, now: int) -> None:
    """A later sign-up with the address of an account never confirmed: new
    password, new name, the 7 days start again. Whether the same person typed
    it can't be known, so the password is chosen at the emailed link, unless
    it is the one the account already had (a form sent twice)."""
    if not verify_password(user.password_hash, body.password):
        user.choose_password = True
        user.password_hash = password_hash
    user.display_name = body.display_name
    user.created_at = now


def _send(background: BackgroundTasks, email: mail.Email) -> None:
    background.add_task(mail.send, email)


def _name(user: User) -> str:
    """The name for an email's greeting: none until the address is confirmed,
    since whoever signed up with someone else's address chose it."""
    return user.display_name if user.email_verified else ""


# ---------------------------------------------------------------- routes


@router.get("/features", response_model=FeaturesOut)
def features() -> FeaturesOut:
    """Whether sign-up and the emailed links work here (the sign-in screens ask)."""
    has_mail = mail.available()
    return FeaturesOut(signup=get_settings().signup_open and has_mail, email=has_mail)


@router.post("/signup", status_code=status.HTTP_202_ACCEPTED)
def sign_up(body: SignUpIn, request: Request, background: BackgroundTasks, db: DbDep) -> dict[str, str]:
    check_version(request, "other")
    settings = get_settings()
    if not settings.signup_open:
        raise Refused(status.HTTP_403_FORBIDDEN, SIGNUP_CLOSED, "signup_closed")
    _need_mail()
    ip = client_ip(request)
    email_guard.check_origin(db, ip)
    email = _email(body.email)
    _check_password(body.password, email)
    email_guard.check_address(db, email, "sign-up")
    email_guard.check_budget(db, email_guard.SIGNUP, email_guard.SIGNUP_FULL)
    _limit(
        db,
        [(limits.SIGN_UP_ADDRESS, limits.address(ip))],
        "Too many sign-ups. Try again in {wait}.",
        ((limits.SIGN_UPS_PER_DAY, limits.address(ip), "Too many sign-ups today. Try again in {wait}."),),
    )

    found = gate.account_for_email(db, email)
    if found is not None and found.email_verified:
        raise Refused(status.HTTP_409_CONFLICT, ACCOUNT_EXISTS, "email_taken")

    # Option A (the owner's choice, 25 November 2026): 1-minute growing
    # cooldown per email address. If this is an unconfirmed sign-up that
    # already has a live confirmation link inside the cooldown, silently update
    # name and password (_replace_sign_up) and keep that link valid without
    # sending a second email.
    email_wait = limits.attempt(db, [(limits.EMAILS_TO, email)])
    if email_wait > 0:
        db.commit()
        if found is not None and not found.email_verified:
            password_hash = hash_password(body.password)
            _lock_email(db, email)
            found = gate.account_for_email(db, email)
            if found is not None and found.email_verified:
                raise Refused(status.HTTP_409_CONFLICT, ACCOUNT_EXISTS, "email_taken")
            if found is not None:
                act_as(db, found.user_id)
                user = db.get(User, found.user_id, with_for_update=True)
                _still_unconfirmed(user)
                now = now_ms()
                live_link = (
                    db.scalar(
                        select(EmailLink.token_hash)
                        .where(
                            EmailLink.user_id == found.user_id,
                            EmailLink.purpose == LINK_VERIFY,
                            EmailLink.used_at.is_(None),
                            EmailLink.expires_at > now,
                        )
                        .limit(1)
                    )
                    if user is not None
                    else None
                )
                if user is not None and live_link is not None:
                    _replace_sign_up(db, user, body, password_hash, now)
                    store.start_main_journal(db, user.id, body.main_journal_id, now=now)
                    db.commit()
                    return {"detail": CHECK_EMAIL_EXISTING}
        raise limits.too_many(email_wait, "Too many emails to that address. Try again in {wait}.")

    try:
        ceiling, subject, refusal = _to_address(email)
        limits.count_request(db, ceiling, subject, sentence=refusal)
    except HTTPException:
        db.rollback()
        raise
    db.commit()

    password_hash = hash_password(body.password)
    _lock_email(db, email)
    found = gate.account_for_email(db, email)
    if found is not None and found.email_verified:
        raise Refused(status.HTTP_409_CONFLICT, ACCOUNT_EXISTS, "email_taken")

    now = now_ms()
    # The request acts for the account it creates, or for the unconfirmed
    # one it replaces; never for a confirmed account.
    if found is None:
        new_id = db.scalar(select(func.nextval(func.pg_get_serial_sequence("users", "id"))))
        act_as(db, new_id)
        user = User(
            id=new_id,
            email=email,
            password_hash=password_hash,
            display_name=body.display_name,
            created_at=now,
            rev=0,
            email_verified=False,
        )
        db.add(user)
    else:
        act_as(db, found.user_id)
        user = db.get(User, found.user_id, with_for_update=True)
        assert user is not None  # the address lock keeps it
        _still_unconfirmed(user)
        _replace_sign_up(db, user, body, password_hash, now)
    db.flush()
    store.start_main_journal(db, user.id, body.main_journal_id, now=now)
    token = _new_link(
        db, user, LINK_VERIFY, settings.verify_link_hours * HOUR_MS, requested_from=email_guard.origin(ip)
    )
    message = emails.verify(email, token)
    db.commit()
    _send(background, message)
    return {"detail": CHECK_EMAIL}


@router.post("/verify/resend", status_code=status.HTTP_202_ACCEPTED)
def resend_verification(body: EmailIn, request: Request, background: BackgroundTasks, db: DbDep) -> dict[str, str]:
    _need_mail()
    ip = client_ip(request)
    email_guard.check_origin(db, ip)
    email = _email(body.email)
    email_guard.check_budget(db, email_guard.SIGNUP, email_guard.SIGNUP_FULL)
    _limit(
        db,
        [(limits.EMAIL_REQUESTS, limits.address(ip)), (limits.EMAILS_TO, email)],
        "Too many emails asked for. Try again in {wait}.",
        (
            (
                limits.RESENDS_PER_DAY,
                limits.address(ip),
                "Too many confirmation emails asked for today. Try again in {wait}.",
            ),
            _to_address(email),
        ),
    )
    found = gate.account_for_email(db, email)
    if found is not None and not found.email_verified:
        act_as(db, found.user_id)
        user = db.get(User, found.user_id, with_for_update=True)
        assert user is not None
        token = _new_link(
            db,
            user,
            LINK_VERIFY,
            get_settings().verify_link_hours * HOUR_MS,
            requested_from=email_guard.origin(ip),
        )
        db.commit()
        _send(background, emails.verify(email, token))
    return {"detail": RESENT}


@router.post("/verify")
def verify_email(body: VerifyIn, request: Request, db: DbDep) -> dict[str, str]:
    """Confirms the address of a new account. If it was signed up more than
    once, only together with the password chosen here; without one the link
    stays usable and the page asks for it (409 ``password_needed``)."""
    # Mail programs that check links by opening them may get here first. A
    # confirmation link that was used and whose account is confirmed therefore
    # still answers "confirmed" (it changes nothing), so the person who then
    # opens it isn't told it failed. (With a password it would be a lie: the
    # password isn't set.)
    if body.new_password is None and (owner := gate.link_account(db, hash_token(body.token))) is not None:
        act_as(db, owner)
        link = db.scalar(select(EmailLink).where(EmailLink.token_hash == hash_token(body.token)))
        if link is not None and link.purpose == LINK_VERIFY and link.used_at is not None and link.expires_at > now_ms():
            user = db.get(User, link.user_id)
            if user is not None and user.email_verified:
                return {"email": user.email}
    db.rollback()
    link, user = _find_link(db, request, body.token, LINK_VERIFY)
    if body.new_password is not None:
        # A weak password leaves the link usable, to try another.
        _check_password(body.new_password, user.email)
        user.password_hash = hash_password(body.new_password)
    elif user.choose_password:
        raise Refused(status.HTTP_409_CONFLICT, PASSWORD_NEEDED, "password_needed")
    user.choose_password = False
    user.email_verified = True
    _use_up(db, user.id, LINK_VERIFY)
    limits.forget(db, [(limits.EMAILS_TO, user.email)])
    db.commit()
    return {"email": user.email}


@router.post("/verify/refuse", response_model=RefusedSignUpOut)
def refuse_sign_up(body: TokenIn, request: Request, db: DbDep) -> RefusedSignUpOut:
    """"I didn't sign up", from the confirmation email (a page with a button,
    so a mail program that opens links can't do it): the sign-up is deleted,
    its address gets no sign-up emails for a while, and the internet address
    that made it is reported (app/email_guard.py). Only while the address is
    unconfirmed: a used confirmation link is LINK_GONE."""
    link, user = _find_link(db, request, body.token, LINK_VERIFY)
    email, origin = user.email, link.requested_from
    delete_account(db, user)
    until = email_guard.block_address(db, email)
    email_guard.report(db, email, origin, client_ip(request))
    db.commit()
    return RefusedSignUpOut(email=email, blocked_until=until)


@router.post("/links/check", response_model=LinkOut)
def check_link(body: TokenIn, request: Request, db: DbDep) -> LinkOut:
    """What an open link is for, without using it (LINK_GONE if it can't be used).

    The pages for a new password, a new address and deletion ask first, so they
    can say "this link has expired" before anyone types anything.
    """
    key = [(limits.LINK_TRIES, limits.address(client_ip(request)))]
    stamps = _limit(db, key, "Too many links that didn't work. Try again in {wait}.")
    link = None
    if (owner := gate.link_account(db, hash_token(body.token))) is not None:
        act_as(db, owner)
        link = db.scalar(select(EmailLink).where(EmailLink.token_hash == hash_token(body.token)))
    if link is None or link.used_at is not None or link.expires_at <= now_ms():
        raise Refused(status.HTTP_410_GONE, LINK_GONE, "link_gone")
    limits.give_back(db, key, stamps)
    db.commit()
    user = db.get(User, link.user_id)
    assert user is not None
    return LinkOut(purpose=link.purpose, email=user.email, new_email=link.new_email)


@router.post("/password/forgot", status_code=status.HTTP_202_ACCEPTED)
def forgot_password(body: EmailIn, request: Request, background: BackgroundTasks, db: DbDep) -> dict[str, str]:
    _need_mail()
    email_guard.check_origin(db, client_ip(request))
    email = _email(body.email)
    email_guard.check_budget(db, email_guard.ANY, email_guard.ALL_FULL)
    _limit(
        db,
        [(limits.EMAIL_REQUESTS, limits.address(client_ip(request))), (limits.EMAILS_TO, email)],
        "Too many emails asked for. Try again in {wait}.",
        (_to_address(email),),
    )
    # Every address alike: a new request starts the wrong tries again.
    limits.forget(db, [(limits.RESET_CODE_TRIES, email)])
    if (found := gate.account_for_email(db, email)) is not None:
        # Also for an account not yet confirmed: the code proves the address,
        # so using it confirms the account too.
        act_as(db, found.user_id)
        lock_user(db, found.user_id)
        user = db.get(User, found.user_id)
        assert user is not None
        code = _new_reset_code(db, user)
        device, _ = activity.request_device(request)
        activity.record(db, user.id, "reset_requested", device=device, ip=client_ip(request))
        db.commit()
        _send(background, emails.reset(email, _name(user), code))
    db.commit()
    return {"detail": RESET_SENT}


@router.post("/password/code", response_model=ResetCodeOut)
def check_reset_code(body: ResetCodeIn, request: Request, db: DbDep) -> ResetCodeOut:
    """The emailed 6-digit code, swapped for a reset link's secret.

    The app keeps the secret and sends it with the new password
    (``/password/reset``), so a weak password can be tried again without a new
    code. Every try is counted on the typed address before anything is looked
    up, whether or not it has an account, and the answers are the same either
    way: a wrong (or run-out) code is 400 ``code_wrong`` with the tries left,
    the last wrong one also ends the code, and any try after that is 410
    ``code_gone``. Codes that didn't work also count on the caller's internet
    address, like links (given back when the code is right).
    """
    settings = get_settings()
    email = _email(body.email)
    key = [(limits.LINK_TRIES, limits.address(client_ip(request)))]
    stamps = _limit(db, key, "Too many codes that didn't work. Try again in {wait}.")
    # Counted and saved first, so tries sent at the same moment can't all
    # find the count below the limit.
    tries = limits.count_try(db, limits.RESET_CODE_TRIES, email)
    db.commit()
    if tries > settings.reset_code_tries:
        raise Refused(status.HTTP_410_GONE, CODE_GONE, "code_gone")

    code = None
    if (found := gate.account_for_email(db, email)) is not None:
        act_as(db, found.user_id)
        lock_user(db, found.user_id)
        code = db.scalar(
            select(EmailLink)
            .where(
                EmailLink.user_id == found.user_id,
                EmailLink.purpose == LINK_RESET_CODE,
                EmailLink.used_at.is_(None),
                EmailLink.expires_at > now_ms(),
            )
            .order_by(EmailLink.created_at.desc(), EmailLink.token_hash)
            .limit(1)
        )
    right = code is not None and hmac.compare_digest(
        code.token_hash, _code_hash(code.user_id, code.created_at, body.code)
    )
    if not right:
        left = settings.reset_code_tries - tries
        if left <= 0:
            if code is not None:
                code.used_at = now_ms()
            db.commit()
            raise Refused(status.HTTP_400_BAD_REQUEST, CODE_LAST, "code_wrong")
        db.commit()
        times = "1 try" if left == 1 else f"{left} tries"
        raise Refused(
            status.HTTP_400_BAD_REQUEST, f"That code isn't right, or it ran out. {times} left.", "code_wrong"
        )

    assert code is not None
    user = db.get(User, code.user_id)
    assert user is not None
    code.used_at = now_ms()
    _use_up(db, user.id, LINK_RESET)
    limits.give_back(db, key, stamps)
    limits.forget(db, [(limits.RESET_CODE_TRIES, email)])
    token = _new_link(db, user, LINK_RESET, settings.reset_link_minutes * MINUTE_MS)
    db.commit()
    return ResetCodeOut(token=token, email=user.email)


@router.post("/password/reset", status_code=status.HTTP_204_NO_CONTENT)
def reset_password(body: ResetIn, request: Request, response: Response, background: BackgroundTasks, db: DbDep) -> None:
    cookie_owner = _cookie_owner(db, request)
    link, user = _find_link(db, request, body.token, LINK_RESET)
    # A weak password leaves the link usable, to try another.
    _check_password(body.new_password, user.email)
    user.password_hash = hash_password(body.new_password)
    user.choose_password = False
    user.email_verified = True
    _use_up(db, user.id)
    ai_connections.end_all(db, user.id, now_ms())
    # Every device signs in again with the new password (the owner's choice).
    db.execute(
        update(AuthSession)
        .where(AuthSession.user_id == user.id, AuthSession.revoked_at.is_(None))
        .values(revoked_at=now_ms())
    )
    # Whoever guessed at this account no longer holds up its owner.
    limits.forget(db, [(limits.SIGN_IN_ACCOUNT, user.email), (limits.PASSWORD_CHECK, str(user.id))])
    device, _ = activity.request_device(request)
    activity.record(db, user.id, "password_changed", device=device, ip=client_ip(request), detail="reset")
    not_me = activity.not_me_link(db, user.id, sent_to=user.email) if mail.available() else None
    db.commit()
    _clear_cookie_if_owner(response, cookie_owner, user.id)
    if not_me is not None:
        _send(background, emails.password_changed(user.email, user.display_name, now_ms(), True, not_me))


@router.post("/email", status_code=status.HTTP_202_ACCEPTED)
def change_email(
    body: EmailChangeIn, auth: WriteAuthDep, request: Request, background: BackgroundTasks, db: DbDep
) -> dict[str, str]:
    _need_mail()
    new_email = _email(body.new_email)
    user = auth.user
    _password_check(db, user, body.password)
    if new_email == user.email:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_CONTENT, SAME_EMAIL)
    db.commit()
    email_guard.check_address(db, new_email, "confirmation")
    email_guard.check_budget(db, email_guard.SIGNUP, email_guard.CHANGE_FULL)
    account = str(user.id)
    _limit(
        db,
        [(limits.EMAILS_TO, new_email)],
        "Too many emails to that address. Try again in {wait}.",
        (
            (limits.EMAIL_CHANGES_PER_DAY, account, "Too many email changes today. Try again in {wait}."),
            (limits.EMAIL_CHANGES_PER_MONTH, account, "Too many email changes this month. Try again in {wait}."),
            _to_address(new_email),
        ),
    )
    lock_user(db, user.id)
    owner = gate.account_for_email(db, new_email)
    if owner is not None and owner.email_verified:
        # The reply and the notice below are the same either way, so asking
        # can't tell anyone whether the address has an account.
        to_new = emails.email_taken(new_email)
    else:
        token = _new_link(
            db, user, LINK_EMAIL_CHANGE, get_settings().email_change_link_hours * HOUR_MS, new_email=new_email
        )
        # Without the name: anyone with an account can type any address here.
        to_new = emails.email_change(new_email, token)
    # Without the address: the notice to the current address names it.
    activity.record_by_session(db, auth.session, request, "email_change_requested")
    db.commit()
    _send(background, to_new)
    _send(background, emails.email_change_notice(user.email, user.display_name, new_email))
    return {
        "detail": "Check the new address: we sent it a link to confirm the change. "
        "Until then, your account keeps using its current address."
    }


@router.post("/email/confirm")
def confirm_email_change(body: TokenIn, request: Request, background: BackgroundTasks, db: DbDep) -> dict[str, str]:
    link, user = _find_link(db, request, body.token, LINK_EMAIL_CHANGE)
    new_email = link.new_email or ""
    _lock_email(db, new_email)
    other = gate.account_for_email(db, new_email)
    # A sign-up for that address never confirmed goes: whoever opened this
    # link has just shown the address is theirs. A confirmed one stays.
    if other is not None and other.user_id != user.id and (
        other.email_verified or not gate.remove_unconfirmed(db, new_email)
    ):
        link.used_at = now_ms()
        db.commit()
        raise Refused(status.HTTP_409_CONFLICT, ADDRESS_TAKEN, "email_taken")
    old_email = user.email
    user.email = new_email
    user.email_verified = True
    _use_up(db, user.id)
    limits.forget(db, [(limits.EMAILS_TO, new_email)])
    device, _ = activity.request_device(request)
    activity.record(db, user.id, "email_changed", device=device, ip=client_ip(request), detail=new_email)
    # The email's "This wasn't me" link puts the old address back. Not when the
    # account returns to an address it had a few days ago: the one in between
    # may belong to whoever took the account, and must not get it again.
    returned = activity.end_links_sent_elsewhere(db, user.id, new_email)
    not_me = activity.not_me_link(db, user.id, sent_to=old_email) if mail.available() and not returned else None
    db.commit()
    if mail.available():
        _send(background, emails.email_changed(old_email, user.display_name, new_email, not_me))
    return {"email": new_email}


@router.post("/delete", status_code=status.HTTP_204_NO_CONTENT)
def delete_own_account(
    body: PasswordIn, auth: WriteAuthDep, response: Response, background: BackgroundTasks, db: DbDep
) -> None:
    """Delete the signed-in account, after its password. Immediate (the owner's choice)."""
    user = auth.user
    _password_check(db, user, body.password)
    email, name = user.email, user.display_name
    delete_account(db, user)
    db.commit()
    clear_cookie(response)
    if mail.available():
        _send(background, emails.deleted(email, name, now_ms()))


@router.post("/delete/request", status_code=status.HTTP_202_ACCEPTED)
def request_deletion(body: EmailIn, request: Request, background: BackgroundTasks, db: DbDep) -> dict[str, str]:
    """The public deletion page: a link to the address, which must confirm."""
    _need_mail()
    email_guard.check_origin(db, client_ip(request))
    email = _email(body.email)
    email_guard.check_budget(db, email_guard.ANY, email_guard.ALL_FULL)
    _limit(
        db,
        [(limits.EMAIL_REQUESTS, limits.address(client_ip(request))), (limits.EMAILS_TO, email)],
        "Too many emails asked for. Try again in {wait}.",
        (_to_address(email),),
    )
    if (found := gate.account_for_email(db, email)) is not None:
        act_as(db, found.user_id)
        user = db.get(User, found.user_id)
        assert user is not None
        token = _new_link(db, user, LINK_DELETE, get_settings().delete_link_minutes * MINUTE_MS)
        device, _ = activity.request_device(request)
        activity.record(db, user.id, "deletion_requested", device=device, ip=client_ip(request))
        db.commit()
        _send(background, emails.delete_link(email, _name(user), token))
    return {"detail": DELETE_SENT}


@router.post("/delete/confirm")
def confirm_deletion(
    body: TokenIn, request: Request, response: Response, background: BackgroundTasks, db: DbDep
) -> dict[str, str]:
    cookie_owner = _cookie_owner(db, request)
    link, user = _find_link(db, request, body.token, LINK_DELETE)
    email, name = user.email, user.display_name
    user_id = user.id
    delete_account(db, user)
    db.commit()
    # If this browser was signed in to it, it isn't any more.
    _clear_cookie_if_owner(response, cookie_owner, user_id)
    if mail.available():
        _send(background, emails.deleted(email, name, now_ms()))
    return {"email": email}



@router.post("/not-me", response_model=NotMeOut)
def not_me(body: TokenIn, request: Request, response: Response, background: BackgroundTasks, db: DbDep) -> NotMeOut:
    """"This wasn't me", from a security email (app/activity.py): blocks the
    current password right away, signs out every device, disconnects every AI
    app and key, ends open change/reset/deletion links, puts back the address
    the email was sent to if the account has another one by now, forgets known
    devices, and sends a fresh reset code to that address (the page then asks
    for it, and "Forgot password?" also works if that email is late). The link
    itself never sets a password (the owner's choice, 29 Dec 2026)."""
    cookie_owner = _cookie_owner(db, request)
    link, user = _find_link(db, request, body.token, LINK_NOT_ME)
    # Whoever presses the link has shown that they read the address it was sent
    # to, and nothing else. So the account goes back to that address, and the
    # code is never sent to another: that one may belong to whoever took the
    # account.
    target = link.new_email
    if target is None:
        # Sent before 30 December 2026, when a link didn't hold its address yet.
        # The email about the change has a link that does.
        if activity.address_changed_since(db, user.id, link.created_at):
            raise Refused(status.HTTP_410_GONE, LINK_GONE, "link_gone")
        target = user.email
    restored = target != user.email
    if restored:
        _lock_email(db, target)
        other = gate.account_for_email(db, target)
        # An unconfirmed sign-up for the address goes. A confirmed account keeps
        # it: then nothing changes, and the link stays open for another try.
        if other is not None and other.user_id != user.id and (
            other.email_verified or not gate.remove_unconfirmed(db, target)
        ):
            db.commit()  # The link worked, so this try isn't counted as a miss.
            raise Refused(status.HTTP_409_CONFLICT, OLD_ADDRESS_TAKEN, "email_taken")
        user.email = target
        user.email_verified = True
    # Nobody holding a link sent elsewhere meanwhile can undo this.
    activity.end_links_sent_elsewhere(db, user.id, target)
    # Block the old password right away with an unguessable hash so login
    # timing stays identical and older releases need no special case.
    user.password_hash = hash_password(secrets.token_urlsafe(32))
    user.choose_password = False
    now = now_ms()
    db.execute(
        update(AuthSession)
        .where(AuthSession.user_id == user.id, AuthSession.revoked_at.is_(None))
        .values(revoked_at=now)
    )
    ai_connections.end_all(db, user.id, now)
    link.used_at = now
    _use_up(db, user.id)
    activity.forget_devices(db, user.id)
    device, _ = activity.request_device(request)
    activity.record(db, user.id, "signed_out_everywhere", device=device, ip=client_ip(request))
    limits.forget(
        db,
        [
            (limits.SIGN_IN_ACCOUNT, user.email),
            (limits.PASSWORD_CHECK, str(user.id)),
            (limits.EMAILS_TO, user.email),
        ],
    )
    sent = mail.available()
    code = _new_reset_code(db, user) if sent else ""
    db.commit()
    _clear_cookie_if_owner(response, cookie_owner, user.id)
    if sent:
        _send(background, emails.reset_after_not_me(user.email, user.display_name, code, restored))
    return NotMeOut(email=user.email, restored_email=restored, reset_sent=sent)
