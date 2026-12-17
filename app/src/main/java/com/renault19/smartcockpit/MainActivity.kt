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
import androidx.compose.foundation.shape.CutCornerShape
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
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
        Configuration.getInstance().userAgentValue = "Renault19SmartCockpit/1.0.0 (Android)"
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
    var welcome by remember { mutableStateOf("Aracın Bluetooth bağlantısı bekleniyor...") }
    var greeted by remember { mutableStateOf(false) }
    var bluetoothConnected by remember { mutableStateOf(false) }
    var showIntro by remember { mutableStateOf(true) }
    var introStage by remember { mutableIntStateOf(0) }
    var waveformPhase by remember { mutableFloatStateOf(0f) }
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
        // Three-part startup sequence: emblem ignition, cockpit assembly, hand-off.
        delay(350)
        introStage = 1
        delay(650)
        introStage = 2
        delay(950)
        introStage = 3
        delay(550)
        showIntro = false
    }
    LaunchedEffect(Unit) {
        while (true) {
            now = java.time.LocalDateTime.now()
            music = readMusicState(context)
            delay(1000)
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            waveformPhase += 0.16f
            delay(80)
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

    // Bluetooth start detection is intentionally debounced: the greeting waits until the connection
    // remains available for 10 seconds, avoiding the ignition/starter reconnect burst.
    val bluetoothPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) status = "Bluetooth bağlantısını algılamak için Bluetooth izni gerekli"
    }
    LaunchedEffect(Unit) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            bluetoothPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
        }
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
                    welcome = "$hello Miraç! Bugün hava $latestWeather. Güzel yolculuklar!"
                    tts.language = Locale("tr", "TR")
                    tts.speak(speech, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "trip_welcome")
                }
            } else {
                stableMillis = 0L
                greeted = false
            }
            delay(1500)
        }
    }

    val dateText = now.format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy  •  EEEE", Locale("tr", "TR")))
    val speed = location?.let { if (it.hasSpeed()) (it.speed * 3.6f).toInt().coerceAtLeast(0) else 0 } ?: 0
    val playingTitle = music.controller?.metadata?.description?.title?.toString()?.takeIf { it.isNotBlank() } ?: "Şimdi çalıyor"
    val playingArtist = music.controller?.metadata?.description?.subtitle?.toString().orEmpty()

    Surface(Modifier.fillMaxSize(), color = Color(0xFF050607)) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.fillMaxWidth().weight(0.13f).clip(CutCornerShape(12.dp))
                        .border(1.dp, AmberDark, CutCornerShape(12.dp)).background(Color(0xFF0B0D0F)).padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(painterResource(R.drawable.renault_diamond), "Renault amblemi",
                        Modifier.width(42.dp).fillMaxHeight(0.78f), contentScale = ContentScale.Fit)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("RENAULT 19", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                        Text("SMART COCKPIT", color = Amber, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.4.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(weatherIcon, fontSize = 25.sp)
                        Text(weather, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(26.dp))
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("ᛒ", color = if (bluetoothConnected) Color(0xFF38A8FF) else Muted, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                        Text(if (bluetoothConnected) "BAĞLI" else "BEKLENİYOR", color = if (bluetoothConnected) Amber else Muted, fontSize = 9.sp)
                    }
                    Spacer(Modifier.width(18.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(now.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm", Locale("tr", "TR"))),
                            color = Amber, fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                        Text(dateText, color = Muted, fontSize = 10.sp)
                    }
                }

                Row(
                    Modifier.fillMaxWidth().weight(0.15f).clip(CutCornerShape(12.dp))
                        .border(1.dp, AmberDark, CutCornerShape(12.dp)).background(Color(0xFF100B06)).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("◈", color = Amber, fontSize = 31.sp, modifier = Modifier.padding(horizontal = 12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (greeted) welcome.substringBefore("!").plus("!") else "YOLCULUĞA HAZIR MISIN MİRAÇ?",
                            color = Amber, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp, maxLines = 1)
                        Text(if (greeted) welcome.substringAfter("! ") else if (bluetoothConnected) "Bluetooth bağlantısı kuruldu." else "Telefon bağlantısı bekleniyor...",
                            color = Color(0xFFE3E3E3), fontSize = 12.sp, maxLines = 1)
                    }
                    Image(painterResource(R.drawable.cockpit_car), "Renault 19 Europa",
                        Modifier.fillMaxHeight().weight(0.25f), contentScale = ContentScale.Fit)
                }

                Row(Modifier.fillMaxWidth().weight(0.43f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    InstrumentPanel(Modifier.weight(0.31f), "GPS SPEED") {
                        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            Canvas(Modifier.fillMaxHeight().fillMaxWidth(0.88f)) {
                                val stroke = 5.dp.toPx()
                                drawArc(AmberDark.copy(alpha = 0.55f), 135f, 270f, false,
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                                drawArc(Amber.copy(alpha = 0.9f), 135f, speed.coerceIn(0, 180) / 180f * 270f, false,
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(speed.toString(), color = speedTint(speed), fontSize = 58.sp, fontWeight = FontWeight.Black, letterSpacing = (-2).sp)
                                Text("km/sa", color = Color.White, fontSize = 14.sp, letterSpacing = 2.sp)
                                Text("GPS HIZI", color = Amber, fontSize = 9.sp, letterSpacing = 2.sp)
                            }
                        }
                        if (!locationPermissionGranted) TextButton(onClick = {
                            locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                        }) { Text("KONUM İZNİ", color = Amber, fontSize = 9.sp) }
                    }
                    InstrumentPanel(Modifier.weight(0.38f), "SÜRÜŞ BİLGİSİ") {
                        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(now.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss", Locale("tr", "TR"))),
                                    color = Amber, fontSize = 43.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                                Text(dateText.uppercase(Locale("tr", "TR")), color = Color(0xFFB8B8B8), fontSize = 11.sp, letterSpacing = 1.2.sp)
                                Spacer(Modifier.height(12.dp))
                                Text(if (bluetoothConnected) "BLUETOOTH AKTİF" else "BLUETOOTH BEKLEMEDE",
                                    color = if (bluetoothConnected) Amber else Muted, fontSize = 10.sp, letterSpacing = 1.5.sp)
                            }
                        }
                    }
                    InstrumentPanel(Modifier.weight(0.31f), "PUSULA / YÖN") {
                        CompassView(Modifier.fillMaxHeight(0.88f).fillMaxWidth(0.92f))
                    }
                }

                Box(Modifier.fillMaxWidth().weight(0.11f).clip(CutCornerShape(9.dp))
                    .border(1.dp, AmberDark, CutCornerShape(9.dp)).background(Color(0xFF08090A)).padding(horizontal = 16.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val count = 56
                        val gap = size.width * 0.006f
                        val barWidth = (size.width - gap * (count - 1)) / count
                        for (i in 0 until count) {
                            val wave = kotlin.math.abs(kotlin.math.sin(waveformPhase + i * 0.42f))
                            val alt = kotlin.math.abs(kotlin.math.sin(waveformPhase * 0.63f + i * 0.19f))
                            val activity = if (music.playing) 0.18f + 0.82f * (wave * 0.7f + alt * 0.3f) else 0.12f + 0.12f * wave
                            val h = size.height * activity.coerceIn(0.12f, 1f)
                            drawRoundRect(if (i % 7 == 0) Amber else Amber.copy(alpha = 0.55f + wave * 0.4f),
                                androidx.compose.ui.geometry.Offset(i * (barWidth + gap), (size.height - h) / 2f),
                                androidx.compose.ui.geometry.Size(barWidth, h),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth * 0.25f))
                        }
                    }
                }

                Row(Modifier.fillMaxWidth().weight(0.18f).clip(CutCornerShape(12.dp))
                    .border(1.dp, Amber, CutCornerShape(12.dp)).background(Color(0xFF0A0B0D)).padding(horizontal = 16.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                        Text("♫  $playingTitle", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(playingArtist.ifBlank { if (music.playing) "Müzik çalıyor" else "YouTube Music bekleniyor" },
                            color = Muted, fontSize = 11.sp, maxLines = 1)
                        if (!music.hasPermission) TextButton(onClick = {
                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        }, contentPadding = PaddingValues(0.dp)) { Text("MÜZİK İZNİ VER", color = Amber, fontSize = 9.sp) }
                    }
                    MusicButton(Icons.Default.SkipPrevious, "Önceki parça") { music.controller?.transportControls?.skipToPrevious() }
                    MusicButton(if (music.playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Oynat veya duraklat", large = true) {
                        val controls = music.controller?.transportControls
                        if (music.playing) controls?.pause() else controls?.play()
                    }
                    MusicButton(Icons.Default.SkipNext, "Sonraki parça") { music.controller?.transportControls?.skipToNext() }
                }
            }

            if (showIntro) {
                val emblemRotation by animateFloatAsState(
                    targetValue = if (introStage >= 1) 360f else 0f,
                    animationSpec = tween(durationMillis = 1150), label = "startup-emblem-rotation"
                )
                val titleAlpha by animateFloatAsState(
                    targetValue = if (introStage >= 1) 1f else 0f,
                    animationSpec = tween(durationMillis = 500), label = "startup-title-alpha"
                )
                val subtitleAlpha by animateFloatAsState(
                    targetValue = if (introStage >= 2) 1f else 0f,
                    animationSpec = tween(durationMillis = 450), label = "startup-subtitle-alpha"
                )
                val leftSlide by animateFloatAsState(
                    targetValue = if (introStage >= 2) 0f else -90f,
                    animationSpec = tween(durationMillis = 520), label = "startup-left-panel"
                )
                val rightSlide by animateFloatAsState(
                    targetValue = if (introStage >= 2) 0f else 90f,
                    animationSpec = tween(durationMillis = 520), label = "startup-right-panel"
                )
                val overlayAlpha by animateFloatAsState(
                    targetValue = if (introStage >= 3) 0f else 1f,
                    animationSpec = tween(durationMillis = 520), label = "startup-overlay-fade"
                )
                Box(
                    Modifier.fillMaxSize().alpha(overlayAlpha).background(Color(0xFF030405)),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val centerX = size.width / 2f
                        val centerY = size.height / 2f
                        val radius = size.minDimension * 0.27f
                        drawCircle(Amber.copy(alpha = 0.12f), radius = radius, center = androidx.compose.ui.geometry.Offset(centerX, centerY), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
                        drawCircle(Amber.copy(alpha = 0.32f), radius = radius * 0.88f, center = androidx.compose.ui.geometry.Offset(centerX, centerY), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()))
                        for (i in 0 until 48) {
                            val angle = Math.toRadians((i * 7.5 - 90).toDouble())
                            val inner = radius * if (i % 4 == 0) 0.91f else 0.96f
                            val outer = radius
                            drawLine(
                                color = if (i % 4 == 0) Amber.copy(alpha = 0.8f) else Amber.copy(alpha = 0.28f),
                                start = androidx.compose.ui.geometry.Offset(centerX + kotlin.math.cos(angle).toFloat() * inner, centerY + kotlin.math.sin(angle).toFloat() * inner),
                                end = androidx.compose.ui.geometry.Offset(centerX + kotlin.math.cos(angle).toFloat() * outer, centerY + kotlin.math.sin(angle).toFloat() * outer),
                                strokeWidth = if (i % 4 == 0) 2.dp.toPx() else 1.dp.toPx()
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(
                            painterResource(R.drawable.renault_diamond),
                            "Renault amblemi",
                            Modifier.size(92.dp).rotate(emblemRotation).alpha(titleAlpha),
                            contentScale = ContentScale.Fit
                        )
                        Spacer(Modifier.height(15.dp))
                        Text(
                            "RENAULT 19",
                            color = Color.White,
                            fontSize = 29.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 4.sp,
                            modifier = Modifier.alpha(titleAlpha).offset(x = leftSlide.dp)
                        )
                        Spacer(Modifier.height(5.dp))
                        Text(
                            "SMART COCKPIT",
                            color = Amber,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 3.sp,
                            modifier = Modifier.alpha(subtitleAlpha).offset(x = rightSlide.dp)
                        )
                        Spacer(Modifier.height(18.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            repeat(5) { index ->
                                val barAlpha = if (introStage >= 2) 0.95f else 0.15f
                                Box(
                                    Modifier.width(if (index == 2) 34.dp else 18.dp)
                                        .height(3.dp)
                                        .alpha(barAlpha)
                                        .background(if (index == 2) Amber else AmberDark, CutCornerShape(2.dp))
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            if (introStage >= 2) "SİSTEM HAZIR  •  YOLA ÇIKMAYA HAZIR" else "SİSTEM BAŞLATILIYOR",
                            color = Muted,
                            fontSize = 9.sp,
                            letterSpacing = 1.8.sp,
                            modifier = Modifier.alpha(subtitleAlpha)
                        )
                    }
                }
            }
        }
    }
}

private fun speedTint(speed: Int): Color {
    val s = speed.coerceIn(0, 160)
    return when {
        s <= 30 -> lerp(Color(0xFFFFD27A), Color(0xFFF5A623), s / 30f)
        s <= 70 -> lerp(Color(0xFFF5A623), Color(0xFFFF8A24), (s - 30) / 40f)
        else -> lerp(Color(0xFFFF8A24), Color(0xFF9D1C22), (s - 70) / 90f)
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
                .background(Color(0xFF0B0D10)).border(2.dp, Amber, CircleShape),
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
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${heading.toInt()}°", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Black)
            Text("HDG", color = Amber, fontSize = 7.sp, letterSpacing = 1.sp)
        }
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
    Surface(onClick = onClick, shape = CutCornerShape(12.dp), color = if (large) Amber else Color(0xFF17191D),
        modifier = Modifier.size(if (large) 66.dp else 58.dp).border(1.dp, if (large) Color(0xFFFFD27A) else AmberDark, CutCornerShape(12.dp))) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label, tint = if (large) Color.Black else Amber, modifier = Modifier.size(if (large) 34.dp else 28.dp))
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
