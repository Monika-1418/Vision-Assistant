
import os
import base64
import json

from dotenv import load_dotenv
from fastapi import FastAPI, File, UploadFile, HTTPException
from groq import AsyncGroq
from pydantic import BaseModel

load_dotenv()

app = FastAPI(
    title="Vision Assistant API",
    description="Online AI backend for Vision Assistant",
    version="1.0.0"
)

api_key = os.getenv("GROQ_API_KEY")

if not api_key:
    raise RuntimeError("GROQ_API_KEY is missing from .env")

client = AsyncGroq(api_key=api_key)


# ---------------- HOME ----------------

@app.get("/")
async def home():
    return {
        "message": "Vision Assistant Backend is running!",
        "status": "success"
    }


# ---------------- HEALTH ----------------

@app.get("/health")
async def health():
    return {
        "status": "healthy",
        "service": "Vision Assistant API"
    }


# ---------------- IMAGE ANALYSIS ----------------

@app.post("/analyze-image")
async def analyze_image(file: UploadFile = File(...)):

    allowed_types = [
        "image/jpeg",
        "image/png",
        "image/webp"
    ]

    if file.content_type not in allowed_types:
        raise HTTPException(
            status_code=400,
            detail="Please upload a JPG, PNG, or WEBP image."
        )

    image_bytes = await file.read()

    if not image_bytes:
        raise HTTPException(
            status_code=400,
            detail="Image is empty."
        )

    if len(image_bytes) > 10 * 1024 * 1024:
        raise HTTPException(
            status_code=413,
            detail="Image must be smaller than 10 MB."
        )

    encoded_image = base64.b64encode(
        image_bytes
    ).decode("utf-8")

    image_url = (
        f"data:{file.content_type};base64,{encoded_image}"
    )

    try:
        response = await client.chat.completions.create(
            model="qwen/qwen3.8-27b",
            messages=[
                {
                    "role": "user",
                    "content": [
                        {
                            "type": "text",
                            "text": (
                                "Describe this image clearly for a "
                                "visually impaired person. Identify "
                                "visible objects, people, surroundings, "
                                "text, and possible obstacles. "
                                "Use simple, concise language. "
                                "Mention uncertainty instead of guessing."
                            )
                        },
                        {
                            "type": "image_url",
                            "image_url": {
                                "url": image_url
                            }
                        }
                    ]
                }
            ],
            temperature=0.2,
            max_completion_tokens=1024
        )

        description = response.choices[0].message.content

        return {
            "status": "success",
            "description": description
        }

    except Exception as error:
        print("Groq image analysis error:", repr(error))

        raise HTTPException(
            status_code=502,
            detail="Groq image analysis failed. Check backend terminal."
        )


# ---------------- AUDIO TRANSCRIPTION ----------------

@app.post("/transcribe-audio")
async def transcribe_audio(file: UploadFile = File(...)):

    audio_bytes = await file.read()

    print(
        f"Audio received: filename={file.filename}, "
        f"type={file.content_type}, "
        f"size={len(audio_bytes)} bytes"
    )

    if not audio_bytes:
        raise HTTPException(
            status_code=400,
            detail="Audio file is empty."
        )

    if len(audio_bytes) < 1024:
        raise HTTPException(
            status_code=400,
            detail="Audio recording is too short."
        )

    if len(audio_bytes) > 25 * 1024 * 1024:
        raise HTTPException(
            status_code=413,
            detail="Audio file must be smaller than 25 MB."
        )

    try:
        transcription = await client.audio.transcriptions.create(
            file=(
                file.filename or "recording.m4a",
                audio_bytes,
                file.content_type or "audio/mp4"
            ),
            model="whisper-large-v3",
            response_format="verbose_json",
            temperature=0.0
        )

        recognized_text = (
            getattr(transcription, "text", "") or ""
        ).strip()

        detected_language = getattr(
            transcription,
            "language",
            "unknown"
        )

        print("Transcription result:", repr(recognized_text))
        print("Detected language:", detected_language)

        return {
            "status": "success",
            "recognized_text": recognized_text,
            "detected_language": detected_language
        }

    except Exception as error:
        print(
            "Groq audio transcription error:",
            repr(error)
        )

        raise HTTPException(
            status_code=502,
            detail="Audio transcription failed. Check backend terminal."
        )


# ---------------- COMMAND INTERPRETATION ----------------

class CommandRequest(BaseModel):
    recognized_text: str
    detected_language: str | None = None


@app.post("/interpret-command")
async def interpret_command(request: CommandRequest):

    recognized_text = request.recognized_text.strip()

    if not recognized_text:
        raise HTTPException(
            status_code=400,
            detail="Recognized command is empty."
        )

    try:
        response = await client.chat.completions.create(
            model="openai/gpt-oss-20b",
            messages=[
                {
                    "role": "system",
                    "content": """
You are the voice command interpreter for Vision Assistant,
an Android application for visually impaired people.

Understand commands in English and other languages.

Return ONLY a valid JSON object with these fields:
{
  "action": "OPEN_CAMERA",
  "reply": "Opening camera"
}

Allowed actions:

OPEN_CAMERA - User wants to open the camera or start live detection.
OPEN_IMAGE - User wants to capture or analyze an image.
HELP - User asks for help or available commands.
STOP - User explicitly wants to stop listening or close the assistant.
UNKNOWN - The command is not understood.

Keep reply short and simple.
Never invent additional actions.
"""
                },
                {
                    "role": "user",
                    "content": (
                        f"Language: {request.detected_language or 'unknown'}\n"
                        f"Command: {recognized_text}"
                    )
                }
            ],
            response_format={"type": "json_object"},
            temperature=0.1,
            max_completion_tokens=200
        )

        content = response.choices[0].message.content

        result = json.loads(content)

        allowed_actions = {
            "OPEN_CAMERA",
            "OPEN_IMAGE",
            "HELP",
            "STOP",
            "UNKNOWN"
        }

        action = result.get(
            "action",
            "UNKNOWN"
        ).upper()

        if action not in allowed_actions:
            action = "UNKNOWN"

        return {
            "status": "success",
            "action": action,
            "reply": result.get(
                "reply",
                "Sorry, I did not understand."
            )
        }

    except Exception as error:
        print(
            "Groq command interpretation error:",
            repr(error)
        )

        raise HTTPException(
            status_code=502,
            detail="Command interpretation failed. Check backend terminal."
        )
