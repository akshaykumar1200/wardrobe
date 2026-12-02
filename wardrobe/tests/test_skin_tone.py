import io
import re

import pytest
from fastapi.testclient import TestClient
from PIL import Image

from backend import skin_tone
from backend.config import settings
from backend.main import app


@pytest.mark.parametrize(
    ("color", "depth", "undertone"),
    [
        ("#F2C6A8", "light", "warm"),  # peach
        ("#75502E", "deep", "warm"),   # brown with golden hue
        ("#E8B9C6", "light", "cool"),  # pink
        ("#A07559", "medium", "neutral"),
    ],
)
def test_palette_classifies_depth_and_undertone(color, depth, undertone):
    result = skin_tone.palette_for(color)
    assert result["depth"] == depth
    assert result["undertone"] == undertone


@pytest.mark.parametrize("color", ["#F2C6A8", "#75502E", "#E8B9C6", "#A07559"])
def test_palette_colours_are_valid_and_best_does_not_overlap_avoid(color):
    result = skin_tone.palette_for(color)
    for section in ("best", "avoid", "neutrals"):
        assert result[section]
        for entry in result[section]:
            assert re.fullmatch(r"#[0-9a-fA-F]{6}", entry["hex"])
            assert entry["name"]
    best = {entry["hex"].lower() for entry in result["best"]}
    avoid = {entry["hex"].lower() for entry in result["avoid"]}
    assert best.isdisjoint(avoid)


def _photo_bytes():
    buffer = io.BytesIO()
    Image.new("RGB", (8, 8), (230, 185, 198)).save(buffer, format="PNG")
    return buffer.getvalue()


@pytest.fixture
def client(monkeypatch):
    monkeypatch.setattr(settings, "CUTOUT_API_KEY", "shared-secret")
    # Route tests do not need production database startup.
    yield TestClient(app)


def _post(client, content=None, content_type="image/png", key=True):
    headers = {"X-Cutout-Key": "shared-secret"} if key else {}
    return client.post(
        "/api/skin-tone",
        files={"image": ("photo.png", _photo_bytes() if content is None else content, content_type)},
        headers=headers,
    )


def test_route_requires_shared_cutout_key(client):
    response = _post(client, key=False)
    assert response.status_code == 401


@pytest.mark.parametrize(
    ("content", "content_type", "message"),
    [
        (b"not an image", "image/png", "valid image"),
        (b"x" * (8 * 1024 * 1024 + 1), "image/png", "8 MB"),
        (_photo_bytes(), "application/octet-stream", "JPEG, PNG and WebP"),
    ],
    ids=["not-image", "over-8mb", "unsupported-type"],
)
def test_route_rejects_invalid_or_too_large_upload(client, content, content_type, message):
    response = _post(client, content, content_type)
    assert response.status_code == 400
    assert message in response.json()["detail"]


def test_route_returns_422_when_no_face_found(client, monkeypatch):
    def no_face(_raw):
        raise skin_tone.NoFaceError()

    monkeypatch.setattr("backend.routers.skin_tone.analyze", no_face)
    response = _post(client)
    assert response.status_code == 422
    assert response.json() == {"detail": "No face found. Use a clear, front-facing photo in daylight."}


def test_route_returns_full_palette_shape(client, monkeypatch):
    monkeypatch.setattr("backend.routers.skin_tone.analyze", lambda _raw: {
        "skin_hex": "#F2C6A8", "tone_label": "CF",
    })
    response = _post(client)
    assert response.status_code == 200, response.text
    body = response.json()
    assert set(body) == {"skin_hex", "tone_label", "depth", "undertone", "best", "avoid", "neutrals", "summary"}
    assert body["skin_hex"] == "#f2c6a8"
    assert body["tone_label"] == "CF"
    assert body["depth"] == "light" and body["undertone"] == "warm"
    assert len(body["best"]) == 10
    assert len(body["avoid"]) == 5
    assert len(body["neutrals"]) == 4


def test_real_classifier_on_a_small_synthetic_image():
    pytest.importorskip("stone", reason="skin-tone-classifier is not installed")
    try:
        result = skin_tone.analyze(_photo_bytes())
    except skin_tone.NoFaceError:
        return  # The synthetic colour patch is valid input but contains no face.
    assert re.fullmatch(r"#[0-9a-fA-F]{6}", result["skin_hex"])
    assert "tone_label" in result
