"""Geografiese vooruitkyk-enjin: rigtingkeël (bearing cone), Wikipedia Geosearch & OSM."""

from __future__ import annotations

import asyncio
import logging
import math
import re
from dataclasses import dataclass, field
from typing import Any

import httpx

from app.config import settings
from app.sa_seed_pois import SA_CURATED_POIS

logger = logging.getLogger("willem.geo")

EARTH_RADIUS_KM = 6371.0

# Keywords that indicate historic / town / mountain pass relevance
HISTORIC_KEYWORDS = (
    "slag van", "battle of", "monument", "museum", "fort", "kasteel", "castle",
    "kerk", "church", "pas", "pass", "kloof", "poort", "histories", "historic",
    "heritage", "erfenis", "voortrekker", "boer", "anglo", "goud", "gold",
    "diamant", "diamond", "sendingstasie", "mission", "brug", "bridge",
    "gedenkteken", "memorial", "huis", "house", "museum", "dorp", "town",
)

# Noise terms we skip when looking for historic sites & towns
NOISE_KEYWORDS = (
    "laerskool", "hoërskool", "primary school", "high school", "secondary school",
    "shopping centre", "shopping mall", "winkelsentrum", "supermarket",
    "hospital", "hospitaal", "clinic", "kliniek", "airport", "lughawe",
    "police station", "polisiestasie", "railway station", "power station",
    "radio station", "stadium", "stadion", "golf club", "country club",
    "prison", "gevangenis", "cemeter", "begraafplaas", "list of ", "lys van ",
)


@dataclass
class PoiCandidate:
    poi_key: str
    name: str
    category: str  # town | historic | mountain_pass
    lat: float
    lon: float
    distance_km: float
    bearing_deg: float
    angle_diff_deg: float
    relative_direction: str
    wiki_lang: str = "af"
    wiki_title: str = ""
    wiki_url: str = ""
    score: float = 0.0
    source: str = "wiki"
    extra: dict[str, Any] = field(default_factory=dict)


