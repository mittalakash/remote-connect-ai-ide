# Remote Connect AI IDE

A **Chrome Remote Desktop–style native Android app**, lightweight **always-on Relay Server (SQLite WAL)**, and **outbound Windows/macOS Host Agent** for managing AI coding IDEs across multiple Google accounts and machines — with **on-device Voice (STT + TTS)** and **\$0/month hosting** via a **permanent Named Cloudflare Tunnel**.

## Downloads

- **Android App (`.apk`):** [Download latest APK](https://github.com/mittalakash/remote-connect-ai-ide/releases/latest/download/RemoteConnectAIIDE.apk)
- **Windows Host Agent (`.exe`):** [Download for Windows](https://github.com/mittalakash/remote-connect-ai-ide/releases/latest/download/RemoteConnectAgent-Windows.exe)
- **macOS Host Agent (`.zip`):** [Download for macOS](https://github.com/mittalakash/remote-connect-ai-ide/releases/latest/download/RemoteConnectAgent-macOS.zip)
- **Download Page:** `https://mittalakash.github.io/remote-connect-ai-ide/`

> **Note:** Early beta binaries are unsigned; Windows SmartScreen or macOS Gatekeeper may show an "Unknown publisher" notice on first run.

## Key Features

- **Multi-Account Google Switcher:** Pick from Google accounts added on your Android phone and jump instantly between accounts to see only the PCs linked to each account.
- **Real-Time Online Presence:** Outbound WebSockets with compact 60-second heartbeats keep bandwidth minimal (~25–50 GB/month even for 1,000 always-online PCs).
- **Server-Controlled Relay Routing:** End users never see or configure a Relay URL. Updating `PUBLIC_RELAY_URL` on the server migrates all installed clients automatically via `GET /api/config`.
- **On-Device Voice Support:** Built-in Android `SpeechRecognizer` (dictate prompts) and `TextToSpeech` (read summaries aloud) — zero audio bytes cross the network and zero paid speech APIs required.
- **Offline SQLite Cache:** Android **Room (SQLite)** caches accounts, devices, and conversations locally for instant app startup.
- **Multi-Provider Ready:** Ships with `AntigravityProvider` (`live` `ConversationService` + `mock` demo mode) and a pluggable `AgentProvider` interface with v2 stubs for **Claude Code**, **VS Code**, and **Cursor**.
- **Zero Open Router Ports:** Exposed through a permanent Named **Cloudflare Tunnel** (`cloudflared`).

## Architecture

```text
Android App (Kotlin + Compose + Room SQLite + Voice)
        │  HTTPS / WSS
        ▼
Named Cloudflare Tunnel (permanent URL, zero open ports)
        │
        ▼
Relay Server (FastAPI + WebSockets + SQLite WAL)
        ▲  outbound WSS (hashed device token)
        │
Windows / macOS Host Agent  →  Antigravity (v1) / Claude, VS Code, Cursor (v2)
```

## Project Layout

```text
├── android/         # Native Kotlin + Jetpack Compose + Room SQLite + Voice app
├── relay/           # FastAPI + WebSockets + SQLite WAL relay server + pytest
├── agent/           # Outbound Host Agent + PyInstaller standalone launcher + pytest
├── .github/         # GitHub Actions CI to build Windows & macOS release binaries
├── docs/            # Download page (index.html) & Cloudflare Tunnel setup guide
└── scripts/         # Cross-user PowerShell helpers (uses project-local .tools/)
```

## Self-Hosting Quick Start

1. **Start the Relay Server (SQLite WAL):**
   ```powershell
   .\scripts\run-relay.ps1
   ```
2. **Expose permanently via Named Cloudflare Tunnel:** see [docs/cloudflare-tunnel-setup.md](docs/cloudflare-tunnel-setup.md).
3. **Run the Host Agent (dev CLI mode):**
   ```powershell
   .\scripts\run-agent.ps1 pair --server https://<your-relay-domain> --code 123-456 --name "Main PC" --mode mock
   .\scripts\run-agent.ps1 start
   ```
   *(For live Antigravity `ConversationService`, pass `--mode live` with `ANTIGRAVITY_LS_ADDRESS` and `ANTIGRAVITY_CSRF_TOKEN` configured.)*
4. **Build the Android Debug APK:**
   ```powershell
   .\scripts\build-android.ps1 assembleDebug
   ```
5. **Run tests:**
   ```powershell
   .\.tools\venv\Scripts\pytest.exe relay\tests agent\tests -v
   ```

## Security Notes

- In production, set `ALLOW_DEV_AUTH=false` and configure `GOOGLE_CLIENT_IDS` in `.env` so every client request verifies a Google ID token server-side.
- Keep `RELAY_HOST=127.0.0.1` so the relay is only reachable through your Cloudflare Tunnel.
- Device pairing tokens are single-use (10-minute expiry) and stored SHA-256 hashed in SQLite.
