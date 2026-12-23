package za.co.itinnovate.willempadgids.data

data class WillemSettings(
    val serverUrl: String = "https://itinnovate.co.za/willem/",
    val length: String = "standard", // short | standard | detailed
    val voiceRate: Float = 1.0f,
    val radiusKm: Float = 10.0f,
    val cooldownHours: Int = 4,
    val includeTowns: Boolean = true,
    val includeHistoric: Boolean = true,
    val includePasses: Boolean = true,
    val autoStartWithWaze: Boolean = false,
) {
    fun normalizedBaseUrl(): String {
        val trimmed = serverUrl.trim()
        return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
    }

    fun activeCategories(): List<String> = buildList {
        if (includeTowns) add("town")
        if (includeHistoric) add("historic")
        if (includePasses) add("mountain_pass")
        if (isEmpty()) add("town")
    }
}

data class PoiInfo(
    val poiKey: String,
    val name: String,
    val category: String,
    val lat: Double,
    val lon: Double,
    val distanceKm: Double,
    val bearingDeg: Double,
    val relativeDirection: String,
    val wikiLang: String,
    val wikiTitle: String,
    val wikiUrl: String,
)

data class NarrationItem(
    val poi: PoiInfo,
    val scriptAf: String,
    val audioUrl: String?,
    val voice: String,
    val cached: Boolean,
    val wordCount: Int,
    val timestampMs: Long = System.currentTimeMillis(),
)

data class LookaheadResult(
    val found: Boolean,
    val headingLabel: String,
    val narration: NarrationItem?,
    val upcoming: List<PoiInfo>,
)

data class RouteWaypoint(
    val lat: Double,
    val lon: Double,
    val bearing: Double,
    val speedKmh: Double,
    val wazeHint: String,
)

data class SampleRoute(
    val id: String,
    val name: String,
    val description: String,
    val waypoints: List<RouteWaypoint>,
)

data class WazeStatus(
    val active: Boolean = false,
    val latestHint: String = "",
    val lastSeenMs: Long = 0L,
)

data class DrivingUiState(
    val isTracking: Boolean = false,
    val isSimulating: Boolean = false,
    val simulatorRouteName: String = "",
    val isLoadingPoi: Boolean = false,
    val isPlayingAudio: Boolean = false,
    val isPausedAudio: Boolean = false,
    val usingOfflineTts: Boolean = false,
    val speedKmh: Double = 0.0,
    val bearingDeg: Double? = null,
    val headingLabel: String = "—",
    val lat: Double? = null,
    val lon: Double? = null,
    val statusMessage: String = "Gereed om saam met Waze te ry",
    val currentNarration: NarrationItem? = null,
    val upcomingPois: List<PoiInfo> = emptyList(),
    val wazeStatus: WazeStatus = WazeStatus(),
    val lastError: String? = null,
)
