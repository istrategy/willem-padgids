package za.co.itinnovate.willempadgids.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.Build
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import za.co.itinnovate.willempadgids.MainActivity
import za.co.itinnovate.willempadgids.WillemApp
import za.co.itinnovate.willempadgids.audio.WillemAudioPlayer
import za.co.itinnovate.willempadgids.data.DrivingUiState
import za.co.itinnovate.willempadgids.data.NarrationItem
import za.co.itinnovate.willempadgids.data.PoiInfo
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

object DrivingServiceState {
    private val _uiState = MutableStateFlow(DrivingUiState())
    val uiState: StateFlow<DrivingUiState> = _uiState.asStateFlow()

    @Volatile
    var pendingReplayItem: NarrationItem? = null

    @Volatile
    var pendingPoiToNarrate: PoiInfo? = null

    fun update(transform: (DrivingUiState) -> DrivingUiState) {
        _uiState.update(transform)
    }
}

class DrivingForegroundService : LifecycleService() {

    companion object {
        private const val CHANNEL_ID = "willem_padgids_driving"
        private const val NOTIF_ID = 4201

        const val ACTION_START_TRACKING = "za.co.itinnovate.willempadgids.START_TRACKING"
        const val ACTION_STOP_TRACKING = "za.co.itinnovate.willempadgids.STOP_TRACKING"
        const val ACTION_NEARBY_NOW = "za.co.itinnovate.willempadgids.NEARBY_NOW"
        const val ACTION_START_SIMULATION = "za.co.itinnovate.willempadgids.START_SIMULATION"
        const val ACTION_STOP_SIMULATION = "za.co.itinnovate.willempadgids.STOP_SIMULATION"
        const val ACTION_TOGGLE_PAUSE = "za.co.itinnovate.willempadgids.TOGGLE_PAUSE"
        const val ACTION_REPEAT_LAST = "za.co.itinnovate.willempadgids.REPEAT_LAST"
        const val ACTION_SKIP_AUDIO = "za.co.itinnovate.willempadgids.SKIP_AUDIO"
        const val ACTION_PLAY_HISTORY_ITEM = "za.co.itinnovate.willempadgids.PLAY_HISTORY_ITEM"
        const val ACTION_NARRATE_POI = "za.co.itinnovate.willempadgids.NARRATE_POI"
        const val EXTRA_ROUTE_ID = "route_id"

        fun startTracking(context: Context) {
            sendAction(context, ACTION_START_TRACKING, foreground = true)
        }

        fun stopTracking(context: Context) {
            sendAction(context, ACTION_STOP_TRACKING, foreground = false)
        }

        fun triggerNearby(context: Context) {
            sendAction(context, ACTION_NEARBY_NOW, foreground = true)
        }

        fun startSimulation(context: Context, routeId: String) {
            val intent = Intent(context, DrivingForegroundService::class.java).apply {
                action = ACTION_START_SIMULATION
                putExtra(EXTRA_ROUTE_ID, routeId)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopSimulation(context: Context) {
            sendAction(context, ACTION_STOP_SIMULATION, foreground = false)
        }

        fun togglePause(context: Context) {
            sendAction(context, ACTION_TOGGLE_PAUSE, foreground = false)
        }

        fun repeatLast(context: Context) {
            sendAction(context, ACTION_REPEAT_LAST, foreground = false)
        }

        fun skipAudio(context: Context) {
            sendAction(context, ACTION_SKIP_AUDIO, foreground = false)
        }

        fun playHistoryItem(context: Context, item: NarrationItem) {
            DrivingServiceState.pendingReplayItem = item
            sendAction(context, ACTION_PLAY_HISTORY_ITEM, foreground = true)
        }

        fun narrateSpecificPoi(context: Context, poi: PoiInfo) {
            DrivingServiceState.pendingPoiToNarrate = poi
            sendAction(context, ACTION_NARRATE_POI, foreground = true)
        }

        private fun sendAction(context: Context, action: String, foreground: Boolean) {
            val intent = Intent(context, DrivingForegroundService::class.java).apply {
                this.action = action
            }
            if (foreground) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private lateinit var fusedClient: FusedLocationProviderClient
    private lateinit var audioPlayer: WillemAudioPlayer
    private val app: WillemApp get() = application as WillemApp

    private var lastLocation: Location? = null
    private var lastQueryLocation: Location? = null
    private var lastQueryTimeMs: Long = 0L
    private var lastAudioFinishedMs: Long = 0L
    private val recentBearings = ArrayDeque<Double>(5)

    private var simulatorJob: Job? = null
    private var queryJob: Job? = null
    private var isForegroundStarted = false

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val loc = result.lastLocation ?: return
            handleNewLocation(loc)
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        fusedClient = LocationServices.getFusedLocationProviderClient(this)
        audioPlayer = WillemAudioPlayer(
            context = this,
            onStateChanged = { playing, paused, offline ->
                DrivingServiceState.update {
                    it.copy(
                        isPlayingAudio = playing,
                        isPausedAudio = paused,
                        usingOfflineTts = offline,
                    )
                }
                refreshNotification()
            },
            onPlaybackFinished = {
                lastAudioFinishedMs = System.currentTimeMillis()
                refreshNotification()
            },
        )

        // Mirror Waze status updates into DrivingUiState
        lifecycleScope.launch {
            WazeBridge.wazeStatus.collect { status ->
                DrivingServiceState.update { it.copy(wazeStatus = status) }
                if (isForegroundStarted) refreshNotification()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_START_TRACKING -> beginGpsTracking()
            ACTION_STOP_TRACKING -> stopAllTracking()
            ACTION_NEARBY_NOW -> {
                promoteToForeground()
                runNearbyLookup()
            }
            ACTION_START_SIMULATION -> {
                val routeId = intent.getStringExtra(EXTRA_ROUTE_ID) ?: "karoo_n9"
                beginSimulation(routeId)
            }
            ACTION_STOP_SIMULATION -> stopSimulationInternal()
            ACTION_TOGGLE_PAUSE -> audioPlayer.togglePauseResume()
            ACTION_REPEAT_LAST -> {
                val current = DrivingServiceState.uiState.value.currentNarration
                if (current != null) playNarration(current)
            }
            ACTION_SKIP_AUDIO -> {
                audioPlayer.stop()
                lastAudioFinishedMs = System.currentTimeMillis()
            }
            ACTION_PLAY_HISTORY_ITEM -> {
                promoteToForeground()
                val item = DrivingServiceState.pendingReplayItem
                DrivingServiceState.pendingReplayItem = null
                if (item != null) playNarration(item)
            }
            ACTION_NARRATE_POI -> {
                promoteToForeground()
                val poi = DrivingServiceState.pendingPoiToNarrate
                DrivingServiceState.pendingPoiToNarrate = null
                if (poi != null) fetchAndPlaySpecificPoi(poi)
            }
        }
        return START_STICKY
    }

    private fun promoteToForeground() {
        val notification = buildNotification()
        if (!isForegroundStarted) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                }
                startForeground(NOTIF_ID, notification, fgsType)
            } else {
                startForeground(NOTIF_ID, notification)
            }
            isForegroundStarted = true
        } else {
            refreshNotification()
        }
    }

    @SuppressLint("MissingPermission")
    private fun beginGpsTracking() {
        stopSimulationInternal()
        promoteToForeground()

        DrivingServiceState.update {
            it.copy(
                isTracking = true,
                isSimulating = false,
                lastError = null,
                statusMessage = "Soek GPS-rigting en historiese plekke vooruit...",
            )
        }
        refreshNotification()

        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 3000L)
            .setMinUpdateIntervalMillis(2000L)
            .setMinUpdateDistanceMeters(10f)
            .build()

        try {
            fusedClient.removeLocationUpdates(locationCallback)
            fusedClient.requestLocationUpdates(req, locationCallback, Looper.getMainLooper())
            fusedClient.lastLocation.addOnSuccessListener { loc ->
                if (loc != null) handleNewLocation(loc)
            }
        } catch (se: SecurityException) {
            DrivingServiceState.update {
                it.copy(
                    isTracking = false,
                    lastError = "Ligging-toestemming word benodig om rigting op te spoor.",
                    statusMessage = "Ligging-toestemming ontbreek",
                )
            }
        }
    }

