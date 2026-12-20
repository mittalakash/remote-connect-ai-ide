# Google Play Store Listing & Submission Checklist

## App Details
- **App Name:** Remote Connect AI IDE
- **Package ID:** `com.remoteconnect.aiide`
- **Version:** `1.1.0` (`versionCode = 10`)
- **Min Android Version:** Android 5.0 (API 21) — maximum older-phone compatibility with Jetpack Compose
- **Target Android Version:** Android 16 (API 36) — meets 2026 Google Play requirement
- **Category:** Tools / Productivity
- **Price:** Free (no ads)
- **Privacy Policy URL:** `https://mittalakash.github.io/remote-connect-ai-ide/privacy.html`

## Short Description (max 80 chars)
Manage AI coding sessions across your PCs and Google accounts with voice chat.

## Full Description
Remote Connect AI IDE lets you monitor and steer AI coding sessions on your paired Windows and macOS computers straight from your Android phone — even on older Android 5.0+ spare devices.

Key features:
• Google Account Switcher: Pick from Google accounts on your phone and switch instantly to view each account's online computers.
• Live Device Status: See which PCs and MacBooks are online and running your AI IDEs in real time.
• Real Project Grouping: Group sessions by Project, Status, or Date, filter by project, and create new project folders on your host machine.
• Full Chat Transcripts & Copy: Open any chat to read live progress updates, long-press to select text, or copy messages in one tap.
• Live Model Selection: Switch between all models available on your host IDE account.
• On-Device Voice Chat: Dictate prompts hands-free with your mic and have replies read aloud with Text-to-Speech.
• Keep Screen Awake: Optional Settings toggle prevents display sleep while monitoring running tasks.
• Offline Cache: Built-in SQLite cache loads your accounts, devices, and recent sessions immediately.

Requires installing the free Remote Connect Host Agent on each Windows or macOS computer you want to manage.

## Data Safety Form Answers
- **Does your app collect or share user data?** Yes (collects, does NOT share with third parties for ads/marketing).
- **Is all user data encrypted in transit?** Yes (HTTPS / WSS only).
- **Data types collected:**
  - Personal info → Email address (app functionality, account management)
  - Personal info → Name (display name, app functionality)
  - App activity → User-entered prompts & conversation metadata (app functionality)
  - Device or other IDs → Paired computer identifiers (app functionality)
- **Microphone (`RECORD_AUDIO`):** Handled on-device / via Android `SpeechRecognizer`; audio is not uploaded to the relay server.
- **Ads:** No.

## Pre-Production Security Checklist
- [ ] Set `ALLOW_DEV_AUTH=false` and configure `GOOGLE_CLIENT_IDS` in `.env` on the Relay Server.
- [ ] Swap `PUBLIC_RELAY_URL` to a dedicated brand domain if you want full separation from `mgshealthandwellness.com`.
- [ ] Back up `.tools/keystore/release.jks` and `android/keystore.properties` in a secure location outside this PC!
- [ ] Upload `android/app/build/outputs/bundle/release/app-release.aab` to **Play Console → Internal / Closed Testing**.
- [ ] Provide a 512×512 PNG store icon, 1024×500 PNG feature graphic, and 2–8 phone screenshots.
