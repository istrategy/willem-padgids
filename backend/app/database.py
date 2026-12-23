"""PostgreSQL kasgeheue vir Willem Padgids (asyncpg)."""

from __future__ import annotations

import logging
from typing import Any
import asyncpg

from app.config import settings

logger = logging.getLogger("willem.db")

_pool: asyncpg.Pool | None = None

SCHEMA_SQL = """
CREATE TABLE IF NOT EXISTS poi_narrations (
    poi_key TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    category TEXT NOT NULL DEFAULT 'historic',
    lat DOUBLE PRECISION NOT NULL,
    lon DOUBLE PRECISION NOT NULL,
    wiki_lang TEXT NOT NULL DEFAULT 'af',
    wiki_title TEXT NOT NULL DEFAULT '',
    wiki_url TEXT NOT NULL DEFAULT '',
    source_extract TEXT NOT NULL DEFAULT '',
    script_short TEXT,
    script_standard TEXT,
    script_detailed TEXT,
    audio_short TEXT,
    audio_standard TEXT,
    audio_detailed TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_poi_narrations_lat_lon
    ON poi_narrations (lat, lon);
"""


async def init_db() -> None:
    global _pool
    try:
        _pool = await asyncpg.create_pool(
            dsn=settings.database_url,
            min_size=1,
            max_size=10,
            command_timeout=10,
        )
        async with _pool.acquire() as conn:
            await conn.execute(SCHEMA_SQL)
        logger.info("PostgreSQL pool initialised.")
    except Exception as exc:
        logger.warning("PostgreSQL init failed (running with memory-only fallback): %s", exc)
        _pool = None


async def close_db() -> None:
    global _pool
    if _pool is not None:
        await _pool.close()
        _pool = None


def is_db_connected() -> bool:
    return _pool is not None


async def get_cached_poi(poi_key: str) -> dict[str, Any] | None:
    if _pool is None:
        return None
    try:
        async with _pool.acquire() as conn:
            row = await conn.fetchrow(
                "SELECT * FROM poi_narrations WHERE poi_key = $1",
                poi_key,
            )
            return dict(row) if row else None
    except Exception as exc:
        logger.warning("DB read error for %s: %s", poi_key, exc)
        return None


async def upsert_cached_poi(
    poi_key: str,
    name: str,
    category: str,
    lat: float,
    lon: float,
    wiki_lang: str,
    wiki_title: str,
    wiki_url: str,
    source_extract: str,
    length: str,
    script: str,
    audio_file: str | None,
) -> None:
    if _pool is None:
        return

    length_key = length if length in ("short", "standard", "detailed") else "standard"
    script_col = f"script_{length_key}"
    audio_col = f"audio_{length_key}"

    sql = f"""
    INSERT INTO poi_narrations (
        poi_key, name, category, lat, lon,
        wiki_lang, wiki_title, wiki_url, source_extract,
        {script_col}, {audio_col}, updated_at
    )
    VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, NOW())
    ON CONFLICT (poi_key) DO UPDATE SET
        name = EXCLUDED.name,
        category = EXCLUDED.category,
        wiki_lang = EXCLUDED.wiki_lang,
        wiki_title = EXCLUDED.wiki_title,
        wiki_url = EXCLUDED.wiki_url,
        source_extract = COALESCE(NULLIF(EXCLUDED.source_extract, ''), poi_narrations.source_extract),
        {script_col} = EXCLUDED.{script_col},
        {audio_col} = COALESCE(EXCLUDED.{audio_col}, poi_narrations.{audio_col}),
        updated_at = NOW();
    """
    try:
        async with _pool.acquire() as conn:
            await conn.execute(
                sql,
                poi_key,
                name,
                category,
                lat,
                lon,
                wiki_lang,
                wiki_title,
                wiki_url,
                source_extract,
                script,
                audio_file,
            )
    except Exception as exc:
        logger.warning("DB upsert error for %s: %s", poi_key, exc)
