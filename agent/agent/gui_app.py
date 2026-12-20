from __future__ import annotations

import asyncio
import getpass
import json
import os
import platform
import socket
import sys
import threading
import tkinter as tk
from pathlib import Path
from tkinter import messagebox, ttk
from typing import Any

from .client import HostAgent, load_config, pair_with_relay, unpair_with_relay
from .ide_detect import detect_installed_ides
from .process_check import detect_running_tools

DEFAULT_RELAY_URL = os.getenv(
    "REMOTE_CONNECT_RELAY_URL",
    "https://remoteconnect-airelay.mgshealthandwellness.com",
)


def default_user_config_path() -> Path:
    system = platform.system().lower()
    if system == "windows":
        base = Path(os.getenv("LOCALAPPDATA") or Path.home() / "AppData" / "Local")
    elif system == "darwin":
        base = Path.home() / "Library" / "Application Support"
    else:
        base = Path(os.getenv("XDG_CONFIG_HOME") or Path.home() / ".config")
    return base / "RemoteConnectAIIDE" / "agent_config.json"


def sidecar_manifest_path() -> Path:
    return Path.home() / ".gemini" / "config" / "sidecars" / "remote-connect-agent" / "sidecar.json"


def install_antigravity_sidecar() -> Path:
    """
    Creates the official Antigravity sidecar.json manifest pointing to this executable
    with --sidecar so users only need to toggle it ON inside Antigravity -> Automations.
    Never touches ~/.gemini/config/config.json.
    """
    target = sidecar_manifest_path()
    target.parent.mkdir(parents=True, exist_ok=True)
    if getattr(sys, "frozen", False):
        cmd = str(Path(sys.executable).resolve())
        args = ["--sidecar"]
        env_block: dict[str, str] = {}
    else:
        cmd = str(Path(sys.executable).resolve())
        args = ["-m", "agent.gui_app", "--sidecar"]
        env_block = {"PYTHONPATH": str(Path(__file__).resolve().parents[1])}

    manifest: dict[str, Any] = {
        "display_name": "Remote Connect AI IDE Agent",
        "description": "Connects this computer's live Antigravity conversations to the Remote Connect AI IDE Android app.",
        "command": cmd,
        "args": args,
        "restart_policy": "always",
    }
    if env_block:
        manifest["env"] = env_block
    target.write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    return target


def remove_antigravity_sidecar() -> None:
    target = sidecar_manifest_path()
    if target.exists():
        target.unlink(missing_ok=True)


def _create_tray_icon_image():
    from PIL import Image, ImageDraw

    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    draw.rounded_rectangle((4, 4, 60, 60), radius=14, fill=(26, 115, 232, 255))
    draw.rounded_rectangle((14, 18, 50, 42), radius=4, outline=(255, 255, 255, 255), width=4)
    draw.ellipse((27, 25, 37, 35), fill=(52, 168, 83, 255))
    draw.rectangle((22, 46, 42, 50), fill=(255, 255, 255, 255))
    return img


class AgentRunner:
    """Runs the asyncio HostAgent cleanly on a background daemon thread."""

    def __init__(self) -> None:
        self._thread: threading.Thread | None = None
        self._loop: asyncio.AbstractEventLoop | None = None
        self._agent: HostAgent | None = None

    def start(self, config: dict[str, Any]) -> None:
        self.stop()
        agent = HostAgent(config, heartbeat_seconds=60.0)
        self._agent = agent

        def _run() -> None:
            loop = asyncio.new_event_loop()
            self._loop = loop
            asyncio.set_event_loop(loop)
            try:
                loop.run_until_complete(agent.run_forever())
            finally:
                loop.close()

        self._thread = threading.Thread(target=_run, daemon=True)
        self._thread.start()

    def stop(self) -> None:
        if self._agent is not None:
            self._agent.stop()
        if self._loop is not None and self._loop.is_running():
            for task in asyncio.all_tasks(self._loop):
                self._loop.call_soon_threadsafe(task.cancel)
        self._agent = None


