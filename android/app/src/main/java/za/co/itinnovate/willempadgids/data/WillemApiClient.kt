package za.co.itinnovate.willempadgids.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class WillemApiClient(context: Context) {
    private val cacheDir = File(context.cacheDir, "willem_audio").apply { mkdirs() }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun checkHealth(baseUrl: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val url = "${normalize(baseUrl)}health"
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP ${resp.code}"))
                }
                val body = resp.body?.string().orEmpty()
                val obj = JSONObject(body)
                val voice = obj.optString("voice", "af-ZA-WillemNeural")
                val llm = obj.optBoolean("llm_configured", false)
                Result.success("Verbind! Stem: $voice • KI: ${if (llm) "Aktief" else "Wikipedia"}")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun lookahead(
        settings: WillemSettings,
        lat: Double,
        lon: Double,
        bearing: Double?,
        speedKmh: Double,
        wazeHint: String?,
        excludeIds: List<String>,
        omnidirectional: Boolean = false,
    ): Result<LookaheadResult> = withContext(Dispatchers.IO) {
        try {
            val endpoint = if (omnidirectional) "api/v1/nearby" else "api/v1/lookahead"
            val url = "${settings.normalizedBaseUrl()}$endpoint"
            val payload = JSONObject().apply {
                put("lat", lat)
                put("lon", lon)
                if (bearing != null) put("bearing", bearing)
                put("speed_kmh", speedKmh)
                if (!wazeHint.isNullOrBlank()) put("waze_hint", wazeHint)
                put("length", settings.length)
                put("radius_km", settings.radiusKm.toDouble())
                put("categories", JSONArray(settings.activeCategories()))
                put("exclude_ids", JSONArray(excludeIds))
                put("voice_rate", settings.voiceRate.toDouble())
            }
            val req = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(Exception("Bedienerfout HTTP ${resp.code}"))
                }
                val body = resp.body?.string().orEmpty()
                val obj = JSONObject(body)
                Result.success(parseLookahead(obj))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun narratePoi(
        settings: WillemSettings,
        poi: PoiInfo,
    ): Result<NarrationItem> = withContext(Dispatchers.IO) {
        try {
            val url = "${settings.normalizedBaseUrl()}api/v1/narrate"
            val payload = JSONObject().apply {
                put("poi_key", poi.poiKey)
                put("name", poi.name)
                put("category", poi.category)
                put("lat", poi.lat)
                put("lon", poi.lon)
                put("distance_km", poi.distanceKm)
                put("relative_direction", poi.relativeDirection)
                put("wiki_lang", poi.wikiLang)
                put("wiki_title", poi.wikiTitle)
                put("length", settings.length)
                put("voice_rate", settings.voiceRate.toDouble())
            }
            val req = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP ${resp.code}"))
                }
                val obj = JSONObject(resp.body?.string().orEmpty())
                Result.success(parseNarration(obj))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun downloadAudioFile(baseUrl: String, relativeOrAbsAudioUrl: String): File? =
        withContext(Dispatchers.IO) {
            try {
                val fullUrl = if (relativeOrAbsAudioUrl.startsWith("http")) {
                    relativeOrAbsAudioUrl
                } else {
                    "${normalize(baseUrl)}${relativeOrAbsAudioUrl.trimStart('/')}"
                }
                val hash = md5(fullUrl)
                val target = File(cacheDir, "$hash.mp3")
                if (target.exists() && target.length() > 512L) {
                    return@withContext target
                }
                val req = Request.Builder().url(fullUrl).get().build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    val bytes = resp.body?.bytes() ?: return@withContext null
                    if (bytes.size < 256) return@withContext null
                    target.writeBytes(bytes)
                    target
                }
            } catch (_: Exception) {
                null
            }
        }

    fun builtInSampleRoutes(): List<SampleRoute> = listOf(
        SampleRoute(
            id = "karoo_n9",
            name = "Karoo: Colesberg → Graaff-Reinet",
            description = "Klassieke Karoo-rit verby Colesberg, Middelburg, Nieu-Bethesda en Graaff-Reinet.",
            waypoints = listOf(
                RouteWaypoint(-30.6750, 25.1200, 205.0, 110.0, "N1 Suid na Colesberg"),
                RouteWaypoint(-31.4450, 25.0280, 202.0, 110.0, "N9 Suid na Middelburg"),
                RouteWaypoint(-31.8300, 24.5850, 215.0, 95.0, "R63 afdraai Nieu-Bethesda"),
                RouteWaypoint(-32.2050, 24.5500, 198.0, 100.0, "N9 Suid na Graaff-Reinet"),
            ),
        ),
        SampleRoute(
            id = "route62",
            name = "Roete 62: Montagu → Oudtshoorn",
            description = "Deur Cogmanskloofpas, Montagu, Barrydale, Calitzdorp en Oudtshoorn.",
            waypoints = listOf(
                RouteWaypoint(-33.8350, 20.0650, 48.0, 80.0, "R62 Oos deur Cogmanskloof"),
                RouteWaypoint(-33.8000, 20.0950, 55.0, 75.0, "R62 na Montagu"),
                RouteWaypoint(-33.8900, 20.6650, 105.0, 100.0, "R62 Oos na Barrydale"),
                RouteWaypoint(-33.5400, 21.6150, 84.0, 105.0, "R62 na Calitzdorp"),
                RouteWaypoint(-33.5850, 22.1350, 95.0, 100.0, "R62 Oos na Oudtshoorn"),
            ),
        ),
        SampleRoute(
            id = "kzn_n3",
            name = "N3 Slagvelde: Van Reenen → Ladysmith",
            description = "Oor Van Reenenspas verby Spioenkop tot by historiese Ladysmith.",
            waypoints = listOf(
                RouteWaypoint(-28.3450, 29.3350, 125.0, 90.0, "N3 oor Van Reenenspas"),
                RouteWaypoint(-28.6150, 29.4750, 132.0, 105.0, "N3 verby Spioenkop"),
                RouteWaypoint(-28.5300, 29.7350, 128.0, 100.0, "N11 na Ladysmith"),
            ),
        ),
        SampleRoute(
            id = "winelands",
            name = "Kaapse Wynlande: Paarl → Franschhoek",
            description = "Verby Paarl, die Afrikaanse Taalmonument en Franschhoek.",
            waypoints = listOf(
                RouteWaypoint(-33.7100, 18.9500, 162.0, 85.0, "N1 na Paarl"),
                RouteWaypoint(-33.7450, 18.9380, 170.0, 65.0, "Taalmonument vooruit"),
                RouteWaypoint(-33.8900, 19.0850, 128.0, 80.0, "R45 na Franschhoek"),
            ),
        ),
    )

    private fun parseLookahead(obj: JSONObject): LookaheadResult {
        val found = obj.optBoolean("found", false)
        val headingLabel = obj.optString("heading_label", "—")
        val narrationObj = obj.optJSONObject("narration")
        val narration = if (narrationObj != null) parseNarration(narrationObj) else null
        val upcomingArr = obj.optJSONArray("upcoming") ?: JSONArray()
        val upcoming = mutableListOf<PoiInfo>()
        for (i in 0 until upcomingArr.length()) {
            upcoming.add(parsePoi(upcomingArr.getJSONObject(i)))
        }
        return LookaheadResult(
            found = found,
            headingLabel = headingLabel,
            narration = narration,
            upcoming = upcoming,
        )
    }

    private fun parseNarration(obj: JSONObject): NarrationItem {
        return NarrationItem(
            poi = parsePoi(obj.getJSONObject("poi")),
            scriptAf = obj.getString("script_af"),
            audioUrl = obj.optString("audio_url").takeIf { it.isNotBlank() && it != "null" },
            voice = obj.optString("voice", "af-ZA-WillemNeural"),
            cached = obj.optBoolean("cached", false),
            wordCount = obj.optInt("word_count", 0),
        )
    }

    private fun parsePoi(p: JSONObject): PoiInfo = PoiInfo(
        poiKey = p.getString("poi_key"),
        name = p.getString("name"),
        category = p.optString("category", "historic"),
        lat = p.optDouble("lat", 0.0),
        lon = p.optDouble("lon", 0.0),
        distanceKm = p.optDouble("distance_km", 0.0),
        bearingDeg = p.optDouble("bearing_deg", 0.0),
        relativeDirection = p.optString("relative_direction", "naby jou"),
        wikiLang = p.optString("wiki_lang", "af"),
        wikiTitle = p.optString("wiki_title", ""),
        wikiUrl = p.optString("wiki_url", ""),
    )

    private fun normalize(url: String): String {
        val trimmed = url.trim()
        return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
    }

    private fun md5(input: String): String {
        val bytes = MessageDigest.getInstance("MD5").digest(input.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
