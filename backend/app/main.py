"""FastAPI toepassing vir Willem Padgids."""

from __future__ import annotations

import logging
from contextlib import asynccontextmanager
from typing import Literal

from fastapi import FastAPI, HTTPException
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import FileResponse
from pydantic import BaseModel, Field

from app.config import settings
from app.database import close_db, get_cached_poi, init_db, is_db_connected, upsert_cached_poi
from app.geo_service import PoiCandidate, compass_label_af, fetch_wikipedia_extract, find_candidates
from app.history_service import generate_afrikaans_history
from app.sa_seed_pois import SAMPLE_ROUTES
from app.tts_service import WILLEM_VOICE, synthesize_willem_mp3

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s [%(name)s] %(message)s")
logger = logging.getLogger("willem.main")


@asynccontextmanager
async def lifespan(_app: FastAPI):
    await init_db()
    yield
    await close_db()


app = FastAPI(
    title="Willem Padgids API",
    description="Afrikaanse historiese padgids met Waze-rigtingopsporing en af-ZA-WillemNeural stem.",
    version="1.0.0",
    lifespan=lifespan,
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)


class LookaheadRequest(BaseModel):
    lat: float = Field(..., ge=-90.0, le=90.0)
    lon: float = Field(..., ge=-180.0, le=180.0)
    bearing: float | None = Field(default=None, ge=0.0, le=360.0)
    speed_kmh: float = Field(default=0.0, ge=0.0, le=300.0)
    waze_hint: str | None = None
    length: Literal["short", "standard", "detailed"] = "standard"
    radius_km: float | None = Field(default=None, ge=1.0, le=25.0)
    categories: list[str] | None = None
    exclude_ids: list[str] = Field(default_factory=list)
    voice_rate: float = Field(default=1.0, ge=0.75, le=1.35)


class NarrateRequest(BaseModel):
    poi_key: str
    name: str
    category: str = "historic"
    lat: float = 0.0
    lon: float = 0.0
    distance_km: float = 0.0
    relative_direction: str = "naby jou"
    wiki_lang: str = "af"
    wiki_title: str = ""
    length: Literal["short", "standard", "detailed"] = "standard"
    voice_rate: float = Field(default=1.0, ge=0.75, le=1.35)


class PoiSummary(BaseModel):
    poi_key: str
    name: str
    category: str
    lat: float
    lon: float
    distance_km: float
    bearing_deg: float
    relative_direction: str
    wiki_lang: str
    wiki_title: str
    wiki_url: str


class NarrationResponse(BaseModel):
    poi: PoiSummary
    script_af: str
    audio_url: str | None
    voice: str
    cached: bool
    word_count: int


class LookaheadResponse(BaseModel):
    found: bool
    heading_label: str
    narration: NarrationResponse | None = None
    upcoming: list[PoiSummary] = Field(default_factory=list)


def _to_poi_summary(c: PoiCandidate) -> PoiSummary:
    return PoiSummary(
        poi_key=c.poi_key,
        name=c.name,
        category=c.category,
        lat=c.lat,
        lon=c.lon,
        distance_km=c.distance_km,
        bearing_deg=c.bearing_deg,
        relative_direction=c.relative_direction,
        wiki_lang=c.wiki_lang,
        wiki_title=c.wiki_title,
        wiki_url=c.wiki_url,
    )


async def _build_narration(
    poi: PoiSummary,
    length: str,
    voice_rate: float,
) -> NarrationResponse:
    cached_row = await get_cached_poi(poi.poi_key)
    script_col = f"script_{length}"
    audio_col = f"audio_{length}"

    script_af: str | None = None
    audio_filename: str | None = None
    was_cached = False

    if cached_row and cached_row.get(script_col):
        script_af = cached_row[script_col]
        was_cached = True
        if abs(voice_rate - 1.0) < 0.01 and cached_row.get(audio_col):
            candidate_file = settings.audio_cache_dir / cached_row[audio_col]
            if candidate_file.exists() and candidate_file.stat().st_size > 256:
                audio_filename = cached_row[audio_col]

    if not script_af:
        wiki_title = poi.wiki_title or poi.name
        extract, resolved_lang, resolved_url = await fetch_wikipedia_extract(wiki_title, poi.wiki_lang)
        poi.wiki_lang = resolved_lang
        if resolved_url:
            poi.wiki_url = resolved_url

        script_af = await generate_afrikaans_history(
            name=poi.name,
            category=poi.category,
            distance_km=poi.distance_km,
            relative_direction=poi.relative_direction,
            source_extract=extract,
            length=length,
        )
        audio_filename = await synthesize_willem_mp3(script_af, voice_rate=voice_rate)

        await upsert_cached_poi(
            poi_key=poi.poi_key,
            name=poi.name,
            category=poi.category,
            lat=poi.lat,
            lon=poi.lon,
            wiki_lang=poi.wiki_lang,
            wiki_title=wiki_title,
            wiki_url=poi.wiki_url,
            source_extract=extract,
            length=length,
            script=script_af,
            audio_file=audio_filename if abs(voice_rate - 1.0) < 0.01 else None,
        )
    elif not audio_filename:
        audio_filename = await synthesize_willem_mp3(script_af, voice_rate=voice_rate)

    # Relative path works seamlessly behind /willem/ reverse proxy or root host
    audio_url = f"api/v1/audio/{audio_filename}" if audio_filename else None

    return NarrationResponse(
        poi=poi,
        script_af=script_af,
        audio_url=audio_url,
        voice=WILLEM_VOICE,
        cached=was_cached,
        word_count=len(script_af.split()),
    )


