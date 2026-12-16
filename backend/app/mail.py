"""Sending email: the links of routers/account.py and its notices.

Three ways, chosen by HABITS_MAIL_PROVIDER (app/config.py):

- ``folder`` (development and tests): every email becomes a file in
  HABITS_MAIL_FOLDER, ``<time>-<purpose>.eml``, which any mail program opens.
- ``smtp`` (production): sent through the provider's SMTP server. Plain SMTP
  works with Resend, Postmark and Amazon SES alike, so changing provider is a
  change of settings, not of code.
- ``off``: nothing can be sent. The routes that need email answer 503 with
  MAIL_OFF; the production image starts like this until the server's .env
  names a provider.

Routes don't send while they answer: they hand the email to FastAPI's
background tasks, which run after the reply has gone out. So how long sending
takes can't tell anyone whether an address has an account, and a slow
provider doesn't hold up the reply. An email that can't be sent after a few
tries is logged (without its address or links) and dropped: the person can ask
for it again. Every email sent is counted against the day's allowance, and
every one dropped is counted for the watchdog (app/email_guard.py). Nothing about an email is stored, so the secret links in it
exist only in the email itself.
"""

import logging
import os
import smtplib
import ssl
import threading
import time
import uuid
from dataclasses import dataclass, field
from email.message import EmailMessage
from email.utils import format_datetime, make_msgid
from datetime import UTC, datetime
from pathlib import Path

from .config import get_settings

log = logging.getLogger("habits")

MAIL_OFF = "Email isn't set up on this server yet, so this can't be done right now."
# Waits between tries of one email, in seconds.
RETRY_WAITS = (2, 5)
SMTP_TIMEOUT = 10
_SMTP_SLOTS = threading.BoundedSemaphore(4)


@dataclass
class Email:
    to: str
    subject: str
    text: str
    html: str
    # A word for the file name and the log ("verify", "reset", ...).
    purpose: str = "notice"
    headers: dict[str, str] = field(default_factory=dict)


def available() -> bool:
    return get_settings().mail_provider != "off"


def _message(email: Email) -> EmailMessage:
    settings = get_settings()
    message = EmailMessage()
    message["From"] = settings.mail_from
    message["To"] = email.to
    message["Subject"] = email.subject
    message["Date"] = format_datetime(datetime.now(UTC))
    message["Message-ID"] = make_msgid(domain=settings.mail_from.rsplit("@", 1)[-1].strip("> ") or None)
    # Asks mail programs not to send "out of office" replies to a no-reply address.
    message["Auto-Submitted"] = "auto-generated"
    for name, value in email.headers.items():
        message[name] = value
    # Quoted-printable: readable in the raw file, and the same in every case.
    message.set_content(email.text, cte="quoted-printable")
    message.add_alternative(email.html, subtype="html", cte="quoted-printable")
    return message


def _to_folder(message: EmailMessage, purpose: str) -> None:
    folder = Path(get_settings().mail_folder)
    folder.mkdir(parents=True, exist_ok=True)
    name = f"{time.time_ns()}-{purpose}-{uuid.uuid4().hex[:6]}"
    partial = folder / f"{name}.part"
    partial.write_bytes(message.as_bytes())
    # Renamed when complete, so a reader never sees half an email.
    os.replace(partial, folder / f"{name}.eml")


def _by_smtp(message: EmailMessage) -> None:
    settings = get_settings()
    context = ssl.create_default_context()
    if settings.smtp_security == "ssl":
        server: smtplib.SMTP = smtplib.SMTP_SSL(
            settings.smtp_host, settings.smtp_port, timeout=SMTP_TIMEOUT, context=context
        )
    else:
        server = smtplib.SMTP(settings.smtp_host, settings.smtp_port, timeout=SMTP_TIMEOUT)
    with server:
        if settings.smtp_security == "starttls":
            server.starttls(context=context)
        if settings.smtp_username:
            server.login(settings.smtp_username, settings.smtp_password)
        server.send_message(message)


def send(email: Email) -> bool:
    """Send one email, trying a few times. Never raises; True if it went."""
    from . import email_guard  # it counts through the database, which imports more

    provider = get_settings().mail_provider
    if provider == "off":
        return False
    message = _message(email)
    for attempt in range(len(RETRY_WAITS) + 1):
        try:
            if provider == "folder":
                _to_folder(message, email.purpose)
            else:
                with _SMTP_SLOTS:
                    _by_smtp(message)
            email_guard.record_sent(email.purpose)
            return True
        except (OSError, smtplib.SMTPException) as error:
            # No address and no links in the log: only what kind of email failed.
            log.warning("email %r not sent (try %d): %s", email.purpose, attempt + 1, type(error).__name__)
            if isinstance(error, smtplib.SMTPRecipientsRefused | smtplib.SMTPAuthenticationError):
                break  # trying again won't help
            if attempt < len(RETRY_WAITS):
                time.sleep(RETRY_WAITS[attempt])
    log.error("email %r dropped after failed tries", email.purpose)
    email_guard.record_failed(email.purpose)
    return False
