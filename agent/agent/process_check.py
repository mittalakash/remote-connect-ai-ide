from __future__ import annotations

import getpass
import psutil

# Process name substrings for detecting running AI IDEs / tools
PROCESS_SIGNATURES: dict[str, tuple[str, ...]] = {
    "antigravity": ("antigravity",),
    "claude": ("claude",),
    "vscode": ("code.exe", "code helper", "visual studio code"),
    "cursor": ("cursor.exe", "cursor helper", "cursor"),
}


def _normalize_username(raw: str) -> str:
    """Normalizes 'DOMAIN\\User' or 'user' to lowercase bare username."""
    return raw.strip().split("\\")[-1].split("/")[-1].lower()


def detect_running_tools(current_user: str | None = None) -> list[str]:
    """
    Scans processes owned by the current OS user only so multiple signed-in
    Windows/macOS users on the same machine do not see each other's IDEs.
    """
    target_user = _normalize_username(current_user or getpass.getuser())
    found: set[str] = set()
    try:
        for proc in psutil.process_iter(["name", "username"]):
            try:
                proc_user = proc.info.get("username")
                if not proc_user or _normalize_username(str(proc_user)) != target_user:
                    continue
                name = (proc.info.get("name") or "").lower()
            except (psutil.AccessDenied, psutil.NoSuchProcess, psutil.ZombieProcess):
                continue
            if not name:
                continue
            for tool, patterns in PROCESS_SIGNATURES.items():
                if tool in found:
                    continue
                if any(pat in name for pat in patterns):
                    found.add(tool)
    except Exception:  # noqa: BLE001
        pass
    return sorted(found)
