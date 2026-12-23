"""Bondige Afrikaanse geskiedenis-skrywer vir Willem Padgids."""

from __future__ import annotations

import logging
import re

import httpx

from app.config import settings

logger = logging.getLogger("willem.history")

LENGTH_SPECS: dict[str, tuple[int, int, str]] = {
    "short": (35, 55, "2 tot 3 kort, kragtige sinne (ongeveer 40 tot 55 woorde)"),
    "standard": (55, 85, "3 tot 4 natuurlike, bondige sinne (ongeveer 60 tot 85 woorde)"),
    "detailed": (95, 130, "5 tot 6 vloeiende sinne (ongeveer 95 tot 125 woorde)"),
}

SYSTEM_INSTRUCTIONS = """Jy is Willem, 'n vriendelike, kundige Suid-Afrikaanse padgids wat langs die bestuurder in die motor sit terwyl hulle ry.
Jou taak is om 'n BONDIGE, boeiende Afrikaanse geskiedenis-brokkie te skryf wat hardop voorgelees gaan word.

STRENG REËLS:
1. Skryf UITSLUITLIK in natuurlike, idiomatiese Suid-Afrikaanse Afrikaans.
2. GEEN opskrifte, GEEN kolpunte, GEEN sterretjies, GEEN markdown, GEEN aanhalingstekens om die hele antwoord, en GEEN webadresse nie.
3. Hou dit BONDIG — die bestuurder luister terwyl hulle bestuur en Waze gee dalk draai-aanwysings.
4. Begin natuurlik deur die plek te noem (bv. "Ons nader nou Graaff-Reinet..." of "Hier naby lê die historiese...").
5. Fokus op die mees interessante historiese feite: wanneer dit gestig of gebeur het, waar die naam vandaan kom, of watter bekende gebeurtenis daar plaasgevind het.
6. Bly getrou aan die gegewe feite. Moet nooit feite of jaartalle opmaak as dit nie in die bron staan nie.
7. Skryf getalle en jaartalle so dat teks-na-spraak dit maklik in Afrikaans kan voorlees."""


def _clean_spoken_text(text: str) -> str:
    text = text.strip().strip('"').strip("'")
    text = re.sub(r"[*_`#>\[\]]+", "", text)
    text = re.sub(r"\s+", " ", text)
    return text.strip()


def _fallback_afrikaans_summary(
    name: str,
    category: str,
    relative_direction: str,
    extract: str,
    length: str,
) -> str:
    """Clean, reliable fallback if Gemini API is unavailable."""
    max_words = LENGTH_SPECS.get(length, LENGTH_SPECS["standard"])[1]
    if extract:
        cleaned = re.sub(r"\([^)]{0,120}\)", "", extract)
        cleaned = re.sub(r"\s+", " ", cleaned).strip()
        sentences = re.split(r"(?<=[.!?])\s+", cleaned)
        chosen: list[str] = []
        word_count = 0
        for s in sentences:
            words = s.split()
            if not words:
                continue
            if chosen and word_count + len(words) > max_words:
                break
            chosen.append(s)
            word_count += len(words)
            if word_count >= max_words - 15:
                break
        body = " ".join(chosen).strip()
        if body:
            intro = f"Hier {relative_direction} is {name}. "
            if name.lower() in body[:40].lower():
                return _clean_spoken_text(body)
            return _clean_spoken_text(intro + body)

    cat_label = {
        "town": "die dorp",
        "mountain_pass": "die bekende bergpas",
        "historic": "die historiese terrein",
    }.get(category, "die plek")
    return f"Ons nader nou {cat_label} {name}, {relative_direction}. Geniet die rit deur hierdie historiese deel van Suid-Afrika."


async def generate_afrikaans_history(
    name: str,
    category: str,
    distance_km: float,
    relative_direction: str,
    source_extract: str,
    length: str = "standard",
) -> str:
    """Generate a concise spoken Afrikaans history narration using Gemini with Wikipedia fallback."""
    length_key = length if length in LENGTH_SPECS else "standard"
    _, _, length_desc = LENGTH_SPECS[length_key]

    if not settings.google_api_key:
        return _fallback_afrikaans_summary(name, category, relative_direction, source_extract, length_key)

    cat_af = {
        "town": "Dorp / Stad",
        "mountain_pass": "Bergpas",
        "historic": "Historiese terrein / Monument",
    }.get(category, "Historiese plek")

    prompt = (
        f"{SYSTEM_INSTRUCTIONS}\n\n"
        f"Plek: {name}\n"
        f"Tipe: {cat_af}\n"
        f"Afstand en rigting: Ongeveer {distance_km:.1f} kilometer {relative_direction}\n"
        f"Gewenste lengte: {length_desc}\n\n"
        f"Feitelike agtergrond (Wikipedia):\n{source_extract[:1600] if source_extract else 'Geen Wikipedia-uittreksel beskikbaar nie; gee slegs bekende basiese historiese konteks.'}\n\n"
        f"Skryf nou Willem se bondige gesproke Afrikaanse vertelling:"
    )

    candidate_models = []
    for m in (settings.llm_model, "gemini-flash-latest", "gemini-3-flash-preview", "gemini-flash-lite-latest"):
        if m and m not in candidate_models:
            candidate_models.append(m)

    payload = {
        "contents": [{"parts": [{"text": prompt}]}],
        "generationConfig": {
            "temperature": 0.45,
            "maxOutputTokens": 1024,
            "thinkingConfig": {"thinkingBudget": 0},
        },
    }

    async with httpx.AsyncClient(timeout=14.0) as client:
        for model_name in candidate_models:
            url = (
                f"https://generativelanguage.googleapis.com/v1beta/models/"
                f"{model_name}:generateContent?key={settings.google_api_key}"
            )
            try:
                resp = await client.post(url, json=payload)
                if resp.status_code == 200:
                    data = resp.json()
                    candidates = data.get("candidates") or []
                    if candidates:
                        parts = candidates[0].get("content", {}).get("parts") or []
                        if parts and parts[0].get("text"):
                            spoken = _clean_spoken_text(parts[0]["text"])
                            if len(spoken) >= 30:
                                return spoken
                elif resp.status_code == 404:
                    logger.info("Gemini model %s returned 404, trying fallback.", model_name)
                    continue
                else:
                    logger.warning("Gemini (%s) status %s: %s", model_name, resp.status_code, resp.text[:180])
            except Exception as exc:
                logger.warning("Gemini (%s) error: %s", model_name, exc)

    return _fallback_afrikaans_summary(name, category, relative_direction, source_extract, length_key)
