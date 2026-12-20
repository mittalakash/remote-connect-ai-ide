from __future__ import annotations

import os
import sys
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "relay"))


def _make_client(tmp_path: Path) -> TestClient:
    os.environ["RELAY_DB_PATH"] = str(tmp_path / "test_relay.db")
    os.environ["ALLOW_DEV_AUTH"] = "true"
    os.environ["GOOGLE_CLIENT_IDS"] = ""
    # Reload modules so each test gets an isolated SQLite DB
    for mod in list(sys.modules):
        if mod == "app" or mod.startswith("app."):
            del sys.modules[mod]
    from app.main import app

    return TestClient(app)


def test_accounts_pairing_and_rpc_roundtrip(tmp_path: Path) -> None:
    client = _make_client(tmp_path)

    # Health check & server-controlled config
    r = client.get("/health")
    assert r.status_code == 200
    assert r.json()["ok"] is True

    cfg = client.get("/api/config")
    assert cfg.status_code == 200
    assert "relayUrl" in cfg.json()

    # Register two Google accounts (Chrome Remote Desktop multi-account switcher)
    r1 = client.post("/api/accounts", json={"email": "alice@gmail.com", "displayName": "Alice"})
    r2 = client.post("/api/accounts", json={"email": "work@company.com", "displayName": "Work"})
    assert r1.status_code == 200 and r2.status_code == 200

    # Generate pairing code for Alice
    code_resp = client.post("/api/pairing-codes", json={"accountEmail": "alice@gmail.com"})
    assert code_resp.status_code == 200
    code = code_resp.json()["code"]

    # Pair a PC using that code
    pair_resp = client.post(
        "/api/devices/pair",
        json={
            "code": code,
            "hostname": "HOME-PC",
            "osPlatform": "windows-amd64",
            "displayName": "Home Workstation",
            "providers": ["antigravity", "vscode"],
        },
    )
    assert pair_resp.status_code == 200
    device_id = pair_resp.json()["deviceId"]
    device_token = pair_resp.json()["deviceToken"]

    # Pairing code cannot be reused
    reuse = client.post(
        "/api/devices/pair",
        json={"code": code, "hostname": "SECOND-PC"},
    )
    assert reuse.status_code == 400

    # Account isolation: Work sees 0 devices, Alice sees 1
    assert len(client.get("/api/devices?accountEmail=work@company.com").json()["devices"]) == 0
    alice_devices = client.get("/api/devices?accountEmail=alice@gmail.com").json()["devices"]
    assert len(alice_devices) == 1
    assert alice_devices[0]["online"] is False

    # Connect agent WebSocket, send auth + RPC round-trip
    with client.websocket_connect("/ws/agent") as agent_ws:
        agent_ws.send_json({"t": "auth", "token": device_token, "r": 1, "a": 1, "n": 2, "p": ["antigravity"]})
        ack = agent_ws.receive_json()
        assert ack["t"] == "ack"
        assert ack["deviceId"] == device_id

        # Now Alice's device is online + Antigravity running
        live = client.get("/api/devices?accountEmail=alice@gmail.com&onlyRunning=true").json()["devices"]
        assert len(live) == 1
        assert live[0]["online"] is True
        assert live[0]["antigravityRunning"] is True

        # Send heartbeat update
        agent_ws.send_json({"t": "hb", "r": 1, "a": 3, "n": 7, "p": ["antigravity", "claude"]})

    # Rename & delete device
    ren = client.patch(f"/api/devices/{device_id}", json={"displayName": "Studio PC"})
    assert ren.status_code == 200
    assert ren.json()["device"]["displayName"] == "Studio PC"

    dele = client.delete(f"/api/devices/{device_id}")
    assert dele.status_code == 200
    assert len(client.get("/api/devices?accountEmail=alice@gmail.com").json()["devices"]) == 0
