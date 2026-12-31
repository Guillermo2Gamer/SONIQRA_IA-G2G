package dev.sfg.orchard.mobile.ui.components

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.BatteryManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.widthIn
import android.graphics.Rect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * In-app status strip (system bar hidden): clock, Wi-Fi/data and battery, live.
 *
 * Portrait integrates the mini island into this same pill — clock, network
 * and battery on the left, cover/title/download on the right, one outline —
 * so the island never covers the status information. Without a track (or in
 * landscape, where the caller passes no island) it is just the status pill.
 */
@Composable
fun SoniqraStatusBar(
    modifier: Modifier = Modifier,
    islandTitle: String? = null,
    islandArtworkUrl: String = "",
    islandDownloadProgress: Float? = null,
    islandIsPlaying: Boolean = false,
    onIslandClick: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var clock by remember { mutableStateOf("") }
    var battery by remember { mutableStateOf(-1) }
    var charging by remember { mutableStateOf(false) }
    var network by remember { mutableStateOf("Sin conexión") }

    LaunchedEffect(Unit) {
        val fmt = DateTimeFormatter.ofPattern("h:mm a")
        while (true) {
            clock = LocalTime.now().format(fmt).uppercase()
            delay(1_000)
        }
    }
    DisposableEffect(context) {
        fun updateBattery(intent: Intent?) {
            if (intent == null) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level >= 0 && scale > 0) battery = level * 100 / scale
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) = updateBattery(intent)
        }
        updateBattery(context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED)))

        val cm = context.getSystemService(ConnectivityManager::class.java)
        fun updateNetwork() {
            val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
            network = when {
                caps == null -> "Sin conexión"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> {
                    val s = if (android.os.Build.VERSION.SDK_INT >= 29) caps.signalStrength else Int.MIN_VALUE
                    val bars = when {
                        s == Int.MIN_VALUE -> "WiFi"
                        s >= -55 -> "WiFi ▂▄▆█"
                        s >= -66 -> "WiFi ▂▄▆"
                        s >= -77 -> "WiFi ▂▄"
                        else -> "WiFi ▂"
                    }
                    bars
                }
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Datos ▂▄▆"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                else -> "Conectado"
            }
        }
        updateNetwork()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(n: Network) = updateNetwork()
            override fun onLost(n: Network) = updateNetwork()
            override fun onCapabilitiesChanged(n: Network, c: NetworkCapabilities) = updateNetwork()
        }
        runCatching {
            cm?.registerNetworkCallback(
                NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(),
                callback,
            )
        }
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
            runCatching { cm?.unregisterNetworkCallback(callback) }
        }
    }

    // One single pill: status clustered at the left, mini island integrated
    // at the right of the same pill when present. Nothing is stacked, so the
    // island can never cover the clock, Wi-Fi/data or battery. The camera
    // cutout is respected: status text ends before it and island text starts
    // after it, so no text ever sits under the camera/notch.
    val hasIsland = islandTitle != null
    val view = LocalView.current
    val density = LocalDensity.current
    var cutout by remember { mutableStateOf<Rect?>(null) }
    DisposableEffect(view) {
        fun readCutout() {
            cutout = view.rootWindowInsets?.displayCutout?.boundingRects
                ?.firstOrNull { it.width() > 0 && it.top < 220 && it.bottom > 0 }
        }
        readCutout()
        val listener = android.view.View.OnApplyWindowInsetsListener { _, insets ->
            cutout = insets.displayCutout?.boundingRects
                ?.firstOrNull { it.width() > 0 && it.top < 220 && it.bottom > 0 }
            insets
        }
        view.setOnApplyWindowInsetsListener(listener)
        onDispose { view.setOnApplyWindowInsetsListener(null) }
    }
    // Cutout edges in dp from the screen's left edge (pill starts at 12dp).
    val cutoutLeftDp = cutout?.let { with(density) { it.left.toDp() } }
    val cutoutRightDp = cutout?.let { with(density) { it.right.toDp() } }
    var statusWidthDp by remember { mutableStateOf(0.dp) }
    Box(modifier.fillMaxWidth().padding(start = 12.dp, end = 10.dp, top = 6.dp)) {
        Box(
            Modifier
                // Compact: the pill wraps its content instead of spanning
                // the screen, so it never covers the search bar or headers.
                .widthIn(max = 560.dp)
                .height(34.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color.Black.copy(alpha = 0.45f))
                // The whole pill is the tap target (clock / Wi-Fi / battery
                // included), not just the island part.
                .then(
                    if (onIslandClick != null) Modifier.clickable(onClick = onIslandClick)
                    else Modifier,
                ),
        ) {
            IslandPillOutline(islandDownloadProgress, Modifier.matchParentSize())
            // Status, left of the camera. Capped so it can never run under it.
            Row(
                Modifier
                    .align(Alignment.CenterStart)
                    .then(
                        if (hasIsland && cutoutLeftDp != null) {
                            Modifier.widthIn(max = (cutoutLeftDp - 12.dp - 20.dp).coerceAtLeast(90.dp))
                        } else {
                            Modifier
                        },
                    )
                    .onSizeChanged { statusWidthDp = with(density) { it.width.toDp() } }
                    .padding(start = 14.dp, end = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(if (hasIsland) 9.dp else 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    clock, color = Color.White,
                    fontSize = if (hasIsland) 13.sp else 14.sp,
                    fontWeight = FontWeight.ExtraBold, maxLines = 1,
                )
                Text(
                    buildString {
                        append(network)
                        if (battery >= 0) append("  ").append(if (charging) "⚡" else "").append(battery).append("%")
                    },
                    color = Color.White,
                    fontSize = if (hasIsland) 13.sp else 14.sp,
                    fontWeight = FontWeight.ExtraBold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (islandTitle != null) {
                // Island starts after the status AND after the camera cutout,
                // whichever ends later; its title ellipsizes in what remains.
                val islandStart = maxOf(
                    statusWidthDp + 14.dp,
                    (cutoutRightDp ?: 0.dp) - 12.dp + 10.dp,
                )
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = islandStart - 7.dp)
                        .width(1.dp).height(18.dp)
                        .background(Color.White.copy(alpha = 0.28f)),
                )
                MiniIslandContent(
                    title = islandTitle,
                    artworkUrl = islandArtworkUrl,
                    downloadProgress = islandDownloadProgress,
                    isPlaying = islandIsPlaying,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .widthIn(max = 300.dp)
                        .padding(start = islandStart, end = 12.dp),
                )
            }
        }
    }
}
