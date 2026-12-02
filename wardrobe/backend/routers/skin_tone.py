import asyncio
import io

from fastapi import APIRouter, File, Header, HTTPException, Request, UploadFile
from PIL import Image

from backend.auth import limiter
from backend.routers.cutout import _check_cutout_key
from backend.skin_tone import NoFaceError, analyze, palette_for

router = APIRouter(tags=["skin tone"])
MAX_IMAGE_BYTES = 8 * 1024 * 1024
ALLOWED_TYPES = {"image/jpeg", "image/png", "image/webp"}


@router.post("/api/skin-tone")
@limiter.limit("10/minute")
async def skin_tone(
    request: Request,
    image: UploadFile = File(...),
    x_cutout_key: str | None = Header(None, alias="X-Cutout-Key"),
):
    _check_cutout_key(x_cutout_key)

    content_type = (image.content_type or "").split(";", 1)[0].strip().lower()
    if content_type not in ALLOWED_TYPES:
        raise HTTPException(400, "Only JPEG, PNG and WebP images are accepted.")

    raw = await image.read(MAX_IMAGE_BYTES + 1)
    if not raw:
        raise HTTPException(400, "Empty upload file.")
    if len(raw) > MAX_IMAGE_BYTES:
        raise HTTPException(400, "Image must be 8 MB or smaller.")
    try:
        with Image.open(io.BytesIO(raw)) as uploaded:
            uploaded.verify()
    except Exception:
        raise HTTPException(400, "Upload is not a valid image.")

    try:
        detected = await asyncio.to_thread(analyze, raw)
    except NoFaceError:
        raise HTTPException(422, "No face found. Use a clear, front-facing photo in daylight.")
    return {**palette_for(detected["skin_hex"]), "tone_label": detected.get("tone_label")}
