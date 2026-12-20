from __future__ import annotations

import psutil

# Process name substrings for detecting running AI IDEs / tools
PROCESS_SIGNATURES: dict[str, tuple[str, ...]] = {
    "antigravity": ("antigravity",),
    "claude": ("claude",),
    "vscode": ("code.exe", "code helper", "visual studio code"),
    "cursor": ("cursor.exe", "cursor helper", "cursor"),
}


def detect_running_tools() -> list[str]:
    """Scans running processes and returns sorted list of detected tool names."""
    found: set[str] = set()
    try:
        for proc in psutil.process_iter(["name"]):
            name = (proc.info.get("name") or "").lower()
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
