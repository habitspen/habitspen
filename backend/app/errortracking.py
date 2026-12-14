"""Error tracking with Sentry (the owner's choice: Sentry's hosted service, for
the server only). Off unless HABITS_SENTRY_DSN is set (production's .env).

A crash arrives in Sentry with its stack, the route, the request id (to find
its log lines) and the version, so it can be fixed without guessing. What
never leaves the server:

- nothing about the person: no user, no address, no cookies, no headers, no
  request body, no query string (``data_collection`` all off, and the request
  is cut down to its method and path here);
- no variables' values (``include_local_variables`` off: a password or a note
  can sit in a variable when something fails);
- no secret-looking text anywhere in the messages, the error's text or the
  breadcrumbs (app/logs.py's ``scrub``, which also cuts PostgreSQL's row
  details out of database errors).

No performance tracing: errors only, which keeps within the free plan.
tests/test_logs.py checks what would be sent.
"""

import logging
from typing import Any

from .config import get_settings
from .logs import scrub, scrub_value

log = logging.getLogger("habits")

_enabled = False


def _cut_request(request: dict[str, Any]) -> dict[str, Any]:
    url = str(request.get("url") or "").split("?", 1)[0].split("#", 1)[0]
    return {"method": request.get("method"), "url": url}


def scrub_event(event: dict[str, Any], _hint: dict[str, Any] | None = None) -> dict[str, Any]:
    """What may leave the server of an error report (Sentry's before_send)."""
    event.pop("user", None)
    event.pop("server_name", None)
    if isinstance(event.get("request"), dict):
        event["request"] = _cut_request(event["request"])
    for exception in (event.get("exception") or {}).get("values") or []:
        if isinstance(exception.get("value"), str):
            exception["value"] = scrub(exception["value"])
        for frame in (exception.get("stacktrace") or {}).get("frames") or []:
            frame.pop("vars", None)
    for key in ("message", "logentry", "extra", "breadcrumbs"):
        if key in event:
            event[key] = scrub_value(event[key])
    if isinstance(event.get("tags"), dict):
        event["tags"] = {key: value if key in ("request_id", "part") else scrub_value(value)
                         for key, value in event["tags"].items()}
    return event


def scrub_breadcrumb(crumb: dict[str, Any], _hint: dict[str, Any] | None = None) -> dict[str, Any]:
    data = crumb.get("data")
    if isinstance(data, dict) and "url" in data:
        data["url"] = str(data["url"]).split("?", 1)[0]
    return scrub_value(crumb)


def init(part: str, **options: Any) -> bool:
    """Start reporting errors for this part of the server ("api",
    "watchdog"), if a DSN is set. ``options`` are for the tests."""
    global _enabled
    settings = get_settings()
    dsn = options.pop("dsn", settings.sentry_dsn)
    if not dsn:
        return False
    import sentry_sdk

    sentry_sdk.init(
        dsn=dsn,
        environment=settings.sentry_environment,
        release=settings.release or None,
        # Nothing about the person or the request (this SDK's newer form of
        # send_default_pii=False), no variables' values, no query parameters.
        data_collection={
            "user_info": False,
            "cookies": {"mode": "off"},
            "http_headers": {"request": {"mode": "off"}},
            "http_bodies": [],
            "url_query_params": {"mode": "off"},
            "database_query_data": False,
            "stack_frame_variables": False,
        },
        include_local_variables=False,
        max_request_body_size="never",
        traces_sample_rate=None,
        before_send=scrub_event,
        before_breadcrumb=scrub_breadcrumb,
        max_breadcrumbs=30,
        **options,
    )
    sentry_sdk.set_tag("part", part)
    _enabled = True
    return True


def tag_request(request_id: str) -> None:
    if _enabled:
        import sentry_sdk

        sentry_sdk.set_tag("request_id", request_id)


def capture(error: BaseException) -> None:
    if _enabled:
        import sentry_sdk

        sentry_sdk.capture_exception(error)
