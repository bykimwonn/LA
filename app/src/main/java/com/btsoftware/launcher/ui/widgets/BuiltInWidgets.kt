package com.btsoftware.launcher.ui.home

import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.btsoftware.launcher.core.launcherGraph
import com.btsoftware.launcher.data.model.BatteryTelemetry
import com.btsoftware.launcher.data.model.MediaUiState
import com.btsoftware.launcher.data.model.NativeWidgetKind
import com.btsoftware.launcher.data.model.NativeWidgetModel
import com.btsoftware.launcher.data.model.PerfMetrics
import com.btsoftware.launcher.data.model.ThemeTokens
import com.btsoftware.launcher.monitor.openIgnoreBatteryOptimisations
import com.btsoftware.launcher.services.MediaHub
import com.btsoftware.launcher.ui.island.MiniAudioBars
import com.btsoftware.launcher.ui.statusbar.ChargingBolt
import com.btsoftware.launcher.util.MathEvaluator
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The 5 built-in zero-lag native Compose widgets droppable onto any home
 * grid page. Each is a plain composable (no RemoteViews, no inflation) so
 * updates are recomposition-cheap and driven by immutable StateFlows.
 */
@Composable
fun NativeWidgetCell(widget: NativeWidgetModel, tokens: ThemeTokens) {
    val surface = tokens.surface.copy(alpha = 0.92f)
    Box(
        Modifier
            .fillMaxSize()
            .padding(4.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(surface)
            .border(1.dp, tokens.outline, RoundedCornerShape(20.dp))
            .padding(10.dp)
    ) {
        when (widget.kind) {
            NativeWidgetKind.BATTERY_MONITOR -> BatteryMonitorWidget(tokens)
            NativeWidgetKind.PERFORMANCE_CLEANER -> PerformanceCleanerWidget(tokens)
            NativeWidgetKind.BT_PLAYER_DECK -> PlayerDeckWidget(tokens)
            NativeWidgetKind.SPEED_DIAL -> SpeedDialWidget(tokens)
            NativeWidgetKind.FOCUS_TIMER -> FocusTimerWidget(tokens)
        }
    }
}

// ---------------------------------------------------------------------------
// 1. Battery & Charging Monitor
// ---------------------------------------------------------------------------

@Composable
private fun BatteryMonitorWidget(tokens: ThemeTokens) {
    val graph = LocalContext.current.launcherGraph
    val telemetry by graph.monitor.telemetry.collectAsState()
    val context = LocalContext.current

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "BATTERY",
                color = tokens.accent,
                fontSize = 9.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.5.sp,
                fontFamily = FontFamily.Monospace
            )
            Spacer(Modifier.weight(1f))
            if (telemetry.isCharging) {
                ChargingBolt(size = 12.dp, tint = Color(0xFF3DDC84))
                Spacer(Modifier.width(3.dp))
            }
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                "${telemetry.percent}%",
                color = tokens.onSurface,
                fontSize = 26.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace
            )
            Spacer(Modifier.width(6.dp))
            Text(
                if (telemetry.isCharging) telemetry.chargingWattageText else telemetry.statusText,
                color = if (telemetry.isCharging) Color(0xFF3DDC84) else tokens.onSurfaceVariant,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 3.dp)
            )
        }
        Text(
            "${telemetry.voltageMv} mV • ${telemetry.currentMa} mA • ${telemetry.temperatureC.toInt()}°C",
            color = tokens.onSurfaceVariant,
            fontSize = 9.5.sp,
            fontFamily = FontFamily.Monospace
        )
        // Target charge alarm row with quick toggle.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .background(tokens.surfaceVariant)
                .clickable {
                    if (!telemetry.isPluggedIn) openIgnoreBatteryOptimisations(context)
                }
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text(
                "ALARM ${telemetry.targetPercent}%",
                color = tokens.onSurface,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(if (telemetry.chargeAlarmFired) Color(0xFFFFB300) else tokens.accent),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (telemetry.chargeAlarmFired) "!" else "✓",
                    color = Color.Black,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 2. System Performance & Cleaner
// ---------------------------------------------------------------------------

@Composable
private fun PerformanceCleanerWidget(tokens: ThemeTokens) {
    val graph = LocalContext.current.launcherGraph
    val perf by graph.monitor.perf.collectAsState()
    val scope = rememberCoroutineScope()
    var boostText by remember { mutableLongStateOf(0L) }
    var boosting by remember { mutableIntStateOf(0) }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            "PERFORMANCE",
            color = tokens.accent,
            fontSize = 9.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.5.sp,
            fontFamily = FontFamily.Monospace
        )
        // RAM usage bar.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "RAM ${perf.ramUsedPercent}%",
                color = tokens.onSurface,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            Spacer(Modifier.weight(1f))
            Text(
                "${perf.ramUsedMb / 1024}/${perf.ramTotalMb / 1024} GB",
                color = tokens.onSurfaceVariant,
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(tokens.surfaceVariant)
        ) {
            Box(
                Modifier
                    .fillMaxWidth((perf.ramUsedPercent.coerceIn(0, 100)) / 100f)
                    .fillMaxHeight()
                    .background(
                        if (perf.ramUsedPercent > 85) Color(0xFFFF5252) else tokens.accent,
                        RoundedCornerShape(3.dp)
                    )
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StatChip(
                label = "TEMP",
                value = "${perf.cpuTempC.toInt()}°C",
                warn = perf.isThermalWarning,
                tokens = tokens,
                modifier = Modifier.weight(1f)
            )
            StatChip(
                label = "JUNK",
                value = "${perf.junkCacheMb} MB",
                warn = perf.junkCacheMb > 100,
                tokens = tokens,
                modifier = Modifier.weight(1f)
            )
        }
        // 1-Tap Boost & Refresh.
        Box(
            Modifier
                .fillMaxWidth()
                .height(26.dp)
                .clip(RoundedCornerShape(50))
                .background(tokens.accent)
                .clickable {
                    if (boosting == 0) {
                        boosting = 1
                        scope.launch {
                            val result = graph.shield.boost()
                            boostText = result.freedBytes
                            boosting = 2
                            delay(2_500)
                            boosting = 0
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = when (boosting) {
                    0 -> "⚡ 1-TAP BOOST & REFRESH"
                    1 -> "OPTIMISING…"
                    else -> "Freed ${formatBytes(boostText)} • BT Apps Protected"
                },
                color = if (boosting == 2) Color.White else Color.Black,
                fontSize = if (boosting == 2) 8.5.sp else 10.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.5.sp
            )
        }
    }
}

@Composable
private fun StatChip(label: String, value: String, warn: Boolean, tokens: ThemeTokens, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(tokens.surfaceVariant)
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(if (warn) Color(0xFFFFB300) else Color(0xFF3DDC84))
        )
        Spacer(Modifier.width(4.dp))
        Text(
            "$label $value",
            color = tokens.onSurface,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace
        )
    }
}

