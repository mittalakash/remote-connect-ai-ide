from __future__ import annotations

from typing import Any

from .base import AgentProvider


class StubProvider(AgentProvider):
    """Placeholder provider for future v2 integrations (Claude Code, VS Code, Cursor)."""

    def __init__(self, name: str, label: str) -> None:
        self.name = name
        self.label = label

    async def is_running(self) -> bool:
        return False

    async def get_counts(self) -> tuple[int, int]:
        return 0, 0

    async def handle_rpc(self, method: str, payload: dict[str, Any]) -> dict[str, Any]:
        if method == "GetStatus":
            return {"provider": self.name, "label": self.label, "supported": False, "status": "coming_in_v2"}
        raise NotImplementedError(f"{self.label} integration is planned for v2")
