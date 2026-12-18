# 🛡️ ScamGuard — One-Tap Scam & Deepfake Protection for Seniors

> **Team Ketupat Labs** · **HACKFINITY ’26 International Hackathon** · Defence Tech & Digital Security · Universiti Teknologi Malaysia (UTM)

**ScamGuard is a safety layer that sits on top of the apps seniors already use — WhatsApp, Messenger, Telegram, SMS, email — and tells them in one tap, in plain language and out loud, whether a conversation is a scam.**

No new chat app to learn. No changes to third-party apps. Personal data is masked on the phone before anything is analysed.

---

## The Problem

Scammers don't target systems — they target people. Older users are hit hardest by:

- **Love scams** — fake overseas personas who build trust for weeks, then ask for "customs fees" or "medical bills"
- **Family impersonation** — *"Mak, ini adik, nombor baru…"* followed by an urgent transfer request
- **Macau scams** — fake police, court, LHDN or Bank Negara officers demanding money be moved to a "safe account"
- **Account takeover** — "your bank account is frozen, send your IC and TAC"
- **Parcel, job and investment lures**, and increasingly **AI voice clones and deepfake video**

These scams **move across apps** (Facebook → WhatsApp → Telegram) and rely on **secrecy** ("don't tell your children"). By the time a family member finds out, the money is gone.

## The Solution

ScamGuard gives the user a single, always-available **"check" button** and gives the family a way to step in *before* money moves.

| For the senior | For the family | For partners (banks, telcos, insurers) |
|---|---|---|
| One tap, big **Red / Amber / Green** verdict, spoken aloud in Bahasa Melayu or English | One-tap WhatsApp alert with a redacted screenshot | A privacy-first fraud-prevention touchpoint at the moment of decision — before a transfer happens |

---

## Key Capabilities

### 1. Floating Shield — works over any app
A draggable shield button floats over every app. One tap captures the screen, analyses it, and returns a verdict in seconds. Built on Android's overlay window + `MediaProjection` with a foreground service, so it stays available without modifying WhatsApp, Telegram, or any other app.

### 2. "Scan message" — check any text, anywhere
Three zero-friction ways to check a message or phone number:
- **Select text → Scan message** (system text-selection menu)
- **Share → ScamGuard** (share sheet)
- **Scan Copied Text** from the dashboard (e.g. a number from the call log)

The verdict pops up on top of the current app — the user never leaves the conversation.

### 3. Zero-Trust Privacy — masking happens on the phone
Before anything leaves the device, **Google ML Kit OCR** reads the screen and a custom matcher blacks out:
- Malaysian **IC / NRIC** numbers
- **Bank account and card** numbers (10–16 digits, any spacing)
- **OTP / TAC / PIN** codes (context-aware, so times and dates are not falsely masked)

The server only ever sees a redacted image or `•••`-masked text.

### 4. AI Scam & Deepfake Forensics
A multimodal **Google Gemini** model analyses the redacted screenshot together with a ~3-second audio clip (voice note / video call playback) and checks for:
- Love-bombing and fake personas
- Secrecy pressure and attempts to move the victim to another app
- Money-extraction hooks (fees, "safe accounts", investments, phishing links)
- Deepfake signals — unnatural facial edges, lip-sync mismatch, robotic or looped voice

It also remembers the user's last few scans, so it can detect a scam **escalating across apps** rather than judging each screen in isolation.

### 5. Works Offline
If the network or AI is unavailable, an **on-device rule engine** (14 weighted scam patterns + a reported-number check) still returns a verdict. The user is never left without an answer.

### 6. Designed for Seniors
- Full-screen traffic-light verdict with large type
- **Automatic voice readout** (Text-to-Speech) with replay
- Clear next step — *"Don't send money. Ask your family first."* — not technical jargon
- Bahasa Melayu by default, English available

### 7. One-Tap Family Escalation
"Alert Family" opens WhatsApp pre-filled with an AI-written summary and the **redacted** screenshot, addressed to a trusted contact chosen during setup.

### 8. Protection Analytics & History
Dashboard counters (threats flagged, checks, data masked), a 7-day trend chart, and breakdowns by app and scam type — all stored locally on the device.

---

## How It Works

