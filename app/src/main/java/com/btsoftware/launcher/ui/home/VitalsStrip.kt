package com.btsoftware.launcher.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.btsoftware.launcher.data.model.BatteryTelemetry
import com.btsoftware.launcher.data.model.PerfMetrics
import com.btsoftware.launcher.data.model.ThemeTokens
import kotlin.math.roundToInt

/**
 * BT Graphite vitals readout — a slim live strip (device temp · RAM · charge)
 * that sits directly above the search pill.
 *
 * Performance contract: this composable never starts its own timer or polling
 * loop. Values arrive from the monitor's StateFlows (5 s cadence, paused when
 * the launcher is backgrounded), so recomposition is text-only and bounded.
 */
@Composable
fun VitalsStrip(
    telemetry: BatteryTelemetry,
    perf: PerfMetrics,
    tokens: ThemeTokens,
    modifier: Modifier = Modifier
) {
    // Device temp: hottest of CPU/battery sensors — the number that matters.
    val tempC = maxOf(perf.cpuTempC, perf.batteryTempC, telemetry.temperatureC)
    val hot = tempC >= 42f || perf.isThermalWarning
    val tempColor = if (hot) {
        com.btsoftware.launcher.ui.theme.Palette.Amber
    } else {
        tokens.accent
    }

    val baseStyle = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        shadow = Shadow(
            color = Color(0xA0000000),
            offset = Offset(0f, 1f),
            blurRadius = 4f
        )
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .wrapContentWidth(Alignment.CenterHorizontally)
            .clip(RoundedCornerShape(50))
            .background(tokens.surface.copy(alpha = 0.72f))
            .border(1.dp, tokens.outline, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "${tempC.roundToInt()}°C",
            style = baseStyle.copy(color = tempColor, fontWeight = FontWeight.SemiBold)
        )
        VitalsDot(tokens)
        Text(
            text = "RAM ${perf.ramUsedPercent}%",
            style = baseStyle.copy(color = tokens.accent)
        )
        if (telemetry.isCharging && telemetry.wattageW > 0.05f) {
            VitalsDot(tokens)
            Text(
                text = "⚡ ${String.format("%.1f", telemetry.wattageW)} W",
                style = baseStyle.copy(color = tokens.accent)
            )
        }
        if (perf.junkCacheMb >= 100) {
            VitalsDot(tokens)
            Text(
                text = "${perf.junkCacheMb} MB junk",
                style = baseStyle.copy(color = tokens.onSurfaceVariant)
            )
        }
    }
}

@Composable
private fun VitalsDot(tokens: ThemeTokens) {
    Spacer(Modifier.width(6.dp))
    Text(
        text = "·",
        style = TextStyle(
            color = tokens.onSurfaceVariant,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    )
    Spacer(Modifier.width(6.dp))
}
