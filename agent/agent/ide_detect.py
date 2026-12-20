from __future__ import annotations

import os
import platform
import shutil
from pathlib import Path


def _windows_install_candidates(tool: str) -> list[Path]:
    local = Path(os.getenv("LOCALAPPDATA") or Path.home() / "AppData" / "Local")
    pf = Path(os.getenv("ProgramFiles") or r"C:\Program Files")
    if tool == "vscode":
        return [
            local / "Programs" / "Microsoft VS Code" / "bin" / "code.cmd",
            local / "Programs" / "Microsoft VS Code" / "Code.exe",
            pf / "Microsoft VS Code" / "Code.exe",
        ]
    if tool == "cursor":
        return [
            local / "Programs" / "cursor" / "resources" / "app" / "bin" / "cursor.cmd",
            local / "Programs" / "cursor" / "Cursor.exe",
        ]
    if tool == "claude":
        return [
            Path.home() / ".local" / "bin" / "claude.exe",
            Path.home() / ".claude" / "local" / "claude.exe",
        ]
    return []


def _macos_install_candidates(tool: str) -> list[Path]:
    if tool == "vscode":
        return [
            Path("/Applications/Visual Studio Code.app/Contents/Resources/app/bin/code"),
            Path("/Applications/Visual Studio Code.app"),
        ]
    if tool == "cursor":
        return [
            Path("/Applications/Cursor.app/Contents/Resources/app/bin/cursor"),
            Path("/Applications/Cursor.app"),
        ]
    if tool == "claude":
        return [
            Path("/opt/homebrew/bin/claude"),
            Path("/usr/local/bin/claude"),
            Path.home() / ".local" / "bin" / "claude",
        ]
    return []


def find_cli(tool: str) -> str | None:
    """Returns the executable path for a supported AI IDE / CLI if installed."""
    cli_name = {"vscode": "code", "cursor": "cursor", "claude": "claude"}.get(tool)
    if not cli_name:
        return None
    found = shutil.which(cli_name)
    if found:
        return found
    system = platform.system().lower()
    candidates = _windows_install_candidates(tool) if system == "windows" else _macos_install_candidates(tool)
    for path in candidates:
        if path.exists():
            return str(path)
    return None


def detect_installed_ides() -> list[str]:
    """Auto-detects installed IDEs/CLIs on the current computer."""
    installed: list[str] = []
    if (Path.home() / ".gemini").exists():
        installed.append("antigravity")
    if find_cli("claude") or (Path.home() / ".claude").exists():
        installed.append("claude")
    if find_cli("vscode"):
        installed.append("vscode")
    if find_cli("cursor"):
        installed.append("cursor")
    return sorted(installed)
