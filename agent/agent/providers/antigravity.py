from __future__ import annotations

import json
import os
import re
import secrets
import time
from pathlib import Path
from typing import Any

import httpx

from .base import AgentProvider

_SAFE_ID_RE = re.compile(r"^[A-Za-z0-9_-]{4,80}$")
_SAFE_PROJECT_NAME_RE = re.compile(r"^[A-Za-z0-9][A-Za-z0-9 ._-]{0,63}$")
_USER_REQ_RE = re.compile(r"<USER_REQUEST>\s*(.*?)\s*</USER_REQUEST>", re.DOTALL)


def load_projects_with_paths(projects_dir: Path | None = None) -> list[dict[str, str]]:
    """Lists existing Antigravity projects (id, name, folderPath) without touching config.json."""
    from urllib.parse import unquote, urlparse

    target = projects_dir or (Path.home() / ".gemini" / "config" / "projects")
    items: list[dict[str, str]] = []
    if not target.is_dir():
        return items
    for entry in sorted(target.glob("*.json")):
        try:
            data = json.loads(entry.read_text(encoding="utf-8"))
            name = str(data.get("name") or data.get("displayName") or data.get("title") or "").strip()
            if not name or name.startswith("swarm/") or name == "remote-connect-agent":
                continue
            folder_path = ""
            resources = (data.get("projectResources") or {}).get("resources") or []
            if resources and isinstance(resources[0], dict):
                raw_uri = str(resources[0].get("folderUri") or "")
                if raw_uri.startswith("file://"):
                    parsed = urlparse(raw_uri)
                    p = unquote(parsed.path or "")
                    if len(p) >= 3 and p[0] == "/" and p[2] == ":":
                        p = p[1:]
                    folder_path = p
            items.append({"id": entry.stem, "name": name, "folderPath": folder_path})
        except Exception:  # noqa: BLE001
            continue
    return items


def create_workspace_folder(name: str, parent_dir: str | None = None) -> dict[str, Any]:
    """
    Creates a new project folder on the host PC under an explicitly selected parent directory
    (or the configured REMOTE_CONNECT_PROJECTS_ROOT / ~/Projects default).
    Does NOT write to Antigravity's restricted internal config/project APIs.
    """
    clean_name = name.strip()
    if not _SAFE_PROJECT_NAME_RE.match(clean_name) or ".." in clean_name:
        raise ValueError("Invalid project name. Use letters, numbers, spaces, '-', '_', or '.'.")

    if parent_dir and parent_dir.strip():
        root = Path(parent_dir.strip()).expanduser().resolve()
    else:
        env_root = os.getenv("REMOTE_CONNECT_PROJECTS_ROOT", "").strip()
        if env_root:
            root = Path(env_root).expanduser().resolve()
        else:
            existing = [Path(p["folderPath"]).parent for p in load_projects_with_paths() if p.get("folderPath")]
            root = existing[0].resolve() if existing else (Path.home() / "Projects").resolve()

    target = (root / clean_name).resolve()
    if root not in target.parents:
        raise ValueError("Target folder must be inside the selected parent directory.")
    target.mkdir(parents=True, exist_ok=True)
    return {
        "name": clean_name,
        "folderPath": str(target),
        "created": True,
        "note": "Folder created on host PC. Antigravity blocks external CreateProject calls (HTTP 403), so open this folder once in Antigravity on the host PC to add it to the desktop sidebar.",
    }


def _utc_now_iso() -> str:
    return time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())


def _extract_user_text(raw_content: str) -> str:
    match = _USER_REQ_RE.search(raw_content)
    text = match.group(1) if match else raw_content
    return text.strip()


def load_project_names(projects_dir: Path | None = None) -> dict[str, str]:
    """Reads only project display names from ~/.gemini/config/projects/*.json."""
    target = projects_dir or (Path.home() / ".gemini" / "config" / "projects")
    names: dict[str, str] = {}
    if not target.is_dir():
        return names
    try:
        for entry in target.glob("*.json"):
            try:
                data = json.loads(entry.read_text(encoding="utf-8"))
                name = str(data.get("name") or data.get("displayName") or data.get("title") or "").strip()
                if name:
                    names[entry.stem] = name
            except Exception:  # noqa: BLE001
                continue
    except Exception:  # noqa: BLE001
        pass
    return names


