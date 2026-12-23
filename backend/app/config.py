"""Konfigurasie vir Willem Padgids."""

from __future__ import annotations

import os
from pathlib import Path
from pydantic_settings import BaseSettings


class Settings(BaseSettings):
    google_api_key: str | None = os.getenv("GOOGLE_API_KEY", None)
    llm_model: str = os.getenv("LLM_MODEL", "gemini-flash-latest")
    tts_voice_af: str = os.getenv("TTS_VOICE_AF", "af-ZA-WillemNeural")
    database_url: str = os.getenv(
        "DATABASE_URL",
        "postgresql://willem:willem_padgids_secret@postgres:5432/willem_padgids",
    )
    host: str = os.getenv("HOST", "0.0.0.0")
    port: int = int(os.getenv("PORT", "8000"))
    audio_cache_dir: Path = Path(os.getenv("AUDIO_CACHE_DIR", "/app/audio_cache"))
    wiki_user_agent: str = "WillemPadgids/1.0 (https://itinnovate.co.za; contact@itinnovate.co.za)"

    class Config:
        env_file = ".env"
        extra = "allow"


settings = Settings()
settings.audio_cache_dir.mkdir(parents=True, exist_ok=True)
