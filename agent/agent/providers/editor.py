from __future__ import annotations

import json
import os
import platform
import subprocess
from pathlib import Path
from typing import Any
from urllib.parse import unquote, urlparse

from ..ide_detect import find_cli
from ..process_check import detect_running_tools
from .base import AgentProvider


def _storage_json_path(folder_name: str) -> Path:
    system = platform.system().lower()
    if system == "windows":
        base = Path(os.getenv("APPDATA") or Path.home() / "AppData" / "Roaming")
    elif system == "darwin":
        base = Path.home() / "Library" / "Application Support"
    else:
        base = Path(os.getenv("XDG_CONFIG_HOME") or Path.home() / ".config")
    return base / folder_name / "User" / "globalStorage" / "storage.json"


def _uri_to_path(raw: str) -> str:
    if not raw.startswith("file://"):
        return raw
    parsed = urlparse(raw)
    p = unquote(parsed.path or "")
    if len(p) >= 3 and p[0] == "/" and p[2] == ":":
        p = p[1:]
    return p


class EditorProvider(AgentProvider):
    """Shared live provider for VS Code and Cursor (detect, list workspaces, launch)."""

    def __init__(self, name: str, label: str, app_folder: str) -> None:
        self.name = name
        self.label = label
        self.app_folder = app_folder

    def _cli(self) -> str | None:
        return find_cli(self.name)

    async def is_running(self) -> bool:
        return self.name in detect_running_tools()

    async def get_counts(self) -> tuple[int, int]:
        ws = self._list_workspaces()
        active = 1 if await self.is_running() else 0
        return active, len(ws)

    def _list_workspaces(self, storage_path: Path | None = None) -> list[dict[str, str]]:
        path = storage_path or _storage_json_path(self.app_folder)
        if not path.is_file():
            return []
        found: list[dict[str, str]] = []
        seen: set[str] = set()
        try:
            data = json.loads(path.read_text(encoding="utf-8", errors="replace"))
            # VS Code / Cursor store recent folders across a couple of known keys
            entries = (
                ((data.get("backupWorkspaces") or {}).get("folders")) or []
            ) + (
                ((data.get("profileAssociations") or {}).get("workspaces") or {}).keys()
                and [{"folderUri": k} for k in (data.get("profileAssociations") or {}).get("workspaces", {}).keys()]
                or []
            )
            for item in entries:
                raw = item.get("folderUri") if isinstance(item, dict) else str(item)
                if not raw:
                    continue
                clean = _uri_to_path(str(raw))
                if not clean or clean in seen:
                    continue
                seen.add(clean)
                ws_name = Path(clean).name or clean
                found.append({"name": ws_name, "folderPath": clean})
        except Exception:  # noqa: BLE001
            pass
        return found[:40]

    async def handle_rpc(self, method: str, payload: dict[str, Any]) -> dict[str, Any]:
        if method == "GetStatus":
            cli = self._cli()
            return {
                "provider": self.name,
                "label": self.label,
                "installed": bool(cli),
                "running": await self.is_running(),
                "cliPath": cli or "",
            }

        if method == "ListWorkspaces":
            return {"workspaces": self._list_workspaces()}

        if method == "OpenWorkspace":
            cli = self._cli()
            if not cli:
                raise RuntimeError(f"{self.label} is not installed on this computer.")
            folder = str(payload.get("folderPath") or "").strip()
            if not folder or not Path(folder).is_dir():
                raise ValueError("Workspace folder does not exist on host computer.")
            subprocess.Popen([cli, folder])  # noqa: S603
            return {"ok": True, "opened": folder}

        raise ValueError(f"Unsupported {self.label} method: {method}")
