# Running Remote Connect AI IDE Agent as an Antigravity Sidecar (Live Mode)

Antigravity automatically launches **sidecars** alongside the desktop app, restarts them if they crash, and injects `ANTIGRAVITY_LS_ADDRESS` and `ANTIGRAVITY_CSRF_TOKEN` so the Host Agent runs in **real `live` mode** (no `mock` fallback).

## Setup (Per Windows / macOS User)

1. Pair the PC once (using the Windows `.exe` or `.\scripts\run-agent.ps1 pair ...`) so your config exists at:
   - Windows: `%LOCALAPPDATA%\RemoteConnectAIIDE\agent_config.json`
   - macOS: `~/Library/Application Support/RemoteConnectAIIDE/agent_config.json`

2. Create `sidecar.json` at:
   - Windows: `%USERPROFILE%\.gemini\config\sidecars\remote-connect-agent\sidecar.json`
   - macOS: `~/.gemini/config/sidecars/remote-connect-agent/sidecar.json`

   Example for Windows (replace `<YOUR_WINDOWS_USER>`):
   ```json
   {
     "display_name": "Remote Connect AI IDE Agent",
     "description": "Connects this user's live Antigravity conversations to the Remote Connect AI IDE Android app.",
     "command": "c:\\AkashWorkingFolder\\AntiGravityProject\\AntigravityRemoteApp\\.tools\\venv\\Scripts\\python.exe",
     "args": [
       "-m",
       "agent.cli",
       "start",
       "--mode",
       "live",
       "--config",
       "C:\\Users\\<YOUR_WINDOWS_USER>\\AppData\\Local\\RemoteConnectAIIDE\\agent_config.json"
     ],
     "env": {
       "PYTHONPATH": "c:\\AkashWorkingFolder\\AntiGravityProject\\AntigravityRemoteApp\\agent"
     },
     "restart_policy": "always"
   }
   ```

3. Open the **Antigravity App → Automations** (in the left sidebar) and toggle **`Remote Connect AI IDE Agent`** **ON**.
   *(If you don't see it immediately, refresh or restart the Antigravity App.)*

4. Logs are stored automatically under:
   `~/.gemini/antigravity/sidecar_data/remote-connect-agent/logs/`
