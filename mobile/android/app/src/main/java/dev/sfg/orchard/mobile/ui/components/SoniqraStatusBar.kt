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
import androidx.compose.foundation.border
import dev.sfg.orchard.mobile.ui.theme.LocalAccent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** In-app status strip (system bar hidden): clock, Wi-Fi/data and battery, live. */
@Composable
fun SoniqraStatusBar(modifier: Modifier = Modifier) {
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

    // Everything clustered at the left in one readable pill, a touch higher,
    // so it never covers the profile avatar or the SONIQRA logo on the right.
    Box(modifier.fillMaxWidth().padding(start = 12.dp, top = 6.dp)) {
        Row(
            Modifier
                .background(Color.Black.copy(alpha = 0.88f), RoundedCornerShape(999.dp))
                .border(1.5.dp, LocalAccent.current, RoundedCornerShape(999.dp))
                .padding(horizontal = 14.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(clock, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                buildString {
                    append(network)
                    if (battery >= 0) append("   ").append(if (charging) "⚡" else "").append(battery).append("%")
                },
                color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}
