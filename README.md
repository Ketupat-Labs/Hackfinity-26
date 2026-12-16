# PerisaiKasih — One-Tap Cross-App Love Scam & Deepfake Shield for Seniors

> **Team Ketupat Labs** | **HACKFINITY ’26 International Hackathon**  
> **Domain:** Defence Tech & Digital Security  
> **Institution:** Universiti Teknologi Malaysia (UTM)

PerisaiKasih is an accessible Android security overlay built to protect elderly smartphone users from **cross-platform romance scams (love scams)**, **secrecy coercion**, and **AI deepfakes** across **Facebook Messenger, WhatsApp, and Telegram**.

With a single tap on a persistent floating verification shield (`SEMAK`), the app redacts sensitive personal data on-device, performs multimodal Vision-Language and audio forensics via FastAPI, delivers high-contrast traffic-light verdicts with automatic spoken warnings in the user's language, and enables one-tap escalation to a trusted family member.

---

## Core Capabilities

- **Senior-First Floating Shield (`SEMAK`):** Persistent, draggable overlay button (`SYSTEM_ALERT_WINDOW`) that works across Facebook, WhatsApp, and Telegram without modifying third-party apps.
- **Zero-Trust On-Device Privacy Redaction:** Uses local ML Kit Text Recognition on Android to mask bank account numbers, NRIC/ID numbers, and OTP codes before any screenshot leaves the device.
- **Cross-App Trajectory & Grooming Forensics:** Tracks escalation across messaging apps (e.g., love-bombing on Facebook -> secrecy isolation on Telegram -> urgent transfer requests) alongside visual and audio deepfake artifact checks.
- **Accessible Traffic-Light & Voice Alerts:** Full-bleed `RED` / `AMBER` / `GREEN` verdict screen with large typography (`22sp+`) and automatic Android `TextToSpeech` readout in **Bahasa Melayu** and **English**.
- **One-Tap Family Escalation (`Ask Family / Tanya Anak`):** Pre-fills a formatted WhatsApp alert message with the redacted screen capture so a trusted child or relative can intervene before any transfer occurs.

---

## System Architecture

```mermaid
flowchart LR
    subgraph Android["Android Client (Kotlin + ML Kit)"]
        A["Floating 'SEMAK' Shield"] --> B["MediaProjection Screen Capture"]
        B --> C["On-Device PII Redaction (ML Kit)"]
        C --> D["Traffic-Light Verdict + Auto TTS + 'Ask Family' Share"]
    end

    subgraph Backend["FastAPI Forensics Engine (Python)"]
        E["POST /analyze (JPEG Compression + Session History)"]
        F["Multimodal Vision-Language Model (Gemini 3.5 Flash-Lite)"]
        E --> F --> E
    end

    C -- "Multipart HTTPS (Redacted Frame + Audio)" --> E
    E -- "Structured JSON Verdict (~3.5s)" --> D
