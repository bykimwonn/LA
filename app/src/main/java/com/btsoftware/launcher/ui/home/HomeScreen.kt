package com.btsoftware.launcher.ui.home

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.btsoftware.launcher.core.launcherGraph
import com.btsoftware.launcher.data.AppRepository
import com.btsoftware.launcher.data.model.AppInfo
import com.btsoftware.launcher.data.model.CallState
import com.btsoftware.launcher.data.model.CallUiState
import com.btsoftware.launcher.data.model.FOLDER_SPAN
import com.btsoftware.launcher.data.model.FolderItem
import com.btsoftware.launcher.data.model.GridMode
import com.btsoftware.launcher.data.model.HomeItem
import com.btsoftware.launcher.data.model.IslandState
import com.btsoftware.launcher.data.model.LauncherConfig
import com.btsoftware.launcher.data.model.NativeWidgetKind
import com.btsoftware.launcher.data.model.ThemeTokens
import com.btsoftware.launcher.services.BTLauncherAccessibilityService
import com.btsoftware.launcher.services.MediaHub
import com.btsoftware.launcher.ui.island.BTIsland
import com.btsoftware.launcher.ui.search.CommandPalette
import com.btsoftware.launcher.ui.search.CommandPaletteOverlay
import com.btsoftware.launcher.ui.search.launchGemini
import com.btsoftware.launcher.ui.search.launchGeminiLive
import com.btsoftware.launcher.ui.sidebar.EdgeSidebar
import com.btsoftware.launcher.ui.sidebar.GeminiGlow
import com.btsoftware.launcher.ui.statusbar.CustomStatusBar
import com.btsoftware.launcher.ui.theme.LocalThemeTokens
import kotlinx.coroutines.launch

/**
 * Hybrid home canvas: custom status bar, BT Island, multi-page app grid with
 * smart folders and built-in widgets, vitals strip + bottom Command Palette +
 * glass dock, swipe-up full Command Palette (the app drawer was removed),
 * Edge Sidebar, and all home gestures.
 */
