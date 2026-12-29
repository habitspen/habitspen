"""The emails the server sends, in plain words.

Each one is written once as a list of parts (paragraphs and at most one
button) and comes out both as plain text and as simple HTML, so the two never
say different things. Links point at the web app (HABITS_PUBLIC_URL); a
link's secret goes after "#", so it never reaches a server log, not even
nginx's: the page reads it and sends it in a request body.
"""

import html
from datetime import UTC, datetime
from urllib.parse import urlsplit

from .config import get_settings
from .mail import Email
from .schemas import one_line

# Parts of an email.
P = "p"  # a paragraph
BUTTON = "button"  # (BUTTON, label, url): a button in HTML, the bare link in text
SMALL = "small"  # a quieter paragraph
CODE = "code"  # (CODE, digits): a 6-digit code, large and spaced in HTML, on its own line in text


def _url(path: str, token: str | None = None) -> str:
    base = get_settings().public_url.rstrip("/")
    return f"{base}{path}" + (f"#{token}" if token else "")


def _site() -> str:
    return urlsplit(get_settings().public_url).netloc or get_settings().public_url


def _hours(hours: int) -> str:
    return "1 hour" if hours == 1 else f"{hours} hours"


def _days(days: int) -> str:
    return "1 day" if days == 1 else f"{days} days"


