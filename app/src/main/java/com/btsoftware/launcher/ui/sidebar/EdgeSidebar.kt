package com.btsoftware.launcher.ui.sidebar

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.btsoftware.launcher.core.launcherGraph
import com.btsoftware.launcher.data.AppRepository
import com.btsoftware.launcher.data.model.AppInfo
import com.btsoftware.launcher.data.model.LauncherConfig
import com.btsoftware.launcher.data.model.SidebarApp
import com.btsoftware.launcher.data.model.SidebarSide
import com.btsoftware.launcher.data.model.SidebarUtility
import com.btsoftware.launcher.data.model.ThemeTokens
import com.btsoftware.launcher.services.BTLauncherAccessibilityService
import com.btsoftware.launcher.ui.search.launchGemini
import com.btsoftware.launcher.ui.search.launchGeminiLive
import com.btsoftware.launcher.ui.theme.LocalThemeTokens
import com.btsoftware.launcher.util.MathEvaluator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Shared trigger for the luminous Gemini edge-glow border. */
object GeminiGlow {
    val active = MutableStateFlow(false)
}

/** Resolves the user-chosen sidebar tint (Control Center → Sidebar). */
fun resolveSidebarTint(name: String, fallback: Color): Color = when (name) {
    "CYAN" -> Color(0xFF38E1FF)
    "ORANGE" -> Color(0xFFFF8A3D)
    "LIME" -> Color(0xFFB6F03C)
    "VIOLET" -> Color(0xFF8B7CFF)
    "PINK" -> Color(0xFFFF6EC7)
    else -> fallback
}

/**
 * Curved glass Edge Sidebar anchored to the right screen border (or left,
 * per Settings). The trigger pill swipes inward to reveal a frosted rail
 * that floats over the home grid without shifting underlying icons —
 * all motion runs inside Modifier.graphicsLayer (layout/draw phase only).
 */
