from __future__ import annotations

import json
from typing import Any

from fastapi import FastAPI, Header, HTTPException, Query, WebSocket, WebSocketDisconnect, status
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel, Field

from .auth import verify_user_access
from .config import settings
from .db import RelayDatabase
from .hub import RelayHub

app = FastAPI(title="Remote Connect AI IDE Relay", version="1.0.0")
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=False,
    allow_methods=["*"],
    allow_headers=["*"],
)

db = RelayDatabase(settings.db_path)
hub = RelayHub()

ALLOWED_METHODS: dict[str, set[str]] = {
    "antigravity": {
        "ListConversations",
        "GetConversation",
        "GetConversationTranscript",
        "CreateConversation",
        "UpdateConversation",
        "DeleteConversation",
        "ListProjects",
        "CreateProjectFolder",
        "ListModels",
        "SendMessage",
    },
    "claude": {"GetStatus", "ListSessions", "CreatePrompt"},
    "vscode": {"GetStatus", "ListWorkspaces", "OpenWorkspace"},
    "cursor": {"GetStatus", "ListWorkspaces", "OpenWorkspace"},
}


class AccountRequest(BaseModel):
    email: str = Field(min_length=3, max_length=254)
    displayName: str | None = None
    avatarColor: str | None = None


class PairingCodeRequest(BaseModel):
    accountEmail: str = Field(min_length=3, max_length=254)


class PairDeviceRequest(BaseModel):
    code: str = Field(min_length=6, max_length=12)
    hostname: str = Field(min_length=1, max_length=128)
    osPlatform: str = Field(default="unknown", max_length=64)
    displayName: str | None = Field(default=None, max_length=128)
    agentVersion: str = Field(default="1.0.0", max_length=32)
    providers: list[str] = Field(default_factory=lambda: ["antigravity"])


class RenameDeviceRequest(BaseModel):
    displayName: str = Field(min_length=1, max_length=128)


class RpcRequest(BaseModel):
    provider: str = Field(default="antigravity")
    method: str
    payload: dict[str, Any] = Field(default_factory=dict)
    inputMode: str = Field(default="text")  # "text" or "voice"


def _attach_live_status(device: dict[str, Any]) -> dict[str, Any]:
    return {**device, "online": hub.is_online(device["id"])}


@app.get("/health")
async def health() -> dict[str, Any]:
    return {
        "ok": True,
        "service": "remote-connect-ai-ide-relay",
        "version": "1.0.0",
        "onlineDevices": hub.online_count(),
        "devAuthEnabled": settings.allow_dev_auth,
    }


@app.get("/api/config")
async def client_config() -> dict[str, Any]:
    """Server-controlled config fetched silently by the Android app on startup."""
    return {
        "relayUrl": settings.public_relay_url,
        "minAppVersion": settings.min_app_version,
        "announcement": settings.server_announcement,
    }


@app.get("/api/accounts")
async def list_accounts(authorization: str | None = Header(default=None)) -> dict[str, Any]:
    verified_email = verify_user_access(authorization)
    accounts = db.list_accounts()
    if verified_email and not settings.allow_dev_auth:
        accounts = [a for a in accounts if a["email"] == verified_email]
    online_by_account: dict[str, int] = {}
    for d in db.list_devices():
        if hub.is_online(d["id"]):
            online_by_account[d["accountEmail"]] = online_by_account.get(d["accountEmail"], 0) + 1
    result = [
        {
            "email": a["email"],
            "displayName": a["display_name"],
            "avatarColor": a["avatar_color"],
            "deviceCount": a["device_count"],
            "onlineCount": online_by_account.get(a["email"], 0),
            "lastUsedAt": a["last_used_at"],
        }
        for a in accounts
    ]
    return {"accounts": result}


@app.post("/api/accounts")
async def upsert_account(
    body: AccountRequest,
    authorization: str | None = Header(default=None),
) -> dict[str, Any]:
    verify_user_access(authorization, body.email)
    row = db.upsert_account(body.email, body.displayName, body.avatarColor)
    return {
        "account": {
            "email": row["email"],
            "displayName": row["display_name"],
            "avatarColor": row["avatar_color"],
            "lastUsedAt": row["last_used_at"],
        }
    }


