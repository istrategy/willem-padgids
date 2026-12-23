package za.co.itinnovate.willempadgids.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import za.co.itinnovate.willempadgids.WillemApp
import za.co.itinnovate.willempadgids.data.DrivingUiState
import za.co.itinnovate.willempadgids.data.NarrationItem
import za.co.itinnovate.willempadgids.data.PoiInfo
import za.co.itinnovate.willempadgids.data.SampleRoute
import za.co.itinnovate.willempadgids.data.WillemSettings
import za.co.itinnovate.willempadgids.service.DrivingForegroundService
import za.co.itinnovate.willempadgids.service.DrivingServiceState
import za.co.itinnovate.willempadgids.service.WazeBridge
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WillemPadgidsScreen(
    hasLocationPermission: Boolean,
    onRequestPermissions: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as WillemApp
    val uiState by DrivingServiceState.uiState.collectAsState()
    val settings by app.settingsStore.settings.collectAsState()
    val history by app.historyStore.history.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) }

    Scaffold(
        containerColor = SlateBg,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Explore,
                            contentDescription = null,
                            tint = KarooAmber,
                            modifier = Modifier.size(26.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Willem Padgids",
                                fontWeight = FontWeight.Bold,
                                fontSize = 19.sp,
                                color = TextPrimary,
                            )
                            Text(
                                text = "Afrikaanse Historiese Pad-Metgesel",
                                fontSize = 11.sp,
                                color = TextSecondary,
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SlateBg),
            )
        },
        bottomBar = {
            NavigationBar(containerColor = SlateCard) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.DirectionsCar, contentDescription = "Ry") },
                    label = { Text("Ry") },
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.History, contentDescription = "Geskiedenis") },
                    label = { Text("Log (${history.size})") },
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Route, contentDescription = "Simuleer") },
                    label = { Text("Simuleer") },
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = "Instellings") },
                    label = { Text("Instellings") },
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(SlateBg),
        ) {
            when (selectedTab) {
                0 -> DrivingDashboardTab(
                    uiState = uiState,
                    hasLocationPermission = hasLocationPermission,
                    onRequestPermissions = onRequestPermissions,
                    onOpenWaze = { openWazeApp(context) },
                )
                1 -> TripHistoryTab(
                    history = history,
                    onReplay = { item -> DrivingForegroundService.playHistoryItem(context, item) },
                    onClear = { app.historyStore.clearAll() },
                )
                2 -> RouteSimulatorTab(
                    uiState = uiState,
                    routes = app.apiClient.builtInSampleRoutes(),
                    onStartRoute = { route ->
                        DrivingForegroundService.startSimulation(context, route.id)
                        selectedTab = 0
                    },
                    onStopRoute = { DrivingForegroundService.stopSimulation(context) },
                )
                3 -> SettingsTab(
                    settings = settings,
                    onUpdate = { app.settingsStore.update(it) },
                    onTestConnection = { url -> app.apiClient.checkHealth(url) },
                )
            }
        }
    }
}

