"""App version check (the review's feature F5).

The apps name themselves on every request with the header
``X-Habits-Client: <platform>/<version>``, e.g. ``android/1.1.0+2`` or
``web/1.1.0``. The server serves each platform from a minimum version on
(``min_android_version`` / ``min_web_version`` in app/config.py) and answers
anything older with 426 "Update required":

    {"detail": "Update required. ...", "code": "app_outdated",
     "platform": "android", "min_version": "1.1.0"}

A phone app from before this check sends no header at all. It is treated as
outdated (its sign-in or session says it is the Android app), so it can never
sync with a protocol it doesn't understand. Browsers are only checked when they
send the header: plain links such as the export downloads can't send one.
Other clients (scripts, ``platform: other``) aren't checked.

Rule for changes: once released, sync and API changes must keep working with
every app version at or above the minimum. When a change can't, raise the
minimum in app/config.py in the same change (backend/AGENTS.md).
"""

import re

from fastapi import Request
from fastapi.responses import JSONResponse

from .config import get_settings

CLIENT_HEADER = "x-habits-client"
_CLIENT = re.compile(r"^(?P<platform>[a-z]+)/(?P<version>\d{1,6}(?:\.\d{1,6}){0,2})(?:\+\d{1,9})?$")

MESSAGES = {
    "android": "Update required. Install the latest version of Habits Pen to keep syncing.",
    "web": "Update required. Reload the page to get the latest version of Habits Pen.",
}


class AppOutdated(Exception):
    def __init__(self, platform: str, minimum: str) -> None:
        super().__init__(platform)
        self.platform = platform
        self.minimum = minimum


def _numbers(version: str) -> tuple[int, int, int]:
    parts = [int(p) for p in version.split(".")]
    return tuple((parts + [0, 0, 0])[:3])  # type: ignore[return-value]


def minimum_for(platform: str) -> str | None:
    settings = get_settings()
    return {"android": settings.min_android_version, "web": settings.min_web_version}.get(platform)


def check(request: Request, platform: str) -> None:
    """Raise AppOutdated if this request comes from a too old app.

    ``platform`` is what the caller is known to be: the platform of its
    session, or the one it signs in as.
    """
    match = _CLIENT.match(request.headers.get(CLIENT_HEADER, "").strip())
    if match is not None:
        if platform == "android" and match["platform"] != "android":
            raise AppOutdated("android", minimum_for("android") or "")
        platform = match["platform"]
        minimum = minimum_for(platform)
        if minimum is not None and _numbers(match["version"]) < _numbers(minimum):
            raise AppOutdated(platform, minimum)
        return
    # No (readable) header: only the old phone app does that.
    if platform == "android":
        raise AppOutdated(platform, minimum_for(platform) or "")


def require_android(request: Request, version: str) -> None:
    """Raise AppOutdated if this request comes from a phone app older than
    ``version``, for a feature only newer apps can handle (an app without the
    header never gets this far: ``check`` refuses it)."""
    match = _CLIENT.match(request.headers.get(CLIENT_HEADER, "").strip())
    if match is not None and match["platform"] == "android" and _numbers(match["version"]) < _numbers(version):
        raise AppOutdated("android", version)


def outdated_reply(_: Request, error: AppOutdated) -> JSONResponse:
    return JSONResponse(
        status_code=426,
        content={
            "detail": MESSAGES.get(error.platform, MESSAGES["android"]),
            "code": "app_outdated",
            "platform": error.platform,
            "min_version": error.minimum,
        },
    )