@app.post("/api/pairing-codes")
async def create_pairing_code(
    body: PairingCodeRequest,
    authorization: str | None = Header(default=None),
) -> dict[str, Any]:
    verify_user_access(authorization, body.accountEmail)
    data = db.create_pairing_code(body.accountEmail, settings.pairing_ttl_seconds)
    return data


@app.post("/api/devices/pair")
async def pair_device(body: PairDeviceRequest) -> dict[str, Any]:
    result = db.exchange_pairing_code(
        raw_code=body.code,
        hostname=body.hostname,
        os_platform=body.osPlatform,
        display_name=body.displayName,
        agent_version=body.agentVersion,
        providers=body.providers,
    )
    if not result:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Invalid or expired pairing code",
        )
    device = db.get_device(result["deviceId"])
    if device:
        await hub.broadcast_to_account(
            device["accountEmail"],
            {"t": "device_paired", "device": _attach_live_status(device)},
        )
    return result


@app.get("/api/devices")
async def list_devices(
    accountEmail: str = Query(..., min_length=3),
    onlyRunning: bool = Query(default=False),
    authorization: str | None = Header(default=None),
) -> dict[str, Any]:
    verify_user_access(authorization, accountEmail)
    devices = [_attach_live_status(d) for d in db.list_devices(accountEmail)]
    if onlyRunning:
        devices = [d for d in devices if d["online"] and d["antigravityRunning"]]
    return {"devices": devices}


@app.patch("/api/devices/{device_id}")
async def rename_device(
    device_id: str,
    body: RenameDeviceRequest,
    authorization: str | None = Header(default=None),
) -> dict[str, Any]:
    existing = db.get_device(device_id)
    if not existing:
        raise HTTPException(status_code=404, detail="Device not found")
    verify_user_access(authorization, existing["accountEmail"])
    updated = db.rename_device(device_id, body.displayName)
    payload = _attach_live_status(updated)
    await hub.broadcast_to_account(existing["accountEmail"], {"t": "device_update", "device": payload})
    return {"device": payload}


@app.delete("/api/devices/{device_id}")
async def delete_device(
    device_id: str,
    authorization: str | None = Header(default=None),
) -> dict[str, Any]:
    existing = db.get_device(device_id)
    if not existing:
        raise HTTPException(status_code=404, detail="Device not found")
    verify_user_access(authorization, existing["accountEmail"])
    db.delete_device(device_id)
    await hub.broadcast_to_account(existing["accountEmail"], {"t": "device_deleted", "deviceId": device_id})
    return {"ok": True}


@app.post("/api/devices/{device_id}/rpc")
async def device_rpc(
    device_id: str,
    body: RpcRequest,
    authorization: str | None = Header(default=None),
) -> dict[str, Any]:
    device = db.get_device(device_id)
    if not device:
        raise HTTPException(status_code=404, detail="Device not found")
    verify_user_access(authorization, device["accountEmail"])

    allowed = ALLOWED_METHODS.get(body.provider)
    if not allowed or body.method not in allowed:
        raise HTTPException(status_code=400, detail=f"Unsupported method {body.provider}.{body.method}")

    res = await hub.call_agent_rpc(
        device_id=device_id,
        provider=body.provider,
        method=body.method,
        payload=body.payload,
        timeout_seconds=settings.rpc_timeout_seconds,
    )

    if body.method in ("CreateConversation", "CreatePrompt", "SendMessage", "UpdateConversation", "DeleteConversation"):
        prompt_text = None
        if body.method == "CreateConversation":
            items = body.payload.get("prompt") or []
            if items and isinstance(items, list) and isinstance(items[0], dict):
                prompt_text = items[0].get("text")
        elif body.method in ("CreatePrompt", "SendMessage"):
            prompt_text = body.payload.get("prompt") or body.payload.get("text")
        summary = None
        if res.get("ok"):
            conv = (res.get("data") or {}).get("conversation") or {}
            summary = (conv.get("state") or {}).get("summary") or body.payload.get("title")
        else:
            summary = res.get("error")
        db.add_history(
            account_email=device["accountEmail"],
            device_id=device_id,
            provider=body.provider,
            method=body.method,
            ok=bool(res.get("ok")),
            prompt_text=prompt_text,
            input_mode="voice" if body.inputMode == "voice" else "text",
            summary=summary,
        )

    if not res.get("ok"):
        raise HTTPException(status_code=502, detail=res.get("error", "RPC failed"))
    return {"ok": True, "data": res.get("data", {})}


