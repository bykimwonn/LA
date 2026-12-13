package com.btsoftware.launcher.ui.statusbar

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.telephony.TelephonyManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NetworkCell
import androidx.compose.material.icons.filled.SignalWifi4Bar
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.btsoftware.launcher.data.model.BatteryStyle
import com.btsoftware.launcher.data.model.BatteryTelemetry
import com.btsoftware.launcher.data.model.LauncherConfig
import com.btsoftware.launcher.services.BTNotificationService
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Custom top status bar rendered on the home screen after the system bar is
 * hidden. Respects the display cutout (punch-hole) so the clock never lands
 * under the camera on Redmi 14C.
 */
@Composable
fun CustomStatusBar(
    config: LauncherConfig,
    telemetry: BatteryTelemetry,
    modifier: Modifier = Modifier
) {
    val tokens = com.btsoftware.launcher.ui.theme.LocalThemeTokens.current
    val now by produceState(initialValue = System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1_000)
        }
    }
    val clock = remember(now) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now))
    }
    val badges by BTNotificationService.badges.collectAsState()
    val network by rememberNetworkState()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.displayCutout)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left: crisp digital clock + compact notification app dots.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = clock,
                style = TextStyle(
                    color = tokens.onSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.SansSerif,
                    letterSpacing = 0.5.sp,
                    shadow = Shadow(
                        color = Color(0xB3000000),
                        offset = Offset(0f, 1f),
                        blurRadius = 4f
                    )
                )
            )
            if (config.batteryBarEnabled) {
                Spacer(Modifier.width(8.dp))
                NotificationDots(badges = badges, accent = tokens.accent)
            }
        }

        // Right: one frosted glass pill grouping Wi-Fi + battery
        // (design/statusbar-pill.jpg — the picked title-bar direction).
        if (config.batteryBarEnabled) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(tokens.surface.copy(alpha = 0.78f))
                    .border(1.dp, tokens.outline, RoundedCornerShape(50))
                    .padding(horizontal = 9.dp, vertical = 3.dp)
            ) {
                NetworkGlyph(network = network, tint = tokens.onSurface)
                if (config.batteryStyle != BatteryStyle.HIDDEN) {
                    Spacer(Modifier.width(7.dp))
                    if (telemetry.isCharging) {
                        ChargingBolt(size = 10.dp, tint = tokens.accent)
                        Spacer(Modifier.width(3.dp))
                    }
                    Text(
                        text = "${telemetry.percent}%",
                        color = if (telemetry.isCharging || telemetry.percent > 20) {
                            tokens.accent
                        } else {
                            Color(0xFFFFB020)
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Notification dots
// ---------------------------------------------------------------------------

@Composable
private fun NotificationDots(badges: Map<String, Int>, accent: Color) {
    val visible = badges.entries.take(4)
    if (visible.isEmpty()) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        visible.forEach { (pkg, count) ->
            Box(contentAlignment = Alignment.TopEnd) {
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.9f))
                )
                if (count > 1) {
                    Box(
                        Modifier
                            .padding(start = 4.dp, top = 3.dp)
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFF5252))
                    )
                }
                @Suppress("UNUSED_VARIABLE")
                val packageName = pkg
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Network state
// ---------------------------------------------------------------------------

private data class NetworkState(val isWifi: Boolean, val signalLevel: Int, val connected: Boolean)

@Composable
private fun rememberNetworkState(): androidx.compose.runtime.State<NetworkState> {
    val context = LocalContext.current
    return produceState(initialValue = NetworkState(false, 0, false)) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

        // Any failure (missing permission on odd OEM builds, radio off, …)
        // must degrade to the last known state — never crash the launcher.
        fun sample(): NetworkState = runCatching {
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            val level = if (isWifi) {
                val rssi = wifi.connectionInfo.rssi
                if (rssi <= -100) 0
                else if (rssi >= -55) 4
                else ((rssi + 100) * 4 / 45)
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    runCatching { tm.signalStrength?.level ?: 0 }.getOrDefault(0)
                } else {
                    // SignalStrength.getLevel() only entered the public SDK in Q.
                    0
                }
            }
            NetworkState(isWifi, level.coerceIn(0, 4), hasInternet)
        }.getOrElse { value }

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { value = sample() }
            override fun onLost(network: Network) { value = sample() }
            override fun onCapabilitiesChanged(network: Network, nc: NetworkCapabilities) {
                value = sample()
            }
        }
        runCatching { cm.registerDefaultNetworkCallback(callback) }
        value = sample()
        while (true) {
            delay(5_000)
            value = sample()
        }
        try { cm.unregisterNetworkCallback(callback) } catch (_: Exception) {}
    }
}

