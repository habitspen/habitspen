"""Stateless Streamable HTTP MCP server mounted at /mcp.

The endpoint itself runs on the process's event loop, which serves everybody,
so it never waits for the database there: that happens in worker threads, as
in every other route. One account's calls also take turns (``_turn``), so an
account that is busy (a large import locks it for many seconds) can't use up
the threads and database connections the others need.
"""

import asyncio
import json
import threading
import time
from collections import Counter
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager
from typing import Any

from fastapi import APIRouter, Request, Response, status
from fastapi.concurrency import run_in_threadpool
from fastapi.responses import JSONResponse
from pydantic import ValidationError
from sqlalchemy.orm import Session

from ..deps import DbDep
from ..routers.mcp_settings import MCP_DISABLED
from ..schemas import describe
from ..security import Busy
from ..services import store
from .auth import McpAuth, authenticate_mcp, check_still_connected
from .tools import TOOLS, ToolError, ToolSpec, list_permitted_tools

router = APIRouter(tags=["mcp"])

SUPPORTED_PROTOCOL_VERSIONS = ("2025-06-18", "2025-03-26")
DEFAULT_PROTOCOL_VERSION = "2025-06-18"
SERVER_INFO = {"name": "Habits Pen", "version": "1.0.0"}
MCP_INSTRUCTIONS = (
    "Habits Pen tracks habits (check, percent, avoid), routines, daily scores, and journal entries. "
    "Tools enforce per-connection permissions and safety caps: max 32 habits or entries per batch, "
    "max 8 routines per batch, max 3 append-only journal entries per batch, and zero permanent delete tools."
)

_NO_STORE = {"Cache-Control": "no-store"}

# Tool calls of one account running at once in this process, how many more may
# wait for their turn, and for how long. A waiting call holds no thread and no
# database connection. These protect what each process has for itself (its
# threads, its connections: app/db.py), so they are counted per process.
CALLS_AT_ONCE = 2
CALLS_WAITING = 16
WAIT_SECONDS = 20.0
_LOOK_AGAIN_SECONDS = 0.05

_running: Counter[int] = Counter()
_waiting: Counter[int] = Counter()
_counting = threading.Lock()


def _start(user_id: int) -> bool:
    with _counting:
        if _running[user_id] >= CALLS_AT_ONCE:
            return False
        _running[user_id] += 1
        return True


def _change(counter: Counter[int], user_id: int, by: int) -> int:
    """The new count; an account at 0 isn't kept."""
    with _counting:
        counter[user_id] += by
        count = counter[user_id]
        if count <= 0:
            del counter[user_id]
        return count


@asynccontextmanager
async def _turn(user_id: int) -> AsyncIterator[None]:
    """One of the account's places for a tool call, waited for if they are all
    taken. Too many waiting, or none free in time: 503 "busy" (app/main.py)."""
    if not _start(user_id):
        try:
            if _change(_waiting, user_id, 1) > CALLS_WAITING:
                raise Busy()
            until = time.monotonic() + WAIT_SECONDS
            while not _start(user_id):
                if time.monotonic() > until:
                    raise Busy()
                await asyncio.sleep(_LOOK_AGAIN_SECONDS)
        finally:
            _change(_waiting, user_id, -1)
    try:
        yield
    finally:
        _change(_running, user_id, -1)


def _rpc_result(req_id: Any, result: dict[str, Any]) -> JSONResponse:
    return JSONResponse(
        {"jsonrpc": "2.0", "id": req_id, "result": result},
        headers=_NO_STORE,
    )


def _rpc_error(req_id: Any, code: int, message: str, http_status: int = status.HTTP_200_OK) -> JSONResponse:
    return JSONResponse(
        {"jsonrpc": "2.0", "id": req_id, "error": {"code": code, "message": message}},
        status_code=http_status,
        headers=_NO_STORE,
    )


def _tool_error(req_id: Any, message: str) -> JSONResponse:
    return _rpc_result(
        req_id,
        {
            "content": [{"type": "text", "text": message}],
            "isError": True,
        },
    )


def _tool_success(req_id: Any, data: dict[str, Any]) -> JSONResponse:
    return _rpc_result(
        req_id,
        {
            "content": [{"type": "text", "text": json.dumps(data, ensure_ascii=False)}],
            "structuredContent": data,
            "isError": False,
        },
    )