@app.get("/api/history")
async def get_history(
    accountEmail: str = Query(..., min_length=3),
    deviceId: str | None = Query(default=None),
    limit: int = Query(default=50, ge=1, le=200),
    authorization: str | None = Header(default=None),
) -> dict[str, Any]:
    verify_user_access(authorization, accountEmail)
    return {"history": db.list_history(accountEmail, deviceId, limit)}


@app.websocket("/ws/agent")
async def ws_agent(ws: WebSocket) -> None:
    await ws.accept()
    device_id: str | None = None
    account_email: str | None = None
    try:
        raw = await ws.receive_text()
        auth_msg = json.loads(raw)
        if auth_msg.get("t") != "auth" or not auth_msg.get("token"):
            await ws.close(code=4001, reason="Expected auth frame")
            return

        device = db.get_device_by_token(str(auth_msg["token"]))
        if not device:
            await ws.close(code=4003, reason="Invalid device token")
            return

        device_id = device["id"]
        account_email = device["accountEmail"]
        await hub.register_agent(device_id, account_email, ws)

        updated = db.update_device_heartbeat(
            device_id=device_id,
            antigravity_running=bool(auth_msg.get("r", 0)),
            active_count=int(auth_msg.get("a", 0)),
            total_count=int(auth_msg.get("n", 0)),
            providers=list(auth_msg.get("p") or ["antigravity"]),
            hostname=auth_msg.get("host"),
            os_platform=auth_msg.get("os"),
            agent_version=auth_msg.get("ver"),
        )
        await ws.send_text(json.dumps({"t": "ack", "deviceId": device_id}, separators=(",", ":")))
        if updated:
            await hub.broadcast_to_account(
                account_email,
                {"t": "device_update", "device": {**updated, "online": True}},
            )

        while True:
            text = await ws.receive_text()
            msg = json.loads(text)
            msg_type = msg.get("t")
            if msg_type == "hb":
                updated = db.update_device_heartbeat(
                    device_id=device_id,
                    antigravity_running=bool(msg.get("r", 0)),
                    active_count=int(msg.get("a", 0)),
                    total_count=int(msg.get("n", 0)),
                    providers=list(msg.get("p") or ["antigravity"]),
                )
                if updated:
                    await hub.broadcast_to_account(
                        account_email,
                        {"t": "device_update", "device": {**updated, "online": True}},
                    )
            elif msg_type == "res" and msg.get("id"):
                hub.resolve_rpc(str(msg["id"]), msg)
            elif msg_type == "ping":
                await ws.send_text('{"t":"pong"}')
    except WebSocketDisconnect:
        pass
    except Exception:  # noqa: BLE001
        pass
    finally:
        if device_id and account_email:
            removed = await hub.unregister_agent(device_id, ws)
            if removed:
                device = db.get_device(device_id)
                if device:
                    await hub.broadcast_to_account(
                        account_email,
                        {"t": "device_update", "device": {**device, "online": False}},
                    )


@app.websocket("/ws/client")
async def ws_client(ws: WebSocket, accountEmail: str = Query(...)) -> None:
    await ws.accept()
    token = ws.query_params.get("token")
    try:
        verify_user_access(f"Bearer {token}" if token else None, accountEmail)
    except HTTPException:
        await ws.close(code=4003, reason="Unauthorized")
        return

    norm_email = accountEmail.strip().lower()
    await hub.register_client(norm_email, ws)
    try:
        devices = [_attach_live_status(d) for d in db.list_devices(norm_email)]
        await ws.send_text(json.dumps({"t": "snapshot", "devices": devices}, separators=(",", ":")))
        while True:
            text = await ws.receive_text()
            if text == '{"t":"ping"}' or text == "ping":
                await ws.send_text('{"t":"pong"}')
    except WebSocketDisconnect:
        pass
    finally:
        await hub.unregister_client(norm_email, ws)
