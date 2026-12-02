import base64

from fastapi import APIRouter, Depends, File, Form, HTTPException, Request, UploadFile

from backend import flow_shot
from backend.auth import limiter
from backend.config import settings
from backend.routers import cutout
from backend.app_auth import app_user

router = APIRouter(prefix="/api/app", tags=["app"])
# shortcut: ownership is per-process and is lost on restart, like flow_shot's pictures.
_owners: dict[str, str] = {}


def _prune_owners() -> None:
    for shot_id in list(_owners):
        if flow_shot.status(shot_id)[0] == "unknown":
            _owners.pop(shot_id, None)


def _claim(shot_id: str | None, user_id: str) -> None:
    if shot_id:
        _prune_owners()
        _owners[shot_id] = user_id


def _require_owner(shot_id: str, user_id: str) -> None:
    _prune_owners()
    if _owners.get(shot_id) != user_id:
        raise HTTPException(404, "No such picture (it may have expired or the service restarted).")


def _user_path(path: str, user_id: str) -> bool:
    return path.startswith(user_id + "/") and cutout._valid_cutout_path(path)


@router.post("/cutout")
@limiter.limit("10/minute")
async def app_cutout(
    request: Request,
    image: UploadFile = File(...),
    user_id: str = Depends(app_user),
):
    result = await cutout.process_cutout(image)
    for item in result["items"]:
        _claim(item.get("flatlay_id"), user_id)
    return result


@router.post("/flatlay")
@limiter.limit("30/minute")
async def app_start_flatlay(
    request: Request,
    image: UploadFile = File(...),
    name: str = Form("garment"),
    cutout_path: str = Form(...),
    user_id: str = Depends(app_user),
):
    if not _user_path(cutout_path, user_id):
        raise HTTPException(400, "Bad cut-out path")
    if not settings.FLOW_URL:
        raise HTTPException(503, "Clean pictures are not set up on this laptop.")
    raw = await image.read()
    if not raw:
        raise HTTPException(400, "Empty upload file")
    cutout.validate_image(raw, image.content_type or "image/png")
    shot_id = flow_shot.start(raw, name[:60], cutout_path)
    if shot_id is None:
        raise HTTPException(503, "Clean pictures are not set up on this laptop.")
    _claim(shot_id, user_id)
    return {"flatlay_id": shot_id}


@router.get("/flatlay/{shot_id}")
@limiter.limit("30/minute")
async def app_get_flatlay(
    shot_id: str,
    request: Request,
    user_id: str = Depends(app_user),
):
    _require_owner(shot_id, user_id)
    state, png = flow_shot.status(shot_id)
    if state == "unknown":
        raise HTTPException(404, "No such picture (it may have expired or the service restarted).")
    body = {"status": state}
    if png:
        body["png_base64"] = base64.b64encode(png).decode("ascii")
    return body


@router.post("/flatlay/{shot_id}/deliver")
@limiter.limit("30/minute")
async def app_deliver_flatlay(
    shot_id: str,
    request: Request,
    cutout_path: str = Form(...),
    user_id: str = Depends(app_user),
):
    _require_owner(shot_id, user_id)
    if not _user_path(cutout_path, user_id):
        raise HTTPException(400, "Bad cut-out path")
    if not flow_shot.deliver_to(shot_id, cutout_path):
        raise HTTPException(404, "No such picture (it may have expired or the service restarted).")
    return {"delivering": bool(settings.FLOW_CALLBACK_URL)}