@Composable
private fun DrivingDashboardTab(
    uiState: DrivingUiState,
    hasLocationPermission: Boolean,
    onRequestPermissions: () -> Unit,
    onOpenWaze: () -> Unit,
) {
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Permission banner if missing
        if (!hasLocationPermission) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF422006)),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "Ligging-toestemming benodig",
                            fontWeight = FontWeight.Bold,
                            color = KarooGold,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Willem het GPS-toegang nodig om jou rysrigting saam met Waze op te spoor.",
                            color = TextPrimary,
                            fontSize = 13.sp,
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = onRequestPermissions) {
                            Text("Gee Toestemming")
                        }
                    }
                }
            }
        }

        // Primary Start / Stop + Open Waze Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SlateCard),
                shape = RoundedCornerShape(20.dp),
            ) {
                Column(Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(if (uiState.isTracking) EmeraldActive else TextSecondary),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = when {
                                        uiState.isSimulating -> "SIMULASIE AKTIEF"
                                        uiState.isTracking -> "WILLEM RY SAAM"
                                        else -> "GEREED"
                                    },
                                    color = if (uiState.isTracking) EmeraldActive else TextSecondary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = uiState.statusMessage,
                                color = TextPrimary,
                                fontSize = 14.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (uiState.isLoadingPoi) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                color = KarooAmber,
                                strokeWidth = 2.5.dp,
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = {
                                if (!hasLocationPermission) {
                                    onRequestPermissions()
                                } else if (uiState.isTracking) {
                                    DrivingForegroundService.stopTracking(context)
                                } else {
                                    DrivingForegroundService.startTracking(context)
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (uiState.isTracking) CoralStop else KarooAmber,
                                contentColor = if (uiState.isTracking) Color.White else Color(0xFF111827),
                            ),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(
                                imageVector = if (uiState.isTracking) Icons.Default.Stop else Icons.Default.PlayArrow,
                                contentDescription = null,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (uiState.isTracking) "Stop Willem" else "Begin Rit",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                            )
                        }

                        OutlinedButton(
                            onClick = onOpenWaze,
                            modifier = Modifier.height(54.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(Icons.Default.Navigation, contentDescription = null, tint = KarooGold)
                            Spacer(Modifier.width(6.dp))
                            Text("Waze", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    OutlinedButton(
                        onClick = {
                            if (!hasLocationPermission) {
                                onRequestPermissions()
                            } else {
                                DrivingForegroundService.triggerNearby(context)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Default.MyLocation, contentDescription = null, tint = KarooAmber)
                        Spacer(Modifier.width(8.dp))
                        Text("Wat is naby my? (Lees nou voor)", color = TextPrimary)
                    }
                }
            }
        }

        // Live Telemetry Strip (Compass, Speed, Waze Companion)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TelemetryTile(
                    modifier = Modifier.weight(1f),
                    label = "RIGTING",
                    value = uiState.headingLabel,
                    accent = KarooGold,
                )
                TelemetryTile(
                    modifier = Modifier.weight(1f),
                    label = "SPOED",
                    value = "${uiState.speedKmh.roundToInt()} km/h",
                    accent = TextPrimary,
                )
                TelemetryTile(
                    modifier = Modifier.weight(1f),
                    label = "WAZE",
                    value = if (uiState.wazeStatus.active) "Aktief" else "Gereed",
                    accent = if (uiState.wazeStatus.active) EmeraldActive else TextSecondary,
                )
            }
        }

        // Waze live hint banner if present
        if (uiState.wazeStatus.active && uiState.wazeStatus.latestHint.isNotBlank()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF064E3B)),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.Navigation, contentDescription = null, tint = EmeraldActive)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Waze: ${uiState.wazeStatus.latestHint}",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // Error banner if any
        if (!uiState.lastError.isNullOrBlank()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF450A0A)),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(
                        text = uiState.lastError,
                        color = Color(0xFFFCA5A5),
                        fontSize = 13.sp,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
        }

        // Currently Playing / Last Narrated Card
        val current = uiState.currentNarration
        if (current != null) {
            item {
                NowPlayingCard(
                    narration = current,
                    isPlaying = uiState.isPlayingAudio,
                    isPaused = uiState.isPausedAudio,
                    usingOfflineTts = uiState.usingOfflineTts,
                    onTogglePause = { DrivingForegroundService.togglePause(context) },
                    onRepeat = { DrivingForegroundService.repeatLast(context) },
                    onSkip = { DrivingForegroundService.skipAudio(context) },
                )
            }
        }

        // Upcoming detected sites ahead
        if (uiState.upcomingPois.isNotEmpty()) {
            item {
                Text(
                    text = "PLEKKE OP JOU ROETE / NABY",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            items(uiState.upcomingPois) { poi ->
                UpcomingPoiRow(
                    poi = poi,
                    onClick = { DrivingForegroundService.narrateSpecificPoi(context, poi) },
                )
            }
        }
    }
}

