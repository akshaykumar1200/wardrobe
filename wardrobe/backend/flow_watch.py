"""Health checks and best-effort repairs for the laptop's Google Flow setup."""

import asyncio
from datetime import datetime, timezone
import os
import subprocess
from pathlib import Path

import httpx

from backend import flow_shot
from backend.config import settings

DEVTOOLS_URL = "http://127.0.0.1:9333/json"
_latest: dict | None = None


def latest_result() -> dict | None:
    return dict(_latest) if _latest else None


def _now() -> str:
    return datetime.now(timezone.utc).isoformat()


def _result(ai: str, reason: str | None, checked_at: str) -> dict:
    global _latest
    since = checked_at
    if _latest and _latest.get("ai") == ai:
        since = _latest["since"]
    _latest = {"ai": ai, "reason": reason, "since": since, "checked_at": checked_at}
    return dict(_latest)


async def _get_json(client: httpx.AsyncClient, url: str):
    response = await client.get(url)
    response.raise_for_status()
    return response.json()


async def _check_api(client: httpx.AsyncClient, url: str) -> None:
    response = await client.get(url)
    response.raise_for_status()


def _start_api() -> None:
    command = [
        "powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-WindowStyle", "Hidden",
        "-File", settings.WARDROBE_START_SCRIPT, "-Quiet",
    ]
    flags = getattr(subprocess, "DETACHED_PROCESS", 0) | getattr(subprocess, "CREATE_NO_WINDOW", 0)
    subprocess.Popen(command, cwd=settings.FLOW_MCP_DIR, creationflags=flags,
                     stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def _heal() -> None:
    script = Path(__file__).with_name("flow_heal.mjs")
    subprocess.run(["node", str(script)], cwd=settings.FLOW_MCP_DIR,
                   env={**os.environ, "FLOW_PROJECT_URL": settings.FLOW_PROJECT_URL},
                   timeout=60, check=False, capture_output=True, text=True)


async def check() -> dict:
    """Check Flow and perform at most one safe, best-effort repair before reporting."""
    checked_at = _now()
    base = settings.FLOW_URL.rstrip("/")
    if not base:
        return _result("off", "Clean pictures are not set up on this laptop", checked_at)

    async with httpx.AsyncClient(timeout=5) as client:
        try:
            await _check_api(client, f"{base}/api/health")
        except Exception:
            if not flow_shot.is_busy():
                try:
                    await asyncio.to_thread(_start_api)
                except Exception:
                    pass
            return _result("down", "The Flow app is not running", checked_at)

        try:
            pages = await _get_json(client, DEVTOOLS_URL)
        except Exception:
            return _result("down", "Flow's Chrome window is closed", checked_at)

        project_pages = [p for p in pages if str(p.get("url", "")).startswith("https://flow.google.com/project/")]
        # The DevTools page list cannot reveal a changelog overlay, so the heal script also
        # checks a valid project page to dismiss that known dialog when one is present.
        needs_heal = not project_pages
        if settings.FLOW_PROJECT_URL and not flow_shot.is_busy() and (needs_heal or project_pages):
            try:
                await asyncio.to_thread(_heal)   # off the event loop: uploads keep flowing
            except Exception:
                pass
            try:
                pages = await _get_json(client, DEVTOOLS_URL)
                project_pages = [p for p in pages if str(p.get("url", "")).startswith("https://flow.google.com/project/")]
            except Exception:
                return _result("down", "Flow's Chrome window is closed", checked_at)

        if not project_pages:
            return _result("down", "Flow is not inside a project", checked_at)

    outcomes = flow_shot.recent_outcomes()
    if len(outcomes) >= 2 and all(not item.get("success") for item in outcomes[-2:]):
        error = str(outcomes[-1].get("error") or "Unknown error").strip()[:200]
        return _result("down", f"Last pictures failed: {error}", checked_at)
    return _result("ok", None, checked_at)


async def watch_loop() -> None:
    """Never let a failed poll stop the API service."""
    previous = None
    while True:
        try:
            result = await check()
            state = result["ai"]
            if previous is not None and previous != state:
                suffix = f" ({result['reason']})" if state == "down" else ""
                print(f"flow watch: {previous} -> {state}{suffix}", flush=True)
            previous = state
        except Exception as exc:  # noqa: BLE001
            print(f"flow watch: check failed: {exc!r}", flush=True)
        await asyncio.sleep(max(1, settings.FLOW_WATCH_SECONDS))