class AgentDesktopApp:
    def __init__(self) -> None:
        self.config_path = default_user_config_path()
        self.runner = AgentRunner()
        self.config: dict[str, Any] | None = None
        self._tray = None
        self._quitting = False

        self.root = tk.Tk()
        self.root.title("Remote Connect AI IDE")
        self.root.geometry("430x450")
        self.root.resizable(False, False)
        self.root.configure(bg="#F8F9FA")
        # Clicking X hides to system tray so the agent keeps running in the background
        self.root.protocol("WM_DELETE_WINDOW", self._hide_to_tray)

        self._container = tk.Frame(self.root, bg="#F8F9FA", padx=20, pady=18)
        self._container.pack(fill=tk.BOTH, expand=True)

        self._load_existing()
        self._render()
        self._start_tray_icon()

    def _load_existing(self) -> None:
        if self.config_path.exists():
            try:
                self.config = load_config(self.config_path)
                # Ensure Antigravity sidecar manifest stays registered automatically
                try:
                    install_antigravity_sidecar()
                except Exception:  # noqa: BLE001
                    pass
                self.runner.start(self.config)
            except Exception:  # noqa: BLE001
                self.config = None

    def _clear_container(self) -> None:
        for child in self._container.winfo_children():
            child.destroy()

    def _render(self) -> None:
        self._clear_container()

        header = tk.Frame(self._container, bg="#F8F9FA")
        header.pack(fill=tk.X, pady=(0, 12))
        tk.Label(
            header,
            text="Remote Connect AI IDE",
            font=("Segoe UI", 14, "bold"),
            fg="#202124",
            bg="#F8F9FA",
        ).pack(anchor="w")
        status_text = "Connected & running in background" if self.config else "Not paired yet"
        status_color = "#188038" if self.config else "#5F6368"
        tk.Label(
            header,
            text=status_text,
            font=("Segoe UI", 9, "bold"),
            fg=status_color,
            bg="#F8F9FA",
        ).pack(anchor="w", pady=(2, 0))

        card = tk.Frame(
            self._container,
            bg="#FFFFFF",
            highlightbackground="#DADCE0",
            highlightthickness=1,
            padx=18,
            pady=16,
        )
        card.pack(fill=tk.BOTH, expand=True)

        if self.config is None:
            self._render_pair_form(card)
        else:
            self._render_status_card(card, self.config)

        footer = tk.Frame(self._container, bg="#F8F9FA")
        footer.pack(fill=tk.X, pady=(10, 0))
        tk.Label(
            footer,
            text="Closing this window keeps the agent running in the system tray.",
            font=("Segoe UI", 8),
            fg="#5F6368",
            bg="#F8F9FA",
        ).pack(side=tk.LEFT)

    def _render_pair_form(self, card: tk.Frame) -> None:
        default_name = f"{socket.gethostname()}-{getpass.getuser()}"
        tk.Label(
            card,
            text="Pair this computer",
            font=("Segoe UI", 11, "bold"),
            fg="#202124",
            bg="#FFFFFF",
        ).pack(anchor="w")
        tk.Label(
            card,
            text="Open the Android app -> Set up another computer -> enter the 6-digit pairing code below.",
            font=("Segoe UI", 9),
            fg="#5F6368",
            bg="#FFFFFF",
            wraplength=340,
            justify="left",
        ).pack(anchor="w", pady=(4, 14))

        tk.Label(card, text="6-digit pairing code", font=("Segoe UI", 9, "bold"), fg="#202124", bg="#FFFFFF").pack(anchor="w")
        code_var = tk.StringVar()
        code_entry = ttk.Entry(card, textvariable=code_var, font=("Consolas", 14))
        code_entry.pack(fill=tk.X, pady=(4, 12))
        code_entry.focus_set()

        tk.Label(card, text="Computer display name", font=("Segoe UI", 9, "bold"), fg="#202124", bg="#FFFFFF").pack(anchor="w")
        name_var = tk.StringVar(value=default_name)
        ttk.Entry(card, textvariable=name_var, font=("Segoe UI", 10)).pack(fill=tk.X, pady=(4, 16))

        btn_row = tk.Frame(card, bg="#FFFFFF")
        btn_row.pack(fill=tk.X)

        def _do_pair() -> None:
            code = code_var.get().strip()
            name = name_var.get().strip() or default_name
            if len(code.replace("-", "")) < 6:
                messagebox.showwarning("Invalid code", "Please enter the 6-digit pairing code.", parent=self.root)
                return
            mode = "live" if (os.getenv("ANTIGRAVITY_LS_ADDRESS") and os.getenv("ANTIGRAVITY_CSRF_TOKEN")) else "mock"
            try:
                cfg = asyncio.run(
                    pair_with_relay(
                        server_url=DEFAULT_RELAY_URL,
                        code=code,
                        display_name=name,
                        mode=mode,
                        config_path=self.config_path,
                    )
                )
                sidecar_note = ""
                installed = detect_installed_ides()
                if "antigravity" in installed:
                    try:
                        install_antigravity_sidecar()
                        sidecar_note = (
                            "\n\nAntigravity live mode configured automatically!\n"
                            "Open Antigravity -> Automations -> toggle 'Remote Connect AI IDE Agent' ON."
                        )
                    except Exception:  # noqa: BLE001
                        pass
                found_label = ", ".join(t.title() for t in installed) or "None"
                self.config = cfg
                self.runner.start(cfg)
                self._render()
                messagebox.showinfo(
                    "Computer Paired!",
                    f"Paired as '{name}'.\nDetected IDEs: {found_label}{sidecar_note}",
                    parent=self.root,
                )
            except Exception as exc:  # noqa: BLE001
                messagebox.showerror("Pairing failed", str(exc), parent=self.root)

        tk.Button(
            btn_row,
            text="Connect Computer",
            command=_do_pair,
            bg="#1A73E8",
            fg="#FFFFFF",
            activebackground="#1557B0",
            activeforeground="#FFFFFF",
            relief=tk.FLAT,
            font=("Segoe UI", 10, "bold"),
            padx=16,
            pady=8,
            cursor="hand2",
        ).pack(side=tk.LEFT)

    def _render_status_card(self, card: tk.Frame, cfg: dict[str, Any]) -> None:
        installed = detect_installed_ides()
        running = set(detect_running_tools())
        tools_summary = ", ".join(
            f"{t.title()} ({'running' if t in running else 'installed'})" for t in installed
        ) or "None detected"
        code_display = cfg.get("pairingCode") or "Paired (code not saved)"
        sidecar_ready = sidecar_manifest_path().exists()

        def _info_row(label: str, value: str, mono: bool = False) -> None:
            row = tk.Frame(card, bg="#FFFFFF")
            row.pack(fill=tk.X, pady=3)
            tk.Label(row, text=label, font=("Segoe UI", 9), fg="#5F6368", bg="#FFFFFF", width=13, anchor="w").pack(side=tk.LEFT)
            tk.Label(
                row,
                text=value,
                font=("Consolas", 10, "bold") if mono else ("Segoe UI", 9, "bold"),
                fg="#1A73E8" if mono else "#202124",
                bg="#FFFFFF",
                anchor="w",
            ).pack(side=tk.LEFT, fill=tk.X, expand=True)

        _info_row("Account", str(cfg.get("accountEmail", "")))
        _info_row("Computer", str(cfg.get("displayName", "")))
        _info_row("Pairing code", code_display, mono=True)
        _info_row("Device ID", str(cfg.get("deviceId", "")), mono=True)
        _info_row("Detected IDEs", tools_summary)
        _info_row("Live Sidecar", "Installed (enable in Automations)" if sidecar_ready else "Not installed")

        tk.Label(
            card,
            text="For live Antigravity chats: open Antigravity -> Automations -> toggle 'Remote Connect AI IDE Agent' ON.",
            font=("Segoe UI", 8),
            fg="#188038",
            bg="#E6F4EA",
            wraplength=340,
            justify="left",
            padx=8,
            pady=6,
        ).pack(fill=tk.X, pady=(10, 0))

        btn_row = tk.Frame(card, bg="#FFFFFF")
        btn_row.pack(fill=tk.X, pady=(14, 0))

        tk.Button(
            btn_row,
            text="Hide to Tray",
            command=self._hide_to_tray,
            bg="#1A73E8",
            fg="#FFFFFF",
            relief=tk.FLAT,
            font=("Segoe UI", 9, "bold"),
            padx=12,
            pady=7,
            cursor="hand2",
        ).pack(side=tk.LEFT)

        tk.Button(
            btn_row,
            text="Remove This PC",
            command=self._remove_pc,
            bg="#FCE8E6",
            fg="#C5221F",
            relief=tk.FLAT,
            font=("Segoe UI", 9, "bold"),
            padx=12,
            pady=7,
            cursor="hand2",
        ).pack(side=tk.RIGHT)

    def _remove_pc(self) -> None:
        if not self.config:
            return
        confirm = messagebox.askyesno(
            "Remove this PC?",
            f"Unpair '{self.config.get('displayName')}' from {self.config.get('accountEmail')}?\nYou can re-pair anytime with a new 6-digit code.",
            parent=self.root,
        )
        if not confirm:
            return
        server_url = str(self.config.get("serverUrl") or DEFAULT_RELAY_URL)
        device_id = str(self.config.get("deviceId") or "")
        self.runner.stop()
        remove_antigravity_sidecar()
        asyncio.run(unpair_with_relay(server_url, device_id, self.config_path))
        self.config = None
        self._render()

    def _hide_to_tray(self) -> None:
        if self._tray is not None:
            self.root.withdraw()
        else:
            self.root.iconify()

    def _show_window(self) -> None:
        self.root.after(0, self._restore_ui)

    def _restore_ui(self) -> None:
        self.root.deiconify()
        self.root.lift()
        self.root.focus_force()
        self._render()

    def _quit_app(self) -> None:
        self._quitting = True
        self.runner.stop()
        if self._tray is not None:
            self._tray.stop()
        self.root.after(0, self.root.destroy)

    def _start_tray_icon(self) -> None:
        try:
            import pystray

            menu = pystray.Menu(
                pystray.MenuItem("Open Remote Connect", lambda icon, item: self._show_window(), default=True),
                pystray.MenuItem("Remove This PC", lambda icon, item: self.root.after(0, self._remove_pc)),
                pystray.Menu.SEPARATOR,
                pystray.MenuItem("Quit Completely", lambda icon, item: self._quit_app()),
            )
            self._tray = pystray.Icon(
                "RemoteConnectAIIDE",
                _create_tray_icon_image(),
                "Remote Connect AI IDE",
                menu,
            )
            threading.Thread(target=self._tray.run, daemon=True).start()
        except Exception:  # noqa: BLE001
            self._tray = None

    def run(self) -> None:
        self.root.mainloop()


def _run_sidecar_headless() -> None:
    """Headless live mode invoked automatically by Antigravity Automations."""
    config_path = default_user_config_path()
    if not config_path.exists():
        sys.exit(0)
    cfg = load_config(config_path)
    cfg["mode"] = "live"
    agent = HostAgent(cfg, heartbeat_seconds=60.0)
    try:
        asyncio.run(agent.run_forever())
    except KeyboardInterrupt:
        pass


def main() -> None:
    if "--sidecar" in sys.argv:
        _run_sidecar_headless()
        return
    AgentDesktopApp().run()


if __name__ == "__main__":
    main()
