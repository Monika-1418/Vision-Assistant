
import os
import asyncio
import base64
import json
from io import BytesIO

from dotenv import load_dotenv
from fastapi import FastAPI, File, UploadFile, HTTPException, Form
from groq import AsyncGroq
from pydantic import BaseModel
from PIL import Image
from ultralytics import YOLO


# ============================================================
# ENVIRONMENT AND APPLICATION SETUP
# ============================================================

load_dotenv()

app = FastAPI(
    title="Vision Assistant API",
    description="AI-powered assistive vision backend",
    version="2.2.0"
)

api_key = os.getenv("GROQ_API_KEY")

if not api_key:
    raise RuntimeError("GROQ_API_KEY is missing from .env")

client = AsyncGroq(api_key=api_key)


# ============================================================
# LANGUAGE CONFIGURATION
# ============================================================

LANGUAGE_NAMES = {
    "en": "English",
    "english": "English",
    "en-in": "English",

    "ta": "Tamil",
    "tamil": "Tamil",
    "ta-in": "Tamil",

    "kn": "Kannada",
    "kannada": "Kannada",
    "kn-in": "Kannada",

    "te": "Telugu",
    "telugu": "Telugu",
    "te-in": "Telugu",

    "hi": "Hindi",
    "hindi": "Hindi",
    "hi-in": "Hindi"
}


def normalize_language(language: str | None) -> str:
    if not language:
        return "English"

    cleaned = language.strip().lower()

    return LANGUAGE_NAMES.get(
        cleaned,
        LANGUAGE_NAMES.get(
            cleaned.split("-")[0],
            "English"
        )
    )


# ============================================================
# YOLO MODEL SETUP
# ============================================================

MODEL_PATH = os.path.join(
    os.path.dirname(os.path.abspath(__file__)),
    "yolo11n.pt"
)

if not os.path.exists(MODEL_PATH):
    raise RuntimeError(f"YOLO model not found: {MODEL_PATH}")

print("Loading YOLO model...")

yolo_model = YOLO(MODEL_PATH)

print("YOLO model loaded successfully!")


# ============================================================
# SHARED IMAGE VALIDATION
# ============================================================

ALLOWED_IMAGE_TYPES = {
    "image/jpeg",
    "image/png",
    "image/webp"
}

MAX_IMAGE_SIZE = 10 * 1024 * 1024


async def read_image(file: UploadFile):

    if file.content_type not in ALLOWED_IMAGE_TYPES:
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

    if len(image_bytes) > MAX_IMAGE_SIZE:
        raise HTTPException(
            status_code=413,
            detail="Image must be smaller than 10 MB."
        )

    try:
        image = Image.open(
            BytesIO(image_bytes)
        ).convert("RGB")

        return image_bytes, image

    except Exception:
        raise HTTPException(
            status_code=400,
            detail="The uploaded file is not a valid image."
        )


# ============================================================
# SHARED YOLO DETECTION
# ============================================================

def run_yolo_detection(image, confidence_threshold=0.35):

    image_width, image_height = image.size

    results = yolo_model.predict(
        source=image,
        imgsz=640,
        conf=confidence_threshold,
        device="cpu",
        verbose=False
    )

    detected_objects = []

    for result in results:

        if result.boxes is None:
            continue

        for box in result.boxes:

            class_id = int(box.cls[0])
            confidence = float(box.conf[0])

            object_name = yolo_model.names[class_id]

            x1, y1, x2, y2 = box.xyxy[0].tolist()

            center_x = (x1 + x2) / 2
            normalized_x = center_x / image_width

            if normalized_x < 0.35:
                position = "left"
            elif normalized_x > 0.65:
                position = "right"
            else:
                position = "centre"

            detected_objects.append({
                "name": object_name,
                "confidence": round(confidence, 3),
                "position": position,
                "bounding_box": {
                    "x1": round(x1),
                    "y1": round(y1),
                    "x2": round(x2),
                    "y2": round(y2)
                }
            })

    detected_objects.sort(
        key=lambda obj: obj["bounding_box"]["x1"]
    )

    return detected_objects


# ============================================================
# SHARED GROQ IMAGE ANALYSIS
# ============================================================

