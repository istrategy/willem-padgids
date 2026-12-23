"""Teks-na-Spraak (TTS) diens met Edge-TTS (af-ZA-WillemNeural) en gTTS terugval."""

from __future__ import annotations

import asyncio
import hashlib
import logging

import edge_tts
from gtts import gTTS

from app.config import settings

logger = logging.getLogger("willem.tts")

WILLEM_VOICE = settings.tts_voice_af or "af-ZA-WillemNeural"


def _rate_to_edge_str(voice_rate: float) -> str:
    """Convert float multiplier (0.8..1.3) to Edge-TTS rate string like '+5%' or '-10%'."""
    clamped = min(max(voice_rate, 0.75), 1.35)
    pct = int(round((clamped - 1.0) * 100))
    return f"+{pct}%" if pct >= 0 else f"{pct}%"


async def synthesize_willem_mp3(text: str, voice_rate: float = 1.0) -> str | None:
    """Synthesize Afrikaans speech with af-ZA-WillemNeural and return cached filename."""
    cleaned = (text or "").strip()
    if not cleaned:
        return None

    rate_str = _rate_to_edge_str(voice_rate)
    digest = hashlib.md5(f"{WILLEM_VOICE}:{rate_str}:{cleaned}".encode("utf-8")).hexdigest()
    filename = f"willem_{digest}.mp3"
    filepath = settings.audio_cache_dir / filename

    if filepath.exists() and filepath.stat().st_size > 256:
        return filename

    # 1. Primary: Microsoft Neural Afrikaans voice — Willem (af-ZA-WillemNeural) with 1 retry
    for attempt in range(2):
        try:
            comm = edge_tts.Communicate(cleaned, WILLEM_VOICE, rate=rate_str)
            await comm.save(str(filepath))
            if filepath.exists() and filepath.stat().st_size > 256:
                return filename
        except Exception as exc:
            logger.warning(
                "Edge-TTS (%s) attempt %d error: %s",
                WILLEM_VOICE,
                attempt + 1,
                exc,
            )
            if attempt == 0:
                await asyncio.sleep(0.8)

    # 2. Fallback: Google TTS (Afrikaans)
    try:
        loop = asyncio.get_running_loop()
        await loop.run_in_executor(None, lambda: gTTS(text=cleaned, lang="af").save(str(filepath)))
        if filepath.exists() and filepath.stat().st_size > 256:
            return filename
    except Exception as exc:
        logger.error("gTTS fallback error: %s", exc)

    return None
