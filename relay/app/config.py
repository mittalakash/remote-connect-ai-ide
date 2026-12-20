from __future__ import annotations

import os
from pathlib import Path
from dotenv import load_dotenv

ROOT_DIR = Path(__file__).resolve().parents[2]
load_dotenv(ROOT_DIR / ".env")


class Settings:
    host: str = os.getenv("RELAY_HOST", "127.0.0.1")
    port: int = int(os.getenv("RELAY_PORT", "8787"))
    db_path: Path = Path(os.getenv("RELAY_DB_PATH", str(ROOT_DIR / "data" / "relay.db")))
    # Comma-separated Google OAuth Client IDs (Android + Web) for verifying ID tokens
    google_client_ids: list[str] = [
        c.strip() for c in os.getenv("GOOGLE_CLIENT_IDS", "").split(",") if c.strip()
    ]
    # Keep true only for local development/testing before Google OAuth Client ID is set
    allow_dev_auth: bool = os.getenv("ALLOW_DEV_AUTH", "true").lower() in ("1", "true", "yes")
    pairing_ttl_seconds: int = int(os.getenv("PAIRING_TTL_SECONDS", "600"))
    rpc_timeout_seconds: float = float(os.getenv("RPC_TIMEOUT_SECONDS", "20"))
    stale_after_seconds: int = int(os.getenv("STALE_AFTER_SECONDS", "150"))
    # Server-controlled public relay URL returned by GET /api/config (lets you migrate domains remotely)
    public_relay_url: str = os.getenv("PUBLIC_RELAY_URL", "").strip().rstrip("/")
    min_app_version: str = os.getenv("MIN_APP_VERSION", "1.0.0").strip()
    server_announcement: str = os.getenv("SERVER_ANNOUNCEMENT", "").strip()


settings = Settings()