@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    onOpenControlCenter: () -> Unit,
    onOpenWallpaperStudio: () -> Unit
) {
    val context = LocalContext.current
    val tokens = LocalThemeTokens.current
    val graph = remember { context.launcherGraph }
    val scope = rememberCoroutineScope()

    val config by graph.config.collectAsState()
    val apps by graph.appRepository.apps.collectAsState()
    // Dock packages never flow-fill onto the grid or into folders — no app
    // shows up twice (dock + grid/folder duplication).
    val dockSet = remember(config.dockPackages) { config.dockPackages.toSet() }
    val folders by graph.appRepository.folders.collectAsState()
    val layouts by graph.appRepository.layouts.collectAsState()
    val nativeWidgetFlow = remember { graph.db.nativeWidgetDao().observeAll() }
    val nativeWidgets by nativeWidgetFlow.collectAsState(initial = emptyList())
    val systemWidgets by graph.widgetManager.widgets.collectAsState()
    val telemetry by graph.monitor.telemetry.collectAsState()
    val perf by graph.monitor.perf.collectAsState()
    val media by MediaHub.state.collectAsState()
    val call = rememberCallState()

    var alertMessage by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        graph.monitor.alerts.collect { alert ->
            alertMessage = when (alert) {
                com.btsoftware.launcher.monitor.BTSystemMonitor.MonitorAlert.CHARGE_TARGET ->
                    "Target Charge Reached — Unplug Charger"
                com.btsoftware.launcher.monitor.BTSystemMonitor.MonitorAlert.THERMAL ->
                    "Overheating — thermal throttle detected"
                com.btsoftware.launcher.monitor.BTSystemMonitor.MonitorAlert.JUNK ->
                    "Junk cache over 100 MB — run a boost"
            }
        }
    }

    // ---- Home items -------------------------------------------------------
    val grid = config.gridMode
    val homeItems = remember(apps, folders, layouts, nativeWidgets, systemWidgets, grid) {
        buildHomeItems(
            apps = apps.filter { !it.isHidden && it.packageName !in dockSet },
            folders = folders,
            layouts = layouts,
            nativeWidgets = nativeWidgets.map {
                com.btsoftware.launcher.data.model.NativeWidgetModel(
                    id = it.id,
                    kind = runCatching { NativeWidgetKind.valueOf(it.kind) }.getOrDefault(NativeWidgetKind.BATTERY_MONITOR),
                    page = it.page, row = it.row, col = it.col,
                    spanCols = it.spanCols, spanRows = it.spanRows
                )
            },
            systemWidgets = systemWidgets,
            grid = grid
        )
    }
    val pageCount = homeItems.size.coerceAtLeast(1)

    // ---- Modal states -----------------------------------------------------
    var openFolder by remember { mutableStateOf<FolderItem?>(null) }
    var paletteOpen by remember { mutableStateOf(false) }
    var appMenuFor by remember { mutableStateOf<AppInfo?>(null) }
    var showHomeMenu by remember { mutableStateOf(false) }
    var showWidgetMenu by remember { mutableStateOf(false) }
    var glowActive by remember { mutableStateOf(false) }

    val dragState = remember { GridDragState() }

    // Edge glow border (Gemini Live trigger).
    LaunchedEffect(Unit) {
        GeminiGlow.active.collect { active ->
            glowActive = active
            if (active) kotlinx.coroutines.delay(2_200)
            if (GeminiGlow.active.value) GeminiGlow.active.value = false
            glowActive = false
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Themed backdrop (Tactile Glass HUD shows the raw wallpaper).
        if (tokens.background != Color.Transparent) {
            Box(Modifier.fillMaxSize().background(tokens.background))
        }

        // BT Graphite wallpaper treatment: global dim + stronger bottom
        // gradient so labels/icons always read — a cheap gradient, never a
        // realtime blur (performance budget: no blur on the home canvas).
        if (tokens.background == Color.Transparent) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.5f to Color.Transparent,
                        1f to Color(0xB3000000)
                    )
                )
            )
        }

        // ---- Multi-page pager -------------------------------------------
        HomePager(
            pageCount = pageCount,
            initialPage = 0,
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(top = 96.dp, bottom = 158.dp)
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) { page ->
            HomeGridPage(
                items = homeItems.getOrNull(page) ?: emptyList(),
                grid = grid,
                config = config,
                tokens = tokens,
                page = page,
                dragState = dragState,
                onLaunchApp = { app ->
                    AppRepository.launch(context, app)
                },
                onOpenFolder = { openFolder = it },
                onAppLongPress = { appMenuFor = it },
                onDrop = { key, row, col ->
                    scope.launch {
                        // Dropping an app onto any cell of a 2×2 folder tile
                        // files it into that folder (drag-to-folder).
                        val targetFolder = homeItems.getOrNull(page)?.firstOrNull { item ->
                            item is HomeItem.Folder &&
                                row >= item.row && row < item.row + FOLDER_SPAN &&
                                col >= item.col && col < item.col + FOLDER_SPAN
                        }
                        if (targetFolder is HomeItem.Folder && key.startsWith("app:")) {
                            graph.addToFolder(
                                targetFolder.folder.id,
                                key.removePrefix("app:")
                            )
                        } else {
                            graph.dropHomeItem(key, page, row, col)
                        }
                    }
                },
                onEmptyLongPress = { showHomeMenu = true },
                onSwipeUp = { paletteOpen = true },
                onDoubleTap = {
                    if (config.doubleTapToLock) lockScreen(context)
                }
            )
        }

        // ---- Custom top status bar ---------------------------------------
        CustomStatusBar(
            config = config,
            telemetry = telemetry,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .zIndex(30f)
        )

        // ---- BT Island (centred on the punch-hole cutout) ----------------
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .zIndex(31f)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(top = 34.dp)
        ) {
            BTIsland(
                config = config,
                telemetry = telemetry,
                media = media,
                call = call,
                alertMessage = alertMessage,
                onAlertShown = { alertMessage = null }
            )
        }

        // ---- Bottom vitals + command palette + glass dock -----------------
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .zIndex(30f)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.displayCutout)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = 10.dp)
        ) {
            VitalsStrip(telemetry = telemetry, perf = perf, tokens = tokens)
            Spacer(Modifier.height(6.dp))
            if (config.commandBarEnabled) {
                CommandPalette(
                    apps = apps.filter { !it.isHidden },
                    tokens = tokens,
                    onLaunch = { AppRepository.launch(context, it) },
                    onGemini = { query -> launchGemini(context, query) }
                )
                Spacer(Modifier.height(10.dp))
            }
            Dock(config = config, tokens = tokens, apps = apps) { app ->
                AppRepository.launch(context, app)
            }
        }

        // ---- Swipe-up Command Palette (replaces the removed app drawer) ----
        if (paletteOpen) {
            CommandPaletteOverlay(
                apps = apps.filter { !it.isHidden },
                tokens = tokens,
                onLaunch = {
                    paletteOpen = false
                    AppRepository.launch(context, it)
                },
                onGemini = { query ->
                    paletteOpen = false
                    launchGemini(context, query)
                },
                onClose = { paletteOpen = false }
            )
        }

        // ---- Folder modal --------------------------------------------------
        openFolder?.let { folder ->
            FolderModal(
                folder = folder,
                mask = config.iconMask,
                tokens = tokens,
                onRename = { name -> scope.launch { graph.renameFolder(folder.id, name) } },
                onLaunch = { app ->
                    openFolder = null
                    AppRepository.launch(context, app)
                },
                onMoveToHome = { app ->
                    openFolder = null
                    scope.launch {
                        graph.appRepository.moveOutOfFolderToHome(
                            app.packageName, grid.rows, grid.cols
                        )
                    }
                },
                onHideApp = { app ->
                    openFolder = null
                    scope.launch { graph.appRepository.hideApp(app.packageName, true) }
                },
                onClose = { openFolder = null }
            )
        }

        // ---- App long-press menu -------------------------------------------
        appMenuFor?.let { app ->
            AppContextMenu(
                app = app,
                tokens = tokens,
                onInfo = {
                    appMenuFor = null
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = android.net.Uri.parse("package:${app.packageName}")
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                        )
                    }
                },
                onHide = {
                    appMenuFor = null
                    scope.launch { graph.setAppHidden(app.packageName, true) }
                },
                onCreateFolder = {
                    appMenuFor = null
                    scope.launch { graph.createFolderWith(app.packageName) }
                },
                onClose = { appMenuFor = null }
            )
        }

        // ---- Home long-press menu --------------------------------------------
        if (showHomeMenu) {
            HomeContextMenu(
                tokens = tokens,
                onControlCenter = { showHomeMenu = false; onOpenControlCenter() },
                onWallpaper = { showHomeMenu = false; onOpenWallpaperStudio() },
                onWidgets = { showHomeMenu = false; showWidgetMenu = true },
                onClose = { showHomeMenu = false }
            )
        }

        // ---- Add-widget menu ---------------------------------------------------
        if (showWidgetMenu) {
            WidgetPickerMenu(
                tokens = tokens,
                onPickNative = { kind ->
                    showWidgetMenu = false
                    scope.launch { graph.addNativeWidget(kind, page = 0) }
                },
                onPickSystem = {
                    showWidgetMenu = false
                    graph.widgetManager.pendingPage = 0
                    (context as? android.app.Activity)?.let {
                        graph.widgetManager.launchSystemPicker(it, 0)
                    }
                },
                onClose = { showWidgetMenu = false }
            )
        }

        // ---- Curved glass Edge Sidebar ----------------------------------------
        if (config.edgeSidebarEnabled) {
            EdgeSidebar(
                config = config,
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(40f)
            )
        }

        // ---- Luminous edge-glow border (Gemini Live) ----------------------------
        if (glowActive) {
            EdgeGlowBorder(tokens = tokens)
        }

        // ---- Bottom-right diagonal swipe → Gemini Live --------------------------
        if (config.edgeSidebarEnabled) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(72.dp)
                    .zIndex(35f)
                    .pointerInput(Unit) {
                        detectDiagonalCornerSwipe(
                            onTrigger = {
                                GeminiGlow.active.value = true
                                launchGeminiLive(context)
                            }
                        )
                    }
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Static dock
// ---------------------------------------------------------------------------

