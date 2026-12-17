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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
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
    var bluetoothConnected by remember { mutableStateOf(false) }
    var weather by remember { mutableStateOf("--°C") }
    var weatherIcon by remember { mutableStateOf("☁") }
    var location by remember { mutableStateOf<Location?>(null) }
    var locationPermissionGranted by remember { mutableStateOf(hasLocationPermission(context)) }
    var now by remember { mutableStateOf(java.time.LocalDateTime.now()) }
    var welcome by remember { mutableStateOf("Aracın Bluetooth bağlantısı bekleniyor...") }
    var greeted by remember { mutableStateOf(false) }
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
        while (true) {
            now = java.time.LocalDateTime.now()
            music = readMusicState(context)
            delay(1000)
        }
    }
    LaunchedEffect(music.playing) {
        while (music.playing) {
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

    val dateText = now.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy  EEEE", Locale("tr", "TR")))
    val timeText = now.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm", Locale("tr", "TR")))
    val speed = location?.let { if (it.hasSpeed()) (it.speed * 3.6f).toInt() else 0 } ?: 0
    val playingTitle = music.controller?.metadata?.description?.title?.toString()?.takeIf { it.isNotBlank() } ?: "Şimdi Çalıyor"
    val playingArtist = music.controller?.metadata?.description?.subtitle?.toString().orEmpty()
    val albumArt = music.controller?.metadata?.getBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART)
    val speedColor = when {
        speed >= 110 -> Color(0xFFFF4B20)
        speed >= 70 -> Color(0xFFFF7A18)
        else -> Amber
    }

    Surface(Modifier.fillMaxSize(), color = Color.Black) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
            val compact = maxHeight < 500.dp
            // Road perspective is a background layer, not a separate card.
            RoadPerspective(Modifier.fillMaxSize())
            AmbientAmberRails(Modifier.fillMaxSize())
            Column(
                Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // TOP STRIP: clock at left, date at right, matching the approved reference.
                Row(Modifier.fillMaxWidth().weight(0.13f), verticalAlignment = Alignment.CenterVertically) {
                    Text("◷", color = Amber, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(10.dp))
                    Text(timeText, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.weight(1f))
                    Text("▦", color = Amber, fontSize = 19.sp)
                    Spacer(Modifier.width(10.dp))
                    Text(dateText, color = Color.White, fontSize = 16.sp, maxLines = 1)
                    Spacer(Modifier.width(36.dp))
                }

                // MAIN DASHBOARD: compass / dominant central speedometer / weather.
                Row(Modifier.fillMaxWidth().weight(0.53f), verticalAlignment = Alignment.CenterVertically) {
                    CockpitPanel(Modifier.weight(0.27f).fillMaxHeight(), corner = 28.dp) {
                        CompassView(Modifier.fillMaxWidth(0.78f).aspectRatio(1f))
                    }
                    Box(Modifier.weight(0.46f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        SpeedometerView(speed = speed, accent = speedColor, modifier = Modifier.fillMaxSize())
                    }
                    CockpitPanel(Modifier.weight(0.27f).fillMaxHeight(), corner = 28.dp) {
                        Text(weatherIcon, color = Amber, fontSize = if (compact) 34.sp else 46.sp)
                        Text(weather, color = Color.White, fontSize = if (compact) 23.sp else 30.sp, fontWeight = FontWeight.Bold)
                        Text("Parçalı Bulutlu", color = Color.LightGray, fontSize = 13.sp)
                    }
                }

                // LOWER DASHBOARD: music left, Bluetooth right; center road remains visible.
                Row(Modifier.fillMaxWidth().weight(0.27f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CockpitPanel(Modifier.weight(0.38f).fillMaxHeight(), corner = 18.dp, alignStart = true) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (albumArt != null) {
                                Image(bitmap = albumArt.asImageBitmap(), contentDescription = "Albüm kapağı", modifier = Modifier.size(if (compact) 52.dp else 72.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                            } else {
                                Box(Modifier.size(if (compact) 52.dp else 72.dp).clip(RoundedCornerShape(8.dp)).background(Panel).border(1.dp, AmberDark, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                                    Text("♫", color = Amber, fontSize = 34.sp)
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                                Text("♫  Şimdi Çalıyor", color = Amber, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text(playingTitle, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                Text(playingArtist.ifBlank { if (music.playing) "Müzik çalıyor" else "YouTube Music bekleniyor" }, color = Color.LightGray, fontSize = 13.sp, maxLines = 1)
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.Bottom) {
                            repeat(25) { i ->
                                val h = (10 + ((i * 17 + waveformPhase.toInt() * 3) % 25)).dp
                                Box(Modifier.weight(1f).height(h).clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp)).background(Amber.copy(alpha = if (music.playing) 0.95f else 0.38f)))
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            MusicButton(Icons.Default.SkipPrevious, "Önceki parça") { music.controller?.transportControls?.skipToPrevious() }
                            MusicButton(if (music.playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Oynat veya duraklat", large = true) {
                                val controls = music.controller?.transportControls
                                if (music.playing) controls?.pause() else controls?.play()
                            }
                            MusicButton(Icons.Default.SkipNext, "Sonraki parça") { music.controller?.transportControls?.skipToNext() }
                            if (!music.hasPermission) TextButton(onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) { Text("MÜZİK İZNİ", color = Amber, fontSize = 9.sp) }
                        }
                    }
                    Spacer(Modifier.weight(0.24f))
                    CockpitPanel(Modifier.weight(0.25f).fillMaxHeight(), corner = 18.dp, alignStart = true) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("ᛒ", color = Color(0xFF168BFF), fontSize = 34.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(if (bluetoothConnected) "Bağlı" else "Bekleniyor", color = if (bluetoothConnected) Color(0xFF5BD8FF) else Color.LightGray, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                Text(if (bluetoothConnected) "Galaxy A27" else "Telefon bağlantısı", color = Color.White, fontSize = 14.sp)
                            }
                            Spacer(Modifier.weight(1f))
                            Text(if (bluetoothConnected) "▮▮▮" else "▯▯▯", color = if (bluetoothConnected) Color(0xFF20C66B) else Color.DarkGray, fontSize = 16.sp)
                        }
                    }
                }

                // BOTTOM STRIP: greeting centered, cabin readouts on the right.
                Row(Modifier.fillMaxWidth().weight(0.16f).clip(RoundedCornerShape(18.dp)).border(1.dp, Amber, RoundedCornerShape(18.dp)).background(Color(0xFF080808).copy(alpha = 0.96f)).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("◇", color = Amber, fontSize = 27.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (greeted) welcome else "Günaydın Miraç,", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(if (greeted) "Güzel yolculuklar!" else "Hava $weather, güzel yolculuklar.", color = Color.White, fontSize = 14.sp, maxLines = 1)
                    }
                    Text("♨  22.0 °C", color = Color.White, fontSize = 16.sp)
                    Spacer(Modifier.width(20.dp))
                    Box(Modifier.width(1.dp).height(30.dp).background(AmberDark))
                    Spacer(Modifier.width(20.dp))
                    Text("✣  1", color = Color.White, fontSize = 16.sp)
                }
            }
        }
    }
}


@Composable
private fun CockpitPanel(
    modifier: Modifier,
    corner: androidx.compose.ui.unit.Dp = 20.dp,
    alignStart: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier.clip(RoundedCornerShape(corner))
            .border(1.dp, Amber.copy(alpha = 0.82f), RoundedCornerShape(corner))
            .background(Color(0xDD050505))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = if (alignStart) Alignment.Start else Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
        content = content
    )
}

@Composable
private fun SpeedometerView(speed: Int, accent: Color, modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = size.minDimension * 0.027f
            val diameter = size.minDimension * 0.92f
            val left = (size.width - diameter) / 2f
            val top = size.height * 0.03f
            drawArc(Color(0xFF5A3510), 180f, 180f, false,
                androidx.compose.ui.geometry.Offset(left, top), androidx.compose.ui.geometry.Size(diameter, diameter),
                style = androidx.compose.ui.graphics.drawscope.Stroke(stroke * 1.7f))
            drawArc(accent, 180f, 180f, false,
                androidx.compose.ui.geometry.Offset(left, top), androidx.compose.ui.geometry.Size(diameter, diameter),
                style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
            for (i in 0..48) {
                val angle = Math.toRadians((180 + i * 180.0 / 48.0))
                val outer = diameter / 2f
                val inner = outer - if (i % 4 == 0) stroke * 3.2f else stroke * 1.6f
                val cx = size.width / 2f
                val cy = top + diameter / 2f
                drawLine(accent.copy(alpha = if (i % 4 == 0) 0.95f else 0.45f),
                    androidx.compose.ui.geometry.Offset(cx + kotlin.math.cos(angle).toFloat() * inner, cy + kotlin.math.sin(angle).toFloat() * inner),
                    androidx.compose.ui.geometry.Offset(cx + kotlin.math.cos(angle).toFloat() * outer, cy + kotlin.math.sin(angle).toFloat() * outer),
                    strokeWidth = if (i % 4 == 0) stroke * 0.75f else stroke * 0.35f)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center, modifier = Modifier.padding(top = 24.dp)) {
            Image(painter = painterResource(R.drawable.renault_diamond), contentDescription = "Renault", modifier = Modifier.height(42.dp).width(36.dp), contentScale = ContentScale.Fit)
            Text(speed.toString(), color = Color.White, fontSize = 76.sp, fontWeight = FontWeight.Black, letterSpacing = (-3).sp)
            Text("km/h", color = Color.LightGray, fontSize = 19.sp)
        }
    }
}

@Composable
private fun RoadPerspective(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val horizon = h * 0.66f
        val center = w * 0.5f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFF9A18).copy(alpha = 0.18f), Color(0xFFB85B08).copy(alpha = 0.06f), Color.Transparent),
                center = androidx.compose.ui.geometry.Offset(center, h * 0.68f),
                radius = w * 0.34f
            ),
            radius = w * 0.34f,
            center = androidx.compose.ui.geometry.Offset(center, h * 0.68f)
        )
        val road = androidx.compose.ui.graphics.Path().apply {
            moveTo(center - w * 0.018f, horizon)
            lineTo(center - w * 0.30f, h)
            lineTo(center + w * 0.30f, h)
            lineTo(center + w * 0.018f, horizon)
            close()
        }
        drawPath(road, Color(0xFF090806).copy(alpha = 0.76f))
        drawLine(Amber.copy(alpha = 0.65f), androidx.compose.ui.geometry.Offset(center, horizon), androidx.compose.ui.geometry.Offset(center, h), 2.dp.toPx())
        drawLine(Amber.copy(alpha = 0.75f), androidx.compose.ui.geometry.Offset(center - w * 0.018f, horizon), androidx.compose.ui.geometry.Offset(center - w * 0.30f, h), 1.4.dp.toPx())
        drawLine(Amber.copy(alpha = 0.75f), androidx.compose.ui.geometry.Offset(center + w * 0.018f, horizon), androidx.compose.ui.geometry.Offset(center + w * 0.30f, h), 1.4.dp.toPx())
        for (i in 0..5) {
            val y = horizon + (h - horizon) * (i / 6f)
            val half = w * (0.008f + i * 0.012f)
            val dash = h * (0.012f + i * 0.008f)
            drawLine(Amber.copy(alpha = 0.78f), androidx.compose.ui.geometry.Offset(center, y), androidx.compose.ui.geometry.Offset(center, y + dash), (1.2f + i * 0.45f).dp.toPx())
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
    val shape = CutCornerShape(topStart = 15.dp, topEnd = 5.dp, bottomEnd = 15.dp, bottomStart = 5.dp)
    Surface(
        onClick = onClick,
        shape = shape,
        color = Color.Transparent,
        modifier = Modifier
            .width(if (large) 76.dp else 66.dp)
            .height(if (large) 52.dp else 46.dp)
            .border(if (large) 2.dp else 1.4.dp, Amber.copy(alpha = if (large) 1f else 0.86f), shape)
    ) {
        Box(
            Modifier.background(
                Brush.verticalGradient(
                    if (large) listOf(Color(0xFFFFC04A), Color(0xFFE87908), Color(0xFF8E3D00))
                    else listOf(Color(0xFF241608), Color(0xFF080706), Color(0xFF1A1007))
                )
            ),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = if (large) Color.Black else Amber, modifier = Modifier.size(if (large) 34.dp else 29.dp))
        }
    }
}

