package com.renault19.smartcockpit

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.media.session.MediaSessionManager
import android.os.Bundle
import android.os.Looper
import android.provider.Settings
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.coroutines.resume

private val Amber = Color(0xFFF5A623)
private val AmberDark = Color(0xFF8C4D0A)
private val Background = Color(0xFF090A0C)
private val Panel = Color(0xFF15171B)
private val Muted = Color(0xFF9A9DA3)
private const val YOUTUBE_MUSIC_PACKAGE = "com.google.android.apps.youtube.music"

private data class MusicState(
    val controller: MediaController? = null,
    val playing: Boolean = false,
    val hasPermission: Boolean = false
)

private data class PlaceResult(
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double
)

private data class RouteResult(
    val points: List<GeoPoint>,
    val distanceMeters: Double,
    val durationSeconds: Double,
    val firstInstruction: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        Configuration.getInstance().userAgentValue = "Renault19SmartCockpit/0.3 (Android)"
        hideSystemBars()
        setContent { CockpitTheme { CockpitScreen(this) } }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    @Suppress("DEPRECATION")
    private fun hideSystemBars() {
        window.decorView.systemUiVisibility = (
            android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or android.view.View.SYSTEM_UI_FLAG_FULLSCREEN
                or android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            )
    }
}

@Composable
private fun CockpitTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Amber,
            onPrimary = Color.Black,
            background = Background,
            surface = Panel,
            onSurface = Color.White
        ),
        content = content
    )
}