@app.get("/health")
async def health():
    return {
        "status": "ok",
        "service": "willem-padgids",
        "voice": WILLEM_VOICE,
        "db_connected": is_db_connected(),
        "llm_configured": bool(settings.google_api_key),
    }


@app.post("/api/v1/lookahead", response_model=LookaheadResponse)
async def lookahead(req: LookaheadRequest):
    """Find the best historic site or town ahead in the user's travelling direction and narrate it."""
    candidates = await find_candidates(
        lat=req.lat,
        lon=req.lon,
        bearing=req.bearing,
        speed_kmh=req.speed_kmh,
        waze_hint=req.waze_hint,
        radius_km=req.radius_km,
        categories=req.categories,
        exclude_ids=req.exclude_ids,
        omnidirectional=False,
    )
    heading_label = compass_label_af(req.bearing)
    if not candidates:
        return LookaheadResponse(found=False, heading_label=heading_label, narration=None, upcoming=[])

    top_summary = _to_poi_summary(candidates[0])
    narration = await _build_narration(top_summary, length=req.length, voice_rate=req.voice_rate)
    upcoming = [_to_poi_summary(c) for c in candidates[:6]]

    return LookaheadResponse(
        found=True,
        heading_label=heading_label,
        narration=narration,
        upcoming=upcoming,
    )


@app.post("/api/v1/nearby", response_model=LookaheadResponse)
async def nearby(req: LookaheadRequest):
    """Omnidirectional 'Wat is naby my?' lookup (ignores bearing cone)."""
    candidates = await find_candidates(
        lat=req.lat,
        lon=req.lon,
        bearing=req.bearing,
        speed_kmh=0.0,
        waze_hint=req.waze_hint,
        radius_km=req.radius_km or 12.0,
        categories=req.categories,
        exclude_ids=req.exclude_ids,
        omnidirectional=True,
    )
    heading_label = compass_label_af(req.bearing)
    if not candidates:
        return LookaheadResponse(found=False, heading_label=heading_label, narration=None, upcoming=[])

    top_summary = _to_poi_summary(candidates[0])
    narration = await _build_narration(top_summary, length=req.length, voice_rate=req.voice_rate)
    upcoming = [_to_poi_summary(c) for c in candidates[:6]]

    return LookaheadResponse(
        found=True,
        heading_label=heading_label,
        narration=narration,
        upcoming=upcoming,
    )


@app.post("/api/v1/narrate", response_model=NarrationResponse)
async def narrate(req: NarrateRequest):
    """Generate or replay Willem's Afrikaans narration for a specific POI."""
    summary = PoiSummary(
        poi_key=req.poi_key,
        name=req.name,
        category=req.category,
        lat=req.lat,
        lon=req.lon,
        distance_km=req.distance_km,
        bearing_deg=0.0,
        relative_direction=req.relative_direction,
        wiki_lang=req.wiki_lang,
        wiki_title=req.wiki_title or req.name,
        wiki_url=f"https://{req.wiki_lang}.wikipedia.org/wiki/{(req.wiki_title or req.name).replace(' ', '_')}",
    )
    return await _build_narration(summary, length=req.length, voice_rate=req.voice_rate)


@app.get("/api/v1/audio/{filename}")
async def get_audio(filename: str):
    """Serve cached MP3 audio spoken by af-ZA-WillemNeural."""
    if "/" in filename or ".." in filename or not filename.endswith(".mp3"):
        raise HTTPException(status_code=400, detail="Invalid audio filename")
    filepath = settings.audio_cache_dir / filename
    if not filepath.exists():
        raise HTTPException(status_code=404, detail="Audio not found")
    return FileResponse(path=str(filepath), media_type="audio/mpeg", filename=filename)


@app.get("/api/v1/routes/sample")
async def sample_routes():
    """Return built-in South African test routes for the Android Route Simulator."""
    return {"routes": SAMPLE_ROUTES}
