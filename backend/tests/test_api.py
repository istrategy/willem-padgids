"""Automated tests for Willem Padgids backend geo cone, history & TTS."""

from __future__ import annotations

import pytest
from httpx import ASGITransport, AsyncClient

from app.geo_service import (
    compass_label_af,
    haversine_km,
    initial_bearing_deg,
    signed_angle_diff,
)
from app.main import app


def test_bearing_and_cone_math():
    # Driving south-southwest from north of Graaff-Reinet towards Graaff-Reinet (-32.2522, 24.5308)
    start_lat, start_lon = -32.2000, 24.5500
    gr_lat, gr_lon = -32.2522, 24.5308
    dist = haversine_km(start_lat, start_lon, gr_lat, gr_lon)
    assert 5.0 < dist < 7.0

    brg = initial_bearing_deg(start_lat, start_lon, gr_lat, gr_lon)
    assert 180.0 < brg < 220.0
    assert abs(signed_angle_diff(brg, 198.0)) < 15.0
    assert abs(signed_angle_diff(brg, 18.0)) > 160.0  # opposite direction (driving away)
    assert compass_label_af(42.0) == "NO 42°"


@pytest.mark.asyncio
async def test_health_and_sample_routes():
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as client:
        r = await client.get("/health")
        assert r.status_code == 200
        data = r.json()
        assert data["status"] == "ok"
        assert data["voice"] == "af-ZA-WillemNeural"

        routes_resp = await client.get("/api/v1/routes/sample")
        assert routes_resp.status_code == 200
        routes = routes_resp.json()["routes"]
        assert len(routes) >= 3


@pytest.mark.asyncio
async def test_lookahead_heading_towards_vs_away_from_graaff_reinet():
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as client:
        # Heading TOWARDS Graaff-Reinet (bearing ~198 deg)
        resp_towards = await client.post(
            "/api/v1/lookahead",
            json={
                "lat": -32.2050,
                "lon": 24.5500,
                "bearing": 198.0,
                "speed_kmh": 100.0,
                "waze_hint": "N9 Suid na Graaff-Reinet",
                "length": "short",
            },
        )
        assert resp_towards.status_code == 200
        body = resp_towards.json()
        assert body["found"] is True
        assert "Graaff-Reinet" in body["narration"]["poi"]["name"]
        assert body["narration"]["word_count"] <= 95
        assert body["narration"]["audio_url"] is not None

        # Verify MP3 audio streams properly
        audio_url = "/" + body["narration"]["audio_url"].lstrip("/")
        audio_resp = await client.get(audio_url)
        assert audio_resp.status_code == 200
        assert audio_resp.headers["content-type"].startswith("audio/mpeg")
        assert len(audio_resp.content) > 4000

        # Heading AWAY from Graaff-Reinet (bearing ~18 deg) -> Graaff-Reinet must NOT be returned
        resp_away = await client.post(
            "/api/v1/lookahead",
            json={
                "lat": -32.2050,
                "lon": 24.5500,
                "bearing": 18.0,
                "speed_kmh": 100.0,
                "length": "short",
            },
        )
        assert resp_away.status_code == 200
        away_body = resp_away.json()
        if away_body["found"]:
            assert "Graaff-Reinet" not in away_body["narration"]["poi"]["name"]