@Composable
private fun AmbientAmberRails(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val center = w * 0.5f
        val glow = Brush.horizontalGradient(
            0f to Color.Transparent,
            0.18f to Color(0xFFB96A12).copy(alpha = 0.10f),
            0.38f to Color(0xFFFF9D19).copy(alpha = 0.38f),
            0.5f to Color(0xFFFFC04A).copy(alpha = 0.95f),
            0.62f to Color(0xFFFF9D19).copy(alpha = 0.38f),
            0.82f to Color(0xFFB96A12).copy(alpha = 0.10f),
            1f to Color.Transparent
        )
        // Upper technical rail: twin rays converge into a bright center point.
        val upper = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.025f, h * 0.205f)
            lineTo(w * 0.12f, h * 0.17f)
            lineTo(w * 0.36f, h * 0.17f)
            lineTo(center, h * 0.115f)
            lineTo(w * 0.64f, h * 0.17f)
            lineTo(w * 0.88f, h * 0.17f)
            lineTo(w * 0.975f, h * 0.205f)
        }
        drawPath(upper, Brush.horizontalGradient(listOf(Color.Transparent, Color(0xFFFFA21A).copy(alpha=.55f), Color(0xFFFFD27A), Color(0xFFFFA21A).copy(alpha=.55f), Color.Transparent)), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 8.dp.toPx()))
        drawPath(upper, glow, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx()))
        // Lower rail frames the media controls and welcome strip, brightest at center.
        val lower = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.025f, h * 0.91f)
            lineTo(w * 0.13f, h * 0.94f)
            lineTo(w * 0.39f, h * 0.94f)
            lineTo(center, h * 0.875f)
            lineTo(w * 0.61f, h * 0.94f)
            lineTo(w * 0.87f, h * 0.94f)
            lineTo(w * 0.975f, h * 0.91f)
        }
        drawPath(lower, Brush.horizontalGradient(listOf(Color.Transparent, Color(0xFFFF9A16).copy(alpha=.52f), Color(0xFFFFD27A), Color(0xFFFF9A16).copy(alpha=.52f), Color.Transparent)), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 9.dp.toPx()))
        drawPath(lower, glow, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.8.dp.toPx()))
        // Amber wallpaper streaks at the outer corners.
        drawLine(Color(0xFFFFA21A).copy(alpha=.34f), androidx.compose.ui.geometry.Offset(w*.015f,h*.04f), androidx.compose.ui.geometry.Offset(w*.12f,h*.16f), 2.dp.toPx())
        drawLine(Color(0xFFFFA21A).copy(alpha=.30f), androidx.compose.ui.geometry.Offset(w*.985f,h*.04f), androidx.compose.ui.geometry.Offset(w*.88f,h*.16f), 2.dp.toPx())
        drawLine(Color(0xFFFFB13B).copy(alpha=.22f), androidx.compose.ui.geometry.Offset(w*.02f,h*.78f), androidx.compose.ui.geometry.Offset(w*.12f,h*.90f), 1.5.dp.toPx())
        drawLine(Color(0xFFFFB13B).copy(alpha=.22f), androidx.compose.ui.geometry.Offset(w*.98f,h*.78f), androidx.compose.ui.geometry.Offset(w*.88f,h*.90f), 1.5.dp.toPx())
        // Center flare, deliberately restrained so text remains readable.
        drawCircle(Brush.radialGradient(listOf(Color(0xFFFFB12B).copy(alpha=.26f), Color.Transparent), center = androidx.compose.ui.geometry.Offset(center, h*.90f), radius = w*.17f), radius = w*.17f, center = androidx.compose.ui.geometry.Offset(center, h*.90f))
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
