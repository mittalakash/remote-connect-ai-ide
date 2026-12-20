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


def test_detect_running_tools_filters_by_current_user(monkeypatch) -> None:
    from types import SimpleNamespace
    import psutil
    from agent.process_check import detect_running_tools

    fake_procs = [
        SimpleNamespace(info={"name": "Antigravity.exe", "username": r"WORKGROUP\Krishma"}),
        SimpleNamespace(info={"name": "Cursor.exe", "username": r"WORKGROUP\Akash"}),
        SimpleNamespace(info={"name": "Code.exe", "username": r"WORKGROUP\Akash"}),
        SimpleNamespace(info={"name": "claude.exe", "username": None}),
    ]
    monkeypatch.setattr(psutil, "process_iter", lambda attrs: fake_procs)

    assert detect_running_tools(current_user="krishma") == ["antigravity"]
    assert detect_running_tools(current_user="akash") == ["cursor", "vscode"]
