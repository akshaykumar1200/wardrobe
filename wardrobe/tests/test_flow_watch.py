import asyncio

import httpx
import pytest
from fastapi.testclient import TestClient

from backend import flow_shot, flow_watch
from backend.config import settings
from backend.main import app


@pytest.fixture(autouse=True)
def reset_watch(monkeypatch):
    monkeypatch.setattr(settings, "FLOW_URL", "http://127.0.0.1:8787")
    monkeypatch.setattr(settings, "FLOW_PROJECT_URL", "")
    monkeypatch.setattr(flow_watch, "_latest", None)
    monkeypatch.setattr(flow_shot, "recent_outcomes", lambda: [])
    monkeypatch.setattr(flow_shot, "is_busy", lambda: False)
    monkeypatch.setattr(flow_watch.subprocess, "Popen", lambda *a, **k: None)
    monkeypatch.setattr(flow_watch.subprocess, "run", lambda *a, **k: None)


def fake_http(monkeypatch, *, health=True, devtools=True, pages=None, on_get=None):
    calls = []
    real_client = httpx.AsyncClient

    def handler(request):
        calls.append(str(request.url))
        if on_get:
            on_get(request, calls)
        if request.url.path == "/api/health":
            if not health:
                return httpx.Response(503)
            return httpx.Response(200, json={"ok": True})
        if not devtools:
            raise httpx.ConnectError("no Chrome", request=request)
        return httpx.Response(200, json=pages if pages is not None else [
            {"type": "page", "url": "https://flow.google.com/project/abc"}
        ])

    monkeypatch.setattr(flow_watch.httpx, "AsyncClient",
                        lambda **kw: real_client(transport=httpx.MockTransport(handler), **kw))
    return calls


def run_check():
    return asyncio.run(flow_watch.check())


def test_ok_when_api_devtools_and_project_are_available(monkeypatch):
    fake_http(monkeypatch)
    result = run_check()
    assert result["ai"] == "ok" and result["reason"] is None
    assert result["since"] and result["checked_at"]


def test_api_down_starts_service_and_reports_down(monkeypatch):
    fake_http(monkeypatch, health=False)
    launched = []
    monkeypatch.setattr(flow_watch.subprocess, "Popen", lambda *a, **k: launched.append((a, k)))
    result = run_check()
    assert result["ai"] == "down" and result["reason"] == "The Flow app is not running"
    assert launched and "-Quiet" in launched[0][0][0]


def test_api_restart_is_skipped_while_picture_is_busy(monkeypatch):
    fake_http(monkeypatch, health=False)
    monkeypatch.setattr(flow_shot, "is_busy", lambda: True)
    launched = []
    monkeypatch.setattr(flow_watch.subprocess, "Popen", lambda *a, **k: launched.append(a))
    assert run_check()["ai"] == "down"
    assert not launched


def test_devtools_down_reports_closed_chrome(monkeypatch):
    fake_http(monkeypatch, devtools=False)
    result = run_check()
    assert result["reason"] == "Flow's Chrome window is closed"


def test_no_project_reports_down_and_attempts_one_repair(monkeypatch):
    pages = []
    calls = fake_http(monkeypatch, pages=pages)
    monkeypatch.setattr(settings, "FLOW_PROJECT_URL", "https://flow.google.com/project/abc")
    repaired = []

    def heal():
        repaired.append(True)
        pages.append({"url": "https://flow.google.com/project/abc"})

    monkeypatch.setattr(flow_watch, "_heal", heal)
    result = run_check()
    assert repaired == [True]
    assert result["ai"] == "ok"
    assert calls.count("http://127.0.0.1:9333/json") == 2


def test_no_project_without_configured_project_url_reports_down(monkeypatch):
    fake_http(monkeypatch, pages=[])
    repaired = []
    monkeypatch.setattr(flow_watch, "_heal", lambda: repaired.append(True))
    result = run_check()
    assert result["ai"] == "down" and result["reason"] == "Flow is not inside a project"
    assert not repaired


def test_repair_is_skipped_while_picture_is_busy(monkeypatch):
    fake_http(monkeypatch, pages=[])
    monkeypatch.setattr(settings, "FLOW_PROJECT_URL", "https://flow.google.com/project/abc")
    monkeypatch.setattr(flow_shot, "is_busy", lambda: True)
    repaired = []
    monkeypatch.setattr(flow_watch, "_heal", lambda: repaired.append(True))
    assert run_check()["reason"] == "Flow is not inside a project"
    assert not repaired


def test_two_failed_pictures_report_latest_error_trimmed(monkeypatch):
    fake_http(monkeypatch)
    monkeypatch.setattr(flow_shot, "recent_outcomes", lambda: [
        {"success": False, "error": "older"}, {"success": False, "error": "latest " + "x" * 220}
    ])
    result = run_check()
    assert result["ai"] == "down"
    assert result["reason"] == "Last pictures failed: " + ("latest " + "x" * 220)[:200]


def test_cutout_health_requires_key_and_returns_result_shape(monkeypatch):
    monkeypatch.setattr(settings, "CUTOUT_API_KEY", "secret")
    fake_http(monkeypatch)
    client = TestClient(app)
    assert client.get("/api/cutout/health").status_code == 401
    response = client.get("/api/cutout/health", headers={"X-Cutout-Key": "secret"})
    assert response.status_code == 200
    assert set(response.json()) == {"ai", "reason", "since", "checked_at"}


def test_cutout_health_reports_off_when_flow_is_unconfigured(monkeypatch):
    monkeypatch.setattr(settings, "FLOW_URL", "")
    monkeypatch.setattr(settings, "CUTOUT_API_KEY", "secret")
    response = TestClient(app).get("/api/cutout/health", headers={"X-Cutout-Key": "secret"})
    assert response.status_code == 200
    assert response.json()["ai"] == "off"
    assert response.json()["reason"] == "Clean pictures are not set up on this laptop"
