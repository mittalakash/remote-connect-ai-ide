from __future__ import annotations

import asyncio
import getpass
import os
import platform
import socket
import sys
from pathlib import Path

from .client import HostAgent, load_config, pair_with_relay

DEFAULT_RELAY_URL = os.getenv(
    "REMOTE_CONNECT_RELAY_URL",
    "https://remoteconnect-airelay.mgshealthandwellness.com",
)


def _default_user_config_path() -> Path:
    system = platform.system().lower()
    if system == "windows":
        base = Path(os.getenv("LOCALAPPDATA") or Path.home() / "AppData" / "Local")
    elif system == "darwin":
        base = Path.home() / "Library" / "Application Support"
    else:
        base = Path(os.getenv("XDG_CONFIG_HOME") or Path.home() / ".config")
    return base / "RemoteConnectAIIDE" / "agent_config.json"


def _prompt_pairing_console(default_name: str) -> tuple[str, str]:
    print("=== Remote Connect AI IDE — Host Agent Setup ===")
    print("Open the Android app -> Set up another computer -> Generate Pairing Code.")
    code = input("Enter 6-digit pairing code: ").strip()
    name = input(f"Computer display name [{default_name}]: ").strip() or default_name
    return code, name


def _prompt_pairing_gui(default_name: str) -> tuple[str, str] | None:
    try:
        import tkinter as tk
        from tkinter import simpledialog

        root = tk.Tk()
        root.withdraw()
        code = simpledialog.askstring(
            "Remote Connect AI IDE",
            "Enter the 6-digit pairing code shown in the Android app:",
            parent=root,
        )
        if not code or not code.strip():
            root.destroy()
            return None
        name = simpledialog.askstring(
            "Remote Connect AI IDE",
            "Friendly name for this computer:",
            initialvalue=default_name,
            parent=root,
        )
        root.destroy()
        return code.strip(), (name.strip() if name else default_name)
    except Exception:  # noqa: BLE001
        return _prompt_pairing_console(default_name)


def _show_error(message: str) -> None:
    print(f"[agent] Error: {message}", file=sys.stderr)
    try:
        import tkinter as tk
        from tkinter import messagebox

        root = tk.Tk()
        root.withdraw()
        messagebox.showerror("Remote Connect AI IDE", message, parent=root)
        root.destroy()
    except Exception:  # noqa: BLE001
        pass


def main() -> None:
    config_path = _default_user_config_path()
    username = getpass.getuser()
    default_name = f"{socket.gethostname()}-{username}"

    if not config_path.exists():
        result = _prompt_pairing_gui(default_name) if sys.stdin is None or not sys.stdin.isatty() else _prompt_pairing_console(default_name)
        if not result:
            return
        code, display_name = result
        mode = "live" if (os.getenv("ANTIGRAVITY_LS_ADDRESS") and os.getenv("ANTIGRAVITY_CSRF_TOKEN")) else "mock"
        try:
            cfg = asyncio.run(
                pair_with_relay(
                    server_url=DEFAULT_RELAY_URL,
                    code=code,
                    display_name=display_name,
                    mode=mode,
                    config_path=config_path,
                )
            )
            print(f"[agent] Paired '{cfg['displayName']}' with {cfg['accountEmail']}!")
        except Exception as exc:  # noqa: BLE001
            _show_error(f"Pairing failed: {exc}")
            sys.exit(1)
    else:
        cfg = load_config(config_path)

    agent = HostAgent(cfg, heartbeat_seconds=60.0)
    try:
        asyncio.run(agent.run_forever())
    except KeyboardInterrupt:
        print("\n[agent] Stopped.")


if __name__ == "__main__":
    main()