@Composable
private fun CockpitScreen(context: Context) {
    val scope = rememberCoroutineScope()
    var music by remember { mutableStateOf(MusicState()) }
    var status by remember { mutableStateOf("Hazır") }
    var weather by remember { mutableStateOf("--°") }
    var weatherIcon by remember { mutableStateOf("☁") }
    var location by remember { mutableStateOf<Location?>(null) }
    var locationPermissionGranted by remember { mutableStateOf(hasLocationPermission(context)) }
    var searchText by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<PlaceResult>>(emptyList()) }
    var selectedPlace by remember { mutableStateOf<PlaceResult?>(null) }
    var route by remember { mutableStateOf<RouteResult?>(null) }
    var mapView by remember { mutableStateOf<MapView?>(null) }
    var routeBusy by remember { mutableStateOf(false) }

    val locationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        locationPermissionGranted = result.values.any { it }
        if (locationPermissionGranted) {
            scope.launch { refreshLocationAndWeather(context, { location = it }, { t, i -> weather = t; weatherIcon = i }, { status = it }) }
        } else status = "Harita için konum izni gerekli"
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
        val normalized = normalizeTurkish(spoken)
        if (normalized.startsWith("oppo rota")) {
            val destination = spoken.replace(Regex("(?i)^oppo\\s+rota\\s*"), "").trim()
            if (destination.isNotBlank()) {
                searchText = destination
                scope.launch { runPlaceSearch(destination, { searchResults = it }, { searching = it }, { status = it }) }
            } else {
                status = "Hedefi söyle: OPPO ROTA, ardından firma veya adres"
            }
        } else {
            status = "Sesli hedef için OPPO ROTA ve hedef adını söyle"
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            music = readMusicState(context)
            delay(1200)
        }
    }

    LaunchedEffect(locationPermissionGranted) {
        if (locationPermissionGranted) {
            refreshLocationAndWeather(context, { location = it }, { t, i -> weather = t; weatherIcon = i }, { status = it })
        }
    }

    LaunchedEffect(mapView, location, searchResults, route, selectedPlace) {
        val map = mapView ?: return@LaunchedEffect
        drawMap(map, location, searchResults, route, selectedPlace)
    }

    fun searchNow(query: String = searchText) {
        if (query.isBlank()) {
            status = "Firma adı veya adres yaz"
            return
        }
        scope.launch {
            selectedPlace = null
            route = null
            runPlaceSearch(query, { searchResults = it }, { searching = it }, { status = it })
        }
    }

    fun startRoute(place: PlaceResult) {
        scope.launch {
            selectedPlace = place
            route = null
            routeBusy = true
            status = "Araç rotası hesaplanıyor..."
            val origin = getFreshLocation(context)
            if (origin == null) {
                routeBusy = false
                status = "Konum alınamadı. GPS ve konum iznini kontrol et."
                return@launch
            }
            location = origin
            val result = getDrivingRoute(origin.latitude, origin.longitude, place.latitude, place.longitude)
            routeBusy = false
            if (result != null) {
                route = result
                status = "Rota hazır · ${formatDistance(result.distanceMeters)} · ${formatDuration(result.durationSeconds)}"
            } else {
                status = "Rota bulunamadı. İnternet bağlantısını kontrol et."
            }
        }
    }

    Surface(Modifier.fillMaxSize(), color = Background) {
        Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("◆  RENAULT 19", color = Amber, fontSize = 19.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                    Text("SMART COCKPIT  ·  OPENSTREETMAP NAVİGASYON", color = Muted, fontSize = 9.sp, letterSpacing = 1.1.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(weatherIcon, fontSize = 20.sp)
                    Text(weather, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("●", color = Color(0xFF42C978), fontSize = 9.sp)
                }
            }

            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                // Minimal music control panel: no WebView, search field, artwork or phone UI.
                Column(
                    Modifier.weight(0.34f).fillMaxHeight().clip(RoundedCornerShape(16.dp))
                        .background(Panel).border(1.dp, AmberDark, RoundedCornerShape(16.dp)).padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("MÜZİK", color = Amber, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 1.5.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        when {
                            !music.hasPermission -> "Kontrol izni bekleniyor"
                            music.controller == null -> "YouTube Music'i başlat"
                            music.playing -> "Çalıyor"
                            else -> "Duraklatıldı"
                        },
                        color = Muted, fontSize = 10.sp
                    )
                    Spacer(Modifier.height(18.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        MusicButton(Icons.Default.SkipPrevious, "Önceki") { music.controller?.transportControls?.skipToPrevious() }
                        MusicButton(if (music.playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Oynat / duraklat", large = true) {
                            val controls = music.controller?.transportControls
                            if (music.playing) controls?.pause() else controls?.play()
                        }
                        MusicButton(Icons.Default.SkipNext, "Sonraki") { music.controller?.transportControls?.skipToNext() }
                    }
                    if (!music.hasPermission) {
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                            colors = ButtonDefaults.buttonColors(containerColor = AmberDark, contentColor = Color.White)
                        ) { Text("MÜZİK İZNİ", fontSize = 10.sp) }
                    }
                }

                Column(
                    Modifier.weight(0.66f).fillMaxHeight().clip(RoundedCornerShape(16.dp))
                        .background(Panel).border(1.dp, AmberDark, RoundedCornerShape(16.dp)).padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.Navigation, contentDescription = null, tint = Amber, modifier = Modifier.size(19.dp))
                        Text("NAVİGASYON", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Spacer(Modifier.weight(1f))
                        if (routeBusy || searching) CircularProgressIndicator(Modifier.size(16.dp), color = Amber, strokeWidth = 2.dp)
                        IconButton(onClick = {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
                                putExtra(RecognizerIntent.EXTRA_PROMPT, "OPPO ROTA ve ardından firma veya adres söyle")
                                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                            }
                            try { voiceLauncher.launch(intent) } catch (_: Exception) { status = "Ses tanıma hizmeti bulunamadı" }
                        }) { Icon(Icons.Default.Mic, contentDescription = "Sesli hedef", tint = Amber) }
                        IconButton(onClick = {
                            if (hasLocationPermission(context)) {
                                scope.launch {
                                    val fresh = getFreshLocation(context)
                                    if (fresh != null) { location = fresh; mapView?.controller?.animateTo(GeoPoint(fresh.latitude, fresh.longitude)); status = "Konum güncellendi" }
                                    else status = "Konum alınamadı"
                                }
                            } else locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                        }) { Icon(Icons.Default.LocationOn, contentDescription = "Konumum", tint = Amber) }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        OutlinedTextField(
                            value = searchText,
                            onValueChange = { searchText = it },
                            modifier = Modifier.weight(1f).height(54.dp),
                            singleLine = true,
                            placeholder = { Text("Firma adı veya adres ara", fontSize = 11.sp) },
                            textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 12.sp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { searchNow() }),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Amber, unfocusedBorderColor = Color(0xFF454950),
                                focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                                cursorColor = Amber
                            )
                        )
                        Button(onClick = { searchNow() }, colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = Color.Black), contentPadding = PaddingValues(horizontal = 12.dp)) {
                            Icon(Icons.Default.Search, contentDescription = "Ara", modifier = Modifier.size(17.dp))
                        }
                    }

                    Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xFF202832))) {
                        AndroidView(
                            factory = { ctx ->
                                MapView(ctx).apply {
                                    setTileSource(TileSourceFactory.MAPNIK)
                                    setMultiTouchControls(true)
                                    controller.setZoom(13.5)
                                    controller.setCenter(GeoPoint(37.8746, 32.4932)) // Konya fallback until GPS fix.
                                    mapView = this
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                            update = { mapView = it }
                        )
                        Text("© OpenStreetMap contributors", color = Color(0xFF202020), fontSize = 8.sp,
                            modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).background(Color.White.copy(alpha = 0.78f), RoundedCornerShape(3.dp)).padding(horizontal = 4.dp, vertical = 2.dp))
                    }

                    if (searchResults.isNotEmpty()) {
                        LazyColumn(Modifier.heightIn(max = 92.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            items(searchResults) { place ->
                                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(7.dp)).background(Color(0xFF202329)).clickable { startRoute(place) }.padding(horizontal = 8.dp, vertical = 5.dp)) {
                                    Text(place.name, color = Amber, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                    Text(place.address, color = Muted, fontSize = 9.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                    route?.let { r ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${formatDistance(r.distanceMeters)}  ·  ${formatDuration(r.durationSeconds)}", color = Amber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text(r.firstInstruction, color = Color.White, fontSize = 10.sp, maxLines = 1)
                            }
                            TextButton(onClick = { route = null; selectedPlace = null; searchResults = emptyList(); status = "Rota temizlendi" }) { Text("TEMİZLE", color = Muted, fontSize = 9.sp) }
                        }
                    }
                }
            }
            Text(status, color = Muted, fontSize = 10.sp, maxLines = 1)
        }
    }
}