    private fun stopAllTracking() {
        simulatorJob?.cancel()
        simulatorJob = null
        queryJob?.cancel()
        queryJob = null
        try {
            fusedClient.removeLocationUpdates(locationCallback)
        } catch (_: Exception) {
        }
        audioPlayer.stop()
        DrivingServiceState.update {
            it.copy(
                isTracking = false,
                isSimulating = false,
                simulatorRouteName = "",
                isLoadingPoi = false,
                statusMessage = "Willem gestop • Gereed wanneer jy weer ry",
            )
        }
        isForegroundStarted = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun handleNewLocation(loc: Location) {
        val speedKmh = (loc.speed * 3.6).toDouble().coerceAtLeast(0.0)
        var rawBearing: Double? = null

        if (loc.hasBearing() && speedKmh >= 8.0) {
            rawBearing = loc.bearing.toDouble()
        } else {
            val prev = lastLocation
            if (prev != null && prev.distanceTo(loc) >= 15f) {
                rawBearing = ((prev.bearingTo(loc).toDouble()) + 360.0) % 360.0
            }
        }

        val smoothedBearing = if (rawBearing != null) {
            if (recentBearings.size >= 4) recentBearings.removeFirst()
            recentBearings.addLast(rawBearing)
            circularMeanDeg(recentBearings)
        } else {
            DrivingServiceState.uiState.value.bearingDeg
        }

        lastLocation = loc
        val compass = compassLabelAf(smoothedBearing)

        DrivingServiceState.update {
            it.copy(
                lat = loc.latitude,
                lon = loc.longitude,
                speedKmh = speedKmh,
                bearingDeg = smoothedBearing,
                headingLabel = compass,
                statusMessage = if (it.isPlayingAudio) {
                    "Willem vertel: ${it.currentNarration?.poi?.name.orEmpty()}"
                } else {
                    "Ry $compass • ${speedKmh.roundToInt()} km/h — kyk vooruit"
                },
            )
        }
        refreshNotification()

        // Decide whether it's time to query lookahead
        val now = System.currentTimeMillis()
        val ui = DrivingServiceState.uiState.value
        val distMoved = lastQueryLocation?.distanceTo(loc) ?: Float.MAX_VALUE
        val timeSinceQuery = now - lastQueryTimeMs
        val breathingGapPassed = (now - lastAudioFinishedMs) >= 18_000L

        val shouldQuery = !ui.isLoadingPoi &&
            !ui.isPlayingAudio &&
            breathingGapPassed &&
            (lastQueryTimeMs == 0L || timeSinceQuery >= 15_000L || distMoved >= 650f)

        if (shouldQuery) {
            lastQueryTimeMs = now
            lastQueryLocation = loc
            triggerLookaheadQuery(
                lat = loc.latitude,
                lon = loc.longitude,
                bearing = smoothedBearing,
                speedKmh = speedKmh,
                wazeHint = ui.wazeStatus.latestHint.takeIf { ui.wazeStatus.active },
                omnidirectional = false,
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun runNearbyLookup() {
        val currentLoc = lastLocation
        if (currentLoc != null) {
            triggerLookaheadQuery(
                lat = currentLoc.latitude,
                lon = currentLoc.longitude,
                bearing = DrivingServiceState.uiState.value.bearingDeg,
                speedKmh = 0.0,
                wazeHint = null,
                omnidirectional = true,
            )
            return
        }

        DrivingServiceState.update {
            it.copy(isLoadingPoi = true, statusMessage = "Bepaal jou huidige GPS-posisie...", lastError = null)
        }
        try {
            fusedClient.lastLocation.addOnSuccessListener { loc ->
                if (loc != null) {
                    lastLocation = loc
                    triggerLookaheadQuery(
                        lat = loc.latitude,
                        lon = loc.longitude,
                        bearing = null,
                        speedKmh = 0.0,
                        wazeHint = null,
                        omnidirectional = true,
                    )
                } else {
                    // Fallback: query Pretoria Voortrekker area only if GPS fix unavailable, with clear notice
                    DrivingServiceState.update {
                        it.copy(
                            isLoadingPoi = false,
                            lastError = "Geen GPS-sein gevind nie. Maak seker Ligging is aan of toets in die Simuleer-oortjie.",
                            statusMessage = "Wag vir GPS-sein...",
                        )
                    }
                }
            }.addOnFailureListener { e ->
                DrivingServiceState.update {
                    it.copy(isLoadingPoi = false, lastError = "GPS-fout: ${e.message}")
                }
            }
        } catch (_: SecurityException) {
            DrivingServiceState.update {
                it.copy(isLoadingPoi = false, lastError = "Gee asseblief ligging-toestemming.")
            }
        }
    }

    private fun triggerLookaheadQuery(
        lat: Double,
        lon: Double,
        bearing: Double?,
        speedKmh: Double,
        wazeHint: String?,
        omnidirectional: Boolean,
        customExcludeIds: List<String>? = null,
    ) {
        queryJob?.cancel()
        queryJob = lifecycleScope.launch {
            DrivingServiceState.update {
                it.copy(
                    isLoadingPoi = true,
                    lastError = null,
                    statusMessage = if (omnidirectional) {
                        "Soek historiese plekke naby jou..."
                    } else {
                        "Kyk vooruit vir dorpe & historiese plekke..."
                    },
                )
            }

            val settings = app.settingsStore.settings.value
            val excluded = customExcludeIds ?: if (omnidirectional) {
                emptyList()
            } else {
                app.historyStore.recentExcludedIds(settings.cooldownHours)
            }

            val result = app.apiClient.lookahead(
                settings = settings,
                lat = lat,
                lon = lon,
                bearing = bearing,
                speedKmh = speedKmh,
                wazeHint = wazeHint,
                excludeIds = excluded,
                omnidirectional = omnidirectional,
            )

            result.onSuccess { res ->
                DrivingServiceState.update {
                    it.copy(
                        isLoadingPoi = false,
                        upcomingPois = res.upcoming,
                        headingLabel = if (res.headingLabel != "—") res.headingLabel else it.headingLabel,
                        statusMessage = if (res.found && res.narration != null) {
                            "Gevind: ${res.narration.poi.name} (${res.narration.poi.distanceKm} km ${res.narration.poi.relativeDirection})"
                        } else {
                            "Geen nuwe historiese plekke vooruit binne ${settings.radiusKm.roundToInt()} km nie"
                        },
                    )
                }

                val narration = res.narration
                if (res.found && narration != null) {
                    app.historyStore.record(narration)
                    playNarration(narration)
                }
            }.onFailure { err ->
                DrivingServiceState.update {
                    it.copy(
                        isLoadingPoi = false,
                        lastError = "Kon nie bediener bereik nie: ${err.message}",
                        statusMessage = "Netwerkfout — probeer weer binnekort",
                    )
                }
            }
            refreshNotification()
        }
    }

    private fun fetchAndPlaySpecificPoi(poi: PoiInfo) {
        queryJob?.cancel()
        queryJob = lifecycleScope.launch {
            DrivingServiceState.update {
                it.copy(isLoadingPoi = true, lastError = null, statusMessage = "Haal geskiedenis vir ${poi.name}...")
            }
            val settings = app.settingsStore.settings.value
            val result = app.apiClient.narratePoi(settings, poi)
            result.onSuccess { narration ->
                DrivingServiceState.update { it.copy(isLoadingPoi = false) }
                app.historyStore.record(narration)
                playNarration(narration)
            }.onFailure { err ->
                DrivingServiceState.update {
                    it.copy(isLoadingPoi = false, lastError = "Fout vir ${poi.name}: ${err.message}")
                }
            }
        }
    }

    private fun playNarration(item: NarrationItem) {
        DrivingServiceState.update {
            it.copy(
                currentNarration = item,
                statusMessage = "Willem vertel: ${item.poi.name}",
                lastError = null,
            )
        }
        refreshNotification()

        lifecycleScope.launch {
            val settings = app.settingsStore.settings.value
            val mp3File = item.audioUrl?.let {
                app.apiClient.downloadAudioFile(settings.normalizedBaseUrl(), it)
            }
            audioPlayer.playMp3OrFallback(
                mp3File = mp3File,
                fallbackText = item.scriptAf,
                voiceRate = settings.voiceRate,
            )
        }
    }

    private fun beginSimulation(routeId: String) {
        stopSimulationInternal()
        try {
            fusedClient.removeLocationUpdates(locationCallback)
        } catch (_: Exception) {
        }
        promoteToForeground()

        val route = app.apiClient.builtInSampleRoutes().firstOrNull { it.id == routeId }
            ?: app.apiClient.builtInSampleRoutes().first()

        DrivingServiceState.update {
            it.copy(
                isTracking = true,
                isSimulating = true,
                simulatorRouteName = route.name,
                lastError = null,
                statusMessage = "Simulasie begin: ${route.name}",
            )
        }
        refreshNotification()

        simulatorJob = lifecycleScope.launch {
            val simSeenIds = mutableListOf<String>()
            for ((index, wp) in route.waypoints.withIndex()) {
                if (!isActive) break
                val compass = compassLabelAf(wp.bearing)
                DrivingServiceState.update {
                    it.copy(
                        lat = wp.lat,
                        lon = wp.lon,
                        bearingDeg = wp.bearing,
                        speedKmh = wp.speedKmh,
                        headingLabel = compass,
                        wazeStatus = it.wazeStatus.copy(active = true, latestHint = wp.wazeHint),
                        statusMessage = "Simulasie (${index + 1}/${route.waypoints.size}): ${wp.wazeHint}",
                    )
                }
                refreshNotification()

                val settings = app.settingsStore.settings.value
                val res = app.apiClient.lookahead(
                    settings = settings,
                    lat = wp.lat,
                    lon = wp.lon,
                    bearing = wp.bearing,
                    speedKmh = wp.speedKmh,
                    wazeHint = wp.wazeHint,
                    excludeIds = simSeenIds.toList(),
                    omnidirectional = false,
                )

                res.onSuccess { look ->
                    DrivingServiceState.update { it.copy(upcomingPois = look.upcoming) }
                    val narration = look.narration
                    if (look.found && narration != null) {
                        simSeenIds.add(narration.poi.poiKey)
                        app.historyStore.record(narration)
                        playNarration(narration)

                        // Wait until Willem finishes speaking before advancing to the next town
                        delay(2000L)
                        while (isActive && (DrivingServiceState.uiState.value.isPlayingAudio || DrivingServiceState.uiState.value.isPausedAudio)) {
                            delay(800L)
                        }
                        delay(3000L)
                    } else {
                        delay(3500L)
                    }
                }.onFailure { err ->
                    DrivingServiceState.update {
                        it.copy(lastError = "Simulasiefout: ${err.message}")
                    }
                    delay(4000L)
                }
            }

            DrivingServiceState.update {
                it.copy(
                    isSimulating = false,
                    simulatorRouteName = "",
                    statusMessage = "Simulasie voltooi: ${route.name}",
                )
            }
            refreshNotification()
        }
    }

    private fun stopSimulationInternal() {
        simulatorJob?.cancel()
        simulatorJob = null
        DrivingServiceState.update {
            it.copy(isSimulating = false, simulatorRouteName = "")
        }
    }

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Willem Padgids Bestuurdiens",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Hou GPS-rigting en Willem se stem aktief terwyl jy Waze gebruik"
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val ui = DrivingServiceState.uiState.value
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val pauseIntent = servicePendingIntent(1, ACTION_TOGGLE_PAUSE)
        val repeatIntent = servicePendingIntent(2, ACTION_REPEAT_LAST)
        val skipIntent = servicePendingIntent(3, ACTION_SKIP_AUDIO)
        val stopIntent = servicePendingIntent(4, ACTION_STOP_TRACKING)

        val title = buildString {
            append("Willem Padgids • ")
            append(ui.headingLabel)
            if (ui.speedKmh >= 1.0) append(" • ${ui.speedKmh.roundToInt()} km/h")
        }
        val body = ui.currentNarration?.let {
            "${it.poi.name} (${it.poi.distanceKm} km) — ${if (ui.isPlayingAudio) "Praat nou" else "Gereed"}"
        } ?: ui.statusMessage

        val pauseLabel = if (ui.isPausedAudio) "Hervat" else "Pouseer"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(ui.isTracking)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(0, pauseLabel, pauseIntent)
            .addAction(0, "Herhaal", repeatIntent)
            .addAction(0, "Slaan oor", skipIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    private fun servicePendingIntent(reqCode: Int, action: String): PendingIntent {
        val intent = Intent(this, DrivingForegroundService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            this,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun refreshNotification() {
        if (!isForegroundStarted) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, buildNotification())
    }

    private fun circularMeanDeg(angles: Collection<Double>): Double {
        var sinSum = 0.0
        var cosSum = 0.0
        for (deg in angles) {
            val rad = Math.toRadians(deg)
            sinSum += sin(rad)
            cosSum += cos(rad)
        }
        return (Math.toDegrees(atan2(sinSum, cosSum)) + 360.0) % 360.0
    }

    private fun compassLabelAf(bearingDeg: Double?): String {
        if (bearingDeg == null) return "—"
        val dirs = listOf("N", "NO", "O", "SO", "S", "SW", "W", "NW")
        val norm = ((bearingDeg % 360.0) + 360.0) % 360.0
        val idx = (((norm + 22.5) / 45.0).toInt()) % 8
        return "${dirs[idx]} ${norm.roundToInt()}°"
    }

    override fun onDestroy() {
        simulatorJob?.cancel()
        queryJob?.cancel()
        try {
            fusedClient.removeLocationUpdates(locationCallback)
        } catch (_: Exception) {
        }
        audioPlayer.release()
        super.onDestroy()
    }
}
