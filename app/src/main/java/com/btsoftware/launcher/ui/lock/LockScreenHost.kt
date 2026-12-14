package com.btsoftware.launcher.ui.lock

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.btsoftware.launcher.core.launcherGraph
import com.btsoftware.launcher.data.model.BatteryTelemetry
import com.btsoftware.launcher.data.model.CallUiState
import com.btsoftware.launcher.data.model.MediaUiState
import com.btsoftware.launcher.services.MediaHub
import com.btsoftware.launcher.ui.island.BTIsland
import com.btsoftware.launcher.ui.theme.LocalThemeTokens
import com.btsoftware.launcher.util.MathEvaluator

/**
 * Lock-screen host: keeps the lock screen secure and lightweight — BT Island
 * media/call controls, Flashlight toggle, and a self-contained Compose Quick
 * Math Keypad (Android blocks system soft keyboards over secure lock screens).
 * Tapping anything requests keyguard dismissal so fingerprint/face unlock
 * launches the pending action immediately.
 */
@Composable
fun LockScreenHost() {
    val context = LocalContext.current
    val tokens = LocalThemeTokens.current
    val graph = remember { context.launcherGraph }
    val config by graph.config.collectAsState()
    val telemetry by graph.monitor.telemetry.collectAsState()
    val media by MediaHub.state.collectAsState()

    var torchOn by remember { mutableStateOf(false) }
    var unlockRequested by remember { mutableStateOf(false) }

    LaunchedEffect(unlockRequested) {
        if (unlockRequested) {
            val kg = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            if (kg.isKeyguardLocked && context is android.app.Activity) {
                kg.requestDismissKeyguard(context, null)
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .zIndex(80f)
            .background(Color.Black)
            .clickable { unlockRequested = true }
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = 56.dp, start = 20.dp, end = 20.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // BT Island on the lock screen (media / call / charging only).
            if (config.lockIslandEnabled) {
                BTIsland(
                    config = config,
                    telemetry = telemetry,
                    media = media,
                    call = remember { CallUiState() },
                    alertMessage = null,
                    onAlertShown = { }
                )
                Spacer(Modifier.height(18.dp))
            }

            // Torch toggle (works without unlocking).
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(
                            if (torchOn) Color(0xFFFFD54F).copy(alpha = 0.25f)
                            else Color(0x22FFFFFF)
                        )
                        .border(
                            1.dp,
                            if (torchOn) Color(0xFFFFD54F) else Color(0x33FFFFFF),
                            CircleShape
                        )
                        .clickable {
                            torchOn = !torchOn
                            toggleTorch(context, torchOn)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "🔦",
                        fontSize = 22.sp
                    )
                }
                // Mini media controls stay available while locked.
                if (media.hasSession) {
                    Box(
                        Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(Color(0x22FFFFFF))
                            .border(1.dp, Color(0x33FFFFFF), CircleShape)
                            .clickable { com.btsoftware.launcher.services.MediaHub.playPause() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (media.isPlaying) "⏸" else "▶",
                            color = Color.White,
                            fontSize = 20.sp
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            // Self-contained Quick Math Keypad.
            QuickMathKeypad(tokens = tokens)

            Spacer(Modifier.height(14.dp))
            Text(
                "Tap anywhere to unlock",
                color = Color.White.copy(alpha = 0.45f),
                fontSize = 11.sp
            )
        }
    }
}

/**
 * Self-contained arithmetic keypad — no system IME (blocked on secure lock
 * screens). Evaluates with the same engine as the Command Palette.
 */
@Composable
private fun QuickMathKeypad(tokens: com.btsoftware.launcher.data.model.ThemeTokens) {
    var expression by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }

    fun press(key: String) {
        when (key) {
            "C" -> {
                expression = ""
                result = ""
            }
            "⌫ ->" -> Unit
            "⌫" -> {
                expression = expression.dropLast(1)
                result = ""
            }
            "=" -> {
                val evaluated = MathEvaluator.evaluateOrNull(expression)
                result = if (evaluated != null) MathEvaluator.format(evaluated) else "—"
            }
            else -> {
                expression += key
                // Live preview while typing.
                result = MathEvaluator.pretty(expression)?.removePrefix("= ") ?: ""
            }
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xDD101218))
            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(24.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Display.
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF05060A))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.End
        ) {
            Text(
                expression.ifEmpty { "0" },
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 16.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1
            )
            Text(
                result.ifEmpty { "=" },
                color = if (result.startsWith("-")) Color(0xFFFF8A80) else Color(0xFF3DDC84),
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1
            )
        }

        // Keypad rows.
        listOf(
            listOf("7", "8", "9", "÷"),
            listOf("4", "5", "6", "×"),
            listOf("1", "2", "3", "−"),
            listOf("0", ".", "%", "+"),
            listOf("(", ")", "⌫", "=")
        ).forEach { rowKeys ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                rowKeys.forEach { key ->
                    val isOperator = key in listOf("÷", "×", "−", "+", "%", "(", ")", "⌫")
                    val isEquals = key == "="
                    val bg: Brush = when {
                        isEquals -> Brush.horizontalGradient(
                            listOf(Color(0xFF4D8CFF), Color(0xFF9B5DFF))
                        )
                        isOperator -> Brush.horizontalGradient(
                            listOf(Color(0x33FFFFFF), Color(0x33FFFFFF))
                        )
                        else -> Brush.horizontalGradient(
                            listOf(Color(0x1AFFFFFF), Color(0x1AFFFFFF))
                        )
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(46.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(bg)
                            .clickable { press(key) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            key,
                            color = if (isEquals) Color.White else Color.White,
                            fontSize = if (isEquals) 17.sp else 16.sp,
                            fontWeight = if (isOperator || isEquals) FontWeight.Bold else FontWeight.Medium,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
        // "C" key row.
        Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
            Box(
                Modifier
                    .width(120.dp)
                    .height(38.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x33FFFFFF))
                    .clickable { press("C") },
                contentAlignment = Alignment.Center
            ) {
                Text("CLEAR", color = Color(0xFFFF8A80), fontSize = 12.sp, fontWeight = FontWeight.Black)
            }
        }
    }
}

internal fun toggleTorch(context: Context, enabled: Boolean) {
    runCatching {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as android.hardware.camera2.CameraManager
        val cameraId = cm.cameraIdList.firstOrNull() ?: return
        cm.setTorchMode(cameraId, enabled)
    }
}

/** Opens the accessibility settings when the lock service is missing. */
fun openAccessibilitySettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
