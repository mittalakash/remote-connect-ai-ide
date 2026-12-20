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


def test_antigravity_live_pagination(monkeypatch) -> None:
    provider = AntigravityProvider(mode="live")
    provider.ls_address = "localhost:12345"
    provider.csrf_token = "tok"

    pages = [
        {"conversations": [{"id": "c1", "state": {"runState": "RUN_STATE_IDLE"}}], "nextPageToken": "p2"},
        {"conversations": [{"id": "c2", "state": {"runState": "RUN_STATE_RUNNING"}}], "nextPageToken": ""},
    ]
    calls = []

    async def fake_call(method: str, payload: dict) -> dict:
        calls.append((method, dict(payload)))
        return pages[len(calls) - 1]

    monkeypatch.setattr(provider, "_call_live", fake_call)

    res = asyncio.run(provider.handle_rpc("ListConversations", {"pageSize": 100, "fetchAll": True}))
    assert [c["id"] for c in res["conversations"]] == ["c1", "c2"]
    assert res["mode"] == "live"
    assert len(calls) == 2
    assert calls[1][1]["pageToken"] == "p2"


def test_project_names_and_transcript_reader(tmp_path: Path) -> None:
    import json
    from agent.providers.antigravity import load_project_names, read_transcript_messages

    proj_dir = tmp_path / "projects"
    proj_dir.mkdir()
    (proj_dir / "abc-123.json").write_text(json.dumps({"name": "WellnessERP"}), encoding="utf-8")
    assert load_project_names(proj_dir) == {"abc-123": "WellnessERP"}

    log_dir = tmp_path / "brain" / "conv-1" / ".system_generated" / "logs"
    log_dir.mkdir(parents=True)
    lines = [
        json.dumps({"type": "USER_INPUT", "created_at": "t1", "content": "<USER_REQUEST>\nHello PC\n</USER_REQUEST>"}),
        json.dumps({"type": "PLANNER_RESPONSE", "created_at": "t2", "content": "Hi! Running your task."}),
        json.dumps({"type": "GENERIC", "created_at": "t3", "content": "internal noise"}),
    ]
    (log_dir / "transcript.jsonl").write_text("\n".join(lines), encoding="utf-8")
    msgs = read_transcript_messages("conv-1", brain_dir=tmp_path / "brain")
    assert msgs == [
        {"role": "user", "text": "Hello PC", "createdAt": "t1"},
        {"role": "assistant", "text": "Hi! Running your task.", "createdAt": "t2"},
    ]

    try:
        read_transcript_messages("../evil", brain_dir=tmp_path / "brain")
        raise AssertionError("Expected ValueError for unsafe conversationId")
    except ValueError:
        pass


def test_create_workspace_folder_safety(tmp_path: Path) -> None:
    from agent.providers.antigravity import create_workspace_folder, load_projects_with_paths

    res = create_workspace_folder("MyNewApp", parent_dir=str(tmp_path))
    assert res["created"] is True
    assert (tmp_path / "MyNewApp").is_dir()

    try:
        create_workspace_folder("../escape", parent_dir=str(tmp_path))
        raise AssertionError("Expected ValueError for path traversal project name")
    except ValueError:
        pass

    proj_dir = tmp_path / "projects"
    proj_dir.mkdir()
    import json
    (proj_dir / "p1.json").write_text(
        json.dumps({"name": "Alpha", "projectResources": {"resources": [{"folderUri": "file:///c%3A/Work/Alpha"}]}}),
        encoding="utf-8",
    )
    items = load_projects_with_paths(proj_dir)
    assert len(items) == 1
    assert items[0]["name"] == "Alpha"
    assert items[0]["folderPath"] == "c:/Work/Alpha"


def test_list_models_and_send_message_live(monkeypatch) -> None:
    provider = AntigravityProvider(mode="live")
    provider.ls_address = "localhost:12345"
    provider.csrf_token = "tok"
    sent = []

    async def fake_ls(method: str, payload: dict) -> dict:
        if method == "GetUserStatus":
            return {
                "userStatus": {
                    "cascadeModelConfigData": {
                        "clientModelConfigs": [
                            {"label": "Gemini Helium (High)", "modelOrAlias": {"model": "MODEL_PLACEHOLDER_M556"}}
                        ]
                    }
                }
            }
        sent.append((method, payload))
        return {}

    monkeypatch.setattr(provider, "_call_ls", fake_ls)
    models = asyncio.run(provider.handle_rpc("ListModels", {}))
    assert models["models"] == [{"id": "MODEL_PLACEHOLDER_M556", "label": "Gemini Helium (High)"}]

    res = asyncio.run(
        provider.handle_rpc(
            "SendMessage",
            {"conversationId": "d04a1cbc-bacd-4823-be04-7bcbf950fdec", "text": "Check build", "model": "MODEL_PLACEHOLDER_M556"},
        )
    )
    assert res["ok"] is True
    assert sent[0][0] == "SendUserCascadeMessage"
    assert sent[0][1]["cascadeId"] == "d04a1cbc-bacd-4823-be04-7bcbf950fdec"
    assert sent[0][1]["items"] == [{"text": "Check build"}]


def test_editor_provider_lists_workspaces(tmp_path: Path) -> None:
    import json
    from agent.providers.editor import EditorProvider

    storage = tmp_path / "storage.json"
    storage.write_text(
        json.dumps(
            {
                "backupWorkspaces": {
                    "folders": [{"folderUri": "file:///c%3A/Projects/Alpha"}]
                },
                "profileAssociations": {
                    "workspaces": {"file:///c%3A/Projects/Beta": "default"}
                },
            }
        ),
        encoding="utf-8",
    )
    editor = EditorProvider("vscode", "VS Code", "Code")
    items = editor._list_workspaces(storage_path=storage)
    assert [i["name"] for i in items] == ["Alpha", "Beta"]
