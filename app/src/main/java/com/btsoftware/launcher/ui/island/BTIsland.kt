package com.btsoftware.launcher.ui.island

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import android.content.Intent
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.btsoftware.launcher.data.model.BatteryTelemetry
import com.btsoftware.launcher.data.model.CallState
import com.btsoftware.launcher.data.model.CallUiState
import com.btsoftware.launcher.data.model.IslandContent
import com.btsoftware.launcher.data.model.IslandState
import com.btsoftware.launcher.data.model.LauncherConfig
import com.btsoftware.launcher.data.model.MediaUiState
import com.btsoftware.launcher.services.MediaHub
import com.btsoftware.launcher.ui.lock.toggleTorch
import com.btsoftware.launcher.ui.statusbar.ChargingBolt
import com.btsoftware.launcher.ui.theme.LocalThemeTokens
import kotlinx.coroutines.delay

private const val AUTO_RELAX_MS = 10_000L

/**
 * BT Island — auto-relaxing "breath" mode dynamic island centred on the
 * front-camera punch-hole cutout.
 *
 * 1. SLEEP     — 54×4.dp hairline halo hugging the cutout (default idle).
 * 2. MINIMAL   — live-activity pill for media / call / charging / alerts.
 * 3. EXPANDED  — interactive control card (tap the pill).
 *
 * After 4.5 s without touch it collapses back to MINIMAL (event pending) or
 * SLEEP. Morphing runs through graphicsLayer + animated size so animation
 * executes in the layout/draw phase without recomposition of the tree.
 */
@Composable
fun BTIsland(
    config: LauncherConfig,
    telemetry: BatteryTelemetry,
    media: MediaUiState,
    call: CallUiState,
    alertMessage: String?,
    onAlertShown: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!config.islandEnabled) return

    val tokens = LocalThemeTokens.current
    var state by remember { mutableStateOf(IslandState.SLEEP) }
    val content = resolveContent(telemetry, media, call, alertMessage)
    var lastTouchMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val scope = rememberCoroutineScope()

    // Auto-relax timer: collapse EXPANDED → MINIMAL/SLEEP after 4.5 s idle.
    LaunchedEffect(state, content) {
        while (true) {
            delay(250)
            val idle = System.currentTimeMillis() - lastTouchMs
            if (state == IslandState.EXPANDED && idle >= AUTO_RELAX_MS) {
                state = if (content != IslandContent.NONE) IslandState.MINIMAL else IslandState.SLEEP
            } else if (state == IslandState.MINIMAL && content == IslandContent.NONE) {
                state = IslandState.SLEEP
            } else if (state == IslandState.SLEEP && content != IslandContent.NONE) {
                state = IslandState.MINIMAL
            }
        }
    }

    // An alert (charge target / thermal) force-expands the island.
    LaunchedEffect(alertMessage) {
        if (alertMessage != null) {
            lastTouchMs = System.currentTimeMillis()
            state = IslandState.EXPANDED
            delay(6_000)
            onAlertShown()
        }
    }

    val expanded = state == IslandState.EXPANDED
    val minimal = state == IslandState.MINIMAL || expanded

    // Elastic spring physics: dampingRatio = 0.82, StiffnessMediumLow.
    // Animated geometry is isolated to this node (layout phase only).
    val widthDp by animateDpAsState(
        targetValue = when {
            expanded -> 320.dp
            minimal -> 172.dp
            else -> 54.dp
        },
        animationSpec = spring(
            dampingRatio = 0.82f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "islandWidth"
    )
    val heightDp by animateDpAsState(
        targetValue = when {
            expanded -> 148.dp
            minimal -> 34.dp
            else -> 22.dp   // always-on idle pill (MIUI-style)
        },
        animationSpec = spring(
            dampingRatio = 0.82f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "islandHeight"
    )
    // Morph alpha/scale in the draw phase — zero recomposition.
    val morphScale by animateFloatAsState(
        targetValue = if (state == IslandState.SLEEP) 0.92f else 1f,
        animationSpec = spring(
            dampingRatio = 0.82f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "islandScale"
    )
    val morphAlpha by animateFloatAsState(
        targetValue = 1f,
        animationSpec = tween(220),
        label = "islandAlpha"
    )

    Box(
        modifier = modifier
            .width(widthDp)
            .height(heightDp)
            .graphicsLayer {
                scaleX = morphScale
                scaleY = morphScale
                alpha = morphAlpha
                // Rounded corners morph without recomposition.
                clip = true
                shape = RoundedCornerShape(percent = 50)
            }
            .pointerInput(Unit) {
                detectTapGestures(onTap = {
                    lastTouchMs = System.currentTimeMillis()
                    // Idle tap now always opens the control panel — the old
                    // logic did nothing unless media/calls were active.
                    state = if (state == IslandState.EXPANDED) {
                        if (content != IslandContent.NONE) IslandState.MINIMAL else IslandState.SLEEP
                    } else IslandState.EXPANDED
                })
            }
            .pointerInput(Unit) {
                // Any touch inside resets the auto-relax countdown.
                while (true) {
                    awaitPointerEventScope { awaitPointerEvent() }
                    lastTouchMs = System.currentTimeMillis()
                }
            }
            .background(Color.Black, RoundedCornerShape(percent = 50))
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    listOf(
                        tokens.accent.copy(alpha = 0.05f),
                        tokens.accent.copy(alpha = 0.55f),
                        tokens.accentAlt.copy(alpha = 0.45f),
                        tokens.accent.copy(alpha = 0.05f)
                    )
                ),
                shape = RoundedCornerShape(percent = 50)
            ),
        contentAlignment = Alignment.Center
    ) {
        when {
            expanded -> ExpandedCard(
                content = content,
                telemetry = telemetry,
                media = media,
                call = call,
                alertMessage = alertMessage,
                accent = tokens.accent,
                accentAlt = tokens.accentAlt,
                onSurface = tokens.onSurface,
                onTouch = { lastTouchMs = System.currentTimeMillis() }
            )
            minimal -> MinimalPill(
                content = content,
                telemetry = telemetry,
                media = media,
                accent = tokens.accent,
                onSurface = tokens.onSurface
            )
            else -> IdleWaveform(accent = tokens.accent)
        }
    }
}