@Composable
fun EdgeSidebar(
    config: LauncherConfig,
    overlayMode: Boolean = false,
    onDismissOverlay: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (!config.edgeSidebarEnabled && !overlayMode) return

    val context = LocalContext.current
    val tokens = LocalThemeTokens.current
    val graph = remember { context.launcherGraph }
    val apps by graph.appRepository.apps.collectAsState()
    val configState by graph.config.collectAsState()
    val scope = rememberCoroutineScope()

    var progress by remember { mutableStateOf(0f) } // 0 = closed, 1 = open
    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(durationMillis = 240),
        label = "sidebarRail"
    )
    var peekApp by remember { mutableStateOf<SidebarApp?>(null) }
    var torchOn by remember { mutableStateOf(false) }
    var showCalc by remember { mutableStateOf(false) }

    val side = configState.sidebarSide
    val isRight = side == SidebarSide.RIGHT
    val tintColor = remember(configState.sidebarTint, tokens.accent) {
        resolveSidebarTint(configState.sidebarTint, tokens.accent)
    }
    val railWidthDp = 96.dp
    val pillWidth = configState.sidebarPillWidthDp.dp
    val pillHeight = configState.sidebarPillHeightDp.dp
    val pillOpacity = configState.sidebarPillOpacity
    // Vertical position is expressed as a fraction of the screen height.
    val screenHeightPx = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp *
        context.resources.displayMetrics.density

    // Pinned sidebar apps (default: a sensible starter set).
    val sidebarApps = remember(apps) {
        val stored = graph.sidebarApps.value.distinctBy { it.packageName }
        if (stored.isNotEmpty()) stored
        else {
            val defaults = listOf(
                "com.android.dialer", "com.whatsapp", "com.android.mms",
                "com.android.camera", "com.spotify.music", "com.google.android.youtube"
            )
            defaults.mapIndexedNotNull { index, pkg ->
                apps.firstOrNull { it.packageName == pkg }?.let {
                    SidebarApp(it.packageName, it.label, null, index)
                }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {

        // ---- Rail (drawn over the home grid, never shifting icons) ---------
        if (animatedProgress > 0.001f) {
            Box(
                Modifier
                    .align(if (isRight) Alignment.CenterEnd else Alignment.CenterStart)
                    .graphicsLayer {
                        // Slide-out translation in the layout/draw phase.
                        val railW = railWidthDp.toPx()
                        translationX = if (isRight) {
                            (1f - animatedProgress) * railW
                        } else {
                            -(1f - animatedProgress) * railW
                        }
                        alpha = animatedProgress
                    }
                    .width(railWidthDp)
                    .fillMaxHeight(0.86f)
                    .padding(vertical = 8.dp)
                    .zIndex(20f)
            ) {
                RailContent(
                    tokens = tokens,
                    tint = tintColor,
                    apps = sidebarApps,
                    isRight = isRight,
                    peekApp = peekApp,
                    showCalc = showCalc,
                    torchOn = torchOn,
                    utilities = configState.quickUtilities,
                    onPeek = { peekApp = if (peekApp == it) null else it },
                    onClearPeek = { peekApp = null },
                    onTorch = {
                        torchOn = !torchOn
                        setTorch(context, torchOn)
                    },
                    onToggleCalc = { showCalc = !showCalc },
                    onWifiPanel = { openWifiPanel(context) },
                    onLock = {
                        val service = BTLauncherAccessibilityService.instance
                        if (service != null) {
                            service.lockScreen()
                            onDismissOverlay?.invoke()
                        } else {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }
                    },
                    onLaunch = { app ->
                        AppRepository.launchPackage(context, app.packageName)
                        onDismissOverlay?.invoke()
                    },
                    onUnpin = { app ->
                        scope.launch { graph.removeSidebarApp(app.packageName) }
                    },
                    onReorder = { app, up ->
                        scope.launch { graph.moveSidebarApp(app.packageName, up) }
                    }
                )
            }
        }

        // ---- Trigger handle (adjustable vertical position) -----------------
        // The visual pill is small by design, but the TOUCH TARGET is a wide
        // transparent zone around it — the old pill alone was ~4dp wide and
        // nearly impossible to grab, which is why the sidebar "didn't work".
        Box(
            Modifier
                .align(if (isRight) Alignment.CenterEnd else Alignment.CenterStart)
                .offset {
                    IntOffset(0, (configState.sidebarPillOffset * screenHeightPx).toInt())
                }
                .width(maxOf(pillWidth, 26.dp))
                .height(pillHeight + 36.dp)
                .zIndex(45f)
                .graphicsLayer { alpha = if (animatedProgress > 0.01f) 0f else pillOpacity }
                .pointerInput(side) {
                    // Swipe inward from the handle zone to open the rail.
                    detectDragGestures(
                        onDragStart = { },
                        onDrag = { _, amount ->
                            val dx = if (isRight) -amount.x else amount.x
                            if (dx > 0) {
                                progress = (progress + dx / 400f).coerceIn(0f, 1f)
                            } else if (progress > 0f) {
                                progress = (progress + dx / 400f).coerceIn(0f, 1f)
                            }
                        },
                        onDragEnd = {
                            progress = if (progress > 0.35f) 1f else 0f
                        },
                        onDragCancel = {
                            progress = if (progress > 0.35f) 1f else 0f
                        }
                    )
                }
                .pointerInput(side) {
                    // Tap anywhere in the handle zone to toggle the rail.
                    detectTapGestures(onTap = {
                        progress = if (progress > 0.5f) 0f else 1f
                    })
                },
            contentAlignment = Alignment.Center
        ) {
            // Visual: frosted glass pill with a glowing accent core line
            // (design/sidebar-v1.jpg — option 2).
            Box(
                Modifier
                    .width(pillWidth)
                    .height(pillHeight)
                    .clip(RoundedCornerShape(50))
                    .background(tokens.surface.copy(alpha = 0.85f))
                    .border(1.dp, tokens.outline, RoundedCornerShape(50)),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .width(2.dp)
                        .fillMaxHeight(0.62f)
                        .clip(RoundedCornerShape(50))
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Transparent,
                                    tintColor,
                                    tintColor,
                                    Color.Transparent
                                )
                            )
                        )
                )
            }
        }

        // Tap outside the rail closes it.
        if (progress > 0.5f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = animatedProgress * 0.01f }
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { progress = 0f })
                    }
            )
        }

        // ---- Floating mini-calculator overlay ------------------------------
        if (showCalc) {
            MiniCalculatorPanel(
                tokens = tokens,
                onClose = { showCalc = false },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 110.dp, bottom = 120.dp)
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Rail content: Gemini orb / pinned apps / hardware utilities
// ---------------------------------------------------------------------------

@Composable
private fun RailContent(
    tokens: ThemeTokens,
    tint: Color,
    apps: List<SidebarApp>,
    isRight: Boolean,
    peekApp: SidebarApp?,
    showCalc: Boolean,
    torchOn: Boolean,
    utilities: Set<SidebarUtility>,
    onPeek: (SidebarApp) -> Unit,
    onClearPeek: () -> Unit,
    onTorch: () -> Unit,
    onToggleCalc: () -> Unit,
    onWifiPanel: () -> Unit,
    onLock: () -> Unit,
    onLaunch: (SidebarApp) -> Unit,
    onUnpin: (SidebarApp) -> Unit,
    onReorder: (SidebarApp, Boolean) -> Unit
) {
    val context = LocalContext.current

    Column(
        Modifier
            .fillMaxSize()
            .shadow(14.dp, RoundedCornerShape(28.dp), clip = false, ambientColor = tint, spotColor = tint)
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp, bottomStart = 28.dp, bottomEnd = 28.dp))
            .background(Color(0xD914161C).copy(alpha = 0.92f))
            .border(1.dp, tint.copy(alpha = 0.55f), RoundedCornerShape(28.dp))
            .padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // ---- Top slot: Gemini activation orb ----
        GeminiOrb(
            tokens = tokens,
            onTap = { launchGemini(context) },
            onLongPress = {
                GeminiGlow.active.value = true
                launchGeminiLive(context)
            }
        )

        Spacer(Modifier.height(4.dp))

        // ---- Middle slot: pinned & smart apps (tri-action gestures) ----
        apps.take(8).forEach { app ->
            Box {
                SidebarAppIcon(
                    app = app,
                    tokens = tokens,
                    onTap = { onLaunch(app) },
                    onSwipeLeft = { onPeek(app) },
                    onLongPress = { /* reorder/unpin handled by peek card */ }
                )
                // Mini-peek card pops open to the side of the icon.
                if (peekApp?.packageName == app.packageName) {
                    MiniPeekCard(
                        app = app,
                        tokens = tokens,
                        onClose = onClearPeek,
                        onUnpin = { onUnpin(app); onClearPeek() },
                        onMoveUp = { onReorder(app, true); onClearPeek() },
                        onMoveDown = { onReorder(app, false); onClearPeek() }
                    )
                }
            }
        }

        Spacer(Modifier.weight(1f))

        // ---- Bottom slot: instant hardware utilities ----
        if (SidebarUtility.FLASHLIGHT in utilities) {
            RailIconButton(tokens = tokens, active = torchOn, onClick = onTorch) {
                Icon(
                    if (torchOn) Icons.Filled.FlashlightOn else Icons.Filled.FlashlightOff,
                    contentDescription = "Flashlight",
                    tint = if (torchOn) Color(0xFFFFD54F) else tokens.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        if (SidebarUtility.MINI_CALCULATOR in utilities) {
            RailIconButton(tokens = tokens, active = showCalc, onClick = onToggleCalc) {
                Text("±", color = tokens.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace)
            }
        }
        if (SidebarUtility.WIFI_PANEL in utilities) {
            RailIconButton(tokens = tokens, active = false, onClick = onWifiPanel) {
                Icon(Icons.Filled.Wifi, contentDescription = "Wi-Fi panel", tint = tokens.onSurface, modifier = Modifier.size(20.dp))
            }
        }
        if (SidebarUtility.SCREEN_LOCK in utilities) {
            RailIconButton(tokens = tokens, active = false, onClick = onLock) {
                Icon(Icons.Filled.Lock, contentDescription = "Lock screen", tint = tokens.onSurface, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** Glowing blue-purple gradient Gemini orb. */
@Composable
private fun GeminiOrb(tokens: ThemeTokens, onTap: () -> Unit, onLongPress: () -> Unit) {
    var glow by remember { mutableStateOf(0f) }
    val glowAlpha by animateFloatAsState(targetValue = glow, tween(600), label = "orbGlow")
    LaunchedEffect(Unit) {
        while (true) {
            glow = 1f
            kotlinx.coroutines.delay(1_400)
            glow = 0.4f
            kotlinx.coroutines.delay(1_400)
        }
    }
    Box(
        Modifier
            .size(56.dp)
            .graphicsLayer {
                alpha = 0.85f + 0.15f * glowAlpha
                scaleX = 1f + 0.04f * glowAlpha
                scaleY = 1f + 0.04f * glowAlpha
            }
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    listOf(Color(0xFF7C4DFF), Color(0xFF4D8CFF), Color(0xFF1A237E))
                )
            )
            .border(
                1.dp,
                Brush.linearGradient(listOf(Color(0xFF9B5DFF), Color(0xFF37D5FF))),
                CircleShape
            )
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onLongPress = { onLongPress() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Text("✦", color = Color.White, fontSize = 24.sp)
    }
}

/** Sidebar app icon with tri-action gestures: tap / swipe-left / long-press. */
@Composable
private fun SidebarAppIcon(
    app: SidebarApp,
    tokens: ThemeTokens,
    onTap: () -> Unit,
    onSwipeLeft: () -> Unit,
    onLongPress: () -> Unit
) {
    var dragX by remember { mutableStateOf(0f) }
    val animatedX by animateFloatAsState(targetValue = dragX, tween(180), label = "iconDrag")

    Box(
        Modifier
            .size(48.dp)
            .graphicsLayer {
                translationX = animatedX
                if (dragX < -40f) scaleX = 1.05f else scaleX = 1f
                if (dragX < -40f) scaleY = 1.05f else scaleY = 1f
            }
            .clip(RoundedCornerShape(13.dp))
            .background(tokens.surface.copy(alpha = 0.55f))
            .pointerInput(app.packageName) {
                detectDragGestures(
                    onDragStart = { dragX = 0f },
                    onDrag = { _, amount ->
                        dragX = (dragX + amount.x).coerceIn(-90f, 0f)
                    },
                    onDragEnd = {
                        if (dragX < -45f) onSwipeLeft()
                        dragX = 0f
                    },
                    onDragCancel = { dragX = 0f }
                )
            }
            .pointerInput(app.packageName) {
                detectTapGestures(onTap = { if (dragX == 0f) onTap() })
            },
        contentAlignment = Alignment.Center
    ) {
        val context = LocalContext.current
        val graph = remember { context.launcherGraph }
        // Real app icon, warmed asynchronously so the rail shows the actual
        // artwork instead of a letter placeholder on first composition.
        var bitmap by remember(app.packageName) {
            mutableStateOf(
                graph.appRepository.apps.value
                    .firstOrNull { it.packageName == app.packageName }
                    ?.let { graph.appRepository.iconFor(it) }
            )
        }
        if (bitmap == null) {
            remember(app.packageName) {
                graph.appRepository.apps.value
                    .firstOrNull { it.packageName == app.packageName }
                    ?.let { appInfo ->
                        graph.appRepository.warmIcon(appInfo) { bitmap = it }
                    }
                true
            }
        }
        val icon = bitmap
        if (icon != null) {
            androidx.compose.foundation.Image(
                bitmap = icon,
                contentDescription = app.label,
                modifier = Modifier.size(44.dp)
            )
        } else {
            Text(
                app.label.take(1).uppercase(),
                color = tokens.accent,
                fontSize = 17.sp,
                fontWeight = FontWeight.Black
            )
        }
    }
}

/** Inline peek card shown when an icon is swiped left. */
@Composable
private fun MiniPeekCard(
    app: SidebarApp,
    tokens: ThemeTokens,
    onClose: () -> Unit,
    onUnpin: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    Column(
        Modifier
            .offset(x = (-150).dp, y = (-8).dp)
            .width(140.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xF01A1D24))
            .border(1.dp, tokens.outline, RoundedCornerShape(14.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            app.label,
            color = tokens.onSurface,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        val isBtPhone = app.label.contains("BT Phone")
        val isBtPlayer = app.label.contains("BT Player")
        when {
            isBtPhone -> Text("📱 Speed dial • Recent calls", color = tokens.onSurfaceVariant, fontSize = 9.5.sp)
            isBtPlayer -> Text("🎵 Mini media controls", color = tokens.onSurfaceVariant, fontSize = 9.5.sp)
            else -> Text("Quick actions", color = tokens.onSurfaceVariant, fontSize = 9.5.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PeekAction("↑", tokens, onMoveUp)
            PeekAction("↓", tokens, onMoveDown)
            PeekAction("✕", tokens, onUnpin)
        }
        Text(
            "Tap icon to close",
            color = tokens.onSurfaceVariant.copy(alpha = 0.6f),
            fontSize = 8.sp
        )
    }
}

@Composable
private fun PeekAction(label: String, tokens: ThemeTokens, onClick: () -> Unit) {
    Box(
        Modifier
            .size(26.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(tokens.surfaceVariant)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = tokens.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun RailIconButton(
    tokens: ThemeTokens,
    active: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(if (active) tokens.accent.copy(alpha = 0.25f) else tokens.surfaceVariant)
            .border(1.dp, if (active) tokens.accent else tokens.outline, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}

/** Floating mini-calculator overlay (quick math without leaving home). */
@Composable
private fun MiniCalculatorPanel(
    tokens: ThemeTokens,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var expression by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }

    fun press(key: String) {
        when (key) {
            "C" -> { expression = ""; result = "" }
            "⌫" -> { expression = expression.dropLast(1); result = "" }
            "=" -> {
                result = MathEvaluator.evaluateOrNull(expression)
                    ?.let { MathEvaluator.format(it) } ?: "—"
            }
            else -> expression += key
        }
    }

    Column(
        modifier
            .width(210.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xF014161C))
            .border(1.dp, tokens.outline, RoundedCornerShape(20.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "MINI CALC",
                color = tokens.accent,
                fontSize = 9.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.5.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.weight(1f)
            )
            Text(
                "✕",
                color = tokens.onSurfaceVariant,
                fontSize = 14.sp,
                modifier = Modifier.clickable(onClick = onClose)
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF05060A))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.End
        ) {
            Text(
                expression.ifEmpty { "0" },
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1
            )
            Text(
                result.ifEmpty { "=" },
                color = Color(0xFF3DDC84),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1
            )
        }
        listOf(
            listOf("7", "8", "9", "÷"),
            listOf("4", "5", "6", "×"),
            listOf("1", "2", "3", "−"),
            listOf("0", ".", "%", "+"),
            listOf("(", ")", "⌫", "=")
        ).forEach { rowKeys ->
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                rowKeys.forEach { key ->
                    Box(
                        Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(
                                if (key == "=") tokens.accent.copy(alpha = 0.85f)
                                else tokens.surfaceVariant
                            )
                            .clickable { press(key) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            key,
                            color = if (key == "=") Color.Black else tokens.onSurface,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(28.dp)
                .clip(RoundedCornerShape(50))
                .background(tokens.surfaceVariant)
                .clickable { press("C") },
            contentAlignment = Alignment.Center
        ) {
            Text("CLEAR", color = Color(0xFFFF8A80), fontSize = 10.sp, fontWeight = FontWeight.Black)
        }
    }
}

// ---------------------------------------------------------------------------
// Hardware helpers
// ---------------------------------------------------------------------------

private fun setTorch(context: Context, enabled: Boolean) {
    runCatching {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val cameraId = cm.cameraIdList.firstOrNull { id ->
            runCatching {
                cm.getCameraCharacteristics(id)
                    .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }.getOrDefault(false)
        } ?: cm.cameraIdList.firstOrNull() ?: return
        cm.setTorchMode(cameraId, enabled)
    }
}

private fun openWifiPanel(context: Context) {
    // Settings.Panel.ACTION_INTERNET_CONNECTIVITY (API 29+).
    runCatching {
        val intent = Intent("android.settings.panel.action.INTERNET_CONNECTIVITY")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }.onFailure {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