@Composable
private fun TelemetryTile(
    modifier: Modifier,
    label: String,
    value: String,
    accent: Color,
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = SlateCard),
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(label, color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(value, color = accent, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
private fun NowPlayingCard(
    narration: NarrationItem,
    isPlaying: Boolean,
    isPaused: Boolean,
    usingOfflineTts: Boolean,
    onTogglePause: () -> Unit,
    onRepeat: () -> Unit,
    onSkip: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SlateCardAlt),
        shape = RoundedCornerShape(18.dp),
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Default.VolumeUp,
                        contentDescription = null,
                        tint = if (isPlaying) EmeraldActive else KarooAmber,
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = narration.poi.name,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                        )
                        Text(
                            text = "${categoryLabelAf(narration.poi.category)} • ${narration.poi.distanceKm} km ${narration.poi.relativeDirection}",
                            color = KarooGold,
                            fontSize = 12.sp,
                        )
                    }
                }
                Text(
                    text = if (usingOfflineTts) "Offline TTS" else "Willem Neural",
                    color = TextSecondary,
                    fontSize = 11.sp,
                )
            }

            Spacer(Modifier.height(12.dp))

            Text(
                text = narration.scriptAf,
                color = TextPrimary,
                fontSize = 15.sp,
                lineHeight = 22.sp,
            )

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(onClick = onRepeat, shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Default.Replay, contentDescription = "Herhaal", tint = KarooGold)
                    Spacer(Modifier.width(4.dp))
                    Text("Herhaal", color = TextPrimary)
                }

                Button(
                    onClick = onTogglePause,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = KarooAmber,
                        contentColor = Color(0xFF111827),
                    ),
                ) {
                    Icon(
                        imageVector = if (isPlaying && !isPaused) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = null,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (isPlaying && !isPaused) "Pouseer" else "Speel", fontWeight = FontWeight.Bold)
                }

                IconButton(onClick = onSkip) {
                    Icon(Icons.Default.SkipNext, contentDescription = "Slaan oor", tint = TextSecondary)
                }
            }
        }
    }
}

@Composable
private fun UpcomingPoiRow(poi: PoiInfo, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = SlateCard),
        shape = RoundedCornerShape(14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(poi.name, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text(
                    "${categoryLabelAf(poi.category)} • ${poi.distanceKm} km ${poi.relativeDirection}",
                    color = TextSecondary,
                    fontSize = 12.sp,
                )
            }
            Icon(Icons.Default.VolumeUp, contentDescription = "Lees voor", tint = KarooAmber)
        }
    }
}

