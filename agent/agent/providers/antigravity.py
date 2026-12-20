from __future__ import annotations

import os
import secrets
import time
from typing import Any

import httpx

from .base import AgentProvider


def _utc_now_iso() -> str:
    return time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())


class AntigravityProvider(AgentProvider):
    """
    Supports two modes:
    - 'live': Calls Antigravity's documented ConversationService Connect HTTP+JSON API
      using ANTIGRAVITY_LS_ADDRESS and ANTIGRAVITY_CSRF_TOKEN.
    - 'mock': Local in-memory demo conversations for testing the full Android -> Relay -> Agent loop.
    """

    name = "antigravity"

    def __init__(self, mode: str = "mock") -> None:
        self.mode = mode.lower()
        self.ls_address = os.getenv("ANTIGRAVITY_LS_ADDRESS", "").strip()
        self.csrf_token = os.getenv("ANTIGRAVITY_CSRF_TOKEN", "").strip()
        self._mock_conversations: list[dict[str, Any]] = [
            {
                "id": "conv_demo_1",
                "metadata": {"createTime": _utc_now_iso(), "tags": ["mobile", "api"]},
                "annotations": {
                    "title": "Build Remote Connect Android UI",
                    "pinned": True,
                    "starred": True,
                    "archived": False,
                    "tags": ["android"],
                },
                "state": {
                    "summary": "Implementing Chrome Remote Desktop–style device cards and account switcher.",
                    "runState": "RUN_STATE_RUNNING",
                    "updateTime": _utc_now_iso(),
                },
            },
            {
                "id": "conv_demo_2",
                "metadata": {"createTime": _utc_now_iso(), "tags": ["backend"]},
                "annotations": {
                    "title": "Optimize SQLite WAL heartbeats",
                    "pinned": False,
                    "starred": False,
                    "archived": False,
                    "tags": ["relay"],
                },
                "state": {
                    "summary": "Compacted heartbeat payload to cut bandwidth by ~65%.",
                    "runState": "RUN_STATE_IDLE",
                    "updateTime": _utc_now_iso(),
                },
            },
        ]

    @property
    def is_live_configured(self) -> bool:
        return self.mode == "live" and bool(self.ls_address) and bool(self.csrf_token)

    async def is_running(self) -> bool:
        if self.mode == "mock":
            return True
        if not self.is_live_configured:
            return False
        try:
            await self._call_live("ListConversations", {"pageSize": 1})
            return True
        except Exception:  # noqa: BLE001
            return False

    async def get_counts(self) -> tuple[int, int]:
        try:
            data = await self.handle_rpc(
                "ListConversations",
                {"pageSize": 100, "includeArchived": False, "fetchAll": True},
            )
            convs = data.get("conversations") or []
            active = sum(
                1 for c in convs if (c.get("state") or {}).get("runState") == "RUN_STATE_RUNNING"
            )
            return active, len(convs)
        except Exception:  # noqa: BLE001
            return 0, 0

    async def handle_rpc(self, method: str, payload: dict[str, Any]) -> dict[str, Any]:
        if self.mode == "live":
            if not self.is_live_configured:
                raise RuntimeError(
                    "Live mode requires ANTIGRAVITY_LS_ADDRESS and ANTIGRAVITY_CSRF_TOKEN environment variables."
                )
            if method == "ListConversations" and payload.get("fetchAll"):
                return await self._list_all_live(payload)
            return await self._call_live(method, payload)
        return self._handle_mock(method, payload)

    async def _list_all_live(self, payload: dict[str, Any]) -> dict[str, Any]:
        base_payload = {k: v for k, v in payload.items() if k not in ("fetchAll", "pageToken")}
        base_payload["pageSize"] = min(100, max(1, int(base_payload.get("pageSize") or 100)))
        all_items: list[dict[str, Any]] = []
        seen_ids: set[str] = set()
        page_token: str | None = None
        for _ in range(5):  # cap at 500 conversations to stay fast and bandwidth-friendly
            req_body = dict(base_payload)
            if page_token:
                req_body["pageToken"] = page_token
            resp = await self._call_live("ListConversations", req_body)
            for item in resp.get("conversations") or []:
                cid = str(item.get("id") or "")
                if cid and cid not in seen_ids:
                    seen_ids.add(cid)
                    all_items.append(item)
            next_token = str(resp.get("nextPageToken") or "").strip()
            if not next_token:
                break
            page_token = next_token
        return {"conversations": all_items, "nextPageToken": "", "mode": "live"}

    async def _call_live(self, method: str, payload: dict[str, Any]) -> dict[str, Any]:
        url = f"http://{self.ls_address}/product.v1.ConversationService/{method}"
        headers = {
            "Content-Type": "application/json",
            "Connect-Protocol-Version": "1",
            "x-antigravity-csrf-token": self.csrf_token,
        }
        async with httpx.AsyncClient(timeout=15.0) as client:
            resp = await client.post(url, headers=headers, json=payload)
            resp.raise_for_status()
            return resp.json() if resp.text.strip() else {}

    def _handle_mock(self, method: str, payload: dict[str, Any]) -> dict[str, Any]:
        if method == "ListConversations":
            include_archived = bool(payload.get("includeArchived", False))
            items = [
                c
                for c in self._mock_conversations
                if include_archived or not (c.get("annotations") or {}).get("archived", False)
            ]
            return {"conversations": items, "nextPageToken": ""}

        if method == "GetConversation":
            cid = payload.get("conversationId")
            for c in self._mock_conversations:
                if c["id"] == cid:
                    return {"conversation": c}
            raise ValueError(f"Conversation not found: {cid}")

        if method == "CreateConversation":
            cid = f"conv_{secrets.token_hex(4)}"
            now = _utc_now_iso()
            prompt_items = payload.get("prompt") or []
            prompt_text = ""
            if prompt_items and isinstance(prompt_items, list) and isinstance(prompt_items[0], dict):
                prompt_text = str(prompt_items[0].get("text", "")).strip()
            title = str(payload.get("title") or "").strip() or (
                prompt_text[:48] + ("..." if len(prompt_text) > 48 else "") if prompt_text else "New Conversation"
            )
            conv = {
                "id": cid,
                "metadata": {
                    "createTime": now,
                    "tags": list(payload.get("tags") or []),
                },
                "annotations": {
                    "title": title,
                    "pinned": False,
                    "starred": False,
                    "archived": False,
                    "tags": list(payload.get("tags") or []),
                },
                "state": {
                    "summary": prompt_text or "Ready for instructions.",
                    "runState": "RUN_STATE_RUNNING" if prompt_text else "RUN_STATE_IDLE",
                    "updateTime": now,
                },
            }
            self._mock_conversations.insert(0, conv)
            return {"conversation": conv}

        if method == "UpdateConversation":
            cid = payload.get("conversationId")
            updates = payload.get("annotations") or {}
            for c in self._mock_conversations:
                if c["id"] == cid:
                    ann = c.setdefault("annotations", {})
                    for key in ("title", "archived", "pinned", "starred", "tags", "conversationGroupId"):
                        if key in updates:
                            ann[key] = updates[key]
                    c.setdefault("state", {})["updateTime"] = _utc_now_iso()
                    return {"conversation": c}
            raise ValueError(f"Conversation not found: {cid}")

        if method == "DeleteConversation":
            cid = payload.get("conversationId")
            before = len(self._mock_conversations)
            self._mock_conversations = [c for c in self._mock_conversations if c["id"] != cid]
            if len(self._mock_conversations) == before:
                raise ValueError(f"Conversation not found: {cid}")
            return {}

        raise ValueError(f"Unsupported Antigravity RPC method: {method}")