/**
 * Always-on idle state: a compact black pill with four gently animated
 * waveform bars so the island reads as a live, working element (matching
 * the reference MIUI media island) instead of a grey hairline glitch.
 */
@Composable
private fun IdleWaveform(accent: Color) {
    var phase by remember { mutableStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            phase += 0.06f
            if (phase > 1f) phase -= 1f
            delay(40)
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.5.dp)
    ) {
        repeat(4) { i ->
            val wave = Math.abs(
                Math.sin((phase + i * 0.25) * 2.0 * Math.PI)
            ).toFloat()
            val barH = 4f + 9f * wave
            Box(
                Modifier
                    .width(3.dp)
                    .height(barH.dp)
                    .clip(RoundedCornerShape(50))
                    .background(accent.copy(alpha = 0.9f))
            )
        }
    }
}

// ---------------------------------------------------------------------------
// State resolution (priority: alert > call > media > charging > thermal)
// ---------------------------------------------------------------------------

private fun resolveContent(
    telemetry: BatteryTelemetry,
    media: MediaUiState,
    call: CallUiState,
    alert: String?
): IslandContent = when {
    alert != null -> IslandContent.ALERT
    call.state == CallState.RINGING || call.state == CallState.OFFHOOK -> IslandContent.CALL
    media.hasSession -> IslandContent.MEDIA
    telemetry.isCharging -> IslandContent.CHARGING
    telemetry.temperatureC > 42f -> IslandContent.THERMAL
    else -> IslandContent.NONE
}

// ---------------------------------------------------------------------------
// SLEEP — 54×4 hairline halo
// ---------------------------------------------------------------------------

@Composable
private fun HairlineHalo(accent: Color) {
    Canvas(Modifier.fillMaxSize()) {
        val h = size.height
        drawRoundRect(
            brush = Brush.horizontalGradient(
                listOf(
                    Color.Transparent,
                    accent.copy(alpha = 0.75f),
                    Color.White.copy(alpha = 0.9f),
                    accent.copy(alpha = 0.75f),
                    Color.Transparent
                )
            ),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(h / 2f)
        )
    }
}

