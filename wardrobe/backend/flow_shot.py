"""Clean product pictures from Google Flow, through the flow-mcp app running on this laptop.

flow-mcp (github.com/GTAI-1/flow-mcp) drives Flow in its own signed-in Chrome window and serves a
local API on 127.0.0.1:8787. Images there cost 0 credits but take about 2-3 minutes each, so the
cut-out reply never waits for them: `start` runs the drawing in the background and the website
fetches it later by id (see routers/cutout.py).
"""

import asyncio
from collections import deque
import io
import logging
import secrets
import time
from pathlib import Path

import httpx
from PIL import Image

from backend.config import settings

logger = logging.getLogger("wardrobe.flow")

DEADLINE_S = 15 * 60          # per picture, counted from its turn: Flow works one at a time with 25-70 s pauses
KEEP_S = 60 * 60              # finished pictures wait this long for the website to collect them
TOKEN_FILE = Path.home() / ".flow-mcp" / "token"

# shortcut: in-memory, so pictures still drawing are lost if the service restarts; fine for one laptop.
_shots: dict[str, tuple[float, asyncio.Task]] = {}
# Where the website keeps each piece's cut-out, so a finished picture can be sent there (see deliver_to).
_targets: dict[str, str] = {}
_sent: set[str] = set()
_deliveries: set[asyncio.Task] = set()   # holds the sending tasks so they are not garbage-collected
_by_path: dict[str, str] = {}            # cut-out path -> its picture id, so asking twice draws once
_turn: tuple[asyncio.AbstractEventLoop, asyncio.Semaphore] | None = None
_urgent_waiting = 0
_drawing = 0
_outcomes: deque[dict] = deque(maxlen=10)


def recent_outcomes() -> list[dict]:
    """The last ten finished pictures, oldest first."""
    return list(_outcomes)


def is_busy() -> bool:
    return _drawing > 0


def _record_outcome(success: bool, error: str | None = None) -> None:
    _outcomes.append({"success": success, "error": error})


async def _draw_in_turn(png: bytes, name: str, urgent: bool = False) -> bytes | None:
    """One picture at a time, so a long queue (a whole closet catching up) never runs into DEADLINE_S.
    Urgent pictures (a photo just uploaded) go before ones already waiting (the catch-up)."""
    global _turn, _urgent_waiting, _drawing
    loop = asyncio.get_running_loop()
    if _turn is None or _turn[0] is not loop:
        _turn = (loop, asyncio.Semaphore(1))
    turn = _turn[1]
    if urgent:
        _urgent_waiting += 1
    try:
        while True:
            await turn.acquire()
            if urgent or _urgent_waiting == 0:
                break
            turn.release()             # an urgent picture is waiting: let it go first
            await asyncio.sleep(0.5)
    finally:
        if urgent:
            _urgent_waiting -= 1
    _drawing += 1
    try:
        return await _draw(png, name)
    except asyncio.CancelledError:
        _record_outcome(False, "Picture drawing was cancelled")
        raise
    finally:
        _drawing -= 1
        turn.release()


def _prompt(name: str) -> str:
    return (
        f"Product photo of exactly the {name.lower()} in the reference image, on its own with no person: "
        "same colour, same fabric texture and wash, same seams, same print and logos, same fit. "
        "Laid flat on a clean pure white background, top-down flat lay, neatly smoothed, "
        "soft even studio lighting, subtle natural shadow, sharp focus, e-commerce catalog style."
    )


def _on_white(png: bytes) -> bytes:
    """The cut-out on white as a JPEG: only this garment is in the reference, never the person."""
    with Image.open(io.BytesIO(png)) as crop:
        rgba = crop.convert("RGBA")
    white = Image.new("RGB", rgba.size, (255, 255, 255))
    white.paste(rgba, mask=rgba.getchannel("A"))
    buf = io.BytesIO()
    white.save(buf, format="JPEG", quality=92)
    return buf.getvalue()