@Composable
private fun Dock(
    config: LauncherConfig,
    tokens: ThemeTokens,
    apps: List<AppInfo>,
    onLaunch: (AppInfo) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(
                        tokens.surface.copy(alpha = 0.78f),
                        tokens.surfaceVariant.copy(alpha = 0.66f),
                        tokens.surface.copy(alpha = 0.78f)
                    )
                )
            )
            .border(
                1.dp,
                Brush.horizontalGradient(
                    listOf(
                        tokens.outline,
                        tokens.accent.copy(alpha = 0.35f),
                        tokens.outline
                    )
                ),
                RoundedCornerShape(28.dp)
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Only installed dock packages render — a missing package used to
        // show a stray grid glyph and made the dock look broken.
        config.dockPackages.mapNotNull { pkg ->
            apps.firstOrNull { it.packageName == pkg }
        }.forEach { app ->
            Box(
                Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(tokens.surface, tokens.surfaceVariant)
                        )
                    )
                    .border(1.dp, tokens.outline, CircleShape)
                    .clickable { onLaunch(app) },
                contentAlignment = Alignment.Center
            ) {
                val icon = remember(app.key) { graph_icon(app) }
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
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }
        }
    }
}

private fun graph_icon(app: AppInfo) =
    com.btsoftware.launcher.core.LauncherGraphOrNull?.appRepository?.iconFor(app)