async def analyze_image_with_groq(
    image_bytes,
    content_type,
    prompt,
    max_tokens=1500
):

    encoded_image = base64.b64encode(
        image_bytes
    ).decode("utf-8")

    image_url = (
        f"data:{content_type};base64,{encoded_image}"
    )

    response = await client.chat.completions.create(
        model="qwen/qwen3.8-27b",
        messages=[
            {
                "role": "user",
                "content": [
                    {
                        "type": "text",
                        "text": prompt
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
        max_completion_tokens=max_tokens
    )

    return (
        response.choices[0].message.content or ""
    ).strip()


# ============================================================
# HOME
# ============================================================

@app.get("/")
async def home():

    return {
        "message": "Vision Assistant Backend is running!",
        "status": "success",
        "version": "2.2.0"
    }


# ============================================================
# HEALTH
# ============================================================

@app.get("/health")
async def health():

    return {
        "status": "healthy",
        "service": "Vision Assistant API",
        "object_detection": "ready",
        "vision_ai": "ready",
        "voice_assistant": "ready",
        "multilingual_scene_analysis": "ready"
    }


# ============================================================
# OBJECT DETECTION - YOLO
# ============================================================

@app.post("/detect-objects")
async def detect_objects(file: UploadFile = File(...)):

    try:

        image_bytes, image = await read_image(file)

        image_width, image_height = image.size

        detected_objects = run_yolo_detection(
            image,
            confidence_threshold=0.35
        )

        if detected_objects:

            spoken_items = []

            for obj in detected_objects:

                if obj["position"] == "centre":
                    spoken_items.append(
                        f"{obj['name']} in the centre"
                    )
                else:
                    spoken_items.append(
                        f"{obj['name']} on your {obj['position']}"
                    )

            spoken_description = (
                "I can see " +
                ", ".join(spoken_items) +
                "."
            )

        else:

            spoken_description = (
                "I could not identify any supported objects "
                "in front of the camera."
            )

        return {
            "status": "success",
            "total_objects": len(detected_objects),
            "image_width": image_width,
            "image_height": image_height,
            "position_reference": "camera image frame",
            "objects": detected_objects,
            "spoken_description": spoken_description,
            "distance_estimate": None,
            "distance_note": (
                "Exact distance is not available from "
                "this object detection model."
            )
        }

    except HTTPException:
        raise

    except Exception as error:

        print("YOLO detection error:", repr(error))

        raise HTTPException(
            status_code=500,
            detail="Object detection failed. Check backend terminal."
        )


# ============================================================
# IMAGE ANALYSIS - GROQ VISION
# ============================================================

@app.post("/analyze-image")
async def analyze_image(file: UploadFile = File(...)):

    try:

        image_bytes, image = await read_image(file)

        prompt = """
Describe this image clearly for a visually impaired person.

Identify visible objects, people, surroundings, signs,
readable text and possible obstacles.

Use simple, concise language.

Describe the approximate position of visible objects
when possible: left, centre or right.

Mention uncertainty instead of guessing.

Do not estimate physical distance from image size.
Do not claim that a path is safe based only on this image.
"""

        description = await analyze_image_with_groq(
            image_bytes,
            file.content_type,
            prompt,
            max_tokens=1024
        )

        return {
            "status": "success",
            "description": description
        }

    except HTTPException:
        raise

    except Exception as error:

        print("Groq image analysis error:", repr(error))

        raise HTTPException(
            status_code=502,
            detail="Groq image analysis failed. Check backend terminal."
        )


# ============================================================
# OPEN-ENDED MULTILINGUAL SCENE ANALYSIS
# YOLO + GROQ RUN CONCURRENTLY
# ============================================================

@app.post("/analyze-scene")
async def analyze_scene(
    file: UploadFile = File(...),
    language: str = Form("en-IN")
):

    try:

        image_bytes, image = await read_image(file)

        image_width, image_height = image.size

        output_language = normalize_language(language)

        print(
            f"Scene analysis requested in: {output_language}"
        )

        # ----------------------------------------------------
        # 1. RESIZE IMAGE FOR FASTER AI PROCESSING
        # ----------------------------------------------------

        vision_image = image.copy()

        vision_image.thumbnail((768, 768))

        optimized_stream = BytesIO()

        vision_image.save(
            optimized_stream,
            format="JPEG",
            quality=78,
            optimize=True
        )

        optimized_bytes = optimized_stream.getvalue()

        # ----------------------------------------------------
        # 2. MULTILINGUAL SCENE PROMPT
        # ----------------------------------------------------

        prompt = f"""
You are the visual scene understanding system for an
assistive application used by visually impaired people.

IMPORTANT LANGUAGE REQUIREMENT:

Generate ALL human-readable text in:
{output_language}

Use natural, grammatically correct, everyday language.

The response will be spoken aloud using text-to-speech.

Carefully inspect the entire image.

Identify clearly visible objects including:

- People and animals
- Vehicles and bicycles
- Furniture and household objects
- Roads and sidewalks
- Stairs and steps
- Poles and barriers
- Construction objects
- Objects lying on the ground
- Signs and doors
- Traffic lights
- Unusual or unfamiliar visible objects
- Potential obstacles around a person

Return ONLY a valid JSON object:

{{
    "scene_summary": "Short description in requested language.",
    "objects": [
        {{
            "name": "Object name in requested language",
            "position": "left",
            "visual_evidence": "Visible evidence in requested language.",
            "potential_obstacle": true,
            "confidence": "high"
        }}
    ],
    "caution": "Short relevant caution in requested language."
}}

Rules:

1. Report only objects supported by visible image evidence.
2. Do not invent objects hidden outside the image.
3. Include up to 8 important visible objects.
4. Position must be left, centre, right or uncertain.
5. Do not claim an object is moving from a single image.
6. Do not estimate physical distance.
7. Never claim that a walking path is safe.
8. Mark potential_obstacle true only when supported by evidence.
9. Use high, medium or low confidence.
10. Mention uncertainty explicitly.
11. Keep the description concise and useful when spoken.
12. Keep JSON property names in English exactly as shown.
13. Return valid JSON only, without Markdown code fences.
14. All descriptive text must use {output_language}.
"""

        # ----------------------------------------------------
        # 3. RUN YOLO AND GROQ CONCURRENTLY
        # ----------------------------------------------------

        yolo_task = asyncio.to_thread(
            run_yolo_detection,
            image,
            0.25
        )

        groq_task = analyze_image_with_groq(
            optimized_bytes,
            "image/jpeg",
            prompt,
            max_tokens=750
        )

        yolo_objects, raw_analysis = await asyncio.gather(
            yolo_task,
            groq_task
        )

        # ----------------------------------------------------
        # 4. PARSE GROQ JSON
        # ----------------------------------------------------

        scene_analysis = None

        try:

            cleaned = raw_analysis.strip()

            if cleaned.startswith("```"):

                cleaned = cleaned.replace(
                    "```json",
                    "",
                    1
                )

                cleaned = cleaned.replace(
                    "```",
                    ""
                ).strip()

            start = cleaned.find("{")
            end = cleaned.rfind("}")

            if start != -1 and end > start:

                scene_analysis = json.loads(
                    cleaned[start:end + 1]
                )

        except (json.JSONDecodeError, TypeError):

            scene_analysis = None

        # ----------------------------------------------------
        # 5. FALLBACK
        # ----------------------------------------------------

        if not isinstance(scene_analysis, dict):

            scene_analysis = {
                "scene_summary": (
                    raw_analysis
                    if raw_analysis
                    else "Scene analysis is unavailable."
                ),
                "objects": [],
                "caution": (
                    "Please proceed carefully. "
                    "The scene analysis could not be structured."
                )
            }

        scene_summary = str(
            scene_analysis.get(
                "scene_summary",
                "Scene analysis is incomplete."
            )
        )

        scene_objects = scene_analysis.get(
            "objects",
            []
        )

        if not isinstance(scene_objects, list):
            scene_objects = []

        # ----------------------------------------------------
        # 6. VALIDATE SCENE OBJECTS
        # ----------------------------------------------------

        validated_scene_objects = []

        for obj in scene_objects:

            if not isinstance(obj, dict):
                continue

            position = str(
                obj.get("position", "uncertain")
            ).lower()

            if position not in {
                "left",
                "centre",
                "right",
                "uncertain"
            }:
                position = "uncertain"

            confidence = str(
                obj.get("confidence", "low")
            ).lower()

            if confidence not in {
                "high",
                "medium",
                "low"
            }:
                confidence = "low"

            validated_scene_objects.append({
                "name": str(
                    obj.get("name", "Unknown object")
                ),
                "position": position,
                "visual_evidence": str(
                    obj.get("visual_evidence", "")
                ),
                "potential_obstacle": (
                    obj.get("potential_obstacle", False)
                    if isinstance(
                        obj.get("potential_obstacle", False),
                        bool
                    )
                    else False
                ),
                "confidence": confidence
            })

        # ----------------------------------------------------
        # 7. CAUTION AND SPOKEN DESCRIPTION
        # ----------------------------------------------------

        caution = str(
            scene_analysis.get(
                "caution",
                "Please proceed carefully."
            )
        )

        spoken_description = (
            scene_summary.strip() + " " + caution.strip()
        ).strip()

        # ----------------------------------------------------
        # 8. RESPONSE
        # ----------------------------------------------------

        return {
            "status": "success",
            "language": output_language,
            "image_width": image_width,
            "image_height": image_height,
            "position_reference": "camera image frame",
            "scene_summary": scene_summary,
            "scene_objects": validated_scene_objects,
            "yolo_objects": yolo_objects,
            "total_yolo_objects": len(yolo_objects),
            "total_scene_objects": len(validated_scene_objects),
            "caution": caution,
            "spoken_description": spoken_description,
            "distance_estimate": None,
            "safety_note": (
                "This is image-based assistance, not a guarantee "
                "of obstacle detection or safe navigation. "
                "Objects may be missed or incorrectly identified. "
                "Use a mobility aid and established safety practices."
            )
        }

    except HTTPException:
        raise

    except Exception as error:

        print("Scene analysis error:", repr(error))

        raise HTTPException(
            status_code=502,
            detail="Scene analysis failed. Check backend terminal."
        )


# ============================================================
# AUDIO TRANSCRIPTION - WHISPER LANGUAGE DETECTION
# ============================================================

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

        print(
            "Transcription result:",
            repr(recognized_text)
        )

        print(
            "Detected language:",
            detected_language
        )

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


# ============================================================
# COMMAND INTERPRETATION
# ============================================================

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
Reply in the same language as the user's command.
Never invent additional actions.
"""
                },
                {
                    "role": "user",
                    "content": (
                        f"Language: "
                        f"{request.detected_language or 'unknown'}\n"
                        f"Command: {recognized_text}"
                    )
                }
            ],
            response_format={
                "type": "json_object"
            },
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
