from __future__ import annotations

import asyncio
import json
import subprocess
from pathlib import Path
from typing import Any

from ..ide_detect import find_cli
from ..process_check import detect_running_tools
from .base import AgentProvider


class ClaudeCodeProvider(AgentProvider):
    """Live integration with the Claude Code CLI (`claude -p`)."""

    name = "claude"

    def _cli(self) -> str | None:
        return find_cli("claude")

    async def is_running(self) -> bool:
        return "claude" in detect_running_tools()

    async def get_counts(self) -> tuple[int, int]:
        sessions = self._list_recent_sessions()
        active = 1 if await self.is_running() else 0
        return active, len(sessions)

    def _list_recent_sessions(self) -> list[dict[str, str]]:
        claude_dir = Path.home() / ".claude" / "projects"
        items: list[dict[str, str]] = []
        if not claude_dir.is_dir():
            return items
        try:
            for entry in sorted(claude_dir.glob("*/*.jsonl"), key=lambda p: p.stat().st_mtime, reverse=True)[:30]:
                items.append(
                    {
                        "id": entry.stem,
                        "project": entry.parent.name,
                        "path": str(entry),
                    }
                )
        except Exception:  # noqa: BLE001
            pass
        return items

    async def handle_rpc(self, method: str, payload: dict[str, Any]) -> dict[str, Any]:
        if method == "GetStatus":
            cli = self._cli()
            return {
                "provider": self.name,
                "label": "Claude Code",
                "installed": bool(cli) or (Path.home() / ".claude").exists(),
                "running": await self.is_running(),
                "cliPath": cli or "",
            }

        if method == "ListSessions":
            return {"sessions": self._list_recent_sessions()}

        if method == "CreatePrompt":
            cli = self._cli()
            if not cli:
                raise RuntimeError("Claude Code CLI is not installed on this computer.")
            prompt = str(payload.get("prompt") or "").strip()
            if not prompt:
                raise ValueError("Prompt cannot be empty")
            cwd = str(payload.get("cwd") or "").strip() or None
            if cwd and not Path(cwd).is_dir():
                cwd = None

            def _run() -> subprocess.CompletedProcess[str]:
                return subprocess.run(
                    [cli, "-p", prompt],
                    cwd=cwd,
                    capture_output=True,
                    text=True,
                    timeout=120,
                    check=False,
                )

            proc = await asyncio.to_thread(_run)
            if proc.returncode != 0:
                err = (proc.stderr or proc.stdout or f"Exit code {proc.returncode}").strip()
                raise RuntimeError(err[:400])
            return {
                "ok": True,
                "output": (proc.stdout or "").strip(),
            }

        raise ValueError(f"Unsupported Claude Code method: {method}")