// ---------------------------------------------------------------------------
// Home item assembly + drop handling
// ---------------------------------------------------------------------------

/**
 * Merges installed apps, folders, native widgets and system widgets into
 * per-page grid items. Explicitly placed items are honoured first; the rest
 * flow-fills free cells across as many pages as needed.
 */
internal fun buildHomeItems(
    apps: List<AppInfo>,
    folders: List<FolderItem>,
    layouts: Map<String, com.btsoftware.launcher.data.db.AppLayoutEntity>,
    nativeWidgets: List<com.btsoftware.launcher.data.model.NativeWidgetModel>,
    systemWidgets: List<com.btsoftware.launcher.data.model.SystemWidgetModel>,
    grid: GridMode
): List<List<HomeItem>> {
    val cellsPerPage = grid.rows * grid.cols
    // Reserve space for explicitly placed items to size the page count.
    val folderedPkgs = layouts.filterValues { it.folderId != null }.keys
    val explicitApps = apps.filter {
        it.packageName !in folderedPkgs &&
            layouts[it.packageName]?.let { l -> l.row >= 0 } == true
    }
    val freeApps = apps.filter {
        it.packageName !in folderedPkgs &&
            layouts[it.packageName]?.let { l -> l.row >= 0 } != true
    }
    val explicitFolders = folders.filter { it.row >= 0 }
    val freeFolders = folders - explicitFolders.toSet()
    // Folder tiles occupy FOLDER_SPAN×FOLDER_SPAN cells — count real cells.
    val folderCells = (explicitFolders.size + freeFolders.size) *
        FOLDER_SPAN * FOLDER_SPAN
    val widgetCells = nativeWidgets.sumOf { it.spanCols.coerceAtLeast(1) * it.spanRows.coerceAtLeast(1) } +
        systemWidgets.sumOf { it.spanCols.coerceAtLeast(1) * it.spanRows.coerceAtLeast(1) }

    val neededCells = explicitApps.size + freeApps.size + folderCells + widgetCells
    val pageCount = maxOf(3, (neededCells / cellsPerPage) + 1)

    // Occupancy map.
    val occupied = Array(pageCount) { Array(grid.rows) { BooleanArray(grid.cols) } }
    fun occupy(page: Int, row: Int, col: Int, spanC: Int, spanR: Int) {
        if (page !in 0 until pageCount) return
        for (r in row until minOf(row + spanR, grid.rows)) {
            for (c in col until minOf(col + spanC, grid.cols)) {
                occupied[page][r][c] = true
            }
        }
    }
    fun firstFree(spanC: Int = 1, spanR: Int = 1): Triple<Int, Int, Int> {
        for (p in 0 until pageCount) {
            for (r in 0..(grid.rows - spanR)) {
                for (c in 0..(grid.cols - spanC)) {
                    var free = true
                    scan@ for (rr in r until r + spanR) {
                        for (cc in c until c + spanC) {
                            if (occupied[p][rr][cc]) {
                                free = false
                                break@scan
                            }
                        }
                    }
                    if (free) return Triple(p, r, c)
                }
            }
        }
        return Triple(0, 0, 0)
    }

    val pages = MutableList(pageCount) { mutableListOf<HomeItem>() }

    // 1. Native widgets (span-aware).
    for (w in nativeWidgets) {
        occupy(w.page, w.row, w.col, w.spanCols, w.spanRows)
        pages.getOrNull(w.page)?.add(
            HomeItem.Widget(w.page, w.row, w.col, w)
        )
    }

    // 2. System widgets.
    for (w in systemWidgets) {
        occupy(w.page, w.row, w.col, w.spanCols, w.spanRows)
        pages.getOrNull(w.page)?.add(
            HomeItem.SystemWidget(w.page, w.row, w.col, w)
        )
    }

    // 3. Explicitly placed folders (2×2 tiles).
    for (folder in explicitFolders) {
        occupy(folder.page, folder.row, folder.col, FOLDER_SPAN, FOLDER_SPAN)
        pages.getOrNull(folder.page)?.add(
            HomeItem.Folder(folder.page, folder.row, folder.col, folder)
        )
    }

    // 4. Explicitly placed apps.
    for (app in explicitApps) {
        val l = layouts[app.packageName] ?: continue
        occupy(l.page, l.row, l.col, 1, 1)
        pages.getOrNull(l.page)?.add(HomeItem.App(l.page, l.row, l.col, app))
    }

    // 5. Flow-fill free folders (2×2 tiles) then apps into free cells.
    for (folder in freeFolders) {
        val (p, r, c) = firstFree(FOLDER_SPAN, FOLDER_SPAN)
        occupy(p, r, c, FOLDER_SPAN, FOLDER_SPAN)
        pages.getOrNull(p)?.add(HomeItem.Folder(p, r, c, folder))
    }
    for (app in freeApps) {
        val (p, r, c) = firstFree()
        occupy(p, r, c, 1, 1)
        pages.getOrNull(p)?.add(HomeItem.App(p, r, c, app))
    }

    return pages.map { items ->
        items.sortedWith(compareBy({ it.row }, { it.col }))
    }
}

