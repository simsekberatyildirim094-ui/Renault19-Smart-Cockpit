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
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
        Configuration.getInstance().userAgentValue = "Renault19SmartCockpit/0.4 (Android)"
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
    var status by remember { mutableStateOf("Bluetooth bağlantısı bekleniyor") }
    var weather by remember { mutableStateOf("--°C") }
    var weatherIcon by remember { mutableStateOf("☁") }
    var location by remember { mutableStateOf<Location?>(null) }
    var locationPermissionGranted by remember { mutableStateOf(hasLocationPermission(context)) }
    var now by remember { mutableStateOf(java.time.LocalDateTime.now()) }
    var welcome by remember { mutableStateOf("Telefon bağlantısı bekleniyor...") }
    var greeted by remember { mutableStateOf(false) }
    var waveformPhase by remember { mutableFloatStateOf(0f) }
    var bluetoothConnected by remember { mutableStateOf(false) }
    val latestWeather by rememberUpdatedState(weather)
    val latestNow by rememberUpdatedState(now)

    val locationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        locationPermissionGranted = result.values.any { it }
        if (locationPermissionGranted) {
            scope.launch {
                refreshLocationAndWeather(context, { location = it }, { t, i -> weather = t; weatherIcon = i }, { status = it })
            }
        } else status = "GPS ve hava durumu için konum izni gerekli"
    }

    val tts = remember { android.speech.tts.TextToSpeech(context) {} }
    LaunchedEffect(Unit) {
        while (true) {
            now = java.time.LocalDateTime.now()
            music = readMusicState(context)
            delay(1000)
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            waveformPhase += 0.12f
            delay(65)
        }
    }
    LaunchedEffect(locationPermissionGranted) {
        if (locationPermissionGranted) {
            while (true) {
                refreshLocationAndWeather(context, { location = it }, { t, i -> weather = t; weatherIcon = i }, { status = it })
                delay(15000)
            }
        }
    }

    val bluetoothPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) status = "Bluetooth bağlantısını algılamak için Bluetooth izni gerekli"
    }
    LaunchedEffect(Unit) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) bluetoothPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
    }
    LaunchedEffect(Unit) {
        var stableMillis = 0L
        while (true) {
            val connected = try {
                val audio = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
                audio.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS).any {
                    it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                        it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                }
            } catch (_: Exception) { false }
            bluetoothConnected = connected
            if (connected) {
                stableMillis += 1500L
                if (stableMillis >= 10_000L && !greeted) {
                    greeted = true
                    val hour = latestNow.hour
                    val hello = when (hour) { in 5..11 -> "Günaydın"; in 12..17 -> "İyi günler"; else -> "İyi akşamlar" }
                    val speech = "$hello Miraç. Bugün hava ${latestWeather}. Güzel yolculuklar!"
                    welcome = "$hello Miraç,\nHava $latestWeather, güzel yolculuklar."
                    tts.language = Locale("tr", "TR")
                    tts.speak(speech, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "trip_welcome")
                }
            } else {
                stableMillis = 0L
                greeted = false
                welcome = "Telefon bağlantısı bekleniyor..."
            }
            delay(1500)
        }
    }

    val dateText = now.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy   EEEE", Locale("tr", "TR")))
    val timeText = now.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm", Locale("tr", "TR")))
    val speed = location?.let { if (it.hasSpeed()) (it.speed * 3.6f).toInt() else 0 } ?: 0
    val playingTitle = music.controller?.metadata?.description?.title?.toString()?.takeIf { it.isNotBlank() } ?: "Şimdi Çalıyor"
    val playingArtist = music.controller?.metadata?.description?.subtitle?.toString().orEmpty()
    val albumBitmap = remember(music.controller?.metadata) {
        try {
            music.controller?.metadata?.getBitmap(android.media.MediaMetadata.METADATA_KEY_ART)
                ?: music.controller?.metadata?.getBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART)
        } catch (_: Exception) { null }
    }

    Surface(Modifier.fillMaxSize(), color = Color(0xFF020304)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val compact = maxHeight < 430.dp
            Column(
                Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 7.dp)
            ) {
                // Reference image header: clock left, date right, open center space for the gauge.
                Row(
                    Modifier.fillMaxWidth().weight(0.105f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("◷", color = Amber, fontSize = if (compact) 22.sp else 27.sp)
                    Spacer(Modifier.width(12.dp))
                    Text(timeText, color = Color.White, fontSize = if (compact) 19.sp else 27.sp, letterSpacing = 1.sp)
                    Spacer(Modifier.weight(1f))
                    Text("▦", color = Amber, fontSize = if (compact) 21.sp else 26.sp)
                    Spacer(Modifier.width(12.dp))
                    Text(dateText, color = Color.White, fontSize = if (compact) 14.sp else 21.sp)
                    Spacer(Modifier.width(28.dp))
                }

                // Main instrument stage. Compass / speedometer / weather share one visual plane.
                Box(Modifier.fillMaxWidth().weight(0.565f)) {
                    RoadPerspective(Modifier.fillMaxSize())
                    Row(
                        Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            Modifier.weight(0.265f).fillMaxHeight(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            CompassView(Modifier.size(if (compact) 112.dp else 174.dp))
                        }
                        Box(Modifier.weight(0.47f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                            SpeedometerView(speed = speed, phase = waveformPhase, compact = compact)
                        }
                        Column(
                            Modifier.weight(0.265f).fillMaxHeight(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(weatherIcon, fontSize = if (compact) 43.sp else 66.sp)
                            Text(weather, color = Color.White, fontSize = if (compact) 27.sp else 40.sp, fontWeight = FontWeight.Medium)
                            Text("Parçalı Bulutlu", color = Color.LightGray, fontSize = if (compact) 12.sp else 18.sp)
                            if (!locationPermissionGranted) {
                                TextButton(onClick = {
                                    locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                                }) { Text("KONUM İZNİ", color = Amber, fontSize = 10.sp) }
                            }
                        }
                    }
                }

                // Lower cockpit: music left, spoken welcome center, Bluetooth and cabin indicators right.
                Row(
                    Modifier.fillMaxWidth().weight(0.315f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(0.43f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(if (compact) 70.dp else 112.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(1.dp, AmberDark, RoundedCornerShape(10.dp))
                                    .background(Color(0xFF17110B)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (albumBitmap != null) {
                                    Image(albumBitmap.asImageBitmap(), contentDescription = "Albüm kapağı", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                } else {
                                    Text("♫", color = Amber, fontSize = if (compact) 32.sp else 52.sp)
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                                Text("♫  Şimdi Çalıyor", color = Amber, fontSize = if (compact) 13.sp else 19.sp, fontWeight = FontWeight.Bold)
                                Text(playingTitle, color = Color.White, fontSize = if (compact) 15.sp else 23.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text(playingArtist.ifBlank { if (music.playing) "Müzik çalıyor" else "YouTube Music bekleniyor" }, color = Color.LightGray, fontSize = if (compact) 12.sp else 17.sp, maxLines = 1)
                                if (!music.hasPermission) {
                                    TextButton(
                                        onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                                        contentPadding = PaddingValues(0.dp)
                                    ) { Text("MÜZİK İZNİ VER", color = Amber, fontSize = 10.sp) }
                                }
                            }
                        }
                        EqualizerBars(Modifier.fillMaxWidth().height(if (compact) 25.dp else 43.dp), phase = waveformPhase)
                        Row(
                            Modifier.fillMaxWidth().height(if (compact) 43.dp else 57.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MusicButton(Icons.Default.SkipPrevious, "Önceki parça", large = false) { music.controller?.transportControls?.skipToPrevious() }
                            MusicButton(if (music.playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Oynat veya duraklat", large = true) {
                                val controls = music.controller?.transportControls
                                if (music.playing) controls?.pause() else controls?.play()
                            }
                            MusicButton(Icons.Default.SkipNext, "Sonraki parça", large = false) { music.controller?.transportControls?.skipToNext() }
                        }
                    }

                    Column(
                        Modifier.weight(0.31f).fillMaxHeight()
                            .border(1.dp, AmberDark, RoundedCornerShape(18.dp))
                            .background(Color(0xCC080706), RoundedCornerShape(18.dp))
                            .padding(horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text("◇", color = Amber, fontSize = if (compact) 22.sp else 31.sp)
                        Text(
                            if (greeted) welcome else "Bluetooth bağlandığında\nsesli karşılama yapılacak",
                            color = Color.White,
                            fontSize = if (compact) 12.sp else 17.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = if (compact) 15.sp else 22.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Column(
                        Modifier.weight(0.26f).fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceEvenly
                    ) {
                        Row(
                            Modifier.fillMaxWidth().weight(1f)
                                .border(1.dp, AmberDark, RoundedCornerShape(16.dp))
                                .background(Color(0xCC080706), RoundedCornerShape(16.dp))
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("ᛒ", color = Amber, fontSize = if (compact) 30.sp else 44.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(9.dp))
                            Column(Modifier.weight(1f)) {
                                Text(if (bluetoothConnected) "Bağlı" else "Bekleniyor", color = if (bluetoothConnected) Color(0xFF45D483) else Color.LightGray, fontSize = if (compact) 14.sp else 20.sp, fontWeight = FontWeight.Bold)
                                Text(if (bluetoothConnected) "Telefon ses bağlantısı" else "Telefon bağlantısı", color = Color.White, fontSize = if (compact) 10.sp else 14.sp, maxLines = 1)
                            }
                            Text(if (bluetoothConnected) "▮▮▮" else "▯▯▯", color = if (bluetoothConnected) Color(0xFF45D483) else Muted, fontSize = if (compact) 12.sp else 17.sp)
                        }
                        Row(
                            Modifier.fillMaxWidth().weight(0.72f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            Text("♨  22.0 °C", color = Color.White, fontSize = if (compact) 12.sp else 19.sp)
                            Box(Modifier.width(1.dp).height(30.dp).background(AmberDark))
                            Text("✣  1", color = Color.White, fontSize = if (compact) 12.sp else 19.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RoadPerspective(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val horizon = h * 0.72f
        val center = w * 0.5f
        val road = Path().apply {
            moveTo(center - w * 0.055f, horizon)
            lineTo(center + w * 0.055f, horizon)
            lineTo(center + w * 0.34f, h)
            lineTo(center - w * 0.34f, h)
            close()
        }
        drawPath(road, Color(0xFF08090B))
        val glow = Color(0xFFFFA51F)
        drawLine(glow.copy(alpha = 0.8f), androidx.compose.ui.geometry.Offset(center - w * 0.055f, horizon), androidx.compose.ui.geometry.Offset(center - w * 0.34f, h), 2.dp.toPx())
        drawLine(glow.copy(alpha = 0.8f), androidx.compose.ui.geometry.Offset(center + w * 0.055f, horizon), androidx.compose.ui.geometry.Offset(center + w * 0.34f, h), 2.dp.toPx())
        drawLine(glow, androidx.compose.ui.geometry.Offset(center, horizon + 5.dp.toPx()), androidx.compose.ui.geometry.Offset(center, h), 3.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(18.dp.toPx(), 18.dp.toPx())))
        val topLine = Path().apply {
            moveTo(0f, h * 0.13f); lineTo(w * 0.22f, h * 0.13f); lineTo(w * 0.36f, h * 0.13f)
            moveTo(w * 0.64f, h * 0.13f); lineTo(w * 0.78f, h * 0.13f); lineTo(w, h * 0.13f)
        }
        drawPath(topLine, glow.copy(alpha = 0.72f), style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
        drawLine(Color(0xFF5B3512).copy(alpha = 0.55f), androidx.compose.ui.geometry.Offset(0f, h * 0.9f), androidx.compose.ui.geometry.Offset(w, h * 0.9f), 1.dp.toPx())
    }
}

@Composable
private fun SpeedometerView(speed: Int, phase: Float, compact: Boolean) {
    val speedColor = when {
        speed >= 110 -> Color(0xFFFF4D24)
        speed >= 70 -> Color(0xFFFF821D)
        else -> Color(0xFFFFB52E)
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxWidth(0.98f).fillMaxHeight(0.98f)) {
            val cx = size.width / 2f
            val cy = size.height * 0.79f
            val radius = minOf(size.width * 0.47f, size.height * 0.78f)
            drawArc(Color(0xFF4A2C13), 190f, 160f, false,
                androidx.compose.ui.geometry.Offset(cx - radius, cy - radius),
                androidx.compose.ui.geometry.Size(radius * 2, radius * 2),
                style = Stroke(width = 15.dp.toPx(), cap = StrokeCap.Round))
            drawArc(speedColor, 190f, 160f, false,
                androidx.compose.ui.geometry.Offset(cx - radius, cy - radius),
                androidx.compose.ui.geometry.Size(radius * 2, radius * 2),
                style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round))
            for (i in 0..40) {
                val angle = Math.toRadians((190 + i * 4).toDouble())
                val inner = radius * if (i % 5 == 0) 0.80f else 0.88f
                val outer = radius * 0.96f
                val start = androidx.compose.ui.geometry.Offset(cx + kotlin.math.cos(angle).toFloat() * inner, cy + kotlin.math.sin(angle).toFloat() * inner)
                val finish = androidx.compose.ui.geometry.Offset(cx + kotlin.math.cos(angle).toFloat() * outer, cy + kotlin.math.sin(angle).toFloat() * outer)
                drawLine(if (i < speed.coerceIn(0, 160) / 4) speedColor else Color(0xFF5A5147), start, finish, if (i % 5 == 0) 3.dp.toPx() else 1.dp.toPx())
            }
            val shimmer = 0.35f + 0.25f * kotlin.math.abs(kotlin.math.sin(phase))
            drawArc(speedColor.copy(alpha = shimmer), 190f, 160f, false,
                androidx.compose.ui.geometry.Offset(cx - radius - 4.dp.toPx(), cy - radius - 4.dp.toPx()),
                androidx.compose.ui.geometry.Size((radius + 4.dp.toPx()) * 2, (radius + 4.dp.toPx()) * 2),
                style = Stroke(width = 2.dp.toPx()))
        }
        Column(
            Modifier.align(Alignment.Center).offset(y = if (compact) 12.dp else 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(R.drawable.renault_diamond),
                contentDescription = "Renault amblemi",
                modifier = Modifier.size(if (compact) 27.dp else 49.dp),
                contentScale = ContentScale.Fit
            )
            Text(speed.toString(), color = Color.White, fontSize = if (compact) 66.sp else 100.sp, fontWeight = FontWeight.Black, letterSpacing = (-4).sp)
            Text("km/h", color = Color.LightGray, fontSize = if (compact) 17.sp else 25.sp)
        }
    }
}

@Composable
private fun EqualizerBars(modifier: Modifier = Modifier, phase: Float) {
    Canvas(modifier) {
        val bars = 38
        val gap = size.width * 0.009f
        val barWidth = (size.width - gap * (bars - 1)) / bars
        for (i in 0 until bars) {
            val wave = kotlin.math.abs(kotlin.math.sin(phase + i * 0.53f))
            val secondary = kotlin.math.abs(kotlin.math.sin(phase * 0.62f + i * 0.19f))
            val height = size.height * (0.20f + 0.78f * (0.55f * wave + 0.45f * secondary))
            val x = i * (barWidth + gap)
            drawRoundRect(
                color = Amber.copy(alpha = 0.55f + 0.4f * wave),
                topLeft = androidx.compose.ui.geometry.Offset(x, size.height - height),
                size = androidx.compose.ui.geometry.Size(barWidth, height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx())
            )
        }
    }
}

@Composable
private fun CompassView(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var heading by remember { mutableFloatStateOf(0f) }
    var dialRotation by remember { mutableFloatStateOf(0f) }
    val animatedHeading by animateFloatAsState(targetValue = -dialRotation, animationSpec = tween(durationMillis = 140), label = "compass-heading")

    DisposableEffect(context) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val orientationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ORIENTATION)
        val listener = object : SensorEventListener {
            private val rotationMatrix = FloatArray(9)
            private val displayMatrix = FloatArray(9)
            private val orientation = FloatArray(3)
            override fun onSensorChanged(event: SensorEvent) {
                val azimuth = when (event.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                        @Suppress("DEPRECATION")
                        val displayRotation = (context.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager).defaultDisplay.rotation
                        val axes = when (displayRotation) {
                            android.view.Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
                            android.view.Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
                            android.view.Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
                            else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
                        }
                        SensorManager.remapCoordinateSystem(rotationMatrix, axes.first, axes.second, displayMatrix)
                        SensorManager.getOrientation(displayMatrix, orientation)
                        Math.toDegrees(orientation[0].toDouble()).toFloat()
                    }
                    Sensor.TYPE_ORIENTATION -> event.values[0]
                    else -> return
                }
                val nextHeading = ((azimuth % 360f) + 360f) % 360f
                val shortestTurn = ((nextHeading - heading + 540f) % 360f) - 180f
                dialRotation += shortestTurn
                heading = nextHeading
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        val selected = rotationSensor ?: orientationSensor
        selected?.let { sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        onDispose { sensorManager.unregisterListener(listener) }
    }

    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier.fillMaxSize().rotate(animatedHeading).clip(CircleShape)
                .background(Color(0xFF101317)).border(2.dp, Amber, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.fillMaxSize().padding(7.dp)) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val radius = size.minDimension / 2f
                for (i in 0 until 36) {
                    val angle = Math.toRadians((i * 10 - 90).toDouble())
                    val major = i % 9 == 0
                    val inner = radius * if (major) 0.72f else 0.82f
                    val outer = radius * 0.94f
                    drawLine(
                        color = if (major) Amber else Color(0xFF777D85),
                        start = androidx.compose.ui.geometry.Offset(cx + kotlin.math.cos(angle).toFloat() * inner, cy + kotlin.math.sin(angle).toFloat() * inner),
                        end = androidx.compose.ui.geometry.Offset(cx + kotlin.math.cos(angle).toFloat() * outer, cy + kotlin.math.sin(angle).toFloat() * outer),
                        strokeWidth = if (major) 2.4.dp.toPx() else 1.dp.toPx()
                    )
                }
            }
            Column(Modifier.align(Alignment.TopCenter).padding(top = 9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("N", color = Color(0xFFFF654F), fontSize = 13.sp, fontWeight = FontWeight.Black)
            }
            Text("E", color = Color.White, fontSize = 11.sp, modifier = Modifier.align(Alignment.CenterEnd).padding(end = 8.dp))
            Text("S", color = Color.White, fontSize = 11.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 7.dp))
            Text("W", color = Color.White, fontSize = 11.sp, modifier = Modifier.align(Alignment.CenterStart).padding(start = 7.dp))
            Box(Modifier.size(12.dp).clip(CircleShape).background(Amber).border(2.dp, Color.Black, CircleShape))
        }
        Text("${heading.toInt()}°", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.Center))
    }
}

@Composable
private fun InstrumentPanel(modifier: Modifier, title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxHeight().clip(RoundedCornerShape(18.dp))
            .border(1.5.dp, Amber, RoundedCornerShape(18.dp))
            .background(Color(0xFF080808)).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (title.isNotBlank()) Text(title, color = Amber, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
        content()
    }
}

@Composable
private fun MusicButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, large: Boolean = false, onClick: () -> Unit) {
    val buttonSize = if (large) 58.dp else 50.dp
    Box(
        Modifier.size(width = buttonSize * 1.18f, height = buttonSize)
            .clip(androidx.compose.ui.graphics.RectangleShape)
            .background(if (large) Amber else Color(0xFF111216), androidx.compose.ui.graphics.RectangleShape)
            .border(1.5.dp, Amber, androidx.compose.ui.graphics.RectangleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = label, tint = if (large) Color.Black else Amber, modifier = Modifier.size(if (large) 34.dp else 28.dp))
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
        setRequestProperty("User-Agent", "Renault19SmartCockpit/0.4 (Android personal navigation app)")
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
