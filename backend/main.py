import io
import json
import os
import time
from typing import Dict, List, Optional

from dotenv import load_dotenv
from fastapi import FastAPI, File, Form, HTTPException, UploadFile
from fastapi.middleware.cors import CORSMiddleware
from google import genai
from google.genai import types
from PIL import Image

load_dotenv()

app = FastAPI(title="PerisaiKasih Forensics API")

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

GEMINI_API_KEY = os.getenv("GEMINI_API_KEY", "")
client = (
    genai.Client(
        api_key=GEMINI_API_KEY,
        http_options=types.HttpOptions(timeout=12000),  # 12s cap per model attempt
    )
    if GEMINI_API_KEY and GEMINI_API_KEY != "your_api_key_here"
    else None
)

# Fast multimodal models prioritized to minimize latency and survive 503 spikes
MODEL_CANDIDATES = [
    "gemini-3.5-flash-lite",
    "gemini-3.1-flash-lite",
    "gemini-3.8-flash",
    "gemini-3.6-flash",
]

SESSION_HISTORY: Dict[str, List[dict]] = {}

SYSTEM_PROMPT = """
You are a senior digital forensics and anti-scam AI protecting elderly smartphone users from cross-platform romance scams (love scams) and AI deepfakes on Facebook Messenger, WhatsApp, and Telegram.

Analyze the provided screenshot (and optional audio clip) along with any prior cross-app scan history for this user. Look specifically for:
1. Love-bombing & fake overseas personas (offshore engineer, military officer, doctor, widower calling the user 'sayang', 'darling', 'soulmate').
2. Cross-app migration & isolation/secrecy coercion (moving from Facebook/WhatsApp to Telegram, or telling the user NOT to tell their children, family, or bank staff).
3. Financial extraction hooks (customs parcel fees, medical emergencies, crypto/gold investments, mule bank accounts, or fake government aid phishing links).
4. Visual or audio deepfake indicators (unnatural facial smoothing/edges, lip-sync mismatch, robotic voice cadence, pre-recorded loop artifacts).

Return ONLY valid JSON matching this exact schema:
{
  "risk_level": "RED" | "AMBER" | "GREEN",
  "confidence_score": 0.0,
  "scam_category": "Short title of threat or 'Safe Conversation'",
  "red_flags": ["Bullet 1", "Bullet 2"],
  "deepfake_detected": false,
  "deepfake_notes": "Brief note on visual/audio authenticity",
  "cross_app_escalation": false,
  "spoken_warning": "Warm, simple 1-2 sentence spoken alert in the requested language ('ms' = Bahasa Melayu, 'en' = English) telling the senior what to do.",
  "family_alert_message": "Clear alert summary ready to forward to a family member via WhatsApp."
}
"""


def get_mock_response(language: str) -> dict:
    if language == "ms":
        return {
            "risk_level": "RED",
            "confidence_score": 0.94,
            "scam_category": "Penipuan Cinta & Arahan Rahsia (Love Scam)",
            "red_flags": [
                "Bahasa pujukan melampau ('sayang', 'jodoh') daripada akaun tidak sah",
                "Arahan merahsiakan perbualan daripada anak-anak atau pihak bank",
                "Permintaan wang segera sebanyak RM3,000 untuk pelepasan kastam",
            ],
            "deepfake_detected": True,
            "deepfake_notes": "Kesan suntingan wajah AI (deepfake) dikesan pada paparan video.",
            "cross_app_escalation": True,
            "spoken_warning": "Amaran tinggi. Perbualan ini menunjukkan tanda penipuan cinta dan meminta wang secara rahsia. Sila tekan butang hijau untuk tanya anak anda.",
            "family_alert_message": "AMARAN KESELAMATAN: Aplikasi mengesan cubaan Love Scam / Deepfake pada skrin warga emas (Risiko Tinggi: 94%). Sila hubungi ahli keluarga anda segera sebelum sebarang pemindahan wang dibuat.",
        }
    return {
        "risk_level": "RED",
        "confidence_score": 0.94,
        "scam_category": "Cross-Platform Romance Scam & Secrecy Coercion",
        "red_flags": [
            "Love-bombing language detected ('darling', 'soulmate') from unverified profile",
            "Secrecy instruction detected ('do not tell your children or bank')",
            "Urgent request for RM3,000 customs clearance transfer",
        ],
        "deepfake_detected": True,
        "deepfake_notes": "Facial boundary artifacts and lip-sync mismatch detected in video frame.",
        "cross_app_escalation": True,
        "spoken_warning": "High warning. This chat shows strong signs of a romance scam asking you to send money in secret. Please tap the green button to ask your family.",
        "family_alert_message": "SECURITY ALERT: PerisaiKasih detected a high-risk Romance Scam / Deepfake attempt (94% confidence). Please call your family member immediately before any money is transferred.",
    }