@Composable
private fun MusicButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, large: Boolean = false, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = CircleShape, color = if (large) Amber else Color(0xFF292D33), modifier = Modifier.size(if (large) 54.dp else 42.dp)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label, tint = if (large) Color.Black else Amber, modifier = Modifier.size(if (large) 29.dp else 22.dp))
        }
    }
}

private fun readMusicState(context: Context): MusicState {
    val enabled = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
    val componentName = ComponentName(context, MusicNotificationListener::class.java).flattenToString()
    val hasPermission = enabled.split(":").any { it.equals(componentName, ignoreCase = true) }
    if (!hasPermission) return MusicState(hasPermission = false)
    return try {
        val manager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        val controllers = manager.getActiveSessions(ComponentName(context, MusicNotificationListener::class.java))
        val controller = controllers.firstOrNull { it.packageName == YOUTUBE_MUSIC_PACKAGE }
        val state = controller?.playbackState?.state
        MusicState(controller, state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING, true)
    } catch (_: Exception) {
        MusicState(hasPermission = true)
    }
}

private fun hasLocationPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

private suspend fun refreshLocationAndWeather(
    context: Context,
    onLocation: (Location?) -> Unit,
    onWeather: (String, String) -> Unit,
    onStatus: (String) -> Unit
) {
    val current = getFreshLocation(context)
    onLocation(current)
    if (current == null) {
        onStatus("GPS konumu bekleniyor")
        return
    }
    val result = getWeather(current.latitude, current.longitude)
    onWeather(result.first, result.second)
}

@Suppress("DEPRECATION")
private suspend fun getFreshLocation(context: Context): Location? {
    if (!hasLocationPermission(context)) return null
    val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    val providers = try { manager.getProviders(true).filter { it == LocationManager.GPS_PROVIDER || it == LocationManager.NETWORK_PROVIDER } } catch (_: Exception) { emptyList() }
    val lastKnown = try {
        providers.mapNotNull { provider -> try { manager.getLastKnownLocation(provider) } catch (_: Exception) { null } }.maxByOrNull { it.time }
    } catch (_: Exception) { null }
    if (providers.isEmpty()) return lastKnown
    return withTimeoutOrNull(10_000L) {
        suspendCancellableCoroutine<Location?> { continuation ->
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    if (continuation.isActive) continuation.resume(location)
                    try { manager.removeUpdates(this) } catch (_: Exception) { }
                }
                @Deprecated("Deprecated in Android") override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {}
            }
            continuation.invokeOnCancellation { try { manager.removeUpdates(listener) } catch (_: Exception) { } }
            var requested = false
            providers.forEach { provider ->
                try { manager.requestSingleUpdate(provider, listener, Looper.getMainLooper()); requested = true } catch (_: Exception) { }
            }
            if (!requested && continuation.isActive) continuation.resume(lastKnown)
        }
    } ?: lastKnown
}