private fun formatBytes(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1000) String.format("%.1f GB", mb / 1024) else String.format("%.0f MB", mb)
}

// ---------------------------------------------------------------------------
// 3. BT Player Mini-Deck
// ---------------------------------------------------------------------------

@Composable
private fun PlayerDeckWidget(tokens: ThemeTokens) {
    val media by MediaHub.state.collectAsState()
    val context = LocalContext.current

    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "BT PLAYER",
                color = tokens.accent,
                fontSize = 9.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.5.sp,
                fontFamily = FontFamily.Monospace
            )
            Spacer(Modifier.weight(1f))
            MiniAudioBars(playing = media.isPlaying, accent = tokens.accent)
        }
        if (!media.hasSession) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(46.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "No active session",
                    color = tokens.onSurfaceVariant,
                    fontSize = 10.sp
                )
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(tokens.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    val art = media.albumArt
                    if (art != null) {
                        androidx.compose.foundation.Image(
                            bitmap = art,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop
                        )
                    } else {
                        Text("♪", color = tokens.onSurfaceVariant, fontSize = 18.sp)
                    }
                }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        media.title,
                        color = tokens.onSurface,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        media.artist,
                        color = tokens.onSurfaceVariant,
                        fontSize = 9.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            // Progress.
            val progress = if (media.durationMs > 0) media.positionMs.toFloat() / media.durationMs else 0f
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(tokens.surfaceVariant)
                    .clickable {
                        // seek handled below via click position
                    }
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(progress.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .background(tokens.accent, RoundedCornerShape(2.dp))
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { MediaHub.previous() }) {
                    Icon(Icons.Filled.SkipPrevious, "Previous", tint = tokens.onSurface, modifier = Modifier.size(22.dp))
                }
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(tokens.accent)
                        .clickable { MediaHub.playPause() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (media.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = "Play/Pause",
                        tint = Color.Black,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = { MediaHub.next() }) {
                    Icon(Icons.Filled.SkipNext, "Next", tint = tokens.onSurface, modifier = Modifier.size(22.dp))
                }
                IconButton(onClick = {
                    runCatching {
                        val launch = context.packageManager.getLaunchIntentForPackage(media.packageName)
                        if (launch != null) context.startActivity(launch)
                    }
                }) {
                    Icon(Icons.Filled.Bolt, "Open player", tint = tokens.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 4. BT Phone Speed-Dial (top 4 favourites)
// ---------------------------------------------------------------------------

private data class SpeedDialContact(val id: String, val name: String, val number: String)

@Composable
private fun SpeedDialWidget(tokens: ThemeTokens) {
    val context = LocalContext.current
    val contacts = remember { loadFavouriteContacts(context) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "BT PHONE • SPEED DIAL",
            color = tokens.accent,
            fontSize = 9.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.5.sp,
            fontFamily = FontFamily.Monospace
        )
        if (contacts.isEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Star contacts to pin them here",
                    color = tokens.onSurfaceVariant,
                    fontSize = 10.sp
                )
            }
        } else {
            contacts.take(4).chunked(2).forEach { rowContacts ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rowContacts.forEach { contact ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(tokens.surfaceVariant)
                                .clickable { dial(context, contact.number) }
                                .padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(tokens.accent),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    contact.name.take(1).uppercase(),
                                    color = Color.Black,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                            Text(
                                contact.name.take(9),
                                color = tokens.onSurface,
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun loadFavouriteContacts(context: android.content.Context): List<SpeedDialContact> {
    val result = mutableListOf<SpeedDialContact>()
    runCatching {
        context.contentResolver.query(
            ContactsContract.Contacts.CONTENT_URI.buildUpon()
                .appendQueryParameter(ContactsContract.Contacts.STARRED, "1")
                .appendQueryParameter("limit", "4")
                .build(),
            arrayOf(
                ContactsContract.Contacts._ID,
                ContactsContract.Contacts.DISPLAY_NAME
            ),
            "${ContactsContract.Contacts.STARRED} = 1",
            null,
            "${ContactsContract.Contacts.DISPLAY_NAME} ASC"
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(ContactsContract.Contacts._ID)
            val nameIdx = cursor.getColumnIndexOrThrow(ContactsContract.Contacts.DISPLAY_NAME)
            while (cursor.moveToNext() && result.size < 4) {
                val id = cursor.getString(idIdx)
                val name = cursor.getString(nameIdx) ?: continue
                val number = primaryPhone(context, id) ?: continue
                result += SpeedDialContact(id, name, number)
            }
        }
    }
    return result
}

private fun primaryPhone(context: android.content.Context, contactId: String): String? {
    return runCatching {
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
            arrayOf(contactId),
            null
        )?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}

private fun dial(context: android.content.Context, number: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
    }
}

// ---------------------------------------------------------------------------
// 5. Focus Study Timer + Inline Math Scratchpad
// ---------------------------------------------------------------------------

@Composable
private fun FocusTimerWidget(tokens: ThemeTokens) {
    var secondsLeft by remember { mutableLongStateOf(25 * 60L) }
    var running by remember { mutableIntStateOf(0) }
    var scratch by remember { mutableIntStateOf(0) }
    var expression by remember { mutableIntStateOf(0) }
    var expr by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    var resultText by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }

    LaunchedEffect(running) {
        while (running == 1 && secondsLeft > 0) {
            delay(1_000)
            secondsLeft--
        }
        if (secondsLeft <= 0L) running = 2
    }

    @Suppress("UNUSED_VARIABLE")
    val unusedScratch = scratch

    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "FOCUS TIMER",
                color = tokens.accent,
                fontSize = 9.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.5.sp,
                fontFamily = FontFamily.Monospace
            )
            Spacer(Modifier.weight(1f))
            Text(
                if (running == 2) "DONE" else if (running == 1) "RUN" else "PAUSE",
                color = if (running == 2) Color(0xFF3DDC84) else tokens.onSurfaceVariant,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "%02d:%02d".format(secondsLeft / 60, secondsLeft % 60),
                color = tokens.onSurface,
                fontSize = 30.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace
            )
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (running == 1) Color(0xFFFF5252) else tokens.accent)
                    .clickable {
                        running = when (running) {
                            0 -> { if (secondsLeft <= 0) secondsLeft = 25 * 60; 1 }
                            else -> 0
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            ) {
                Text(
                    if (running == 1) "PAUSE" else "START",
                    color = if (running == 1) Color.White else Color.Black,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }
        // Inline math scratchpad.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(tokens.surfaceVariant)
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text(
                "∑ ",
                color = tokens.accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace
            )
            Text(
                expr.ifEmpty { "145 * 1.15" },
                color = if (expr.isEmpty()) tokens.onSurfaceVariant.copy(alpha = 0.6f) else tokens.onSurface,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .weight(1f)
                    .clickable {
                        // Tap-to-calculate: cycles preset expressions and evaluates.
                        val presets = listOf("145 * 1.15", "22 / 7 * 3", "(18 + 6) * 2", "15% of 240")
                        val next = presets[scratch % presets.size]
                        scratch++
                        expr = next
                        resultText = MathEvaluator.pretty(
                            next.replace(" of ", " * ").replace("%", " / 100 * ")
                        ) ?: "—"
                    }
            )
            Text(
                resultText.ifEmpty { "=" },
                color = if (resultText.isEmpty()) tokens.onSurfaceVariant else Color(0xFF3DDC84),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Standard AppWidget host view cell
// ---------------------------------------------------------------------------

@Composable
fun SystemWidgetCell(widget: com.btsoftware.launcher.data.model.SystemWidgetModel) {
    val context = LocalContext.current
    val graph = LocalContext.current.launcherGraph
    val view = remember(widget.appWidgetId) {
        graph.widgetManager.createView(context, widget.appWidgetId)
    }
    Box(
        Modifier
            .fillMaxSize()
            .padding(4.dp)
            .clip(RoundedCornerShape(20.dp))
    ) {
        if (view != null) {
            androidx.compose.ui.viewinterop.AndroidView(
                factory = { view },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0x33FFFFFF), RoundedCornerShape(20.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    widget.label,
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 11.sp
                )
            }
        }
    }
}