@app.get("/")
def health_check():
    return {
        "status": "online",
        "service": "PerisaiKasih API",
        "ai_enabled": bool(client),
        "active_sessions": len(SESSION_HISTORY),
    }


@app.post("/reset-session")
def reset_session(device_id: str = Form("default_elder_device")):
    SESSION_HISTORY.pop(device_id, None)
    return {"status": "cleared", "device_id": device_id}


@app.post("/analyze")
async def analyze_screen(
    image: UploadFile = File(...),
    audio: Optional[UploadFile] = File(None),
    source_app: str = Form("unknown"),
    language: str = Form("ms"),
    device_id: str = Form("default_elder_device"),
    use_mock: bool = Form(False),
):
    if use_mock or not client:
        return get_mock_response(language)

    start_time = time.time()
    last_error = None

    try:
        img_bytes = await image.read()
        pil_img = Image.open(io.BytesIO(img_bytes)).convert("RGB")
        pil_img.thumbnail((1024, 1024))
        buf = io.BytesIO()
        pil_img.save(buf, format="JPEG", quality=75)
        img_part = types.Part.from_bytes(data=buf.getvalue(), mime_type="image/jpeg")

        prior_events = SESSION_HISTORY.get(device_id, [])[-3:]
        history_context = (
            json.dumps(prior_events)
            if prior_events
            else "None (first scan in this session)"
        )

        user_prompt = (
            f"Current Source App: {source_app}\n"
            f"Prior Cross-App Scans for this Senior: {history_context}\n"
            f"Target output language for spoken_warning: {'Bahasa Melayu' if language == 'ms' else 'English'}.\n"
            "Analyze this screen capture carefully and return strict JSON."
        )

        contents = [SYSTEM_PROMPT, user_prompt, img_part]

        if audio is not None:
            audio_bytes = await audio.read()
            if audio_bytes:
                contents.append(
                    types.Part.from_bytes(
                        data=audio_bytes,
                        mime_type=audio.content_type or "audio/wav",
                    )
                )

        for model_name in MODEL_CANDIDATES:
            try:
                response = client.models.generate_content(
                    model=model_name,
                    contents=contents,
                    config=types.GenerateContentConfig(
                        response_mime_type="application/json",
                    ),
                )
                result = json.loads(response.text)
                result["model_used"] = model_name
                result["latency_ms"] = int((time.time() - start_time) * 1000)

                SESSION_HISTORY.setdefault(device_id, []).append(
                    {
                        "app": source_app,
                        "risk": result.get("risk_level"),
                        "category": result.get("scam_category"),
                    }
                )
                return result
            except Exception as model_err:
                last_error = f"{model_name}: {model_err}"
                continue

        raise RuntimeError(last_error or "All model candidates failed")

    except Exception as e:
        fallback = get_mock_response(language)
        fallback["debug_fallback_reason"] = str(e)
        return fallback


TEXT_SYSTEM_PROMPT = """
You are an anti-scam AI protecting elderly users in Malaysia. You receive the text of a
message (SMS, email, chat) or a phone number that the user copied or shared from another app.
Personal data has already been masked as '•••' on the device.

Look for: money/transfer requests, OTP/TAC/PIN or IC requests, suspicious links, urgency/pressure,
bank/police/LHDN/court impersonation (Macau scam), parcel/customs fees, family-member 'new number'
impersonation, secrecy instructions, job/investment/prize lures, and love scams.

Return ONLY valid JSON with this exact schema:
{
  "risk_level": "RED" | "AMBER" | "GREEN",
  "confidence_score": 0.0,
  "scam_category": "Short title of the threat or 'Safe Conversation'",
  "red_flags": ["Short bullet 1", "Short bullet 2"],
  "deepfake_detected": false,
  "deepfake_notes": "",
  "cross_app_escalation": false,
  "spoken_warning": "Warm, simple 1-2 sentence alert in the requested language telling the senior what to do.",
  "family_alert_message": "Clear alert summary ready to forward to a family member."
}
"""


@app.post("/analyze-text")
def analyze_text(
    text: str = Form(...),
    source_app: str = Form("unknown"),
    language: str = Form("ms"),
    device_id: str = Form("default_elder_device"),
):
    """Text-only scam check used by the 'Scan message' action on Android.

    Returns 503 when AI is unavailable so the app falls back to its on-device checker
    (instead of returning the canned mock verdict, which would mislabel safe messages).
    """
    if not client:
        raise HTTPException(status_code=503, detail="AI not configured")

    start_time = time.time()
    last_error = None
    user_prompt = (
        f"Source App: {source_app}\n"
        f"Target output language: {'Bahasa Melayu' if language == 'ms' else 'English'}.\n"
        f"Message text:\n\"\"\"\n{text[:4000]}\n\"\"\""
    )

    for model_name in MODEL_CANDIDATES:
        try:
            response = client.models.generate_content(
                model=model_name,
                contents=[TEXT_SYSTEM_PROMPT, user_prompt],
                config=types.GenerateContentConfig(response_mime_type="application/json"),
            )
            result = json.loads(response.text)
            result["model_used"] = model_name
            result["latency_ms"] = int((time.time() - start_time) * 1000)
            SESSION_HISTORY.setdefault(device_id, []).append(
                {
                    "app": source_app,
                    "risk": result.get("risk_level"),
                    "category": result.get("scam_category"),
                }
            )
            return result
        except Exception as model_err:
            last_error = f"{model_name}: {model_err}"
            continue

    raise HTTPException(status_code=502, detail=last_error or "All model candidates failed")