private suspend fun getWeather(latitude: Double, longitude: Double): Pair<String, String> = withContext(Dispatchers.IO) {
    try {
        val url = URL("https://api.open-meteo.com/v1/forecast?latitude=$latitude&longitude=$longitude&current=temperature_2m,weather_code&timezone=auto")
        val json = httpGet(url.toString())
        val current = JSONObject(json).getJSONObject("current")
        val temp = current.getDouble("temperature_2m").toInt()
        val code = current.getInt("weather_code")
        val icon = when (code) {
            0 -> "☀"; 1, 2, 3 -> "⛅"; 45, 48 -> "☁"; 51, 53, 55, 56, 57 -> "🌦"
            61, 63, 65, 66, 67, 80, 81, 82 -> "🌧"; 71, 73, 75, 77, 85, 86 -> "❄"; else -> "⛈"
        }
        "$temp°C" to icon
    } catch (_: Exception) { "--°" to "☁" }
}

private suspend fun runPlaceSearch(
    query: String,
    onResults: (List<PlaceResult>) -> Unit,
    onBusy: (Boolean) -> Unit,
    onStatus: (String) -> Unit
) {
    onBusy(true)
    onStatus("Firma veya adres aranıyor...")
    try {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://nominatim.openstreetmap.org/search?format=jsonv2&addressdetails=1&limit=6&countrycodes=tr&q=$encoded"
        val json = withContext(Dispatchers.IO) { httpGet(url) }
        val array = JSONArray(json)
        val results = (0 until array.length()).mapNotNull { index ->
            val item = array.getJSONObject(index)
            val lat = item.optString("lat").toDoubleOrNull() ?: return@mapNotNull null
            val lon = item.optString("lon").toDoubleOrNull() ?: return@mapNotNull null
            val display = item.optString("display_name")
            val name = item.optJSONObject("name")?.optString("name")
                ?.takeIf { it.isNotBlank() }
                ?: display.substringBefore(",").ifBlank { "Bulunan yer" }
            PlaceResult(name, display, lat, lon)
        }
        onResults(results)
        onStatus(if (results.isEmpty()) "Sonuç bulunamadı; farklı isim veya adres dene" else "${results.size} sonuç bulundu · hedefi seç")
    } catch (_: Exception) {
        onResults(emptyList())
        onStatus("Arama yapılamadı. İnternet bağlantısını kontrol et.")
    } finally { onBusy(false) }
}

private suspend fun getDrivingRoute(startLat: Double, startLon: Double, endLat: Double, endLon: Double): RouteResult? = withContext(Dispatchers.IO) {
    try {
        val url = "https://router.project-osrm.org/route/v1/driving/$startLon,$startLat;$endLon,$endLat?overview=full&geometries=polyline&steps=true"
        val root = JSONObject(httpGet(url))
        if (root.optString("code") != "Ok") return@withContext null
        val route = root.getJSONArray("routes").getJSONObject(0)
        val points = decodePolyline(route.getString("geometry"))
        val firstInstruction = try {
            val steps = route.getJSONArray("legs").getJSONObject(0).getJSONArray("steps")
            val step = steps.getJSONObject(0)
            val maneuver = step.getJSONObject("maneuver")
            val type = maneuver.optString("type")
            val modifier = maneuver.optString("modifier")
            val street = step.optString("name").ifBlank { "yola" }
            "${maneuverText(type, modifier)} $street"
        } catch (_: Exception) { "Rotayı takip et" }
        RouteResult(points, route.getDouble("distance"), route.getDouble("duration"), firstInstruction)
    } catch (_: Exception) { null }
}

private fun httpGet(address: String): String {
    val connection = (URL(address).openConnection() as HttpURLConnection).apply {
        connectTimeout = 12000
        readTimeout = 15000
        requestMethod = "GET"
        setRequestProperty("User-Agent", "Renault19SmartCockpit/0.3 (Android personal navigation app)")
        setRequestProperty("Accept", "application/json")
    }
    return try {
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) error("HTTP $code")
        body
    } finally { connection.disconnect() }
}

