from __future__ import annotations

import asyncio
import json
import os
import platform
import socket
from pathlib import Path
from typing import Any

import httpx
import websockets

from .ide_detect import detect_installed_ides
from .process_check import detect_running_tools
from .providers.antigravity import AntigravityProvider
from .providers.base import AgentProvider
from .providers.claude_code import ClaudeCodeProvider
from .providers.editor import EditorProvider

AGENT_VERSION = "1.2.0"
DEFAULT_CONFIG_PATH = Path(__file__).resolve().parents[1] / ".agent_config.json"


def _ws_url_from_http(server_url: str) -> str:
    clean = server_url.rstrip("/")
    if clean.startswith("https://"):
        return "wss://" + clean[len("https://") :] + "/ws/agent"
    if clean.startswith("http://"):
        return "ws://" + clean[len("http://") :] + "/ws/agent"
    if clean.startswith(("ws://", "wss://")):
        return clean if clean.endswith("/ws/agent") else clean + "/ws/agent"
    return "wss://" + clean + "/ws/agent"


def load_config(path: Path = DEFAULT_CONFIG_PATH) -> dict[str, Any]:
    if not path.exists():
        raise FileNotFoundError(
            f"Agent config not found at {path}. Run: pair --server <url> --code <6-digit-code>"
        )
    return json.loads(path.read_text(encoding="utf-8"))


def save_config(data: dict[str, Any], path: Path = DEFAULT_CONFIG_PATH) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2), encoding="utf-8")


async def pair_with_relay(
    server_url: str,
    code: str,
    display_name: str | None = None,
    mode: str = "mock",
    config_path: Path = DEFAULT_CONFIG_PATH,
) -> dict[str, Any]:
    hostname = socket.gethostname()
    os_platform = f"{platform.system().lower()}-{platform.machine().lower()}"
    providers = sorted(set(detect_running_tools() + ["antigravity"]))
    url = server_url.rstrip("/") + "/api/devices/pair"
    payload = {
        "code": code,
        "hostname": hostname,
        "osPlatform": os_platform,
        "displayName": display_name or hostname,
        "agentVersion": AGENT_VERSION,
        "providers": providers,
    }
    async with httpx.AsyncClient(timeout=15.0) as client:
        resp = await client.post(url, json=payload)
        resp.raise_for_status()
        data = resp.json()

    cfg = {
        "serverUrl": server_url.rstrip("/"),
        "deviceId": data["deviceId"],
        "deviceToken": data["deviceToken"],
        "accountEmail": data["accountEmail"],
        "displayName": data["displayName"],
        "pairingCode": code.strip(),
        "mode": mode,
    }
    save_config(cfg, config_path)
    return cfg


async def unpair_with_relay(server_url: str, device_id: str, config_path: Path = DEFAULT_CONFIG_PATH) -> None:
    """Removes the device from the relay server and deletes the local config file."""
    url = server_url.rstrip("/") + f"/api/devices/{device_id}"
    try:
        async with httpx.AsyncClient(timeout=15.0) as client:
            await client.delete(url)
    except Exception:  # noqa: BLE001
        pass
    if config_path.exists():
        config_path.unlink(missing_ok=True)


class HostAgent:
    def __init__(
        self,
        config: dict[str, Any],
        heartbeat_seconds: float = 60.0,
    ) -> None:
        self.config = config
        self.heartbeat_seconds = heartbeat_seconds
        mode = str(config.get("mode") or os.getenv("AGENT_MODE", "mock"))
        self.providers: dict[str, AgentProvider] = {
            "antigravity": AntigravityProvider(mode=mode),
            "claude": ClaudeCodeProvider(),
            "vscode": EditorProvider("vscode", "VS Code", "Code"),
            "cursor": EditorProvider("cursor", "Cursor", "Cursor"),
        }
        self._stop_event = asyncio.Event()

    def stop(self) -> None:
        self._stop_event.set()

    async def _collect_status(self) -> dict[str, Any]:
        ag = self.providers["antigravity"]
        ag_running = await ag.is_running()
        detected = set(detect_running_tools()) | set(detect_installed_ides())
        if ag_running:
            detected.add("antigravity")
        active, total = await ag.get_counts() if ag_running else (0, 0)
        return {
            "r": 1 if ag_running else 0,
            "a": active,
            "n": total,
            "p": sorted(detected) or ["antigravity"],
        }

    async def _handle_rpc(self, ws: Any, msg: dict[str, Any]) -> None:
        request_id = str(msg.get("id", ""))
        provider_name = str(msg.get("provider", "antigravity"))
        method = str(msg.get("m", ""))
        payload = msg.get("d") or {}

        provider = self.providers.get(provider_name)
        if not provider:
            await ws.send(
                json.dumps(
                    {"t": "res", "id": request_id, "ok": False, "e": f"Unknown provider: {provider_name}"},
                    separators=(",", ":"),
                )
            )
            return

        try:
            data = await provider.handle_rpc(method, payload)
            await ws.send(
                json.dumps(
                    {"t": "res", "id": request_id, "ok": True, "d": data},
                    separators=(",", ":"),
                )
            )
        except Exception as exc:  # noqa: BLE001
            await ws.send(
                json.dumps(
                    {"t": "res", "id": request_id, "ok": False, "e": str(exc)},
                    separators=(",", ":"),
                )
            )

    async def _heartbeat_loop(self, ws: Any) -> None:
        while not self._stop_event.is_set():
            await asyncio.sleep(self.heartbeat_seconds)
            status_frame = await self._collect_status()
            await ws.send(json.dumps({"t": "hb", **status_frame}, separators=(",", ":")))

    async def run_forever(self) -> None:
        ws_url = _ws_url_from_http(self.config["serverUrl"])
        backoff = 1.0
        while not self._stop_event.is_set():
            hb_task: asyncio.Task[None] | None = None
            try:
                print(f"[agent] Connecting to {ws_url} ({self.config.get('displayName')})...")
                async with websockets.connect(ws_url, ping_interval=45, ping_timeout=20) as ws:
                    status_frame = await self._collect_status()
                    auth_frame = {
                        "t": "auth",
                        "token": self.config["deviceToken"],
                        "host": socket.gethostname(),
                        "os": f"{platform.system().lower()}-{platform.machine().lower()}",
                        "ver": AGENT_VERSION,
                        **status_frame,
                    }
                    await ws.send(json.dumps(auth_frame, separators=(",", ":")))
                    ack_raw = await asyncio.wait_for(ws.recv(), timeout=10.0)
                    ack = json.loads(ack_raw)
                    if ack.get("t") != "ack":
                        raise RuntimeError(f"Unexpected relay response: {ack}")

                    print(f"[agent] Online! deviceId={ack.get('deviceId')} account={self.config.get('accountEmail')}")
                    backoff = 1.0
                    hb_task = asyncio.create_task(self._heartbeat_loop(ws))

                    async for raw in ws:
                        msg = json.loads(raw)
                        if msg.get("t") == "req":
                            asyncio.create_task(self._handle_rpc(ws, msg))
            except asyncio.CancelledError:
                break
            except Exception as exc:  # noqa: BLE001
                print(f"[agent] Disconnected: {exc}. Reconnecting in {backoff:.0f}s...")
                await asyncio.sleep(backoff)
                backoff = min(30.0, backoff * 2.0)
            finally:
                if hb_task is not None:
                    hb_task.cancel()
                    try:
                        await hb_task
                    except asyncio.CancelledError:
                        pass
