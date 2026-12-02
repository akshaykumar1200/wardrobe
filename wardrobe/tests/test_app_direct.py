from contextlib import contextmanager
import io

import pytest
from fastapi.testclient import TestClient
from PIL import Image

from backend import flow_shot
from backend.app_auth import app_user
from backend.config import settings
from backend.main import app
from backend.routers import app_direct, cutout

USER_A = "0b3c2f9e-1d2a-4c55-9a77-6f0e5b1c2d3e"
USER_B = "4b3c2f9e-1d2a-4c55-9a77-6f0e5b1c2d3e"


def _png():
    buf = io.BytesIO()
    Image.new("RGBA", (8, 8), (25, 80, 140, 255)).save(buf, format="PNG")
    return buf.getvalue()


@pytest.fixture
def direct_client(monkeypatch):
    from backend import app_auth, product_shot

    monkeypatch.setattr(settings, "APP_SUPABASE_URL", "https://supabase.test")
    monkeypatch.setattr(settings, "APP_SUPABASE_KEY", "publishable-test-key")
    monkeypatch.setattr(settings, "FLOW_URL", "http://127.0.0.1:8787")
    monkeypatch.setattr(settings, "FLOW_CALLBACK_URL", "")
    monkeypatch.setattr(settings, "FLATLAY_ENABLED", False)
    monkeypatch.setattr(product_shot, "start", lambda img: None)
    monkeypatch.setattr(flow_shot, "_draw", _draw)
    app_auth._user_cache.clear()
    app_direct._owners.clear()
    cutout._jobs.clear()
    for state in (flow_shot._shots, flow_shot._targets, flow_shot._sent, flow_shot._by_path):
        state.clear()

    @contextmanager
    def capture():
        yield {"crop.png": _png()}

    def extract(img, user_id, complete=False):
        assert user_id == 0 and complete
        return {"items": [{
            "name": "Top", "category": "topwear", "stored_name": "crop.png",
            "color": "blue", "confidence": 0.9,
        }], "notice": None}

    monkeypatch.setattr(cutout, "capture_crops", capture)
    monkeypatch.setattr(cutout, "extract_garments", extract)

    calls = []

    async def fake_supabase(token):
        calls.append(token)
        return {"token-a": USER_A, "token-b": USER_B}.get(token)

    monkeypatch.setattr(app_auth, "_fetch_user_id", fake_supabase)
    # Keep one event loop for Flow tasks while avoiding app startup database access.
    monkeypatch.setattr(app.router, "on_startup", [])
    monkeypatch.setattr(app.router, "on_shutdown", [])
    with TestClient(app) as client:
        yield client, calls
    app_auth._user_cache.clear()


async def _draw(png, name):
    return _png()


def _auth(token):
    return {"Authorization": f"Bearer {token}"}


def test_missing_and_invalid_token_are_401_and_invalid_is_not_cached(direct_client):
    client, calls = direct_client
    assert client.get("/api/app/flatlay/nope").status_code == 401
    for _ in range(2):
        response = client.get("/api/app/flatlay/nope", headers=_auth("invalid"))
        assert response.status_code == 401
        assert response.json()["detail"] == "Sign in again"
    assert calls == ["invalid", "invalid"]


def test_valid_cutout_claims_picture_and_token_validation_is_cached(direct_client):
    client, calls = direct_client
    response = client.post("/api/app/cutout", files={"image": ("photo.png", _png(), "image/png")},
                           headers=_auth("token-a"))
    assert response.status_code == 200, response.text
    item = response.json()["items"][0]
    assert item["flatlay_id"]
    state = client.get(f"/api/app/flatlay/{item['flatlay_id']}", headers=_auth("token-a"))
    assert state.status_code == 200
    assert state.json()["status"] in ("pending", "ready")
    assert calls == ["token-a"]


def test_other_user_cannot_read_or_deliver_picture(direct_client, monkeypatch):
    client, _ = direct_client
    started = client.post("/api/app/cutout", files={"image": ("photo.png", _png(), "image/png")},
                          headers=_auth("token-a"))
    shot_id = started.json()["items"][0]["flatlay_id"]
    delivered = []
    monkeypatch.setattr(flow_shot, "deliver_to", lambda *args: delivered.append(args) or True)
    assert client.get(f"/api/app/flatlay/{shot_id}", headers=_auth("token-b")).status_code == 404
    assert client.post(f"/api/app/flatlay/{shot_id}/deliver", data={"cutout_path": f"{USER_B}/flats/a.png"},
                       headers=_auth("token-b")).status_code == 404
    assert delivered == []


def test_start_flatlay_rejects_paths_outside_user_and_traversal(direct_client):
    client, _ = direct_client
    files = {"image": ("crop.png", _png(), "image/png")}
    for path in (f"{USER_B}/flats/a.png", f"{USER_A}/flats/../a.png"):
        response = client.post("/api/app/flatlay", data={"name": "Top", "cutout_path": path},
                               files=files, headers=_auth("token-a"))
        assert response.status_code == 400


def test_owned_picture_delivers_to_users_path(direct_client, monkeypatch):
    client, _ = direct_client
    started = client.post("/api/app/cutout", files={"image": ("photo.png", _png(), "image/png")},
                          headers=_auth("token-a"))
    shot_id = started.json()["items"][0]["flatlay_id"]
    delivered = []
    monkeypatch.setattr(flow_shot, "deliver_to", lambda *args: delivered.append(args) or True)
    path = f"{USER_A}/flats/top.png"
    response = client.post(f"/api/app/flatlay/{shot_id}/deliver", data={"cutout_path": path},
                           headers=_auth("token-a"))
    assert response.status_code == 200
    assert delivered == [(shot_id, path)]


def test_app_flatlay_returns_owned_picture_id(direct_client):
    client, _ = direct_client
    path = f"{USER_A}/flats/manual.png"
    response = client.post("/api/app/flatlay", data={"name": "Manual top", "cutout_path": path},
                           files={"image": ("crop.png", _png(), "image/png")}, headers=_auth("token-a"))
    assert response.status_code == 200, response.text
    shot_id = response.json()["flatlay_id"]
    assert client.get(f"/api/app/flatlay/{shot_id}", headers=_auth("token-a")).status_code == 200
    assert client.get(f"/api/app/flatlay/{shot_id}", headers=_auth("token-b")).status_code == 404