def haversine_km(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    phi1, phi2 = math.radians(lat1), math.radians(lat2)
    dphi = math.radians(lat2 - lat1)
    dlambda = math.radians(lon2 - lon1)
    a = math.sin(dphi / 2.0) ** 2 + math.cos(phi1) * math.cos(phi2) * math.sin(dlambda / 2.0) ** 2
    return 2.0 * EARTH_RADIUS_KM * math.atan2(math.sqrt(a), math.sqrt(max(0.0, 1.0 - a)))


def initial_bearing_deg(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    phi1, phi2 = math.radians(lat1), math.radians(lat2)
    dlambda = math.radians(lon2 - lon1)
    x = math.sin(dlambda) * math.cos(phi2)
    y = math.cos(phi1) * math.sin(phi2) - math.sin(phi1) * math.cos(phi2) * math.cos(dlambda)
    return (math.degrees(math.atan2(x, y)) + 360.0) % 360.0


def signed_angle_diff(target_deg: float, heading_deg: float) -> float:
    """Signed shortest angle in [-180, +180]. Positive = right of heading, negative = left."""
    diff = (target_deg - heading_deg + 540.0) % 360.0 - 180.0
    return diff


def relative_direction_af(signed_diff: float, heading_available: bool) -> str:
    if not heading_available:
        return "naby jou"
    abs_d = abs(signed_diff)
    if abs_d <= 20.0:
        return "reg voor jou"
    if abs_d <= 55.0:
        return "regs voor jou" if signed_diff > 0 else "links voor jou"
    if abs_d <= 110.0:
        return "aan jou regterkant" if signed_diff > 0 else "aan jou linkerkant"
    return "agter jou"


def compass_label_af(bearing_deg: float | None) -> str:
    if bearing_deg is None:
        return "—"
    dirs = ["N", "NO", "O", "SO", "S", "SW", "W", "NW"]
    idx = int(((bearing_deg % 360.0) + 22.5) // 45.0) % 8
    return f"{dirs[idx]} {int(round(bearing_deg % 360.0))}°"


def _normalize_name(name: str) -> str:
    cleaned = re.sub(r"\([^)]*\)", "", name.lower())
    cleaned = re.sub(r"[^a-z0-9]", "", cleaned)
    return cleaned


def _is_noise_title(title: str) -> bool:
    low = title.lower()
    return any(k in low for k in NOISE_KEYWORDS)


def _infer_category(title: str, default: str = "historic") -> str:
    low = title.lower()
    if any(k in low for k in ("pas", "pass", "kloof", "poort", "nek")):
        return "mountain_pass"
    if any(k in low for k in ("slag van", "battle of", "monument", "museum", "fort", "kasteel", "kerk", "gedenkteken")):
        return "historic"
    return default


def _compute_search_params(speed_kmh: float, user_radius_km: float | None) -> tuple[float, float, bool]:
    """Return (search_radius_km, max_cone_half_angle_deg, use_cone)."""
    if speed_kmh < 15.0:
        radius = min(max(user_radius_km or 8.0, 2.0), 20.0)
        return radius, 180.0, False
    if speed_kmh < 65.0:
        base = user_radius_km or 8.0
        radius = min(max(base, 3.0), 15.0)
        return radius, 52.0, True
    base = user_radius_km or 12.0
    radius = min(max(base, 5.0), 20.0)
    return radius, 45.0, True


async def _query_wiki_geosearch(
    client: httpx.AsyncClient,
    lang: str,
    lat: float,
    lon: float,
    radius_m: int,
    limit: int = 20,
) -> list[dict[str, Any]]:
    # Wikipedia geosearch caps gsradius at 10000m
    clamped_radius = min(max(radius_m, 500), 10000)
    url = f"https://{lang}.wikipedia.org/w/api.php"
    params = {
        "action": "query",
        "list": "geosearch",
        "gscoord": f"{lat:.5f}|{lon:.5f}",
        "gsradius": str(clamped_radius),
        "gslimit": str(limit),
        "format": "json",
    }
    try:
        resp = await client.get(url, params=params, headers={"User-Agent": settings.wiki_user_agent})
        if resp.status_code == 200:
            data = resp.json()
            return data.get("query", {}).get("geosearch", []) or []
    except Exception as exc:
        logger.warning("Wikipedia %s geosearch error: %s", lang, exc)
    return []


async def fetch_wikipedia_extract(title: str, lang: str = "af") -> tuple[str, str, str]:
    """Fetch plain-text intro extract + canonical URL from Wikipedia.

    Returns (extract_text, resolved_lang, page_url).
    """
    headers = {"User-Agent": settings.wiki_user_agent}
    langs_to_try = [lang, "en"] if lang == "af" else [lang, "af"]

    async with httpx.AsyncClient(timeout=8.0, follow_redirects=True) as client:
        for try_lang in langs_to_try:
            url = f"https://{try_lang}.wikipedia.org/w/api.php"
            params = {
                "action": "query",
                "prop": "extracts|info",
                "inprop": "url",
                "exintro": "1",
                "explaintext": "1",
                "exchars": "1800",
                "redirects": "1",
                "titles": title,
                "format": "json",
            }
            try:
                resp = await client.get(url, params=params, headers=headers)
                if resp.status_code != 200:
                    continue
                pages = resp.json().get("query", {}).get("pages", {})
                for page_id, page in pages.items():
                    if str(page_id) == "-1":
                        continue
                    extract = (page.get("extract") or "").strip()
                    fullurl = page.get("fullurl") or f"https://{try_lang}.wikipedia.org/wiki/{title.replace(' ', '_')}"
                    if len(extract) >= 80:
                        return extract, try_lang, fullurl
            except Exception as exc:
                logger.warning("Wikipedia extract failed (%s / %s): %s", try_lang, title, exc)
    return "", lang, f"https://{lang}.wikipedia.org/wiki/{title.replace(' ', '_')}"


async def find_candidates(
    lat: float,
    lon: float,
    bearing: float | None = None,
    speed_kmh: float = 0.0,
    waze_hint: str | None = None,
    radius_km: float | None = None,
    categories: list[str] | None = None,
    exclude_ids: list[str] | None = None,
    omnidirectional: bool = False,
) -> list[PoiCandidate]:
    """Find and rank towns, historic sites & mountain passes ahead along the driving direction."""
    allowed_categories = set(categories or ["town", "historic", "mountain_pass"])
    excluded = set(exclude_ids or [])

    search_radius_km, cone_half_deg, use_cone = _compute_search_params(speed_kmh, radius_km)
    if omnidirectional or bearing is None:
        use_cone = False
        cone_half_deg = 180.0

    # If moving fast, project the Wikipedia geosearch center 40% forward along our bearing
    # so we cover up to 14–16 km ahead cleanly despite Wikipedia's 10 km radius cap.
    query_lat, query_lon = lat, lon
    if use_cone and bearing is not None and search_radius_km > 6.0:
        shift_km = min(search_radius_km * 0.42, 6.0)
        b_rad = math.radians(bearing)
        dlat = (shift_km / EARTH_RADIUS_KM) * math.cos(b_rad)
        dlon = (shift_km / (EARTH_RADIUS_KM * max(0.2, math.cos(math.radians(lat))))) * math.sin(b_rad)
        query_lat = lat + math.degrees(dlat)
        query_lon = lon + math.degrees(dlon)

    raw_items: list[dict[str, Any]] = []

    # 1. Curated SA historic towns, battlefields & passes (instant, high quality)
    for item in SA_CURATED_POIS:
        dist = haversine_km(lat, lon, item["lat"], item["lon"])
        if dist <= max(search_radius_km, 15.0):
            raw_items.append({**item, "source": "curated"})

    # 2. Live Wikipedia Geosearch (af + en in parallel)
    radius_m = int(min(search_radius_km * 1000, 10000))
    async with httpx.AsyncClient(timeout=6.0) as client:
        af_hits, en_hits = await asyncio.gather(
            _query_wiki_geosearch(client, "af", query_lat, query_lon, radius_m, limit=20),
            _query_wiki_geosearch(client, "en", query_lat, query_lon, radius_m, limit=18),
        )

    for hit in af_hits:
        title = hit.get("title", "").strip()
        if not title or _is_noise_title(title):
            continue
        raw_items.append({
            "poi_key": f"afwiki:{hit['pageid']}",
            "name": title,
            "category": _infer_category(title, default="town" if "," not in title else "historic"),
            "lat": float(hit["lat"]),
            "lon": float(hit["lon"]),
            "wiki_lang": "af",
            "wiki_title": title,
            "priority": 75,
            "source": "afwiki",
        })

    for hit in en_hits:
        title = hit.get("title", "").strip()
        if not title or _is_noise_title(title):
            continue
        raw_items.append({
            "poi_key": f"enwiki:{hit['pageid']}",
            "name": title,
            "category": _infer_category(title, default="historic"),
            "lat": float(hit["lat"]),
            "lon": float(hit["lon"]),
            "wiki_lang": "en",
            "wiki_title": title,
            "priority": 55,
            "source": "enwiki",
        })

    # 3. Deduplicate & score against forward cone + Waze hint
    hint_clean = (waze_hint or "").lower().strip()
    seen_norms: list[tuple[str, float, float]] = []
    candidates: list[PoiCandidate] = []

    # Sort raw_items so curated & afwiki win deduplication over enwiki
    raw_items.sort(key=lambda x: x.get("priority", 50), reverse=True)

    for item in raw_items:
        poi_key = item["poi_key"]
        if poi_key in excluded:
            continue

        cat = item["category"]
        if cat not in allowed_categories:
            continue

        norm = _normalize_name(item["name"])
        if not norm:
            continue

        # Deduplicate by normalized name or very close coordinate duplicate
        is_dup = False
        for s_norm, s_lat, s_lon in seen_norms:
            if norm == s_norm or (haversine_km(item["lat"], item["lon"], s_lat, s_lon) < 0.7 and (norm in s_norm or s_norm in norm)):
                is_dup = True
                break
        if is_dup:
            continue

        dist_km = haversine_km(lat, lon, item["lat"], item["lon"])
        if dist_km > search_radius_km:
            continue

        target_bearing = initial_bearing_deg(lat, lon, item["lat"], item["lon"])
        heading_ok = bearing is not None and speed_kmh >= 12.0 and not omnidirectional
        s_diff = signed_angle_diff(target_bearing, bearing) if bearing is not None else 0.0
        abs_diff = abs(s_diff)

        # Forward bearing cone gate (with immediate 2.0 km roadside exception so right-next-to-you sites trigger)
        if use_cone and abs_diff > cone_half_deg and dist_km > 2.0:
            continue

        # Score: prioritize curated / historic keywords / Afrikaans wiki / closer / aligned with heading / Waze hint
        score = float(item.get("priority", 50))
        low_name = item["name"].lower()
        if any(k in low_name for k in HISTORIC_KEYWORDS):
            score += 18.0
        if item.get("wiki_lang") == "af":
            score += 12.0

        # Distance preference (sweet spot: 1.5–9 km ahead when driving, or closest when nearby)
        if use_cone:
            score += max(0.0, 25.0 - abs(dist_km - 3.5) * 2.2)
            score += max(0.0, 20.0 - abs_diff * 0.45)
        else:
            score += max(0.0, 30.0 - dist_km * 3.0)

        # Waze notification banner hint match!
        if hint_clean:
            base_word = re.sub(r"\([^)]*\)", "", low_name).strip()
            if len(base_word) >= 4 and base_word in hint_clean:
                score += 45.0

        seen_norms.append((norm, item["lat"], item["lon"]))
        candidates.append(
            PoiCandidate(
                poi_key=poi_key,
                name=item["name"],
                category=cat,
                lat=item["lat"],
                lon=item["lon"],
                distance_km=round(dist_km, 2),
                bearing_deg=round(target_bearing, 1),
                angle_diff_deg=round(abs_diff, 1),
                relative_direction=relative_direction_af(s_diff, heading_ok),
                wiki_lang=item.get("wiki_lang", "af"),
                wiki_title=item.get("wiki_title", item["name"]),
                wiki_url=f"https://{item.get('wiki_lang', 'af')}.wikipedia.org/wiki/{item.get('wiki_title', item['name']).replace(' ', '_')}",
                score=round(score, 2),
                source=item.get("source", "wiki"),
            )
        )

    candidates.sort(key=lambda c: c.score, reverse=True)
    return candidates