```mermaid
flowchart LR
    subgraph Phone["📱 ScamGuard Android App"]
        A["Floating Shield tap<br/>or 'Scan message'"] --> B["Screen / text capture"]
        B --> C["On-device PII masking<br/>(ML Kit OCR + rules)"]
        C --> D["Verdict screen<br/>Red / Amber / Green + voice"]
        D --> E["Alert Family<br/>(WhatsApp)"]
        C -. "offline" .-> F["On-device<br/>scam rule engine"] --> D
    end

    subgraph Cloud["☁️ ScamGuard Forensics API (FastAPI)"]
        G["/analyze · /analyze-text"] --> H["Google Gemini<br/>multimodal model"]
        H --> G
    end

    C -- "Redacted image + audio / masked text" --> G
    G -- "Structured JSON verdict" --> D
```

**Verdict contract** — every analysis returns the same structured JSON, making it easy to integrate into other channels (bank apps, call centres, family dashboards):

```json
{
  "risk_level": "RED | AMBER | GREEN",
  "confidence_score": 0.94,
  "scam_category": "Love Scam & Secrecy Coercion",
  "red_flags": ["Asks you to keep it secret from family", "Urgent RM3,000 transfer request"],
  "deepfake_detected": false,
  "cross_app_escalation": true,
  "spoken_warning": "This looks like a scam. Please ask your family before sending money.",
  "family_alert_message": "ScamGuard flagged a high-risk scam attempt..."
}
```

---

## Technology Stack

| Layer | Technology |
|---|---|
| **Mobile** | Kotlin · Android 8.0+ (API 26–35) · Coroutines · Material Components · ViewBinding |
| **Screen & audio capture** | MediaProjection · VirtualDisplay · ImageReader · AudioPlaybackCapture with microphone fallback |
| **On-device AI** | Google ML Kit Text Recognition · custom PII matcher (IC, bank/card, OTP/TAC) |
| **Offline detection** | Rule-based scam engine (money requests, OTP/IC requests, phishing links, urgency, impersonation, secrecy, love/job/prize scams) |
| **Voice** | Android Text-to-Speech (ms-MY / en-US) |
| **Integration points** | System text-selection (`PROCESS_TEXT`), share sheet (`SEND`), overlay window, WhatsApp deep links |
| **Backend** | Python · FastAPI · Uvicorn · Pillow (image compression) |
| **Cloud AI** | Google Gemini (Flash / Flash-Lite family) via `google-genai`, JSON-mode output, automatic model failover |
| **Networking** | OkHttp multipart upload |

---

## Privacy & Security by Design

- **Data minimisation** — sensitive numbers are masked *on the device*; raw screenshots never leave the phone
- **No accounts, no tracking** — scan history and analytics are stored locally only
- **Short-lived files** — captured images and audio are temporary and cleaned up after each check
- **Family sharing uses the redacted image only**

---

## Use Cases & Partnership Opportunities

- **Banks & e-wallets** — offer ScamGuard to elderly customers as a pre-transfer safety check; plug the verdict API into existing fraud workflows
- **Telcos** — bundle as a value-added "Family Safety" service; extend the reported-number list with network intelligence
- **Insurers & caregivers** — reduce fraud losses and give adult children peace of mind
- **Government & NGOs** — public awareness campaigns with a tool that actually intervenes, not just educates

## Roadmap

- Crowdsourced and partner-fed scam-number database
- Family dashboard with real-time push alerts to the caregiver's phone
- Fully on-device AI (Gemini Nano) for offline deep analysis
- Additional languages (Chinese, Tamil)
- iOS companion app

---

## Repository Structure

```
android/
  app/        ScamGuard Android app (package: com.ketupatlabs.perisaikasih)
  chatdemo/   "Kawan Chat" — a fake messaging app with sample scam conversations, for demos
backend/
  main.py     FastAPI forensics API (/analyze, /analyze-text, /reset-session, health check)
```

## Getting Started

**Backend** (Python 3.12+ recommended)
```bash
cd backend
python -m venv .venv && source .venv/bin/activate
pip install -r requirements.txt
echo "GEMINI_API_KEY=your_key_here" > .env
uvicorn main:app --host 0.0.0.0 --port 8000
```
Without an API key, `/analyze` returns a fixed sample verdict (demo mode) and `/analyze-text` returns `503`, which makes the app use its offline checker.

**Android**
1. Open `android/` in Android Studio and run the **app** configuration.
2. The emulator connects to `http://10.0.2.2:8000` automatically. For a real phone, set the backend URL in **Settings → Server & Demo** (e.g. a Cloudflare Tunnel URL).
3. Tap **Activate Shield** and grant the overlay, notification, screen-capture and (optional) microphone permissions.

**Demo**
Install the **chatdemo** module ("Kawan Chat"), open a conversation, then either tap the floating shield or long-press a message → **Scan message**.

---

*Built with ❤️ by Team Ketupat Labs for HACKFINITY ’26.*