@router.get("/mcp")
@router.delete("/mcp")
def mcp_method_not_allowed() -> JSONResponse:
    return JSONResponse(
        {"detail": "Stateless Streamable HTTP MCP endpoint accepts POST requests only."},
        status_code=status.HTTP_405_METHOD_NOT_ALLOWED,
        headers={"Allow": "POST", **_NO_STORE},
    )


@router.post("/mcp")
async def mcp_endpoint(request: Request, db: DbDep) -> Response:
    auth: McpAuth = await run_in_threadpool(authenticate_mcp, request, db)

    raw = await request.body()
    try:
        payload = json.loads(raw)
    except (json.JSONDecodeError, UnicodeDecodeError):
        return _rpc_error(None, -32700, "Parse error: invalid JSON")

    if not isinstance(payload, dict) or payload.get("jsonrpc") != "2.0" or not isinstance(payload.get("method"), str):
        req_id = payload.get("id") if isinstance(payload, dict) else None
        return _rpc_error(req_id, -32600, "Invalid Request: expected JSON-RPC 2.0 object with string method")

    method: str = payload["method"]
    req_id = payload.get("id")
    params = payload.get("params")

    # Notifications (such as notifications/initialized) carry no id and return 202 Accepted.
    if method == "notifications/initialized" or (method.startswith("notifications/") and "id" not in payload):
        return Response(status_code=status.HTTP_202_ACCEPTED, headers=_NO_STORE)

    if method == "initialize":
        requested_version = params.get("protocolVersion") if isinstance(params, dict) else None
        version = requested_version if requested_version in SUPPORTED_PROTOCOL_VERSIONS else DEFAULT_PROTOCOL_VERSION
        return _rpc_result(
            req_id,
            {
                "protocolVersion": version,
                "capabilities": {"tools": {"listChanged": False}},
                "serverInfo": SERVER_INFO,
                "instructions": MCP_INSTRUCTIONS,
            },
        )

    if method == "ping":
        return _rpc_result(req_id, {})

    if method == "tools/list":
        tools = [] if auth.disabled else await run_in_threadpool(list_permitted_tools, auth)
        return _rpc_result(req_id, {"tools": tools})

    if method == "tools/call":
        if not isinstance(params, dict):
            return _rpc_error(req_id, -32602, "Invalid params: expected object")
        name = params.get("name")
        arguments = params.get("arguments", {})
        if not isinstance(name, str) or not name:
            return _rpc_error(req_id, -32602, "Invalid params: tool name is required")
        if arguments is None:
            arguments = {}
        if not isinstance(arguments, dict):
            return _rpc_error(req_id, -32602, "Invalid params: arguments must be an object")

        if auth.disabled:
            return _tool_error(req_id, MCP_DISABLED)

        tool = TOOLS.get(name)
        if tool is None:
            return _rpc_error(req_id, -32602, f"Unknown tool: {name}")

        if not auth.has_permission(tool.permission):
            return _tool_error(
                req_id,
                f"Permission denied: '{tool.permission_label}' is disabled for this connection in Habits Pen Settings.",
            )

        async with _turn(auth.user_id):
            return await run_in_threadpool(_call_tool, db, auth, req_id, tool, arguments)

    return _rpc_error(req_id, -32601, f"Method not found: {method}")


def _call_tool(db: Session, auth: McpAuth, req_id: Any, tool: ToolSpec, arguments: dict[str, Any]) -> JSONResponse:
    """One tool call, in a worker thread."""
    try:
        parsed = tool.input_model.model_validate(arguments)
    except ValidationError as err:
        return _tool_error(req_id, describe(err))

    try:
        if tool.read_only:
            db.connection(execution_options={"isolation_level": "REPEATABLE READ"})
        else:
            store.lock_user(db, auth.user_id)
        # It may have waited, for its turn or for the account's lock.
        check_still_connected(db, auth)
        result = tool.handler(db, auth, parsed)
        db.commit()
    except (ToolError, store.Rejected) as err:
        db.rollback()
        message = err.message if isinstance(err, store.Rejected) else str(err)
        return _tool_error(req_id, message)

    return _tool_success(req_id, result)
