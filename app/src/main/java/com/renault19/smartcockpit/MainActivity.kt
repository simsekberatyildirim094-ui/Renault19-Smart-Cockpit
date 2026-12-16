
package com.renault19.smartcockpit

import android.Manifest
import android.content.Context
import android.content.ComponentName
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.provider.Settings
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.location.LocationListener
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

private val Amber = Color(0xFFF5A623)
private val AmberDark = Color(0xFF8C4D0A)
private val Background = Color(0xFF090A0C)
private val Panel = Color(0xFF15171B)
private val Muted = Color(0xFF9A9DA3)

private data class MusicSnapshot(
    val title: String = "Henüz müzik çalmıyor",
    val artist: String = "YouTube Music'ten bir parça başlat",
    val controller: MediaController? = null,
    val isPlaying: Boolean = false,
    val artwork: android.graphics.Bitmap? = null
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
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
    var weatherText by remember { mutableStateOf("Konum izni gerekli") }
    var weatherIcon by remember { mutableStateOf("☀") }
    var weatherBusy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Hazır") }
    var musicQuery by remember { mutableStateOf("") }
    var musicSearchRequest by remember { mutableStateOf(0) }
    var musicWebView by remember { mutableStateOf<WebView?>(null) }
    var musicSnapshot by remember { mutableStateOf(MusicSnapshot()) }
    val scope = rememberCoroutineScope()

    // Sabit yerel değişken: delegated property smart-cast hatasını önler.
    val artworkBitmap = musicSnapshot.artwork

    val weatherPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.any { it }) {
            scope.launch {
                weatherBusy = true
                val location = getFreshLocation(context)
                if (location != null) {
                    val weather = getWeather(location.latitude, location.longitude)
                    weatherText = weather.first
                    weatherIcon = weather.second
                    status = "Hava durumu güncellendi"
                } else {
                    weatherText = "Konum bulunamadı"
                    status = "Telefonun konumunu açıp tekrar dene"
                }
                weatherBusy = false
            }
        } else {
            weatherText = "Konum izni verilmedi"
        }
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull().orEmpty()
        val command = normalizeTurkish(spoken)

        when {
            command == "oppo muzik" -> {
                status = "YouTube Music arama alanı hazır"
                musicQuery = ""
            }

            command.startsWith("oppo muzik ") -> {
                musicQuery = spoken.replace(
                    Regex("(?i)^oppo\\s+m[uü]zik\\s*"),
                    ""
                ).trim()
                musicSearchRequest++
                status = "Müzik aranıyor: $musicQuery"
            }

            command == "oppo rota" -> {
                status = "Google Maps açılıyor"
                openMaps(context)
            }

            command == "oppo arama" -> {
                status = "Telefon arama ekranı açılıyor"
                context.startActivity(Intent(Intent.ACTION_DIAL))
            }

            else -> {
                status = "Komut net anlaşılmadı; işlem yapılmadı"
                Toast.makeText(
                    context,
                    "Komut anlaşılmadı. OPPO MÜZİK / ROTA / ARAMA de.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    fun listenForCommand() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
            putExtra(
                RecognizerIntent.EXTRA_PROMPT,
                "OPPO MÜZİK, OPPO ROTA veya OPPO ARAMA de"
            )
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }

        try {
            voiceLauncher.launch(intent)
        } catch (_: Exception) {
            status = "Bu cihazda ses tanıma hizmeti bulunamadı"
        }
    }

    LaunchedEffect(musicSearchRequest) {
        if (musicSearchRequest > 0) {
            val target = musicWebView
            if (target != null) {
                target.loadUrl(
                    "https://music.youtube.com/search?q=${Uri.encode(musicQuery)}"
                )
            } else {
                status = "Müzik arama ekranı hazırlanıyor; tekrar ara"
            }
        }
    }

    LaunchedEffect(context) {
        while (true) {
            musicSnapshot = readActiveMusicSession(context)
            delay(1200)
        }
    }

    LaunchedEffect(Unit) {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (fine || coarse) {
            weatherBusy = true
            val location = getFreshLocation(context)
            if (location != null) {
                val weather = getWeather(location.latitude, location.longitude)
                weatherText = weather.first
                weatherIcon = weather.second
            } else {
                weatherText = "Konum bekleniyor"
            }
            weatherBusy = false
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Background
    ) {
        Row(
            Modifier.fillMaxSize().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                Modifier
                    .width(62.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Panel)
                    .padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                NavIcon(Icons.Default.Home, "Ana ekran", true)
                NavIcon(Icons.Default.MusicNote, "Müzik", false) {
                    openYouTubeMusic(context)
                }
                NavIcon(Icons.Default.Map, "Harita", false) {
                    openMaps(context)
                }
                NavIcon(Icons.Default.Call, "Telefon", false) {
                    context.startActivity(Intent(Intent.ACTION_DIAL))
                }
                Spacer(Modifier.weight(1f))
                NavIcon(Icons.Default.Mic, "Sesli komut", false, ::listenForCommand)
            }

            Column(
                Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "◆  RENAULT 19",
                            color = Amber,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.5.sp
                        )
                        Text(
                            "SMART COCKPIT",
                            color = Muted,
                            fontSize = 10.sp,
                            letterSpacing = 2.sp
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Text(weatherIcon, fontSize = 22.sp)
                        Text(
                            weatherText,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Button(
                            onClick = {
                                weatherPermission.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Panel,
                                contentColor = Amber
                            ),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                horizontal = 10.dp,
                                vertical = 4.dp
                            )
                        ) {
                            Text(if (weatherBusy) "..." else "Hava", fontSize = 11.sp)
                        }
                        Text("●", color = Color(0xFF42C978), fontSize = 10.sp)
                        Text("●", color = Color(0xFF42C978), fontSize = 10.sp)
                    }
                }

                Row(
                    Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(
                        Modifier
                            .weight(0.92f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Panel)
                            .border(1.dp, AmberDark, RoundedCornerShape(18.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.MusicNote,
                                contentDescription = null,
                                tint = Amber,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "YOUTUBE MUSIC",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Spacer(Modifier.weight(1f))
                            Text("KOKPİT İÇİ", color = Amber, fontSize = 9.sp)
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            TextField(
                                value = musicQuery,
                                onValueChange = { musicQuery = it },
                                modifier = Modifier.weight(1f).height(52.dp),
                                singleLine = true,
                                placeholder = {
                                    Text("Şarkı veya sanatçı ara", fontSize = 11.sp)
                                },
                                textStyle = androidx.compose.ui.text.TextStyle(
                                    color = Color.White,
                                    fontSize = 12.sp
                                ),
                                keyboardOptions = KeyboardOptions(
                                    imeAction = ImeAction.Search
                                ),
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color(0xFF202329),
                                    unfocusedContainerColor = Color(0xFF202329),
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    focusedIndicatorColor = Amber,
                                    unfocusedIndicatorColor = Color.Transparent,
                                    cursorColor = Amber
                                )
                            )

                            Button(
                                onClick = {
                                    if (musicQuery.isNotBlank()) {
                                        musicWebView?.loadUrl(
                                            "https://music.youtube.com/search?q=${Uri.encode(musicQuery)}"
                                        )
                                        status = "YouTube Music'te aranıyor: $musicQuery"
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Amber,
                                    contentColor = Color.Black
                                ),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                    horizontal = 10.dp,
                                    vertical = 6.dp
                                )
                            ) {
                                Icon(
                                    Icons.Default.Search,
                                    contentDescription = "Ara",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        AndroidView(
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.mediaPlaybackRequiresUserGesture = true
                                    settings.userAgentString =
                                        settings.userAgentString + " Renault19Cockpit"
                                    webViewClient = WebViewClient()
                                    webChromeClient = WebChromeClient()
                                    loadUrl("https://music.youtube.com/")
                                    musicWebView = this
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(9.dp)),
                            update = { musicWebView = it }
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // HATA DÜZELTİLDİ: artworkBitmap yerel değişkeni kullanılıyor.
                            if (artworkBitmap != null) {
                                Image(
                                    bitmap = artworkBitmap.asImageBitmap(),
                                    contentDescription = "Albüm kapağı",
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                )
                            } else {
                                Box(
                                    Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFF292D33)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Default.MusicNote,
                                        contentDescription = null,
                                        tint = Amber
                                    )
                                }
                            }

                            Column(Modifier.weight(1f)) {
                                Text(
                                    musicSnapshot.title,
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    musicSnapshot.artist,
                                    color = Muted,
                                    fontSize = 9.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            IconButtonSmall(
                                Icons.Default.SkipPrevious,
                                "Önceki"
                            ) {
                                musicSnapshot.controller
                                    ?.transportControls
                                    ?.skipToPrevious()
                            }

                            IconButtonSmall(
                                if (musicSnapshot.isPlaying) {
                                    Icons.Default.Pause
                                } else {
                                    Icons.Default.PlayArrow
                                },
                                "Oynat / duraklat"
                            ) {
                                val controls =
                                    musicSnapshot.controller?.transportControls

                                if (musicSnapshot.isPlaying) {
                                    controls?.pause()
                                } else {
                                    controls?.play()
                                }
                            }

                            IconButtonSmall(
                                Icons.Default.SkipNext,
                                "Sonraki"
                            ) {
                                musicSnapshot.controller
                                    ?.transportControls
                                    ?.skipToNext()
                            }
                        }

                        Button(
                            onClick = {
                                context.startActivity(
                                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                )
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AmberDark,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                vertical = 3.dp
                            )
                        ) {
                            Text(
                                "ŞARKI BİLGİSİ / KONTROLLER İÇİN İZİN",
                                fontSize = 9.sp
                            )
                        }
                    }

                    Column(
                        Modifier
                            .weight(1.08f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xFF101923))
                            .border(
                                1.dp,
                                Color(0xFF293B4B),
                                RoundedCornerShape(18.dp)
                            )
                            .padding(14.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.Navigation,
                                tint = Amber,
                                contentDescription = null
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                "CANLI HARİTA",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                            Spacer(Modifier.weight(1f))
                            Text("Google Maps", color = Muted, fontSize = 10.sp)
                        }

                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF172533))
                        ) {
                            Canvas(Modifier.fillMaxSize()) {
                                val w = size.width
                                val h = size.height
                                val road = Color(0xFF52616B)

                                listOf(0.18f, 0.42f, 0.70f).forEach { x ->
                                    drawLine(
                                        road,
                                        Offset(w * x, 0f),
                                        Offset(w * (x + 0.12f), h),
                                        5f
                                    )
                                }

                                listOf(0.25f, 0.58f, 0.82f).forEach { y ->
                                    drawLine(
                                        road,
                                        Offset(0f, h * y),
                                        Offset(w, h * (y - 0.08f)),
                                        5f
                                    )
                                }

                                drawLine(
                                    Color(0xFF35B86B),
                                    Offset(w * 0.05f, h * 0.72f),
                                    Offset(w * 0.93f, h * 0.30f),
                                    7f,
                                    cap = StrokeCap.Round
                                )

                                drawLine(
                                    Color(0xFFE6B63C),
                                    Offset(w * 0.28f, h * 0.10f),
                                    Offset(w * 0.72f, h * 0.91f),
                                    7f,
                                    cap = StrokeCap.Round
                                )

                                drawCircle(Amber, 9f, Offset(w * 0.52f, h * 0.52f))
                            }

                            Column(
                                Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    Icons.Default.Navigation,
                                    tint = Color(0xFF55A8FF),
                                    modifier = Modifier.size(30.dp),
                                    contentDescription = null
                                )
                                Text("Haritayı aç", color = Color.White, fontSize = 11.sp)
                            }
                        }

                        Button(
                            onClick = { openMaps(context) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Amber,
                                contentColor = Color.Black
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("GOOGLE MAPS'İ AÇ", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        status,
                        color = Muted,
                        fontSize = 11.sp,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Button(
                        onClick = ::listenForCommand,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AmberDark,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            Icons.Default.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("SESİ DİNLE", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun IconButtonSmall(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = Color(0xFF292D33),
        modifier = Modifier.size(32.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                icon,
                contentDescription = description,
                tint = Amber,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private fun readActiveMusicSession(context: Context): MusicSnapshot {
    return try {
        val manager = context.getSystemService(
            Context.MEDIA_SESSION_SERVICE
        ) as android.media.session.MediaSessionManager

        val component = ComponentName(
            context,
            MusicNotificationListener::class.java
        )

        val controllers = manager.getActiveSessions(component)

        val controller = controllers.firstOrNull {
            it.packageName == "com.google.android.apps.youtube.music"
        } ?: controllers.firstOrNull() ?: return MusicSnapshot()

        val metadata = controller.metadata

        val title = metadata
            ?.getString(MediaMetadata.METADATA_KEY_TITLE)
            .orEmpty()
            .ifBlank { "YouTube Music" }

        val artist = metadata
            ?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata
                ?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                .orEmpty()

        val state = controller.playbackState?.state

        val art = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)

        MusicSnapshot(
            title,
            artist.ifBlank { "Sanatçı bilgisi yok" },
            controller,
            state == PlaybackState.STATE_PLAYING ||
                state == PlaybackState.STATE_BUFFERING,
            art
        )
    } catch (_: SecurityException) {
        MusicSnapshot(artist = "Bildirim erişim izni gerekli")
    } catch (_: Exception) {
        MusicSnapshot()
    }
}

@Composable
private fun NavIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: (() -> Unit)? = null
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = { onClick?.invoke() },
            enabled = onClick != null,
            shape = CircleShape,
            color = if (selected) Amber else Color.Transparent,
            modifier = Modifier.size(42.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    icon,
                    contentDescription = label,
                    tint = if (selected) Color.Black else Muted,
                    modifier = Modifier.size(21.dp)
                )
            }
        }

        Text(
            label,
            color = if (selected) Amber else Muted,
            fontSize = 8.sp,
            maxLines = 1
        )
    }
}

private fun openYouTubeMusic(context: Context) {
    val intent = context.packageManager.getLaunchIntentForPackage(
        "com.google.android.apps.youtube.music"
    ) ?: Intent(
        Intent.ACTION_VIEW,
        Uri.parse("https://music.youtube.com/")
    )

    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}

private fun openMaps(context: Context) {
    val mapsIntent = Intent(
        Intent.ACTION_VIEW,
        Uri.parse("geo:0,0?q=")
    )

    mapsIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    try {
        context.startActivity(mapsIntent)
    } catch (_: Exception) {
        context.startActivity(
            Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://maps.google.com/")
            )
        )
    }
}

private fun normalizeTurkish(value: String): String =
    value.lowercase(Locale("tr", "TR"))
        .replace('ı', 'i')
        .replace('ğ', 'g')
        .replace('ü', 'u')
        .replace('ş', 's')
        .replace('ö', 'o')
        .replace('ç', 'c')
        .replace(Regex("[^a-z0-9 ]"), " ")
        .trim()
        .replace(Regex("\\s+"), " ")

private suspend fun getFreshLocation(context: Context): Location? {
    val fine = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED

    val coarse = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_COARSE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED

    if (!fine && !coarse) return null

    val manager = context.getSystemService(
        Context.LOCATION_SERVICE
    ) as LocationManager

    val providers = try {
        manager.getProviders(true).filter {
            it == LocationManager.GPS_PROVIDER ||
                it == LocationManager.NETWORK_PROVIDER
        }
    } catch (_: Exception) {
        emptyList()
    }

    val lastKnown = try {
        providers.mapNotNull { provider ->
            try {
                manager.getLastKnownLocation(provider)
            } catch (_: Exception) {
                null
            }
        }.maxByOrNull { it.time }
    } catch (_: Exception) {
        null
    }

    if (providers.isEmpty()) return lastKnown

    val fresh = withTimeoutOrNull(12_000L) {
        suspendCancellableCoroutine<Location?> { continuation ->
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    if (continuation.isActive) {
                        continuation.resume(location)
                    }
                    try {
                        manager.removeUpdates(this)
                    } catch (_: Exception) {
                    }
                }

                @Deprecated("Deprecated in Android")
                override fun onStatusChanged(
                    provider: String?,
                    status: Int,
                    extras: android.os.Bundle?
                ) {
                }

                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {}
            }

            continuation.invokeOnCancellation {
                try {
                    manager.removeUpdates(listener)
                } catch (_: Exception) {
                }
            }

            var requested = false

            for (provider in providers) {
                try {
                    manager.requestSingleUpdate(
                        provider,
                        listener,
                        Looper.getMainLooper()
                    )
                    requested = true
                } catch (_: SecurityException) {
                    // Permission may have changed while the request was being made.
                } catch (_: Exception) {
                    // Try the other available provider.
                }
            }

            if (!requested && continuation.isActive) {
                continuation.resume(lastKnown)
            }
        }
    }

    return fresh ?: lastKnown
}