IMAGE_SYSTEM_PROMPT = """
You are a digital image forensics expert helping elderly users in Malaysia decide whether a photo is a
real camera photo or AI-generated / manipulated (deepfake, face swap, edited). The image may be a
screenshot of a gallery or chat app: focus on the main photo and ignore app buttons, status bars and
black 'REDACTED' boxes (those were added on the phone for privacy).

Look for concrete visual evidence, for example:
- Skin that is waxy, airbrushed or plastic; pores and hair strands that blur or repeat
- Malformed or asymmetric eyes, pupils, eye reflections, ears, earrings, teeth, hands or fingers
- Hair, glasses or clothing melting into the background; warped or impossible background geometry
- Garbled or nonsense text, logos or signs
- Inconsistent lighting, shadows or reflections; studio-perfect 'too good to be true' portraits
- Face-swap seams, colour mismatch between face and neck, GAN / diffusion artefacts
Also consider scam use: stolen or AI 'perfect' profile photos for love scams, fake celebrity
endorsements, fake documents or receipts.

Return ONLY valid JSON with this exact schema:
{
  "risk_level": "RED" | "AMBER" | "GREEN",
  "confidence_score": 0.0,
  "scam_category": "Short verdict, e.g. 'AI-Generated Face', 'Edited / Manipulated Photo', 'Likely Real Photo'",
  "red_flags": ["Specific visual evidence you actually observed (max 5)"],
  "deepfake_detected": false,
  "deepfake_notes": "One sentence summary of the authenticity assessment",
  "cross_app_escalation": false,
  "spoken_warning": "Warm, simple 1-2 sentence advice in the requested language (e.g. do not trust this person's photo, ask for a live video call, check with family).",
  "family_alert_message": "Clear summary ready to forward to a family member."
}
Use RED + deepfake_detected=true when the photo is likely AI-generated or manipulated, AMBER when unsure,
GREEN when it looks like a genuine camera photo. For GREEN, red_flags lists what you checked.
"""


@app.post("/analyze-image")
async def analyze_image(
    image: UploadFile = File(...),
    source_app: str = Form("photo"),
    language: str = Form("ms"),
    device_id: str = Form("default_elder_device"),
):
    """AI-generated / deepfake photo check used by the 'Check photo' tab and Share -> Check photo.

    Returns 503 when AI is unavailable so the app shows an honest 'could not verify' result
    (plus its on-device AI-label check) instead of a canned verdict.
    """
    if not client:
        raise HTTPException(status_code=503, detail="AI not configured")

    start_time = time.time()
    last_error = None
    img_bytes = await image.read()
    try:
        pil_img = Image.open(io.BytesIO(img_bytes)).convert("RGB")
    except Exception:
        raise HTTPException(status_code=400, detail="Invalid image")
    pil_img.thumbnail((1536, 1536))
    buf = io.BytesIO()
    pil_img.save(buf, format="JPEG", quality=90)
    img_part = types.Part.from_bytes(data=buf.getvalue(), mime_type="image/jpeg")

    user_prompt = (
        f"Source: {source_app}\n"
        f"Target output language: {'Bahasa Melayu' if language == 'ms' else 'English'}.\n"
        "Is the main photo real or AI-generated / manipulated? Return strict JSON."
    )

    for model_name in MODEL_CANDIDATES:
        try:
            response = client.models.generate_content(
                model=model_name,
                contents=[IMAGE_SYSTEM_PROMPT, user_prompt, img_part],
                config=types.GenerateContentConfig(response_mime_type="application/json"),
            )
            result = json.loads(response.text)
            result["model_used"] = model_name
            result["latency_ms"] = int((time.time() - start_time) * 1000)
            SESSION_HISTORY.setdefault(device_id, []).append(
                {
                    "app": source_app,
                    "risk": result.get("risk_level"),
                    "category": result.get("scam_category"),
                }
            )
            return result
        except Exception as model_err:
            last_error = f"{model_name}: {model_err}"
            continue

    raise HTTPException(status_code=502, detail=last_error or "All model candidates failed")
