package com.btsoftware.launcher.ui.settings

import android.content.Context
import android.content.Intent
import android.os.Build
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.btsoftware.launcher.core.launcherGraph
import com.btsoftware.launcher.data.LauncherPreferencesRepository
import com.btsoftware.launcher.data.model.BatteryStyle
import com.btsoftware.launcher.data.model.GridMode
import com.btsoftware.launcher.data.model.IconMask
import com.btsoftware.launcher.data.model.SidebarSide
import com.btsoftware.launcher.data.model.SidebarUtility
import com.btsoftware.launcher.data.model.ThemeName
import com.btsoftware.launcher.data.model.ThemeTokens
import com.btsoftware.launcher.monitor.openIgnoreBatteryOptimisations
import com.btsoftware.launcher.ui.theme.LocalThemeTokens
import kotlinx.coroutines.launch

private enum class CcTab(val label: String) {
    MODULES("Modules"),
    SIDEBAR("Sidebar & Gestures"),
    THEMES("Themes & Wallpaper"),
    SHIELD("BT Shield & Cleaner")
}

/**
 * BT Control Center — 4 clean tabs of modular settings, gesture tuning,
 * theme/wallpaper studio entry and the BT Shield process manager.
 */
@Composable
fun BTControlCenter(
    onClose: () -> Unit,
    onOpenWallpaperStudio: () -> Unit
) {
    val context = LocalContext.current
    val tokens = LocalThemeTokens.current
    val graph = remember { context.launcherGraph }
    val config by graph.config.collectAsState()
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(CcTab.MODULES) }

    // State hoisted here so the LazyListScope tab builders stay non-composable.
    val sidebarApps by graph.sidebarApps.collectAsState()
    val installedApps by graph.appRepository.apps.collectAsState()
    val perf by graph.monitor.perf.collectAsState()
    val shieldEntries by graph.shield.entries.collectAsState()
    val pillWidth = remember(config.sidebarPillWidthDp) { mutableFloatStateOf(config.sidebarPillWidthDp) }
    val pillHeight = remember(config.sidebarPillHeightDp) { mutableFloatStateOf(config.sidebarPillHeightDp) }
    val pillOpacity = remember(config.sidebarPillOpacity) { mutableFloatStateOf(config.sidebarPillOpacity) }
    val sensitivity = remember(config.drawerSensitivity) { mutableFloatStateOf(config.drawerSensitivity) }
    var showAddApp by remember { mutableStateOf(false) }
    var selectedKillable by remember { mutableStateOf<Set<String>>(emptySet()) }
    var boostSummary by remember { mutableStateOf<String?>(null) }
    var scanning by remember { mutableStateOf(false) }

    Box(
        Modifier
            .fillMaxSize()
            .zIndex(60f)
            .background(tokens.background.takeIf { it != Color.Transparent } ?: Color(0xF00B0D12))
    ) {
        Column(Modifier.fillMaxSize()) {
            // Header.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp)
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.ArrowBack, "Back", tint = tokens.onSurface)
                }
                Column {
                    Text(
                        "BT CONTROL CENTER",
                        color = tokens.accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.5.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        "BT Launcher v1.0.0 • Bongani Tshuma",
                        color = tokens.onSurfaceVariant,
                        fontSize = 9.5.sp
                    )
                }
            }

            // Tab row.
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CcTab.entries.forEach { t ->
                    val selected = t == tab
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) tokens.accent else tokens.surfaceVariant)
                            .clickable { tab = t }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            t.label,
                            color = if (selected) Color.Black else tokens.onSurface,
                            fontSize = 10.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            LazyColumn(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    top = 14.dp, bottom = 32.dp
                )
            ) {
                when (tab) {
                    CcTab.MODULES -> modulesTab(config, graph.prefs, tokens, scope)
                    CcTab.SIDEBAR -> sidebarTab(
                        context = context,
                        config = config,
                        prefs = graph.prefs,
                        tokens = tokens,
                        scope = scope,
                        graph = graph,
                        sidebarApps = sidebarApps,
                        installedApps = installedApps,
                        pillWidth = pillWidth,
                        pillHeight = pillHeight,
                        pillOpacity = pillOpacity,
                        sensitivity = sensitivity,
                        showAddApp = showAddApp,
                        setShowAddApp = { showAddApp = it }
                    )
                    CcTab.THEMES -> themesTab(
                        config, graph.prefs, tokens, scope, graph,
                        onOpenWallpaperStudio
                    )
                    CcTab.SHIELD -> shieldTab(
                        context = context,
                        tokens = tokens,
                        graph = graph,
                        perf = perf,
                        entries = shieldEntries,
                        selected = selectedKillable,
                        setSelected = { selectedKillable = it },
                        boostSummary = boostSummary,
                        setBoostSummary = { boostSummary = it },
                        scanning = scanning,
                        setScanning = { scanning = it },
                        scope = scope
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Tab 1 — Modules
// ---------------------------------------------------------------------------

private fun androidx.compose.foundation.lazy.LazyListScope.modulesTab(
    config: com.btsoftware.launcher.data.model.LauncherConfig,
    prefs: LauncherPreferencesRepository,
    tokens: ThemeTokens,
    scope: kotlinx.coroutines.CoroutineScope
) {
    item {
        SectionCard("Master switches — disabled modules unregister every receiver and job (0% CPU).", tokens) {
            SwitchRow("BT Island", config.islandEnabled, tokens) {
                scope.launch { prefs.setModule(LauncherPreferencesRepository.ModuleKey.ISLAND, it) }
            }
            SwitchRow("Lock-Screen Island", config.lockIslandEnabled, tokens) {
                scope.launch { prefs.setModule(LauncherPreferencesRepository.ModuleKey.LOCK_ISLAND, it) }
            }
            SwitchRow("Edge Sidebar", config.edgeSidebarEnabled, tokens) {
                scope.launch { prefs.setModule(LauncherPreferencesRepository.ModuleKey.SIDEBAR, it) }
            }
            SwitchRow("Custom Battery Bar", config.batteryBarEnabled, tokens) {
                scope.launch { prefs.setModule(LauncherPreferencesRepository.ModuleKey.BATTERY_BAR, it) }
            }
            SwitchRow("Smart Charging Alarm", config.chargingAlarmEnabled, tokens) {
                scope.launch { prefs.setModule(LauncherPreferencesRepository.ModuleKey.CHARGING_ALARM, it) }
            }
            SwitchRow("Thermal / Performance Monitor", config.performanceMonitorEnabled, tokens) {
                scope.launch { prefs.setModule(LauncherPreferencesRepository.ModuleKey.PERF_MONITOR, it) }
            }
            SwitchRow("Bottom Command Bar", config.commandBarEnabled, tokens) {
                scope.launch { prefs.setModule(LauncherPreferencesRepository.ModuleKey.COMMAND_BAR, it) }
            }
        }
    }
    item {
        var target by remember(config.targetChargePercent) {
            mutableFloatStateOf(config.targetChargePercent.toFloat())
        }
        SectionCard("Smart Charging Level Alarm — target ${target.toInt()}%", tokens) {
            Text(
                "Ring + expand BT Island when charging reaches the target level.",
                color = tokens.onSurfaceVariant,
                fontSize = 11.sp
            )
            Slider(
                value = target,
                onValueChange = { target = it },
                onValueChangeFinished = {
                    scope.launch { prefs.setTargetCharge(target.toInt()) }
                },
                valueRange = 75f..100f,
                steps = 24,
                colors = SliderDefaults.colors(
                    thumbColor = tokens.accent,
                    activeTrackColor = tokens.accent
                )
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(75, 80, 85, 90, 100).forEach { pct ->
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (target.toInt() == pct) tokens.accent else tokens.surfaceVariant
                            )
                            .clickable {
                                target = pct.toFloat()
                                scope.launch { prefs.setTargetCharge(pct) }
                            }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            "$pct%",
                            color = if (target.toInt() == pct) Color.Black else tokens.onSurface,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
    item {
        SectionCard("App grid & icons", tokens) {
            ChipRow(
                options = GridMode.entries.map { it.label to it },
                selected = config.gridMode,
                tokens = tokens
            ) { mode ->
                scope.launch { prefs.setGridMode(mode) }
            }
            Spacer(Modifier.height(6.dp))
            ChipRow(
                options = IconMask.entries.map { it.label to it },
                selected = config.iconMask,
                tokens = tokens
            ) { mask ->
                scope.launch { prefs.setIconMask(mask) }
            }
            Spacer(Modifier.height(6.dp))
            ChipRow(
                options = BatteryStyle.entries.map { it.label to it },
                selected = config.batteryStyle,
                tokens = tokens
            ) { style ->
                scope.launch { prefs.setBatteryStyle(style) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Tab 2 — Sidebar & Gestures
// ---------------------------------------------------------------------------

private fun androidx.compose.foundation.lazy.LazyListScope.sidebarTab(
    context: Context,
    config: com.btsoftware.launcher.data.model.LauncherConfig,
    prefs: LauncherPreferencesRepository,
    tokens: ThemeTokens,
    scope: kotlinx.coroutines.CoroutineScope,
    graph: com.btsoftware.launcher.core.LauncherGraph,
    sidebarApps: List<com.btsoftware.launcher.data.model.SidebarApp>,
    installedApps: List<com.btsoftware.launcher.data.model.AppInfo>,
    pillWidth: androidx.compose.runtime.MutableState<Float>,
    pillHeight: androidx.compose.runtime.MutableState<Float>,
    pillOpacity: androidx.compose.runtime.MutableState<Float>,
    sensitivity: androidx.compose.runtime.MutableState<Float>,
    showAddApp: Boolean,
    setShowAddApp: (Boolean) -> Unit
) {
    item {
        SectionCard("Edge", tokens) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Side:", color = tokens.onSurface, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(10.dp))
                SidebarSide.entries.forEach { side ->
                    val selected = config.sidebarSide == side
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) tokens.accent else tokens.surfaceVariant)
                            .clickable { scope.launch { prefs.setSidebarSide(side) } }
                            .padding(horizontal = 14.dp, vertical = 5.dp)
                    ) {
                        Text(
                            side.name.lowercase().replaceFirstChar { it.uppercase() },
                            color = if (selected) Color.Black else tokens.onSurface,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 8.dp)
            ) {
                Text("Tint:", color = tokens.onSurface, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(10.dp))
                listOf(
                    "ACCENT" to null,
                    "CYAN" to Color(0xFF38E1FF),
                    "ORANGE" to Color(0xFFFF8A3D),
                    "LIME" to Color(0xFFB6F03C),
                    "VIOLET" to Color(0xFF8B7CFF),
                    "PINK" to Color(0xFFFF6EC7)
                ).forEach { (name, color) ->
                    val selected = config.sidebarTint == name
                    Box(
                        Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(color ?: tokens.accent)
                            .border(
                                if (selected) 2.dp else 1.dp,
                                if (selected) Color.White else tokens.outline,
                                CircleShape
                            )
                            .clickable { scope.launch { prefs.setSidebarTint(name) } }
                    )
                    Spacer(Modifier.width(6.dp))
                }
            }
            SliderRow("Trigger pill width", pillWidth.value, 2f..12f, tokens) {
                pillWidth.value = it
                scope.launch { prefs.setSidebarPill(pillWidth.value, pillHeight.value, pillOpacity.value) }
            }
            SliderRow("Trigger pill height", pillHeight.value, 40f..160f, tokens) {
                pillHeight.value = it
                scope.launch { prefs.setSidebarPill(pillWidth.value, pillHeight.value, pillOpacity.value) }
            }
            SliderRow("Trigger pill opacity", pillOpacity.value, 0.15f..1f, tokens) {
                pillOpacity.value = it
                scope.launch { prefs.setSidebarPill(pillWidth.value, pillHeight.value, pillOpacity.value) }
            }
            SliderRow("Trigger pill vertical position", config.sidebarPillOffset, -0.45f..0.45f, tokens) {
                scope.launch { prefs.setSidebarPillOffset(it) }
            }
            SwitchRow("Global overlay (inside other apps)", config.sidebarOverlayMode, tokens) { enabled ->
                scope.launch {
                    prefs.setSidebarOverlay(enabled)
                    if (enabled && !Settings.canDrawOverlays(context)) {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    android.net.Uri.parse("package:${context.packageName}")
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    } else if (enabled) {
                        com.btsoftware.launcher.overlay.SidebarOverlayService.start(context)
                    } else {
                        com.btsoftware.launcher.overlay.SidebarOverlayService.stop(context)
                    }
                }
            }
        }
    }
    item {
        SectionCard("Quick utilities in sidebar", tokens) {
            SidebarUtility.entries.forEach { util ->
                SwitchRow(util.label, util in config.quickUtilities, tokens) { enabled ->
                    val next = config.quickUtilities.toMutableSet().apply {
                        if (enabled) add(util) else remove(util)
                    }
                    scope.launch { prefs.setQuickUtilities(next) }
                }
            }
        }
    }
    item {
        SectionCard("Gestures", tokens) {
            SwitchRow("Double-tap to lock", config.doubleTapToLock, tokens) {
                scope.launch { prefs.setDoubleTapLock(it) }
            }
            SliderRow("App drawer swipe sensitivity", sensitivity.value, 0.5f..2f, tokens) {
                sensitivity.value = it
                scope.launch { prefs.setDrawerSensitivity(it) }
            }
            SwitchRow("Clean full-screen (hide nav bar)", config.cleanModeEnabled, tokens) {
                scope.launch { prefs.setCleanMode(it) }
            }
            val accessGranted =
                com.btsoftware.launcher.services.BTLauncherAccessibilityService.instance != null
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Navigation control access",
                        color = tokens.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        if (accessGranted) {
                            "Granted — gestures, lock & clean mode active"
                        } else {
                            "Not granted — tap Grant to open Accessibility settings"
                        },
                        color = if (accessGranted) tokens.accent else tokens.onSurfaceVariant,
                        fontSize = 11.sp
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (accessGranted) tokens.surfaceVariant else tokens.accent.copy(alpha = 0.18f))
                        .border(1.dp, if (accessGranted) tokens.outline else tokens.accent, RoundedCornerShape(50))
                        .clickable {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        if (accessGranted) "Granted" else "Grant",
                        color = if (accessGranted) tokens.onSurfaceVariant else tokens.accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
    item {
        SectionCard("Pinned sidebar apps (${sidebarApps.size}/8)", tokens) {
            if (sidebarApps.isEmpty()) {
                Text(
                    "No pinned apps yet — add 5–8 favourites.",
                    color = tokens.onSurfaceVariant,
                    fontSize = 11.sp
                )
            }
            sidebarApps.forEachIndexed { index, app ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                ) {
                    Text(
                        "${index + 1}. ${app.label}",
                        color = tokens.onSurface,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(tokens.surfaceVariant)
                            .clickable {
                                if (index > 0) scope.launch {
                                    graph.moveSidebarApp(app.packageName, up = true)
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) { Text("↑", color = tokens.onSurface, fontSize = 11.sp) }
                    Spacer(Modifier.width(4.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(tokens.surfaceVariant)
                            .clickable {
                                if (index < sidebarApps.lastIndex) scope.launch {
                                    graph.moveSidebarApp(app.packageName, up = false)
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) { Text("↓", color = tokens.onSurface, fontSize = 11.sp) }
                    Spacer(Modifier.width(4.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x55FF5252))
                            .clickable { scope.launch { graph.removeSidebarApp(app.packageName) } }
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) { Text("✕", color = Color(0xFFFF8A80), fontSize = 11.sp) }
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(tokens.accent)
                    .clickable { setShowAddApp(!showAddApp) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("ADD APP", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Black)
            }
            if (showAddApp) {
                Spacer(Modifier.height(6.dp))
                androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                    columns = androidx.compose.foundation.lazy.grid.GridCells.Adaptive(minSize = 72.dp),
                    modifier = Modifier.height(180.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    gridItems(installedApps.filter { a -> sidebarApps.none { it.packageName == a.packageName } }.take(24)) { app ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    scope.launch { graph.addSidebarApp(app.packageName) }
                                    setShowAddApp(false)
                                }
                                .padding(4.dp)
                        ) {
                            val icon = remember(app.key) {
                                graph.appRepository.iconFor(app)
                            }
                            if (icon != null) {
                                androidx.compose.foundation.Image(
                                    bitmap = icon,
                                    contentDescription = app.label,
                                    modifier = Modifier.size(40.dp)
                                )
                            } else {
                                Box(
                                    Modifier
                                        .size(40.dp)
                                        .background(tokens.surfaceVariant, CircleShape)
                                )
                            }
                            Text(
                                app.label.take(8),
                                color = tokens.onSurface,
                                fontSize = 8.5.sp,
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

// ---------------------------------------------------------------------------
// Tab 3 — Themes & Wallpaper
// ---------------------------------------------------------------------------

private fun androidx.compose.foundation.lazy.LazyListScope.themesTab(
    config: com.btsoftware.launcher.data.model.LauncherConfig,
    prefs: LauncherPreferencesRepository,
    tokens: ThemeTokens,
    scope: kotlinx.coroutines.CoroutineScope,
    graph: com.btsoftware.launcher.core.LauncherGraph,
    onOpenWallpaperStudio: () -> Unit
) {
    item {
        SectionCard("Instant themes", tokens) {
            ThemeName.entries.forEach { theme ->
                val selected = config.theme == theme
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) tokens.accent.copy(alpha = 0.18f) else Color.Transparent)
                        .clickable { scope.launch { prefs.setTheme(theme) } }
                        .padding(horizontal = 10.dp, vertical = 9.dp)
                ) {
                    Box(
                        Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(
                                com.btsoftware.launcher.ui.theme.themeTokens(theme).accent
                            )
                            .border(
                                2.dp,
                                if (selected) Color.White else Color.Transparent,
                                CircleShape
                            )
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        theme.label,
                        color = tokens.onSurface,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.weight(1f)
                    )
                    if (selected) {
                        Icon(Icons.Filled.Check, "Selected", tint = tokens.accent, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
    item {
        SectionCard("Icon packs (appfilter.xml)", tokens) {
            val context = androidx.compose.ui.platform.LocalContext.current
            val installed = remember {
                com.btsoftware.launcher.data.IconPackManager.availableIconPacks(context)
            }
            val currentPack by graph.appRepository.iconPack.collectAsState()
            ChipRow(
                options = listOf<Pair<String, String?>>("None" to null) +
                    installed.map { it.second to it.first },
                selected = currentPack,
                tokens = tokens,
                onSelect = { pkg ->
                    scope.launch {
                        prefs.setIconPack(pkg)
                        graph.appRepository.setIconPack(pkg)
                    }
                }
            )
            if (installed.isEmpty()) {
                Text(
                    "No icon packs installed — install one (Nova, Lawnchair…) and it will appear here.",
                    color = tokens.onSurfaceVariant,
                    fontSize = 11.sp
                )
            }
        }
    }
    item {
        SectionCard("Auto-Monochrome study schedule", tokens) {
            SwitchRow("Auto-Monochrome (e.g. 03:00–05:30 study block)", config.autoMonochromeEnabled, tokens) {
                scope.launch { prefs.setAutoMonochrome(it) }
            }
            if (config.autoMonochromeEnabled) {
                Text(
                    "Forced Monochrome Study Focus theme between %02d:%02d and %02d:%02d daily."
                        .format(
                            config.monoStartHour, config.monoStartMinute,
                            config.monoEndHour, config.monoEndMinute
                        ),
                    color = tokens.onSurfaceVariant,
                    fontSize = 11.sp
                )
            }
        }
    }
    item {
        SectionCard("Perfect-Fit Wallpaper Studio", tokens) {
            Text(
                "Crop the wallpaper to the exact screen aspect ratio with live dim (0–60%) " +
                    "and blur (0–20dp) previews, then apply in one tap.",
                color = tokens.onSurfaceVariant,
                fontSize = 11.sp
            )
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(tokens.accent)
                    .clickable(onClick = onOpenWallpaperStudio)
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("OPEN WALLPAPER STUDIO", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Black)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Tab 4 — BT Shield & Cleaner
// ---------------------------------------------------------------------------

private fun androidx.compose.foundation.lazy.LazyListScope.shieldTab(
    context: Context,
    tokens: ThemeTokens,
    graph: com.btsoftware.launcher.core.LauncherGraph,
    perf: com.btsoftware.launcher.data.model.PerfMetrics,
    entries: List<com.btsoftware.launcher.data.model.ShieldEntry>,
    selected: Set<String>,
    setSelected: (Set<String>) -> Unit,
    boostSummary: String?,
    setBoostSummary: (String?) -> Unit,
    scanning: Boolean,
    setScanning: (Boolean) -> Unit,
    scope: kotlinx.coroutines.CoroutineScope
) {
    item {
        SectionCard("Live system health", tokens) {
            StatRow("RAM usage", perf.ramText, tokens)
            StatRow("CPU / Battery temp", "${perf.cpuTempC.toInt()}°C / ${perf.batteryTempC.toInt()}°C", tokens)
            StatRow("Estimated junk cache", "${perf.junkCacheMb} MB", tokens)
            if (perf.isThermalWarning) {
                Text(
                    "⚠ Thermal warning — device above 42°C.",
                    color = Color(0xFFFFB300),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
    item {
        SectionCard("BT Shield Protected Apps — never killed during boosts", tokens) {
            if (entries.isEmpty()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(tokens.surfaceVariant)
                        .clickable {
                            setScanning(true)
                            scope.launch {
                                graph.shield.scan()
                                setScanning(false)
                            }
                        }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (scanning) "SCANNING…" else "TAP TO SCAN INSTALLED APPS",
                        color = tokens.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                val protectedEntries = entries.filter { it.isProtected }
                val killable = entries.filter { !it.isProtected }
                Text(
                    "PROTECTED (${protectedEntries.size})",
                    color = Color(0xFF3DDC84),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp,
                    fontFamily = FontFamily.Monospace
                )
                protectedEntries.take(12).forEach { entry ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                    ) {
                        Icon(
                            Icons.Filled.Lock,
                            contentDescription = "Protected",
                            tint = Color(0xFF3DDC84),
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            entry.label,
                            color = tokens.onSurface,
                            fontSize = 11.5.sp,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (entry.isRunning) {
                            Box(
                                Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF3DDC84))
                            )
                        }
                    }
                }
                if (protectedEntries.size > 12) {
                    Text(
                        "+ ${protectedEntries.size - 12} more protected",
                        color = tokens.onSurfaceVariant,
                        fontSize = 10.sp
                    )
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    "KILLABLE BACKGROUND APPS (${killable.size})",
                    color = tokens.accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp,
                    fontFamily = FontFamily.Monospace
                )
                killable.take(30).forEach { entry ->
                    val checked = entry.packageName in selected
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                setSelected(
                                    if (checked) selected - entry.packageName
                                    else selected + entry.packageName
                                )
                            }
                            .padding(vertical = 4.dp, horizontal = 4.dp)
                    ) {
                        Box(
                            Modifier
                                .size(15.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (checked) tokens.accent else Color.Transparent)
                                .border(
                                    1.5.dp,
                                    if (checked) tokens.accent else tokens.onSurfaceVariant,
                                    RoundedCornerShape(4.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (checked) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = "Selected",
                                    tint = Color.Black,
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            entry.label,
                            color = tokens.onSurface,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            entry.packageName,
                            color = tokens.onSurfaceVariant,
                            fontSize = 8.5.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
    item {
        SectionCard("Save & Refresh System", tokens) {
            boostSummary?.let {
                Text(it, color = Color(0xFF3DDC84), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFF3DDC84))
                    .clickable {
                        scope.launch {
                            val result = graph.shield.boost(selected)
                            graph.shield.noteRefresh()
                            setBoostSummary("Freed ${result.freedText} • BT Apps Protected")
                        }
                    }
                    .padding(vertical = 11.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "SAVE & REFRESH SYSTEM",
                    color = Color.Black,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp
                )
            }
            Spacer(Modifier.height(8.dp))
            // HyperOS setup checklist (Xiaomi / Redmi detection).
            val isXiaomi = Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true) ||
                Build.MANUFACTURER.equals("Redmi", ignoreCase = true)
            if (isXiaomi) {
                Text(
                    "HYPEROS OPTIMIZATION & PERMISSIONS",
                    color = Color(0xFFFFB300),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp,
                    fontFamily = FontFamily.Monospace
                )
                Spacer(Modifier.height(6.dp))
                HyperRow("1. Default Home App", tokens) {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_HOME_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
                HyperRow("2. Battery Saver → No Restrictions", tokens) {
                    openIgnoreBatteryOptimisations(context)
                }
                HyperRow("3. Display Over Other Apps", tokens) {
                    runCatching {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                android.net.Uri.parse("package:${context.packageName}")
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
                HyperRow("4. Notification Access", tokens) {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
                HyperRow("5. Xiaomi Other Permissions (lock screen / background pop-up)", tokens) {
                    runCatching {
                        val intent = Intent().apply {
                            setClassName(
                                "com.miui.securitycenter",
                                "com.miui.permcenter.permissions.PermissionsEditorActivity"
                            )
                            putExtra("extra_pkgname", context.packageName)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    }.onFailure {
                        runCatching {
                            context.startActivity(
                                Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                                    putExtra("extra_pkgname", context.packageName)
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                            )
                        }
                    }
                }
            } else {
                HyperRow("Open Default Home App settings", tokens) {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_HOME_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
                HyperRow("Notification Access", tokens) {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
                HyperRow("Accessibility (Screen Lock service)", tokens) {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Shared building blocks
// ---------------------------------------------------------------------------

@Composable
private fun SectionCard(
    title: String,
    tokens: ThemeTokens,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(tokens.surface.copy(alpha = 0.94f))
            .border(1.dp, tokens.outline, RoundedCornerShape(20.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            title,
            color = tokens.onSurfaceVariant,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.4.sp
        )
        content()
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, tokens: ThemeTokens, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            label,
            color = tokens.onSurface,
            fontSize = 12.5.sp,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = tokens.accent,
                uncheckedThumbColor = tokens.onSurfaceVariant,
                uncheckedTrackColor = tokens.surfaceVariant
            )
        )
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    tokens: ThemeTokens,
    onChange: (Float) -> Unit
) {
    Column {
        Text(
            "$label — ${"%.2f".format(value)}",
            color = tokens.onSurface,
            fontSize = 11.5.sp
        )
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = tokens.accent,
                activeTrackColor = tokens.accent
            )
        )
    }
}

@Composable
private fun <T> ChipRow(
    options: List<Pair<String, T>>,
    selected: T,
    tokens: ThemeTokens,
    onSelect: (T) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (label, value) ->
            val isSelected = value == selected
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (isSelected) tokens.accent else tokens.surfaceVariant)
                    .clickable { onSelect(value) }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    label,
                    color = if (isSelected) Color.Black else tokens.onSurface,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun StatRow(label: String, value: String, tokens: ThemeTokens) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(label, color = tokens.onSurfaceVariant, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text(
            value,
            color = tokens.onSurface,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun HyperRow(label: String, tokens: ThemeTokens, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(tokens.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(label, color = tokens.onSurface, fontSize = 11.5.sp, modifier = Modifier.weight(1f))
        Text("OPEN ›", color = tokens.accent, fontSize = 10.sp, fontWeight = FontWeight.Black)
    }
}