def _minutes(minutes: int) -> str:
    if minutes % 60 == 0:
        return _hours(minutes // 60)
    return "1 minute" if minutes == 1 else f"{minutes} minutes"


def _hello(name: str) -> str:
    clean = one_line(name)
    return f"Hi {clean}," if clean else "Hi,"


def _build(to: str, subject: str, parts: list[tuple], purpose: str) -> Email:
    footer = f"Habits Pen · {_site()}. This address doesn't receive replies."
    text_lines: list[str] = []
    html_parts: list[str] = []
    for part in parts:
        kind = part[0]
        if kind == CODE:
            digits = part[1]
            text_lines.append(f"    {digits}")
            html_parts.append(
                '<p style="margin:24px 0;text-align:center"><span style="display:inline-block;padding:14px 22px;'
                "border-radius:12px;background:#F4F4F5;border:1px solid #E4E4E7;color:#0A0A0A;"
                "font-family:'SFMono-Regular',Menlo,Consolas,'Liberation Mono',monospace;font-size:30px;"
                f'font-weight:700;letter-spacing:10px">{html.escape(digits)}</span></p>'
            )
        elif kind == BUTTON:
            _, label, url = part
            text_lines.append(f"{label}:\n{url}")
            html_parts.append(
                '<p style="margin:28px 0"><a href="{url}" style="background:#0A0A0A;color:#FFFFFF;'
                "padding:14px 22px;border-radius:999px;text-decoration:none;font-weight:600;"
                'display:inline-block">{label}</a></p>'
                '<p style="margin:0 0 20px;color:#525252;font-size:14px">Or paste this link into your browser:'
                '<br><a href="{url}" style="color:#C2410C;word-break:break-all">{url}</a></p>'.format(
                    url=html.escape(url, quote=True), label=html.escape(label)
                )
            )
        else:
            text = part[1]
            text_lines.append(text)
            style = "color:#525252;font-size:14px" if kind == SMALL else "color:#0A0A0A"
            html_parts.append(f'<p style="margin:0 0 16px;{style}">{html.escape(text)}</p>')
    text = "\n\n".join(text_lines) + f"\n\n--\n{footer}\n"
    body = (
        '<!doctype html><html><body style="margin:0;padding:24px;background:#FFFFFF;color:#0A0A0A;'
        "font-family:-apple-system,'Segoe UI',Roboto,Helvetica,Arial,sans-serif;font-size:16px;line-height:1.5\">"
        '<div style="max-width:520px;margin:0 auto;background:#FFFFFF;border:1px solid #E4E4E7;'
        'border-radius:16px;padding:32px">'
        f"{''.join(html_parts)}"
        '<p style="margin:28px 0 0;padding-top:16px;border-top:1px solid #E4E4E7;color:#525252;font-size:14px">'
        f"{html.escape(footer)}</p>"
        "</div></body></html>"
    )
    return Email(to=to, subject=subject, text=text, html=body, purpose=purpose)


def verify(to: str, token: str) -> Email:
    """The confirmation of a sign-up. No name: whoever typed this address in
    chose it, and it may not be the person who reads this (app/email_guard.py)."""
    settings = get_settings()
    return _build(
        to,
        "Confirm your email for Habits Pen",
        [
            (P, "Hi,"),
            (P, "Welcome to Habits Pen! Confirm that this is your email address and your account is ready to use."),
            (BUTTON, "Confirm my email", _url("/verify-email", token)),
            (
                P,
                f"The link works for {_hours(settings.verify_link_hours)}. If it runs out, log in and "
                "ask for a new one.",
            ),
            (
                SMALL,
                "Didn't sign up for Habits Pen? Someone typed in your address. Tell us here, and we delete the "
                f"sign-up and send this address no more sign-up emails for {_days(settings.refused_signup_block_days)}: "
                f"{_url('/not-signed-up', token)}",
            ),
            (
                SMALL,
                "Or simply ignore this email: an account that is never confirmed is removed after "
                f"{_days(settings.unverified_account_days)}.",
            ),
        ],
        "verify",
    )


def _code_works() -> str:
    settings = get_settings()
    return (
        f"The code works for {_minutes(settings.reset_code_minutes)}, and only the newest one you asked for. "
        f"After {settings.reset_code_tries} wrong tries it stops working: then ask for a new one."
    )


def reset(to: str, name: str, code: str) -> Email:
    """A 6-digit code to choose a new password (the owner's choice: a code,
    not a link). The code starts the subject, so a phone's notification
    shows it."""
    return _build(
        to,
        f"{code} is your Habits Pen code",
        [
            (P, _hello(name)),
            (
                P,
                "Someone asked to reset the password of your Habits Pen account. To choose a new one, "
                "enter this code where you asked for it:",
            ),
            (CODE, code),
            (
                P,
                f"{_code_works()} Setting a new password signs you out on every device; then log in again "
                "with the new one.",
            ),
            (
                SMALL,
                "No box for a code in your Habits Pen app? Update the app, or reset your password on the web: "
                f"{_url('/forgot-password')}",
            ),
            (
                SMALL,
                "Didn't ask for this? Then ignore this email and don't share the code. Your password stays as it is.",
            ),
        ],
        "reset",
    )


def email_change(to: str, token: str) -> Email:
    """No name: the account's owner can type in anyone's address."""
    return _build(
        to,
        "Confirm your new email address for Habits Pen",
        [
            (P, "Hi,"),
            (P, "You asked to use this address for your Habits Pen account. To confirm it, open this link:"),
            (BUTTON, "Confirm my new email", _url("/confirm-email", token)),
            (
                P,
                f"The link works for {_hours(get_settings().email_change_link_hours)}. Until you confirm, "
                "your account keeps using its current address.",
            ),
            (SMALL, "Didn't ask for this? Then ignore this email. Nothing changes without the confirmation."),
        ],
        "email-change",
    )


def email_change_notice(to: str, name: str, new_email: str) -> Email:
    return _build(
        to,
        "Your Habits Pen email address is about to change",
        [
            (P, _hello(name)),
            (
                P,
                f"Someone logged in to your Habits Pen account asked to change its email address to {new_email}. "
                "It changes only once it is confirmed from that address.",
            ),
            (P, "If this was you, there's nothing to do here."),
            (
                P,
                "If it wasn't you, change your password in Settings now. That cancels the change and "
                "signs out every other device.",
            ),
        ],
        "email-change-notice",
    )


def email_taken(to: str) -> Email:
    return _build(
        to,
        "About your Habits Pen account",
        [
            (P, "Hi,"),
            (
                P,
                "Someone logged in to a Habits Pen account asked to move it to this email address. This address "
                "already has its own Habits Pen account, so nothing was changed.",
            ),
            (
                SMALL,
                "If this was you, use a different address, or delete one of the two accounts first. "
                "If it wasn't, you don't need to do anything.",
            ),
        ],
        "email-taken",
    )


def email_changed(to: str, name: str, new_email: str, not_me_token: str | None) -> Email:
    """To the address the account had until now. Without a token: the account
    went back to an earlier address, and this one can't take it back."""
    if not_me_token is None:
        return _build(
            to,
            "Your Habits Pen email address was changed",
            [
                (P, _hello(name)),
                (
                    P,
                    f"Your Habits Pen account uses {new_email} again, an address it had before. This address won't get "
                    "emails about it anymore, and you log in with the other one.",
                ),
                (P, f"If this was you, there's nothing to do. If it wasn't, write to us: {_url('/help')}"),
            ],
            "email-changed",
        )
    return _build(
        to,
        "Your Habits Pen email address was changed",
        [
            (P, _hello(name)),
            (
                P,
                f"Your Habits Pen account now uses {new_email}. This address won't get emails about it anymore, "
                "and you log in with the new one.",
            ),
            (P, "If this was you, there's nothing to do."),
            (
                P,
                "If it wasn't you, someone else may know your password. This link blocks the current password, "
                "signs out every device, puts this address back on the account and sends a 6-digit code to "
                "choose a new password:",
            ),
            (BUTTON, "This wasn't me", _url("/not-me", not_me_token)),
            (SMALL, f"The link works for {_days(get_settings().not_me_link_days)}."),
        ],
        "email-changed",
    )


def delete_link(to: str, name: str, token: str) -> Email:
    return _build(
        to,
        "Delete your Habits Pen account",
        [
            (P, _hello(name)),
            (P, "Someone asked to delete the Habits Pen account for this email address. To delete it, open this link:"),
            (BUTTON, "Delete my account", _url("/delete-account", token)),
            (
                P,
                "Deleting removes your habits, your log, your habit notes and the account itself, and signs out "
                "every device. It can't be undone. Copies in the server's encrypted backups disappear "
                "within 32 days.",
            ),
            (
                P,
                f"The link works once, for {_minutes(get_settings().delete_link_minutes)}, and asks you to "
                "confirm once more. Want a copy of your data first? Log in and export it from Settings "
                "before you delete.",
            ),
            (SMALL, "Didn't ask for this? Then ignore this email. Nothing is deleted without the confirmation."),
        ],
        "delete",
    )


def stamp(when_ms: int) -> str:
    """'20 November 2026 at 14:05 UTC': the server can't know the reader's
    time zone, so it says which one it uses."""
    when = datetime.fromtimestamp(when_ms / 1000, UTC)
    return f"{when.day} {when:%B %Y} at {when:%H:%M} UTC"


def deleted(to: str, name: str, when_ms: int) -> Email:
    stamp_ = stamp(when_ms)
    return _build(
        to,
        "Your Habits Pen account was deleted",
        [
            (P, _hello(name)),
            (
                P,
                f"Your Habits Pen account and everything in it were deleted on {stamp_}. Every device was "
                "signed out, and phones remove their copy the next time they connect.",
            ),
            (P, "Copies in the server's encrypted backups disappear within 32 days."),
            (SMALL, f"Thanks for using Habits Pen. You're welcome back any time: {_url('/signup')}"),
        ],
        "deleted",
    )


# ---------------------------------------------------------------- security emails (app/activity.py)


def _not_me(token: str, what: str) -> list[tuple]:
    return [
        (P, "If this was you, there's nothing to do."),
        (
            P,
            f"If it wasn't you, {what} This link blocks the current password, signs out every device and sends "
            "a 6-digit code to choose a new password:",
        ),
        (BUTTON, "This wasn't me", _url("/not-me", token)),
        (SMALL, f"The link works for {_days(get_settings().not_me_link_days)}."),
    ]


def new_sign_in(to: str, name: str, device: str, address: str, when_ms: int, not_me_token: str) -> Email:
    clean_address = one_line(address)
    where = f" from the address {clean_address}" if clean_address else ""
    clean_device = one_line(device) or "an unknown device"
    return _build(
        to,
        "New log-in to your Habits Pen account",
        [
            (P, _hello(name)),
            (P, f"Your Habits Pen account was logged in to on a new device: {clean_device}{where}, "
                f"on {stamp(when_ms)}."),
            *_not_me(not_me_token, "someone else knows your password."),
        ],
        "new-sign-in",
    )


def password_changed(to: str, name: str, when_ms: int, by_link: bool, not_me_token: str) -> Email:
    how = "with a code sent to this address" if by_link else "in Settings"
    return _build(
        to,
        "Your Habits Pen password was changed",
        [
            (P, _hello(name)),
            (P, f"The password of your Habits Pen account was changed {how}, on {stamp(when_ms)}."),
            (P, "Any AI apps and access keys were disconnected. If you use them, connect them again in Settings."),
            *_not_me(not_me_token, "someone else got into your account."),
        ],
        "password-changed",
    )


def reset_after_not_me(to: str, name: str, code: str, restored_email: bool) -> Email:
    back = (
        " Your account's email address was changed back to this one." if restored_email else ""
    )
    return _build(
        to,
        f"{code} is your code to secure Habits Pen",
        [
            (P, _hello(name)),
            (
                P,
                "You said a change to your Habits Pen account wasn't you, so every device was signed out "
                "and your old password no longer works."
                f"{back} Now choose a new password, one you don't use anywhere else. Enter this code on the "
                "page where you pressed \u201cThis wasn\u2019t me\u201d:",
            ),
            (CODE, code),
            (
                P,
                f"{_code_works()} Closed that page? Ask for a new code on the log-in page "
                f"(\u201cForgot password?\u201d): {_url('/forgot-password')}",
            ),
        ],
        "reset",
    )


# ---------------------------------------------------------------- alerts for the owner (app/watchdog.py)


def alert(to: str, subject: str, body: str) -> Email:
    return _build(to, subject, [(P, line) for line in body.split("\n\n") if line.strip()], "alert")