@Composable
private fun NetworkGlyph(network: NetworkState, tint: Color) {
    if (!network.connected) {
        Icon(
            Icons.Filled.NetworkCell,
            contentDescription = "No network",
            tint = tint.copy(alpha = 0.4f),
            modifier = Modifier.size(14.dp)
        )
        return
    }
    if (network.isWifi) {
        Icon(
            if (network.signalLevel >= 3) Icons.Filled.SignalWifi4Bar else Icons.Filled.Wifi,
            contentDescription = "Wi-Fi",
            tint = tint,
            modifier = Modifier.size(14.dp)
        )
    } else {
        // Cellular bars drawn crisply at any density.
        Canvas(Modifier.size(14.dp)) {
            val barWidth = size.width / 5.5f
            val gap = barWidth * 0.5f
            for (i in 0..3) {
                val active = i < network.signalLevel
                val h = size.height * (0.35f + 0.215f * i)
                drawRoundRect(
                    color = if (active) tint else tint.copy(alpha = 0.25f),
                    topLeft = Offset(i * (barWidth + gap), size.height - h),
                    size = androidx.compose.ui.geometry.Size(barWidth, h),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth / 2f)
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Battery indicator styles
// ---------------------------------------------------------------------------

@Composable
private fun BatteryIndicator(
    style: BatteryStyle,
    telemetry: BatteryTelemetry,
    accent: Color,
    onSurface: Color
) {
    when (style) {
        BatteryStyle.HIDDEN -> Unit

        BatteryStyle.BOLD_NUMERIC_PILL -> {
            val pillColor = when {
                telemetry.isCharging -> Color(0xFF1E7A46)
                telemetry.percent <= 15 -> Color(0xFF8C1D1D)
                else -> Color(0x66000000)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(pillColor)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                if (telemetry.isCharging) {
                    ChargingBolt(size = 11.dp, tint = Color.White)
                    Spacer(Modifier.width(3.dp))
                }
                Text(
                    text = "${telemetry.percent}%",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        BatteryStyle.RING_GAUGE -> {
            Box(contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(22.dp)) {
                    val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    drawCircle(
                        color = onSurface.copy(alpha = 0.18f),
                        radius = size.minDimension / 2 - stroke.width / 2,
                        style = stroke
                    )
                    val sweep = 360f * telemetry.percent / 100f
                    drawArc(
                        color = if (telemetry.isCharging) Color(0xFF3DDC84) else accent,
                        startAngle = -90f,
                        sweepAngle = sweep,
                        useCenter = false,
                        style = stroke
                    )
                }
                if (telemetry.isCharging) {
                    ChargingBolt(size = 9.dp, tint = Color(0xFF3DDC84))
                } else {
                    Text(
                        "${telemetry.percent}",
                        color = onSurface,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        BatteryStyle.MINIMALIST_TEXT -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (telemetry.isCharging) {
                    ChargingBolt(size = 10.dp, tint = accent)
                    Spacer(Modifier.width(2.dp))
                }
                Text(
                    text = "${telemetry.percent}%",
                    color = onSurface.copy(alpha = 0.85f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

/** Tiny charging bolt icon drawn natively (no vector asset needed). */
@Composable
fun ChargingBolt(size: androidx.compose.ui.unit.Dp, tint: Color) {
    val alpha by animateFloatAsState(targetValue = 1f, animationSpec = tween(400), label = "bolt")
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.55f, 0f)
            lineTo(w * 0.15f, h * 0.58f)
            lineTo(w * 0.45f, h * 0.58f)
            lineTo(w * 0.40f, h)
            lineTo(w * 0.85f, h * 0.36f)
            lineTo(w * 0.52f, h * 0.36f)
            close()
        }
        drawPath(path, color = tint.copy(alpha = alpha))
    }
}