// ---------------------------------------------------------------------------
// MINIMAL — live activity pill
// ---------------------------------------------------------------------------

@Composable
private fun MinimalPill(
    content: IslandContent,
    telemetry: BatteryTelemetry,
    media: MediaUiState,
    accent: Color,
    onSurface: Color
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        when (content) {
            IslandContent.MEDIA -> {
                MediaArt(media, size = 22.dp)
                MiniAudioBars(playing = media.isPlaying, accent = accent)
                Column(Modifier.weight(1f)) {
                    Text(
                        media.title,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        media.artist,
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 9.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    if (media.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
            IslandContent.CALL -> {
                Box(
                    Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFF5252))
                )
                Text(
                    "BT Phone",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "TAP",
                    color = accent,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
            IslandContent.CHARGING, IslandContent.THERMAL, IslandContent.ALERT -> {
                ChargingBolt(size = 14.dp, tint = if (content == IslandContent.CHARGING) Color(0xFF3DDC84) else Color(0xFFFFB300))
                Text(
                    text = when (content) {
                        IslandContent.ALERT -> "ALERT"
                        IslandContent.THERMAL -> "HOT ${telemetry.temperatureC.toInt()}°C"
                        else -> "${telemetry.percent}% • ${telemetry.chargingWattageText}"
                    },
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1
                )
            }
            IslandContent.NONE -> Unit
        }
    }
}

// ---------------------------------------------------------------------------
// EXPANDED — interactive control card
// ---------------------------------------------------------------------------

@Composable
private fun ExpandedCard(
    content: IslandContent,
    telemetry: BatteryTelemetry,
    media: MediaUiState,
    call: CallUiState,
    alertMessage: String?,
    accent: Color,
    accentAlt: Color,
    onSurface: Color,
    onTouch: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        when (content) {
            IslandContent.NONE -> {
                // Full control panel: clock + date + battery, quick system
                // controls (flashlight / Wi-Fi / Bluetooth / volume / settings
                // through the system apps) and a slim transport whenever a
                // media session exists.
                var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(Unit) {
                    while (true) {
                        nowMs = System.currentTimeMillis()
                        delay(1_000)
                    }
                }
                val timeText = remember(nowMs) {
                    java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)
                        .format(java.util.Date(nowMs))
                }
                val dateText = remember(nowMs) {
                    java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM)
                        .format(java.util.Date(nowMs))
                }
                val context = LocalContext.current
                val audio = remember {
                    context.getSystemService(android.media.AudioManager::class.java)
                }
                var torchOn by remember { mutableStateOf(false) }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Text(
                            timeText,
                            color = Color.White,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            dateText,
                            color = Color.White.copy(alpha = 0.6f),
                            fontSize = 10.sp
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.1f))
                            .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(50))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            "${telemetry.percent}%",
                            color = accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    IslandQuickButton(
                        active = torchOn,
                        activeTint = Color(0xFFFFD54F),
                        contentDescription = "Flashlight",
                        onClick = {
                            torchOn = !torchOn
                            toggleTorch(context, torchOn)
                        }
                    ) { tint ->
                        Icon(
                            if (torchOn) Icons.Filled.FlashlightOn else Icons.Filled.FlashlightOff,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IslandQuickButton(
                        active = false,
                        activeTint = accent,
                        contentDescription = "Wi-Fi settings",
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)
                                )
                            }
                        }
                    ) { tint ->
                        Icon(Icons.Filled.Wifi, null, tint = tint, modifier = Modifier.size(18.dp))
                    }
                    IslandQuickButton(
                        active = false,
                        activeTint = accent,
                        contentDescription = "Bluetooth settings",
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)
                                )
                            }
                        }
                    ) { tint ->
                        Icon(Icons.Filled.Bluetooth, null, tint = tint, modifier = Modifier.size(18.dp))
                    }
                    IslandQuickButton(
                        active = false,
                        activeTint = accent,
                        contentDescription = "Volume down",
                        onClick = {
                            runCatching {
                                audio?.adjustStreamVolume(
                                    android.media.AudioManager.STREAM_MUSIC,
                                    android.media.AudioManager.ADJUST_LOWER,
                                    0
                                )
                            }
                        }
                    ) { tint ->
                        Icon(Icons.Filled.VolumeDown, null, tint = tint, modifier = Modifier.size(18.dp))
                    }
                    IslandQuickButton(
                        active = false,
                        activeTint = accent,
                        contentDescription = "Volume up",
                        onClick = {
                            runCatching {
                                audio?.adjustStreamVolume(
                                    android.media.AudioManager.STREAM_MUSIC,
                                    android.media.AudioManager.ADJUST_RAISE,
                                    0
                                )
                            }
                        }
                    ) { tint ->
                        Icon(Icons.Filled.VolumeUp, null, tint = tint, modifier = Modifier.size(18.dp))
                    }
                    IslandQuickButton(
                        active = false,
                        activeTint = accent,
                        contentDescription = "System settings",
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
                            }
                        }
                    ) { tint ->
                        Icon(Icons.Filled.Settings, null, tint = tint, modifier = Modifier.size(18.dp))
                    }
                }

                if (media.hasSession) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            Icons.Filled.SkipPrevious,
                            contentDescription = "Previous",
                            tint = Color.White,
                            modifier = Modifier
                                .size(24.dp)
                                .clickable { onTouch(); MediaHub.previous() }
                        )
                        Box(
                            Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(accent)
                                .clickable { onTouch(); MediaHub.playPause() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (media.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = "Play/Pause",
                                tint = Color.Black,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        Icon(
                            Icons.Filled.SkipNext,
                            contentDescription = "Next",
                            tint = Color.White,
                            modifier = Modifier
                                .size(24.dp)
                                .clickable { onTouch(); MediaHub.next() }
                        )
                    }
                }
            }
            IslandContent.MEDIA -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MediaArt(media, size = 40.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            media.title.ifEmpty { "Unknown track" },
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            media.artist.ifEmpty { media.appLabel },
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    MiniAudioBars(playing = media.isPlaying, accent = accent)
                }
                // Seek bar
                MediaProgress(media = media, accent = accent, onSeek = { MediaHub.seekTo(it) })
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { onTouch(); MediaHub.previous() }) {
                        Icon(Icons.Filled.SkipPrevious, "Previous", tint = Color.White)
                    }
                    Box(
                        Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(accent)
                            .pointerInput(Unit) {
                                detectTapGestures(onTap = { onTouch(); MediaHub.playPause() })
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (media.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = Color.Black,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(onClick = { onTouch(); MediaHub.next() }) {
                        Icon(Icons.Filled.SkipNext, "Next", tint = Color.White)
                    }
                }
            }

            IslandContent.CHARGING -> {
                Text(
                    "CHARGING",
                    color = accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 2.sp
                )
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        "${telemetry.percent}%",
                        color = Color.White,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        telemetry.chargingWattageText,
                        color = Color(0xFF3DDC84),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(bottom = 5.dp)
                    )
                }
                Text(
                    "${telemetry.voltageMv} mV  •  ${telemetry.currentMa} mA  •  " +
                        "${telemetry.temperatureC.toInt()}°C  •  target ${telemetry.targetPercent}%",
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
                ChargingProgressBar(percent = telemetry.percent, target = telemetry.targetPercent, accent = accent)
            }

            IslandContent.ALERT, IslandContent.THERMAL -> {
                Text(
                    if (content == IslandContent.ALERT) "TARGET CHARGE REACHED" else "THERMAL WARNING",
                    color = Color(0xFFFFB300),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp
                )
                Text(
                    alertMessage
                        ?: "Device at ${telemetry.temperatureC.toInt()}°C — heavy load detected.",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    if (content == IslandContent.ALERT) "Unplug the charger to protect battery health."
                    else "Close heavy apps or remove the case.",
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 11.sp
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFFFFB300))
                        .pointerInput(Unit) { detectTapGestures(onTap = { onTouch() }) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "DISMISS",
                        color = Color.Black,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp
                    )
                }
            }

            IslandContent.CALL -> {
                Text(
                    if (call.state == CallState.RINGING) "INCOMING CALL" else "IN CALL",
                    color = Color(0xFFFF5252),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp
                )
                Text(
                    call.number.ifEmpty { "BT Phone" },
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier
                            .weight(1f)
                            .height(32.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFF2A2D36))
                            .pointerInput(Unit) { detectTapGestures(onTap = { onTouch() }) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("MUTE", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(32.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFFFF5252))
                            .pointerInput(Unit) { detectTapGestures(onTap = { onTouch() }) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("OPEN BT PHONE", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Shared bits
// ---------------------------------------------------------------------------

@Composable
private fun MediaArt(media: MediaUiState, size: androidx.compose.ui.unit.Dp) {
    val art = media.albumArt
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF262A33)),
        contentAlignment = Alignment.Center
    ) {
        if (art != null) {
            androidx.compose.foundation.Image(
                bitmap = art,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Text("♪", color = Color.White.copy(alpha = 0.7f), fontSize = (size.value / 1.8f).sp)
        }
    }
}

/** Animated mini audio bars for the live-activity pill. */
@Composable
fun MiniAudioBars(playing: Boolean, accent: Color) {
    val levels = remember { listOf(0.5f, 0.9f, 0.65f, 0.8f) }
    var phase by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    LaunchedEffect(playing) {
        while (playing) {
            phase = (phase + 0.14f) % (Math.PI.toFloat() * 2)
            delay(90)
        }
    }
    Row(
        modifier = Modifier.height(14.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        levels.forEachIndexed { i, base ->
            val h = if (playing) {
                (base * (0.55f + 0.45f * kotlin.math.sin(phase + i))).coerceIn(0.15f, 1f)
            } else 0.2f
            Box(
                Modifier
                    .width(3.dp)
                    .fillMaxHeight(h)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accent)
            )
        }
    }
}

@Composable
private fun MediaProgress(media: MediaUiState, accent: Color, onSeek: (Long) -> Unit) {
    val progress = if (media.durationMs > 0) {
        media.positionMs.toFloat() / media.durationMs.toFloat()
    } else 0f
    Column {
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.18f))
                .pointerInput(media.durationMs) {
                    detectTapGestures { offset ->
                        if (media.durationMs > 0) {
                            val pct = offset.x / size.width.toFloat()
                            onSeek((pct * media.durationMs).toLong())
                        }
                    }
                }
        ) {
            Box(
                Modifier
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(accent, RoundedCornerShape(2.dp))
            )
        }
        Spacer(Modifier.height(2.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                formatMs(media.positionMs),
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 8.sp,
                fontFamily = FontFamily.Monospace
            )
            Text(
                formatMs(media.durationMs),
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 8.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
private fun ChargingProgressBar(percent: Int, target: Int, accent: Color) {
    val fill by animateFloatAsState(
        targetValue = percent / 100f,
        animationSpec = tween(500),
        label = "chargeFill"
    )
    Box(
        Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(Color.White.copy(alpha = 0.15f))
    ) {
        Box(
            Modifier
                .fillMaxWidth(fill.coerceIn(0f, 1f))
                .fillMaxHeight()
                .background(
                    Brush.horizontalGradient(
                        listOf(accent, Color(0xFF3DDC84))
                    ),
                    RoundedCornerShape(3.dp)
                )
        )
        // Target charge-level marker (e.g. 85%).
        val markerFraction = (target.coerceIn(75, 100) - 75) / 25f
        Box(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth(markerFraction.coerceIn(0.02f, 1f))
                .fillMaxHeight()
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .width(2.dp)
                    .fillMaxHeight(0.9f)
                    .background(Color.White.copy(alpha = 0.85f))
            )
        }
    }
}

@Composable
private fun IslandQuickButton(
    active: Boolean,
    activeTint: Color,
    contentDescription: String,
    onClick: () -> Unit,
    icon: @Composable (tint: Color) -> Unit
) {
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(
                if (active) activeTint.copy(alpha = 0.2f)
                else Color.White.copy(alpha = 0.1f)
            )
            .border(
                1.dp,
                if (active) activeTint.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.22f),
                CircleShape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        icon(if (active) activeTint else Color.White)
    }
}

private fun formatMs(ms: Long): String {
    if (ms <= 0) return "0:00"
    val totalSec = ms / 1000
    val m = totalSec / 60
    val s = totalSec % 60
    return "$m:${s.toString().padStart(2, '0')}"
}
