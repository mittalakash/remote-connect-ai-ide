from __future__ import annotations

import hashlib
import json
import secrets
import sqlite3
import threading
import time
from pathlib import Path
from typing import Any


def utc_now_iso() -> str:
    return time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())


def hash_token(token: str) -> str:
    return hashlib.sha256(token.encode("utf-8")).hexdigest()


class RelayDatabase:
    def __init__(self, db_path: Path) -> None:
        self.db_path = db_path
        self.db_path.parent.mkdir(parents=True, exist_ok=True)
        self._lock = threading.Lock()
        self._conn = sqlite3.connect(str(self.db_path), check_same_thread=False)
        self._conn.row_factory = sqlite3.Row
        with self._lock:
            self._conn.execute("PRAGMA journal_mode=WAL;")
            self._conn.execute("PRAGMA foreign_keys=ON;")
            self._conn.execute("PRAGMA busy_timeout=5000;")
            self._init_schema()

    def _init_schema(self) -> None:
        self._conn.executescript(
            """
            CREATE TABLE IF NOT EXISTS accounts (
                email TEXT PRIMARY KEY,
                display_name TEXT NOT NULL,
                avatar_color TEXT NOT NULL DEFAULT '#1A73E8',
                created_at TEXT NOT NULL,
                last_used_at TEXT NOT NULL
            );

            CREATE TABLE IF NOT EXISTS devices (
                id TEXT PRIMARY KEY,
                account_email TEXT NOT NULL,
                hostname TEXT NOT NULL,
                display_name TEXT NOT NULL,
                os_platform TEXT NOT NULL,
                agent_version TEXT NOT NULL DEFAULT '1.0.0',
                token_hash TEXT NOT NULL UNIQUE,
                antigravity_running INTEGER NOT NULL DEFAULT 0,
                active_count INTEGER NOT NULL DEFAULT 0,
                total_count INTEGER NOT NULL DEFAULT 0,
                providers_json TEXT NOT NULL DEFAULT '["antigravity"]',
                last_seen_at TEXT NOT NULL,
                created_at TEXT NOT NULL,
                FOREIGN KEY (account_email) REFERENCES accounts(email) ON DELETE CASCADE
            );

            CREATE INDEX IF NOT EXISTS idx_devices_account ON devices(account_email);

            CREATE TABLE IF NOT EXISTS pairing_codes (
                code TEXT PRIMARY KEY,
                account_email TEXT NOT NULL,
                expires_at INTEGER NOT NULL,
                used INTEGER NOT NULL DEFAULT 0,
                created_at TEXT NOT NULL,
                FOREIGN KEY (account_email) REFERENCES accounts(email) ON DELETE CASCADE
            );

            CREATE TABLE IF NOT EXISTS history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                account_email TEXT NOT NULL,
                device_id TEXT NOT NULL,
                provider TEXT NOT NULL,
                method TEXT NOT NULL,
                prompt_text TEXT,
                input_mode TEXT NOT NULL DEFAULT 'text',
                ok INTEGER NOT NULL,
                summary TEXT,
                created_at TEXT NOT NULL
            );

            CREATE INDEX IF NOT EXISTS idx_history_account ON history(account_email, id DESC);
            """
        )
        self._conn.commit()

    def close(self) -> None:
        with self._lock:
            self._conn.close()

    def upsert_account(self, email: str, display_name: str | None = None, avatar_color: str | None = None) -> dict[str, Any]:
        norm_email = email.strip().lower()
        now = utc_now_iso()
        palette = ["#1A73E8", "#0F9D58", "#DB4437", "#F4B400", "#7B1FA2", "#00897B", "#E65100"]
        default_color = avatar_color or palette[sum(ord(c) for c in norm_email) % len(palette)]
        default_name = (display_name or norm_email.split("@")[0]).strip()
        with self._lock:
            existing = self._conn.execute("SELECT * FROM accounts WHERE email = ?", (norm_email,)).fetchone()
            if existing:
                self._conn.execute(
                    "UPDATE accounts SET display_name = ?, last_used_at = ? WHERE email = ?",
                    (display_name.strip() if display_name else existing["display_name"], now, norm_email),
                )
            else:
                self._conn.execute(
                    """
                    INSERT INTO accounts (email, display_name, avatar_color, created_at, last_used_at)
                    VALUES (?, ?, ?, ?, ?)
                    """,
                    (norm_email, default_name, default_color, now, now),
                )
            self._conn.commit()
            row = self._conn.execute("SELECT * FROM accounts WHERE email = ?", (norm_email,)).fetchone()
        return dict(row)

    def list_accounts(self) -> list[dict[str, Any]]:
        with self._lock:
            rows = self._conn.execute(
                """
                SELECT a.email, a.display_name, a.avatar_color, a.created_at, a.last_used_at,
                       COUNT(d.id) AS device_count
                FROM accounts a
                LEFT JOIN devices d ON d.account_email = a.email
                GROUP BY a.email
                ORDER BY a.last_used_at DESC
                """
            ).fetchall()
        return [dict(r) for r in rows]

    def create_pairing_code(self, account_email: str, ttl_seconds: int = 600) -> dict[str, Any]:
        norm_email = account_email.strip().lower()
        self.upsert_account(norm_email)
        code = f"{secrets.randbelow(900000) + 100000}"
        expires_at = int(time.time()) + ttl_seconds
        now = utc_now_iso()
        with self._lock:
            self._conn.execute(
                "DELETE FROM pairing_codes WHERE expires_at < ? OR used = 1",
                (int(time.time()),),
            )
            self._conn.execute(
                """
                INSERT OR REPLACE INTO pairing_codes (code, account_email, expires_at, used, created_at)
                VALUES (?, ?, ?, 0, ?)
                """,
                (code, norm_email, expires_at, now),
            )
            self._conn.commit()
        return {
            "code": f"{code[:3]}-{code[3:]}",
            "rawCode": code,
            "accountEmail": norm_email,
            "expiresAt": expires_at,
        }

    def exchange_pairing_code(
        self,
        raw_code: str,
        hostname: str,
        os_platform: str,
        display_name: str | None = None,
        agent_version: str = "1.0.0",
        providers: list[str] | None = None,
    ) -> dict[str, Any] | None:
        clean_code = raw_code.replace("-", "").strip()
        now_ts = int(time.time())
        now_iso = utc_now_iso()
        with self._lock:
            row = self._conn.execute(
                "SELECT * FROM pairing_codes WHERE code = ? AND used = 0 AND expires_at >= ?",
                (clean_code, now_ts),
            ).fetchone()
            if not row:
                return None
            account_email = row["account_email"]
            device_id = f"dev_{secrets.token_hex(8)}"
            token = secrets.token_urlsafe(32)
            token_h = hash_token(token)
            prov_json = json.dumps(providers or ["antigravity"])
            self._conn.execute("UPDATE pairing_codes SET used = 1 WHERE code = ?", (clean_code,))
            self._conn.execute(
                """
                INSERT INTO devices (
                    id, account_email, hostname, display_name, os_platform, agent_version,
                    token_hash, antigravity_running, active_count, total_count,
                    providers_json, last_seen_at, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, 0, 0, 0, ?, ?, ?)
                """,
                (
                    device_id,
                    account_email,
                    hostname,
                    (display_name or hostname).strip(),
                    os_platform,
                    agent_version,
                    token_h,
                    prov_json,
                    now_iso,
                    now_iso,
                ),
            )
            self._conn.commit()
        return {
            "deviceId": device_id,
            "deviceToken": token,
            "accountEmail": account_email,
            "displayName": (display_name or hostname).strip(),
        }

    def get_device_by_token(self, token: str) -> dict[str, Any] | None:
        token_h = hash_token(token)
        with self._lock:
            row = self._conn.execute("SELECT * FROM devices WHERE token_hash = ?", (token_h,)).fetchone()
        return self._format_device(row) if row else None

    def get_device(self, device_id: str) -> dict[str, Any] | None:
        with self._lock:
            row = self._conn.execute("SELECT * FROM devices WHERE id = ?", (device_id,)).fetchone()
        return self._format_device(row) if row else None

    def list_devices(self, account_email: str | None = None) -> list[dict[str, Any]]:
        with self._lock:
            if account_email:
                rows = self._conn.execute(
                    "SELECT * FROM devices WHERE account_email = ? ORDER BY display_name ASC",
                    (account_email.strip().lower(),),
                ).fetchall()
            else:
                rows = self._conn.execute("SELECT * FROM devices ORDER BY display_name ASC").fetchall()
        return [self._format_device(r) for r in rows]

    def update_device_heartbeat(
        self,
        device_id: str,
        antigravity_running: bool,
        active_count: int,
        total_count: int,
        providers: list[str],
        hostname: str | None = None,
        os_platform: str | None = None,
        agent_version: str | None = None,
    ) -> dict[str, Any] | None:
        now = utc_now_iso()
        with self._lock:
            row = self._conn.execute("SELECT * FROM devices WHERE id = ?", (device_id,)).fetchone()
            if not row:
                return None
            self._conn.execute(
                """
                UPDATE devices
                SET antigravity_running = ?,
                    active_count = ?,
                    total_count = ?,
                    providers_json = ?,
                    hostname = COALESCE(?, hostname),
                    os_platform = COALESCE(?, os_platform),
                    agent_version = COALESCE(?, agent_version),
                    last_seen_at = ?
                WHERE id = ?
                """,
                (
                    1 if antigravity_running else 0,
                    max(0, int(active_count)),
                    max(0, int(total_count)),
                    json.dumps(providers),
                    hostname,
                    os_platform,
                    agent_version,
                    now,
                    device_id,
                ),
            )
            self._conn.commit()
            updated = self._conn.execute("SELECT * FROM devices WHERE id = ?", (device_id,)).fetchone()
        return self._format_device(updated)

    def rename_device(self, device_id: str, display_name: str) -> dict[str, Any] | None:
        with self._lock:
            self._conn.execute(
                "UPDATE devices SET display_name = ? WHERE id = ?",
                (display_name.strip(), device_id),
            )
            self._conn.commit()
            row = self._conn.execute("SELECT * FROM devices WHERE id = ?", (device_id,)).fetchone()
        return self._format_device(row) if row else None

    def delete_device(self, device_id: str) -> bool:
        with self._lock:
            cur = self._conn.execute("DELETE FROM devices WHERE id = ?", (device_id,))
            self._conn.commit()
        return cur.rowcount > 0

    def add_history(
        self,
        account_email: str,
        device_id: str,
        provider: str,
        method: str,
        ok: bool,
        prompt_text: str | None = None,
        input_mode: str = "text",
        summary: str | None = None,
    ) -> None:
        with self._lock:
            self._conn.execute(
                """
                INSERT INTO history (account_email, device_id, provider, method, prompt_text, input_mode, ok, summary, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                (
                    account_email.strip().lower(),
                    device_id,
                    provider,
                    method,
                    prompt_text,
                    input_mode,
                    1 if ok else 0,
                    summary,
                    utc_now_iso(),
                ),
            )
            self._conn.commit()

    def list_history(self, account_email: str, device_id: str | None = None, limit: int = 50) -> list[dict[str, Any]]:
        norm_email = account_email.strip().lower()
        safe_limit = max(1, min(200, int(limit)))
        with self._lock:
            if device_id:
                rows = self._conn.execute(
                    """
                    SELECT * FROM history WHERE account_email = ? AND device_id = ?
                    ORDER BY id DESC LIMIT ?
                    """,
                    (norm_email, device_id, safe_limit),
                ).fetchall()
            else:
                rows = self._conn.execute(
                    """
                    SELECT * FROM history WHERE account_email = ?
                    ORDER BY id DESC LIMIT ?
                    """,
                    (norm_email, safe_limit),
                ).fetchall()
        return [
            {
                "id": r["id"],
                "accountEmail": r["account_email"],
                "deviceId": r["device_id"],
                "provider": r["provider"],
                "method": r["method"],
                "promptText": r["prompt_text"],
                "inputMode": r["input_mode"],
                "ok": bool(r["ok"]),
                "summary": r["summary"],
                "createdAt": r["created_at"],
            }
            for r in rows
        ]

    @staticmethod
    def _format_device(row: sqlite3.Row) -> dict[str, Any]:
        try:
            providers = json.loads(row["providers_json"])
        except (TypeError, ValueError):
            providers = ["antigravity"]
        return {
            "id": row["id"],
            "accountEmail": row["account_email"],
            "hostname": row["hostname"],
            "displayName": row["display_name"],
            "osPlatform": row["os_platform"],
            "agentVersion": row["agent_version"],
            "antigravityRunning": bool(row["antigravity_running"]),
            "activeCount": int(row["active_count"]),
            "totalCount": int(row["total_count"]),
            "providers": providers,
            "lastSeenAt": row["last_seen_at"],
            "createdAt": row["created_at"],
        }