def read_transcript_messages(
    conversation_id: str,
    brain_dir: Path | None = None,
    limit: int = 80,
) -> list[dict[str, str]]:
    """
    Reads clean user/assistant messages from the user's local Antigravity
    transcript.jsonl for the given conversation ID.
    """
    if not _SAFE_ID_RE.match(conversation_id):
        raise ValueError("Invalid conversation ID")
    base = brain_dir or (Path.home() / ".gemini" / "antigravity" / "brain")
    transcript_path = base / conversation_id / ".system_generated" / "logs" / "transcript.jsonl"
    if not transcript_path.is_file():
        return []
    messages: list[dict[str, str]] = []
    safe_limit = max(1, min(150, int(limit)))
    try:
        with transcript_path.open("r", encoding="utf-8", errors="replace") as fh:
            for line in fh:
                line = line.strip()
                if not line:
                    continue
                try:
                    item = json.loads(line)
                except ValueError:
                    continue
                kind = item.get("type")
                created_at = str(item.get("created_at") or "")
                content = str(item.get("content") or "").strip()
                if not content:
                    continue
                if kind == "USER_INPUT":
                    clean = _extract_user_text(content)
                    if clean:
                        messages.append({"role": "user", "text": clean, "createdAt": created_at})
                elif kind == "PLANNER_RESPONSE":
                    messages.append({"role": "assistant", "text": content, "createdAt": created_at})
    except Exception:  # noqa: BLE001
        return []
    return messages[-safe_limit:]


