from __future__ import annotations

import asyncio
import json
import secrets
from typing import Any

from fastapi import WebSocket


class RelayHub:
    """Tracks live outbound WebSocket connections from PC Host Agents and Android clients."""

    def __init__(self) -> None:
        self._agents: dict[str, WebSocket] = {}
        self._agent_accounts: dict[str, str] = {}
        self._clients: dict[str, set[WebSocket]] = {}
        self._pending: dict[str, asyncio.Future[dict[str, Any]]] = {}
        self._lock = asyncio.Lock()

    async def register_agent(self, device_id: str, account_email: str, ws: WebSocket) -> None:
        async with self._lock:
            prev = self._agents.get(device_id)
            self._agents[device_id] = ws
            self._agent_accounts[device_id] = account_email.strip().lower()
        if prev is not None and prev is not ws:
            try:
                await prev.close(code=1000, reason="Replaced by new connection")
            except Exception:  # noqa: BLE001
                pass

    async def unregister_agent(self, device_id: str, ws: WebSocket) -> bool:
        async with self._lock:
            if self._agents.get(device_id) is ws:
                del self._agents[device_id]
                self._agent_accounts.pop(device_id, None)
                return True
        return False

    def is_online(self, device_id: str) -> bool:
        return device_id in self._agents

    def online_count(self) -> int:
        return len(self._agents)

    async def register_client(self, account_email: str, ws: WebSocket) -> None:
        key = account_email.strip().lower()
        async with self._lock:
            self._clients.setdefault(key, set()).add(ws)

    async def unregister_client(self, account_email: str, ws: WebSocket) -> None:
        key = account_email.strip().lower()
        async with self._lock:
            group = self._clients.get(key)
            if group:
                group.discard(ws)
                if not group:
                    del self._clients[key]

    async def broadcast_to_account(self, account_email: str, message: dict[str, Any]) -> None:
        key = account_email.strip().lower()
        async with self._lock:
            targets = list(self._clients.get(key, set()))
        if not targets:
            return
        payload = json.dumps(message, separators=(",", ":"))
        dead: list[WebSocket] = []
        for ws in targets:
            try:
                await ws.send_text(payload)
            except Exception:  # noqa: BLE001
                dead.append(ws)
        if dead:
            async with self._lock:
                group = self._clients.get(key)
                if group:
                    for ws in dead:
                        group.discard(ws)

    async def call_agent_rpc(
        self,
        device_id: str,
        provider: str,
        method: str,
        payload: dict[str, Any],
        timeout_seconds: float = 20.0,
    ) -> dict[str, Any]:
        ws = self._agents.get(device_id)
        if ws is None:
            return {"ok": False, "error": "Device is offline"}

        request_id = f"r_{secrets.token_hex(6)}"
        loop = asyncio.get_running_loop()
        fut: asyncio.Future[dict[str, Any]] = loop.create_future()
        self._pending[request_id] = fut

        envelope = {
            "t": "req",
            "id": request_id,
            "provider": provider,
            "m": method,
            "d": payload,
        }
        try:
            await ws.send_text(json.dumps(envelope, separators=(",", ":")))
            result = await asyncio.wait_for(fut, timeout=timeout_seconds)
            return result
        except asyncio.TimeoutError:
            return {"ok": False, "error": f"Device timed out after {timeout_seconds:.0f}s"}
        except Exception as exc:  # noqa: BLE001
            return {"ok": False, "error": f"Failed to reach device: {exc}"}
        finally:
            self._pending.pop(request_id, None)

    def resolve_rpc(self, request_id: str, message: dict[str, Any]) -> None:
        fut = self._pending.get(request_id)
        if fut and not fut.done():
            if message.get("ok"):
                fut.set_result({"ok": True, "data": message.get("d", {})})
            else:
                fut.set_result({"ok": False, "error": message.get("e", "Unknown agent error")})
