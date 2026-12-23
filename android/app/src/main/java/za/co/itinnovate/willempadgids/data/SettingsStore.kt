package za.co.itinnovate.willempadgids.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("willem_settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<WillemSettings> = _settings.asStateFlow()

    private fun load(): WillemSettings = WillemSettings(
        serverUrl = prefs.getString("server_url", "https://itinnovate.co.za/willem/")
            ?: "https://itinnovate.co.za/willem/",
        length = prefs.getString("length", "standard") ?: "standard",
        voiceRate = prefs.getFloat("voice_rate", 1.0f),
        radiusKm = prefs.getFloat("radius_km", 10.0f),
        cooldownHours = prefs.getInt("cooldown_hours", 4),
        includeTowns = prefs.getBoolean("include_towns", true),
        includeHistoric = prefs.getBoolean("include_historic", true),
        includePasses = prefs.getBoolean("include_passes", true),
        autoStartWithWaze = prefs.getBoolean("auto_start_waze", false),
    )

    fun update(transform: (WillemSettings) -> WillemSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        prefs.edit()
            .putString("server_url", next.serverUrl)
            .putString("length", next.length)
            .putFloat("voice_rate", next.voiceRate)
            .putFloat("radius_km", next.radiusKm)
            .putInt("cooldown_hours", next.cooldownHours)
            .putBoolean("include_towns", next.includeTowns)
            .putBoolean("include_historic", next.includeHistoric)
            .putBoolean("include_passes", next.includePasses)
            .putBoolean("auto_start_waze", next.autoStartWithWaze)
            .apply()
    }
}

class TripHistoryStore(context: Context) {
    private val historyFile = File(context.filesDir, "trip_history.json")
    private val _history = MutableStateFlow<List<NarrationItem>>(loadHistory())
    val history: StateFlow<List<NarrationItem>> = _history.asStateFlow()

    private fun loadHistory(): List<NarrationItem> {
        if (!historyFile.exists()) return emptyList()
        return try {
            val arr = JSONArray(historyFile.readText())
            val out = mutableListOf<NarrationItem>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val p = o.getJSONObject("poi")
                out.add(
                    NarrationItem(
                        poi = PoiInfo(
                            poiKey = p.getString("poiKey"),
                            name = p.getString("name"),
                            category = p.optString("category", "historic"),
                            lat = p.optDouble("lat", 0.0),
                            lon = p.optDouble("lon", 0.0),
                            distanceKm = p.optDouble("distanceKm", 0.0),
                            bearingDeg = p.optDouble("bearingDeg", 0.0),
                            relativeDirection = p.optString("relativeDirection", "naby jou"),
                            wikiLang = p.optString("wikiLang", "af"),
                            wikiTitle = p.optString("wikiTitle", ""),
                            wikiUrl = p.optString("wikiUrl", ""),
                        ),
                        scriptAf = o.getString("scriptAf"),
                        audioUrl = o.optString("audioUrl").takeIf { it.isNotBlank() },
                        voice = o.optString("voice", "af-ZA-WillemNeural"),
                        cached = o.optBoolean("cached", true),
                        wordCount = o.optInt("wordCount", 0),
                        timestampMs = o.optLong("timestampMs", System.currentTimeMillis()),
                    )
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun record(item: NarrationItem) {
        val updated = listOf(item) + _history.value.filterNot { it.poi.poiKey == item.poi.poiKey }
        val trimmed = updated.take(100)
        _history.value = trimmed
        saveHistory(trimmed)
    }

    @Synchronized
    fun clearAll() {
        _history.value = emptyList()
        if (historyFile.exists()) historyFile.delete()
    }

    fun recentExcludedIds(cooldownHours: Int): List<String> {
        val cutoff = System.currentTimeMillis() - cooldownHours * 3_600_000L
        return _history.value
            .filter { it.timestampMs >= cutoff }
            .map { it.poi.poiKey }
    }

    private fun saveHistory(items: List<NarrationItem>) {
        try {
            val arr = JSONArray()
            for (item in items) {
                val p = JSONObject().apply {
                    put("poiKey", item.poi.poiKey)
                    put("name", item.poi.name)
                    put("category", item.poi.category)
                    put("lat", item.poi.lat)
                    put("lon", item.poi.lon)
                    put("distanceKm", item.poi.distanceKm)
                    put("bearingDeg", item.poi.bearingDeg)
                    put("relativeDirection", item.poi.relativeDirection)
                    put("wikiLang", item.poi.wikiLang)
                    put("wikiTitle", item.poi.wikiTitle)
                    put("wikiUrl", item.poi.wikiUrl)
                }
                val o = JSONObject().apply {
                    put("poi", p)
                    put("scriptAf", item.scriptAf)
                    put("audioUrl", item.audioUrl ?: "")
                    put("voice", item.voice)
                    put("cached", item.cached)
                    put("wordCount", item.wordCount)
                    put("timestampMs", item.timestampMs)
                }
                arr.put(o)
            }
            historyFile.writeText(arr.toString())
        } catch (_: Exception) {
            // Non-fatal persistence error
        }
    }
}
