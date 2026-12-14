from collections.abc import Mapping
from typing import Any


class Refused(Exception):
    """A refusal the apps react to, not only show.

    Answered (app/main.py) as ``{"detail": sentence, "code": code}``: both apps
    show ``detail`` as they do every refusal, and act on ``code``, e.g.
    "email_unverified" (offer to send the confirmation again) or
    "account_deleted" (the phone removes its copy of the data). Older apps
    ignore the code and just show the sentence. ``extra`` adds fields of its
    own to the reply (a plan limit's ``limit`` and ``kind``).
    """

    def __init__(
        self,
        status: int,
        detail: str,
        code: str,
        headers: Mapping[str, str] | None = None,
        extra: Mapping[str, Any] | None = None,
    ) -> None:
        super().__init__(detail)
        self.status = status
        self.detail = detail
        self.code = code
        self.headers = dict(headers or {})
        self.extra = dict(extra or {})


class Rejected(Exception):
    """A change that breaks a rule (services/store.py). ``reason`` is a short
    code for programs (see schemas.Rejection), ``message`` a sentence for
    people. The REST routes answer it as an error, sync reports it for that
    row and saves the rest, MCP answers it as a tool error."""

    def __init__(self, reason: str, message: str) -> None:
        super().__init__(message)
        self.reason = reason
        self.message = message
