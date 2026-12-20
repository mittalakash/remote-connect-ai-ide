from __future__ import annotations

from abc import ABC, abstractmethod
from typing import Any


class AgentProvider(ABC):
    """Pluggable provider adapter interface (Antigravity v1, Claude/VS Code/Cursor later)."""

    name: str

    @abstractmethod
    async def is_running(self) -> bool:
        raise NotImplementedError

    @abstractmethod
    async def get_counts(self) -> tuple[int, int]:
        """Returns (active_count, total_count)."""
        raise NotImplementedError

    @abstractmethod
    async def handle_rpc(self, method: str, payload: dict[str, Any]) -> dict[str, Any]:
        raise NotImplementedError