@Composable
private fun TripHistoryTab(
    history: List<NarrationItem>,
    onReplay: (NarrationItem) -> Unit,
    onClear: () -> Unit,
) {
    val timeFormat = remember { SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()) }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Geskiedenis-Log",
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
            )
            if (history.isNotEmpty()) {
                OutlinedButton(onClick = onClear) {
                    Text("Maak skoon", color = CoralStop)
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        if (history.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Nog geen vertellings op hierdie rit nie.\nBegin ry of toets 'n roete in die Simuleer-oortjie!",
                    color = TextSecondary,
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(history) { item ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onReplay(item) },
                        colors = CardDefaults.cardColors(containerColor = SlateCard),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    item.poi.name,
                                    color = KarooGold,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                )
                                Text(
                                    timeFormat.format(Date(item.timestampMs)),
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                item.scriptAf,
                                color = TextPrimary,
                                fontSize = 13.sp,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Tik om weer deur Willem te laat voorlees",
                                color = EmeraldActive,
                                fontSize = 11.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RouteSimulatorTab(
    uiState: DrivingUiState,
    routes: List<SampleRoute>,
    onStartRoute: (SampleRoute) -> Unit,
    onStopRoute: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                "Roete-Simulator (Toets van die huis af)",
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Simuleer 'n werklike Suid-Afrikaanse rit met rigting, spoed en Waze-leidrade sodat jy Willem dadelik kan hoor.",
                color = TextSecondary,
                fontSize = 13.sp,
            )
        }

        if (uiState.isSimulating) {
            item {
                Button(
                    onClick = onStopRoute,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = CoralStop),
                ) {
                    Icon(Icons.Default.Stop, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Stop Huidige Simulasie (${uiState.simulatorRouteName})")
                }
            }
        }

        items(routes) { route ->
            Card(
                colors = CardDefaults.cardColors(containerColor = SlateCard),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(route.name, color = KarooGold, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(route.description, color = TextPrimary, fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { onStartRoute(route) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = KarooAmber,
                            contentColor = Color(0xFF111827),
                        ),
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Simuleer Hierdie Rit", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsTab(
    settings: WillemSettings,
    onUpdate: ((WillemSettings) -> WillemSettings) -> Unit,
    onTestConnection: suspend (String) -> Result<String>,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var serverInput by remember(settings.serverUrl) { mutableStateOf(settings.serverUrl) }
    var testResult by remember { mutableStateOf<String?>(null) }
    val wazeAccessEnabled = remember { mutableStateOf(WazeBridge.isNotificationAccessEnabled(context)) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Instellings", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 19.sp)

        // Length selector
        Card(colors = CardDefaults.cardColors(containerColor = SlateCard), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text("Vertelling-Lengte", color = KarooGold, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("short" to "Kort", "standard" to "Standaard", "detailed" to "Uitgebreid").forEach { (key, label) ->
                        FilterChip(
                            selected = settings.length == key,
                            onClick = { onUpdate { it.copy(length = key) } },
                            label = { Text(label) },
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text("Stemspoed: ${String.format(Locale.US, "%.2fx", settings.voiceRate)}", color = TextPrimary)
                Slider(
                    value = settings.voiceRate,
                    onValueChange = { v -> onUpdate { it.copy(voiceRate = v) } },
                    valueRange = 0.85f..1.25f,
                )

                Spacer(Modifier.height(8.dp))
                Text("Vooruitkyk-Radius: ${settings.radiusKm.roundToInt()} km", color = TextPrimary)
                Slider(
                    value = settings.radiusKm,
                    onValueChange = { v -> onUpdate { it.copy(radiusKm = v) } },
                    valueRange = 4f..18f,
                )
            }
        }

        // Categories
        Card(colors = CardDefaults.cardColors(containerColor = SlateCard), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text("Kategorieë", color = KarooGold, fontWeight = FontWeight.SemiBold)
                SettingToggleRow("Dorpe & Stede", settings.includeTowns) { checked ->
                    onUpdate { it.copy(includeTowns = checked) }
                }
                SettingToggleRow("Historiese Terreine & Monumente", settings.includeHistoric) { checked ->
                    onUpdate { it.copy(includeHistoric = checked) }
                }
                SettingToggleRow("Bergpasse & Klowe", settings.includePasses) { checked ->
                    onUpdate { it.copy(includePasses = checked) }
                }
            }
        }

        // Waze Companion Integration
        Card(colors = CardDefaults.cardColors(containerColor = SlateCard), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text("Waze-Metgesel Integrasie", color = KarooGold, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Gee Kennisgewing-toegang sodat Willem Waze se lewendige pad-aanwysings kan raaksien en outomaties saam met Waze kan begin.",
                    color = TextSecondary,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    },
                ) {
                    Text(
                        if (wazeAccessEnabled.value) "Waze Kennisgewing-toegang: Aktief ✓"
                        else "Aktiveer Waze Kennisgewing-toegang",
                    )
                }
                SettingToggleRow("Begin outomaties saam met Waze", settings.autoStartWithWaze) { checked ->
                    onUpdate { it.copy(autoStartWithWaze = checked) }
                }
            }
        }

        // Server Configuration
        Card(colors = CardDefaults.cardColors(containerColor = SlateCard), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text("Bediener-Adres (Willem API)", color = KarooGold, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = serverInput,
                    onValueChange = { serverInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("URL") },
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = {
                        onUpdate { it.copy(serverUrl = serverInput.trim()) }
                        testResult = "Gestoor!"
                    }) {
                        Text("Stoor")
                    }
                    OutlinedButton(onClick = {
                        onUpdate { it.copy(serverUrl = serverInput.trim()) }
                        testResult = "Toets verbinding..."
                        scope.launch {
                            val res = onTestConnection(serverInput.trim())
                            testResult = res.fold(
                                onSuccess = { it },
                                onFailure = { "Fout: ${it.message}" },
                            )
                        }
                    }) {
                        Text("Toets Verbinding")
                    }
                }
                if (!testResult.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(testResult!!, color = EmeraldActive, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun SettingToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = TextPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun categoryLabelAf(category: String): String = when (category) {
    "town" -> "Dorp"
    "mountain_pass" -> "Bergpas"
    else -> "Historiese Terrein"
}

private fun openWazeApp(context: Context) {
    val pm = context.packageManager
    val launchIntent = pm.getLaunchIntentForPackage("com.waze")
    if (launchIntent != null) {
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launchIntent)
        return
    }
    try {
        val deepLink = Intent(Intent.ACTION_VIEW, Uri.parse("waze://")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(deepLink)
    } catch (_: Exception) {
        val store = Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(store)
    }
}
