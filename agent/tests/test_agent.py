from __future__ import annotations

import asyncio
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "agent"))

from agent.providers.antigravity import AntigravityProvider  # noqa: E402


def test_antigravity_mock_provider_crud() -> None:
    provider = AntigravityProvider(mode="mock")

    async def scenario() -> None:
        assert await provider.is_running() is True
        listed = await provider.handle_rpc("ListConversations", {"pageSize": 20})
        initial_count = len(listed["conversations"])
        assert initial_count >= 1

        created = await provider.handle_rpc(
            "CreateConversation",
            {"title": "Voice test task", "model": "flash", "prompt": [{"text": "Run unit tests"}]},
        )
        cid = created["conversation"]["id"]
        assert created["conversation"]["state"]["runState"] == "RUN_STATE_RUNNING"

        updated = await provider.handle_rpc(
            "UpdateConversation",
            {"conversationId": cid, "annotations": {"title": "Renamed voice task", "pinned": True}},
        )
        assert updated["conversation"]["annotations"]["title"] == "Renamed voice task"
        assert updated["conversation"]["annotations"]["pinned"] is True

        await provider.handle_rpc("DeleteConversation", {"conversationId": cid})
        listed_after = await provider.handle_rpc("ListConversations", {"pageSize": 20})
        assert len(listed_after["conversations"]) == initial_count

    asyncio.run(scenario())