class AntigravityProvider(AgentProvider):
    """
    Supports two modes:
    - 'live': Calls Antigravity's documented ConversationService Connect HTTP+JSON API
      using ANTIGRAVITY_LS_ADDRESS and ANTIGRAVITY_CSRF_TOKEN, enriches project names
      from ~/.gemini/config/projects/*.json, and reads conversation transcripts from
      ~/.gemini/antigravity/brain/<id>/.system_generated/logs/transcript.jsonl.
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
                "metadata": {
                    "createTime": _utc_now_iso(),
                    "projectId": "demo-proj-1",
                    "projectName": "RemoteConnectDemo",
                    "tags": ["mobile", "api"],
                },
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
                "metadata": {
                    "createTime": _utc_now_iso(),
                    "projectId": "demo-proj-1",
                    "projectName": "RemoteConnectDemo",
                    "tags": ["backend"],
                },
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
            if method == "GetConversationTranscript":
                cid = str(payload.get("conversationId") or "").strip()
                limit = int(payload.get("limit") or 80)
                messages = read_transcript_messages(cid, limit=limit)
                return {"conversationId": cid, "messages": messages}
            if method == "ListProjects":
                return {"projects": load_projects_with_paths()}
            if method == "CreateProjectFolder":
                return create_workspace_folder(
                    name=str(payload.get("name") or ""),
                    parent_dir=payload.get("parentDir"),
                )
            if method == "ListModels":
                return await self._list_models_live()
            if method == "SendMessage":
                return await self._send_message_live(payload)
            result = await self._call_live(method, payload)
            if method == "ListConversations":
                self._enrich_projects(result.get("conversations") or [])
            elif method == "GetConversation" and isinstance(result, dict):
                self._enrich_projects([result.get("conversation") or result])
            return result
        return self._handle_mock(method, payload)

    @staticmethod
    def _enrich_projects(conversations: list[dict[str, Any]]) -> None:
        names = load_project_names()
        for conv in conversations:
            if not isinstance(conv, dict):
                continue
            meta = conv.setdefault("metadata", {})
            pid = str(meta.get("projectId") or "").strip()
            if pid and not meta.get("projectName"):
                if pid in names:
                    meta["projectName"] = names[pid]
                elif pid == "outside-of-project":
                    meta["projectName"] = "General"

    async def _list_all_live(self, payload: dict[str, Any]) -> dict[str, Any]:
        base_payload = {k: v for k, v in payload.items() if k not in ("fetchAll", "pageToken")}
        base_payload["pageSize"] = min(100, max(1, int(base_payload.get("pageSize") or 100)))
        all_items: list[dict[str, Any]] = []
        seen_ids: set[str] = set()
        page_token: str | None = None
        for _ in range(5):  # cap at 500 conversations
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
        self._enrich_projects(all_items)
        return {"conversations": all_items, "nextPageToken": "", "mode": "live"}

    async def _call_ls(self, method: str, payload: dict[str, Any]) -> dict[str, Any]:
        url = f"http://{self.ls_address}/exa.language_server_pb.LanguageServerService/{method}"
        headers = {
            "Content-Type": "application/json",
            "Connect-Protocol-Version": "1",
            "x-codeium-csrf-token": self.csrf_token,
        }
        async with httpx.AsyncClient(timeout=20.0) as client:
            resp = await client.post(url, headers=headers, json=payload)
            resp.raise_for_status()
            return resp.json() if resp.text.strip() else {}

    async def _list_models_live(self) -> dict[str, Any]:
        fallback = [
            {"id": "flash_lite", "label": "Fast (flash_lite)"},
            {"id": "flash", "label": "Balanced (flash)"},
            {"id": "pro", "label": "Pro (pro)"},
        ]
        try:
            st = await self._call_ls("GetUserStatus", {})
            configs = (((st.get("userStatus") or {}).get("cascadeModelConfigData") or {}).get("clientModelConfigs")) or []
            models: list[dict[str, str]] = []
            for cfg in configs:
                label = str(cfg.get("label") or "").strip()
                m_obj = cfg.get("modelOrAlias") or {}
                model_id = str(m_obj.get("model") or m_obj.get("alias") or "").strip()
                if label and model_id:
                    models.append({"id": model_id, "label": label})
            return {"models": models or fallback}
        except Exception:  # noqa: BLE001
            return {"models": fallback}

    async def _send_message_live(self, payload: dict[str, Any]) -> dict[str, Any]:
        cid = str(payload.get("conversationId") or "").strip()
        text = str(payload.get("text") or "").strip()
        model_id = str(payload.get("model") or "").strip()
        if not _SAFE_ID_RE.match(cid):
            raise ValueError("Invalid conversation ID")
        if not text:
            raise ValueError("Message text cannot be empty")
        req: dict[str, Any] = {
            "cascadeId": cid,
            "items": [{"text": text}],
        }
        if model_id:
            req["cascadeConfig"] = {
                "plannerConfig": {
                    "requestedModel": {"model": model_id}
                }
            }
        try:
            await self._call_ls("SendUserCascadeMessage", req)
        except httpx.HTTPStatusError as exc:
            # Retry without cascadeConfig if the model enum format isn't accepted by this version
            if model_id and exc.response is not None and exc.response.status_code == 400:
                req.pop("cascadeConfig", None)
                await self._call_ls("SendUserCascadeMessage", req)
            else:
                raise
        return {"ok": True, "conversationId": cid}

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
            return {"conversations": items, "nextPageToken": "", "mode": "mock"}

        if method == "GetConversation":
            cid = payload.get("conversationId")
            for c in self._mock_conversations:
                if c["id"] == cid:
                    return {"conversation": c}
            raise ValueError(f"Conversation not found: {cid}")

        if method == "ListProjects":
            return {
                "projects": [
                    {"id": "demo-proj-1", "name": "RemoteConnectDemo", "folderPath": "C:\\Projects\\RemoteConnectDemo"}
                ]
            }

        if method == "CreateProjectFolder":
            name = str(payload.get("name") or "").strip()
            if not _SAFE_PROJECT_NAME_RE.match(name):
                raise ValueError("Invalid project name")
            return {
                "name": name,
                "folderPath": f"C:\\Projects\\{name}",
                "created": True,
                "note": "Demo mode: simulated project folder creation.",
            }

        if method == "GetConversationTranscript":
            cid = str(payload.get("conversationId") or "")
            return {
                "conversationId": cid,
                "messages": [
                    {"role": "user", "text": "Demo mode: start the sidecar for live transcripts.", "createdAt": _utc_now_iso()},
                    {"role": "assistant", "text": "Once running in live mode, real chat messages appear here.", "createdAt": _utc_now_iso()},
                ],
            }

        if method == "ListModels":
            return {
                "models": [
                    {"id": "flash_lite", "label": "Fast (flash_lite)"},
                    {"id": "flash", "label": "Balanced (flash)"},
                    {"id": "pro", "label": "Pro (pro)"},
                ]
            }

        if method == "SendMessage":
            cid = str(payload.get("conversationId") or "")
            text = str(payload.get("text") or "").strip()
            if not text:
                raise ValueError("Message text cannot be empty")
            for c in self._mock_conversations:
                if c["id"] == cid:
                    c.setdefault("state", {})["summary"] = text
                    c["state"]["runState"] = "RUN_STATE_RUNNING"
                    c["state"]["updateTime"] = _utc_now_iso()
                    return {"ok": True, "conversationId": cid}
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
                    "projectId": str(payload.get("projectId") or ""),
                    "projectName": "RemoteConnectDemo",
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
