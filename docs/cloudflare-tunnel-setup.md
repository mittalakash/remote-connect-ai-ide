# Named Cloudflare Tunnel Setup Guide (Permanent Free URL)

This guide exposes your **Remote Connect AI IDE** Relay Server (running locally on `http://127.0.0.1:8787`) over a **permanent, free `https://` and `wss://` URL** using your existing Cloudflare account — with **zero open router ports** and automatic restart after Windows reboots.

> **Important:** Use a **Named Tunnel** (permanent subdomain like `ag-relay.yourdomain.com`), **not** a Quick Tunnel (`trycloudflare.com`).

---

## Step 1 — Pick a Domain Already in Your Cloudflare Account
1. Sign in to [Cloudflare Zero Trust Dashboard](https://one.dash.cloudflare.com/) (Free plan, no billing needed).
2. Confirm which of your domains is already active on Cloudflare DNS (for example, `yourdomain.com`).
3. Choose a subdomain for this relay, e.g.:
   - `ag-relay.yourdomain.com`

---

## Step 2 — Create the Named Tunnel (Easiest: Zero Trust Dashboard)
1. In **Zero Trust Dashboard**, go to **Networks → Tunnels → Create a tunnel**.
2. Choose **Cloudflared** → Click **Next**.
3. Name it **`remote-connect-relay`** → Click **Save tunnel**.
4. Select **Windows → 64-bit** and copy the install command shown on screen (it contains your unique tunnel token).
5. Run that command in **Administrator PowerShell** on this always-on PC:
   ```powershell
   .\.tools\cloudflared\cloudflared.exe service install <YOUR_TUNNEL_TOKEN>
   ```
   *(This installs `cloudflared` as an automatic Windows Service so it starts every time Windows boots!)*

---

## Step 3 — Route Your Permanent Subdomain to the Local Relay
1. Back in the Cloudflare Tunnel page, click **Next** to open **Public Hostname**.
2. Fill in:
   - **Subdomain:** `ag-relay`
   - **Domain:** pick one of your existing Cloudflare domains (e.g., `yourdomain.com`)
   - **Type:** `HTTP`
   - **URL:** `127.0.0.1:8787`
3. Click **Save tunnel**.

Cloudflare automatically creates the DNS record and manages free SSL/TLS certificates for both:
- **REST API:** `https://ag-relay.yourdomain.com`
- **WebSockets:** `wss://ag-relay.yourdomain.com`

---

## Step 4 — Verify Everything Works
1. Start the local Relay Server on this PC:
   ```powershell
   .\scripts\run-relay.ps1
   ```
2. Open in any browser (or from mobile data on your phone!):
   ```text
   https://ag-relay.yourdomain.com/health
   ```
   Expected response:
   ```json
   { "ok": true, "service": "remote-connect-ai-ide-relay", "version": "1.0.0", "onlineDevices": 0 }
   ```
3. In the **Remote Connect AI IDE** Android app (Settings → Relay Server URL), enter:
   ```text
   https://ag-relay.yourdomain.com
   ```
4. Pair any PC or MacBook using:
   ```powershell
   .\scripts\run-agent.ps1 pair --server https://ag-relay.yourdomain.com --code 123-456
   .\scripts\run-agent.ps1 start
   ```

---

## Step 5 — Optional: Auto-Start Relay Server on Windows Boot
To keep the Relay Server running automatically alongside `cloudflared`:
1. Open **Task Scheduler → Create Task...**
2. Trigger: **At startup** (check *"Run whether user is logged on or not"*).
3. Action: **Start a program**
   - Program: `powershell.exe`
   - Arguments: `-ExecutionPolicy Bypass -File "c:\AkashWorkingFolder\AntiGravityProject\AntigravityRemoteApp\scripts\run-relay.ps1"`
4. Settings: Check *"Restart the task every 1 minute if it fails"*.

---

## Step 6 — Production Security Checklist (Before Public Users)
- [ ] Set `ALLOW_DEV_AUTH=false` in `.env`
- [ ] Add your Google OAuth **Web / Android Client ID(s)** to `GOOGLE_CLIENT_IDS` in `.env`
- [ ] Keep `RELAY_HOST=127.0.0.1` so the relay is **only** reachable through Cloudflare Tunnel (never exposed directly on your router)
- [ ] Confirm Cloudflare SSL/TLS mode is **Full (strict)**
- [ ] Add rate-limiting rule in Cloudflare WAF on `/api/devices/pair` if opening publicly