// ---------------------------------------------------------------------------
// Gestures
// ---------------------------------------------------------------------------

/** Bottom-right corner diagonal swipe (up-left) → Gemini Live voice mode. */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.detectDiagonalCornerSwipe(
    onTrigger: () -> Unit
) {
    while (true) {
        val start = awaitPointerEventScope {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.position
        }
        val startX = start.x
        val startY = start.y
        var totalX = 0f
        var totalY = 0f
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull() ?: break
                if (change.changedToUpIgnoreConsumed()) break
                val delta = change.positionChange()
                totalX += delta.x
                totalY += delta.y
                // Diagonal up-left travel beyond 90px from the corner region.
                if (startX > size.width * 0.75f && startY > size.height * 0.80f &&
                    totalX < -90f && totalY < -90f
                ) {
                    onTrigger()
                    break
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun rememberCallState(): CallUiState {
    val context = LocalContext.current
    var state by remember { mutableStateOf(CallUiState()) }
    DisposableEffect(context) {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        val granted = context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED
        val listener = object : PhoneStateListener() {
            override fun onCallStateChanged(callState: Int, phoneNumber: String?) {
                state = when (callState) {
                    TelephonyManager.CALL_STATE_RINGING ->
                        CallUiState(CallState.RINGING, phoneNumber ?: "", true)
                    TelephonyManager.CALL_STATE_OFFHOOK ->
                        CallUiState(CallState.OFFHOOK, phoneNumber ?: "", false)
                    else -> CallUiState()
                }
            }
        }
        if (granted) {
            runCatching { tm.listen(listener, PhoneStateListener.LISTEN_CALL_STATE) }
        }
        onDispose {
            runCatching { tm.listen(listener, PhoneStateListener.LISTEN_NONE) }
        }
    }
    return state
}

private fun lockScreen(context: Context) {
    val service = BTLauncherAccessibilityService.instance
    if (service != null) {
        service.lockScreen()
    } else {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Context menus
// ---------------------------------------------------------------------------

@Composable
private fun MenuScrim(tokens: ThemeTokens, onClose: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(onClick = onClose),
        contentAlignment = Alignment.Center
    ) { content() }
}

@Composable
private fun AppContextMenu(
    app: AppInfo,
    tokens: ThemeTokens,
    onInfo: () -> Unit,
    onHide: () -> Unit,
    onCreateFolder: () -> Unit,
    onClose: () -> Unit
) {
    MenuScrim(tokens, onClose) {
        Column(
            Modifier
                .width(240.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(tokens.surface.copy(alpha = 0.97f))
                .border(1.dp, tokens.outline, RoundedCornerShape(20.dp))
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                app.label,
                color = tokens.onSurface,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
            MenuRow("App info", tokens, onInfo)
            MenuRow("Create folder", tokens, onCreateFolder)
            MenuRow("Hide app", tokens, onHide)
        }
    }
}

@Composable
private fun HomeContextMenu(
    tokens: ThemeTokens,
    onControlCenter: () -> Unit,
    onWallpaper: () -> Unit,
    onWidgets: () -> Unit,
    onClose: () -> Unit
) {
    MenuScrim(tokens, onClose) {
        Column(
            Modifier
                .width(240.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(tokens.surface.copy(alpha = 0.97f))
                .border(1.dp, tokens.outline, RoundedCornerShape(20.dp))
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                "BT Launcher",
                color = tokens.accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.sp,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
            MenuRow("BT Control Center", tokens, onControlCenter)
            MenuRow("Wallpaper Studio", tokens, onWallpaper)
            MenuRow("Add widgets", tokens, onWidgets)
        }
    }
}

@Composable
private fun WidgetPickerMenu(
    tokens: ThemeTokens,
    onPickNative: (NativeWidgetKind) -> Unit,
    onPickSystem: () -> Unit,
    onClose: () -> Unit
) {
    MenuScrim(tokens, onClose) {
        Column(
            Modifier
                .width(260.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(tokens.surface.copy(alpha = 0.97f))
                .border(1.dp, tokens.outline, RoundedCornerShape(20.dp))
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Icon(
                    Icons.Filled.Widgets,
                    contentDescription = null,
                    tint = tokens.accent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text("Widgets", color = tokens.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            NativeWidgetKind.entries.forEach { kind ->
                MenuRow(kind.label, tokens, onClick = { onPickNative(kind) })
            }
            MenuRow("System widgets…", tokens, system = true, onClick = onPickSystem)
        }
    }
}

@Composable
private fun MenuRow(
    label: String,
    tokens: ThemeTokens,
    onClick: () -> Unit,
    system: Boolean = false
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        if (system) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(tokens.accent)
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(label, color = tokens.onSurface, fontSize = 13.sp)
    }
}

// ---------------------------------------------------------------------------
// Gemini Live edge glow border
// ---------------------------------------------------------------------------

@Composable
private fun EdgeGlowBorder(tokens: ThemeTokens) {
    var phase by remember { mutableStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            phase = (phase + 0.05f) % 1f
            kotlinx.coroutines.delay(33)
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = 0.9f }
            .pointerInput(Unit) {
                // Observe touches without consuming them (glow is decorative).
                while (true) { awaitPointerEventScope { awaitPointerEvent() } }
            }
    ) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val stroke = 4.dp.toPx()
            val radius = 28.dp.toPx()
            val brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFF4D8CFF),
                    Color(0xFF9B5DFF),
                    Color(0xFF37D5FF),
                    Color(0xFF4D8CFF)
                ),
                start = Offset(size.width * phase, 0f),
                end = Offset(size.width * (phase - 1f), size.height)
            )
            val path = Path().apply {
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        0f,
                        0f,
                        size.width,
                        size.height,
                        androidx.compose.ui.geometry.CornerRadius(radius, radius)
                    )
                )
            }
            drawPath(
                path = path,
                brush = brush,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke)
            )
        }
    }
}