async def _draw(png: bytes, name: str) -> bytes | None:
    """Asks flow-mcp for one picture. Returns PNG bytes, or None on any failure."""
    url = settings.FLOW_URL.rstrip("/")
    try:
        headers = {"x-flow-token": TOKEN_FILE.read_text(encoding="utf-8").strip()}
        async with httpx.AsyncClient(timeout=90) as client:
            up = await client.post(f"{url}/api/upload", params={"name": "garment.jpg"},
                                   content=_on_white(png), headers=headers)
            up.raise_for_status()
            scene = {"type": "image", "prompt": _prompt(name), "reference_images": [up.json()["path"]],
                     "aspect_ratio": "1:1", "max_credits": 0, "retries": 1}
            queued = await client.post(f"{url}/api/generate", headers=headers,
                                       json={"project": "Wardrobe", "scenes": [scene]})
            queued.raise_for_status()
            job_id = queued.json()["jobs"][0]["id"]

            deadline = time.monotonic() + DEADLINE_S
            while time.monotonic() < deadline:
                waited = await client.post(f"{url}/api/wait", headers=headers,
                                           json={"job_ids": [job_id], "timeout_seconds": 40})
                waited.raise_for_status()
                job = waited.json()["jobs"][0]
                if job["status"] == "done" and job.get("files"):
                    with Image.open(job["files"][0]) as drawn:
                        buf = io.BytesIO()
                        drawn.convert("RGB").save(buf, format="PNG")
                    result = buf.getvalue()
                    _record_outcome(True)
                    return result
                if job["status"] in ("done", "failed", "cancelled"):
                    error = str(job.get("error") or "Flow returned no picture")
                    logger.warning("flow picture for %s failed: %s", name, error)
                    _record_outcome(False, error)
                    return None
            error = f"Flow picture took longer than {DEADLINE_S}s"
            logger.warning("flow picture for %s took longer than %ss", name, DEADLINE_S)
            _record_outcome(False, error)
    except Exception as exc:  # noqa: BLE001 - Flow is best-effort; the cut-out is already with the website
        logger.warning("flow picture for %s failed: %r", name, exc)
        _record_outcome(False, str(exc) or repr(exc))
    return None


def _failed(shot_id: str) -> bool:
    task = _shots[shot_id][1]
    return task.done() and (task.cancelled() or not task.result())


def start(png: bytes, name: str, cutout_path: str | None = None, urgent: bool = False) -> str | None:
    """Starts drawing in the background and returns its id, or None when Flow is not set up.
    With `cutout_path` the finished picture is also sent to the website for that piece, and asking
    again for the same piece returns the picture already on its way instead of drawing another."""
    if not settings.FLOW_URL:
        return None
    now = time.monotonic()
    for old in [k for k, (born, task) in _shots.items() if task.done() and now - born > KEEP_S]:
        _shots.pop(old)
        _targets.pop(old, None)
        _sent.discard(old)
    for path in [p for p, k in _by_path.items() if k not in _shots]:
        del _by_path[path]

    # Same piece and same name: the picture already on its way. A new name (a renamed piece) draws anew.
    key = f"{cutout_path}\n{name}" if cutout_path else ""
    known = _by_path.get(key)
    if known and not _failed(known):
        _sent.discard(known)          # drawn but maybe never received: send it again
        _maybe_deliver(known)
        return known

    shot_id = secrets.token_hex(8)
    task = asyncio.create_task(_draw_in_turn(png, name, urgent))
    task.add_done_callback(lambda _: _maybe_deliver(shot_id))
    _shots[shot_id] = (now, task)
    if cutout_path:
        _by_path[key] = shot_id
        _targets[shot_id] = cutout_path
    return shot_id


def deliver_to(shot_id: str, cutout_path: str) -> bool:
    """Sends this picture to the website once drawn (or now, if it already is), for the piece whose
    cut-out the website stored at `cutout_path`. The website then needs no open browser tab.
    False for an unknown id."""
    if shot_id not in _shots:
        return False
    _targets[shot_id] = cutout_path
    _maybe_deliver(shot_id)
    return True


def _maybe_deliver(shot_id: str) -> None:
    entry, target = _shots.get(shot_id), _targets.get(shot_id)
    if not entry or not target or shot_id in _sent or not settings.FLOW_CALLBACK_URL:
        return
    task = entry[1]
    if not task.done() or task.cancelled() or not task.result():
        return
    _sent.add(shot_id)
    sending = asyncio.get_running_loop().create_task(_deliver(shot_id, target, task.result()))
    _deliveries.add(sending)
    sending.add_done_callback(_deliveries.discard)


async def _deliver(shot_id: str, cutout_path: str, png: bytes) -> bool:
    """POSTs the picture to the website, retrying a few times while it is unreachable."""
    for attempt in range(3):
        try:
            async with httpx.AsyncClient(timeout=60) as client:
                response = await client.post(
                    settings.FLOW_CALLBACK_URL,
                    headers={"X-Cutout-Key": settings.CUTOUT_API_KEY},
                    data={"flatlay_id": shot_id, "cutout_path": cutout_path},
                    files={"image": ("clean.png", png, "image/png")},
                )
            if response.is_success:
                print(f"flow picture {shot_id} delivered to the website", flush=True)
                return True
            print(f"flow picture {shot_id} delivery refused [{response.status_code}]", flush=True)
            if response.status_code < 500:
                return False   # a refusal will not change on retry
        except Exception as exc:  # noqa: BLE001 - retried below; the browser can still fetch it
            print(f"flow picture {shot_id} delivery failed: {exc!r}", flush=True)
        await asyncio.sleep(10 * (attempt + 1))
    return False


def status(shot_id: str) -> tuple[str, bytes | None]:
    """("pending", None), ("ready", png), ("failed", None), or ("unknown", None)."""
    entry = _shots.get(shot_id)
    if entry is None:
        return "unknown", None
    task = entry[1]
    if not task.done():
        return "pending", None
    png = None if task.cancelled() else task.result()
    return ("ready", png) if png else ("failed", None)