private fun drawMap(map: MapView, current: Location?, results: List<PlaceResult>, route: RouteResult?, selected: PlaceResult?) {
    map.overlays.clear()
    if (route != null && route.points.isNotEmpty()) {
        val line = Polyline(map).apply {
            setPoints(route.points)
            setColor(android.graphics.Color.rgb(245, 166, 35))
            setWidth(11f)
            title = "Araç rotası"
        }
        map.overlays.add(line)
    }
    if (current != null) {
        val marker = Marker(map).apply {
            position = GeoPoint(current.latitude, current.longitude)
            title = "Konumum"
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        }
        map.overlays.add(marker)
    }
    results.forEach { place ->
        val marker = Marker(map).apply {
            position = GeoPoint(place.latitude, place.longitude)
            title = place.name
            snippet = place.address
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        }
        map.overlays.add(marker)
    }
    selected?.let { place ->
        val marker = Marker(map).apply {
            position = GeoPoint(place.latitude, place.longitude)
            title = "Hedef: ${place.name}"
            snippet = place.address
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        }
        map.overlays.add(marker)
    }
    if (route?.points?.isNotEmpty() == true) {
        val bounds = org.osmdroid.util.BoundingBox.fromGeoPoints(route.points)
        map.zoomToBoundingBox(bounds, true, 48)
    } else if (selected != null) {
        map.controller.animateTo(GeoPoint(selected.latitude, selected.longitude))
        map.controller.setZoom(16.0)
    } else if (current != null) {
        map.controller.animateTo(GeoPoint(current.latitude, current.longitude))
        map.controller.setZoom(15.0)
    }
    map.invalidate()
}

private fun decodePolyline(encoded: String): List<GeoPoint> {
    val points = ArrayList<GeoPoint>()
    var index = 0
    var lat = 0
    var lon = 0
    while (index < encoded.length) {
        var result = 0
        var shift = 0
        var b: Int
        do {
            b = encoded[index++].code - 63
            result = result or ((b and 0x1f) shl shift)
            shift += 5
        } while (b >= 0x20 && index < encoded.length)
        val dLat = if ((result and 1) != 0) (result shr 1).inv() else result shr 1
        lat += dLat
        result = 0
        shift = 0
        do {
            b = encoded[index++].code - 63
            result = result or ((b and 0x1f) shl shift)
            shift += 5
        } while (b >= 0x20 && index < encoded.length)
        val dLon = if ((result and 1) != 0) (result shr 1).inv() else result shr 1
        lon += dLon
        points.add(GeoPoint(lat / 1E5, lon / 1E5))
    }
    return points
}

private fun maneuverText(type: String, modifier: String): String {
    val direction = when (modifier) {
        "left", "slight left", "sharp left" -> "sola dön"
        "right", "slight right", "sharp right" -> "sağa dön"
        "straight" -> "düz devam et"
        "uturn" -> "U dönüşü yap"
        else -> "devam et"
    }
    return when (type) {
        "depart" -> "Yola çık"
        "arrive" -> "Hedefine ulaştın"
        "roundabout", "rotary" -> "Göbekten çık"
        "merge" -> "Yola katıl ve"
        "fork" -> "Yol ayrımında"
        "turn", "end of road", "continue", "new name" -> direction.replaceFirstChar { it.uppercase(Locale("tr", "TR")) }
        else -> direction.replaceFirstChar { it.uppercase(Locale("tr", "TR")) }
    }
}

private fun formatDistance(meters: Double): String = if (meters >= 1000) "%.1f km".format(Locale.US, meters / 1000.0) else "${meters.toInt()} m"
private fun formatDuration(seconds: Double): String {
    val minutes = (seconds / 60.0).toInt()
    return if (minutes >= 60) "${minutes / 60} sa ${minutes % 60} dk" else "$minutes dk"
}

private fun normalizeTurkish(value: String): String = value.lowercase(Locale("tr", "TR"))
    .replace('ı', 'i').replace('ğ', 'g').replace('ü', 'u').replace('ş', 's').replace('ö', 'o').replace('ç', 'c')
    .replace(Regex("[^a-z0-9 ]"), " ").trim().replace(Regex("\\s+"), " ")