private suspend fun getWeather(
    latitude: Double,
    longitude: Double
): Pair<String, String> = withContext(Dispatchers.IO) {
    try {
        val url = URL(
            "https://api.open-meteo.com/v1/forecast?latitude=$latitude&longitude=$longitude&current=temperature_2m,weather_code&timezone=auto"
        )

        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            requestMethod = "GET"
        }

        val json = connection.inputStream.bufferedReader().use {
            it.readText()
        }

        connection.disconnect()

        val current = JSONObject(json).getJSONObject("current")
        val temp = current.getDouble("temperature_2m").toInt()
        val code = current.getInt("weather_code")

        val description = when (code) {
            0 -> "Açık"
            1, 2 -> "Az bulutlu"
            3 -> "Bulutlu"
            45, 48 -> "Sisli"
            51, 53, 55, 56, 57 -> "Çisenti"
            61, 63, 65, 66, 67, 80, 81, 82 -> "Yağmurlu"
            71, 73, 75, 77, 85, 86 -> "Karlı"
            95, 96, 99 -> "Fırtınalı"
            else -> "Hava durumu"
        }

        val icon = when (code) {
            0 -> "☀"
            1, 2, 3 -> "⛅"
            45, 48 -> "☁"
            51, 53, 55, 56, 57 -> "🌦"
            61, 63, 65, 66, 67, 80, 81, 82 -> "🌧"
            71, 73, 75, 77, 85, 86 -> "❄"
            else -> "⛈"
        }

        "$temp°C · $description" to icon
    } catch (_: Exception) {
        "Hava alınamadı" to "☁"
    }
}
