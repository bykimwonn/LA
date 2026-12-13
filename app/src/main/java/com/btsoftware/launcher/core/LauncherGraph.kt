package com.btsoftware.launcher.core

import android.content.Context
import com.btsoftware.launcher.data.AppRepository
import com.btsoftware.launcher.data.IconPackManager
import com.btsoftware.launcher.data.LauncherPreferencesRepository
import com.btsoftware.launcher.data.db.BTLauncherDatabase
import com.btsoftware.launcher.monitor.BTShieldManager
import com.btsoftware.launcher.monitor.BTSystemMonitor
import com.btsoftware.launcher.services.MediaHub
import com.btsoftware.launcher.widget.BTWidgetManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * LauncherGraph — manual dependency container created once by
 * [com.btsoftware.launcher.BTLauncherApp]. Every module is created lazily so
 * cold start only pays for what the home screen needs.
 */
class LauncherGraph(private val context: Context) {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val db = BTLauncherDatabase.get(context)
    val prefs = LauncherPreferencesRepository(context)
    val appRepository = AppRepository(context, db.appLayoutDao(), db.folderDao())
    val monitor = BTSystemMonitor(context)
    val shield = BTShieldManager(context, appRepository, monitor, prefs)
    val iconPack = IconPackManager(context)
    val widgetManager = BTWidgetManager(context, db.systemWidgetDao())

    /** Hot config shared by every composable. */
    val config = prefs.config.stateIn(appScope, SharingStarted.Eagerly,
        com.btsoftware.launcher.data.model.LauncherConfig())

    // Keep the auto-sort dock filter in step with the configured dock so
    // dock apps are never filed into folders (no duplicates).
    init {
        appScope.launch {
            config.collect { cfg -> appRepository.dockFilter = cfg.dockPackages.toSet() }
        }
    }

    /** Pinned middle-slot Edge Sidebar apps (ordered). */
    private val _sidebarApps = MutableStateFlow<List<com.btsoftware.launcher.data.model.SidebarApp>>(emptyList())
    val sidebarApps: StateFlow<List<com.btsoftware.launcher.data.model.SidebarApp>> = _sidebarApps.asStateFlow()

    fun launch() {
        // Seed the default sidebar pin set the first time apps are known.
        appScope.launch {
            appRepository.apps.first { it.isNotEmpty() }
            if (db.sidebarAppDao().getAll().isEmpty()) {
                val defaults = listOf(
                    "com.android.dialer", "com.whatsapp", "com.android.mms",
                    "com.android.camera", "com.spotify.music",
                    "com.google.android.youtube", "com.android.gallery3d",
                    "com.google.android.apps.maps"
                )
                val available = appRepository.apps.value
                    .map { it.packageName }.toSet()
                setSidebarApps(defaults.filter { it in available }.take(8))
            }
        }
        appScope.launch {
            db.sidebarAppDao().observeAll().collect { rows ->
                _sidebarApps.value = rows.map { row ->
                    com.btsoftware.launcher.data.model.SidebarApp(
                        packageName = row.packageName,
                        label = appRepository.apps.value
                            .firstOrNull { it.packageName == row.packageName }?.label
                            ?: row.packageName.substringAfterLast('.'),
                        icon = null,
                        slotIndex = row.slotIndex
                    )
                }
            }
        }
        appScope.launch {
            val c = config.value
            appRepository.setIconMask(c.iconMask)
            // Restore the persisted appfilter.xml icon pack, if any.
            runCatching { prefs.getIconPack() }.getOrNull()?.let { pack ->
                if (pack.isNotBlank()) appRepository.setIconPack(pack)
            }
            monitor.start(
                enabled = c.performanceMonitorEnabled || c.chargingAlarmEnabled,
                targetPercent = c.targetChargePercent,
                alarmEnabled = c.chargingAlarmEnabled
            )
        }
        MediaHub.start(context)
    }

    suspend fun removeSidebarApp(packageName: String) {
        db.sidebarAppDao().remove(packageName)
    }

    suspend fun moveSidebarApp(packageName: String, up: Boolean) {
        val current = _sidebarApps.value.toMutableList()
        val index = current.indexOfFirst { it.packageName == packageName }
        if (index < 0) return
        val target = if (up) index - 1 else index + 1
        if (target !in current.indices) return
        val tmp = current[index]
        current[index] = current[target]
        current[target] = tmp
        db.sidebarAppDao().upsertAll(
            current.mapIndexed { i, app ->
                com.btsoftware.launcher.data.db.SidebarAppEntity(
                    packageName = app.packageName,
                    slotIndex = i
                )
            }
        )
    }

    suspend fun addSidebarApp(packageName: String) {
        val current = _sidebarApps.value
        if (current.any { it.packageName == packageName } || current.size >= 8) return
        db.sidebarAppDao().upsertAll(
            (current.map { it.packageName } + packageName).mapIndexed { i, pkg ->
                com.btsoftware.launcher.data.db.SidebarAppEntity(
                    packageName = pkg,
                    slotIndex = i
                )
            }
        )
    }

    suspend fun setSidebarApps(packages: List<String>) {
        db.sidebarAppDao().upsertAll(
            packages.mapIndexed { i, pkg ->
                com.btsoftware.launcher.data.db.SidebarAppEntity(
                    packageName = pkg,
                    slotIndex = i
                )
            }
        )
    }

    // -----------------------------------------------------------------------
    // Home layout operations (drag-drop, folders, hidden apps, widgets)
    // -----------------------------------------------------------------------

    /** Apply a grid drop: moves/swaps the item identified by [key]. */
    suspend fun dropHomeItem(key: String, page: Int, row: Int, col: Int) {
        val layoutDao = db.appLayoutDao()
        when {
            key.startsWith("app:") -> {
                val pkg = key.removePrefix("app:")
                val all = layoutDao.getAll()
                val occupant = all.firstOrNull {
                    it.packageName != pkg && it.page == page && it.row == row &&
                        it.col == col && it.folderId == null
                }
                val mine = all.firstOrNull { it.packageName == pkg }
                layoutDao.placeOnHome(pkg, page, row, col)
                if (occupant != null) {
                    if (mine != null && mine.row >= 0) {
                        layoutDao.placeOnHome(occupant.packageName, mine.page, mine.row, mine.col)
                    } else {
                        // Park the occupant on an unplaced row; flow-fill rehomes it.
                        layoutDao.moveTo(occupant.packageName, 0, -1, -1)
                    }
                }
            }
            key.startsWith("folder:") -> {
                val id = key.removePrefix("folder:").toLongOrNull() ?: return
                val occupant = layoutDao.getAll().firstOrNull {
                    it.page == page && it.row == row && it.col == col && it.folderId == null
                }
                if (occupant != null) layoutDao.moveTo(occupant.packageName, 0, -1, -1)
                db.folderDao().moveTo(id, page, row, col)
            }
            key.startsWith("widget:") -> {
                val id = key.removePrefix("widget:").toLongOrNull() ?: return
                val dao = db.nativeWidgetDao()
                val current = dao.getAll().firstOrNull { it.id == id } ?: return
                dao.upsert(current.copy(page = page, row = row, col = col))
            }
            key.startsWith("syswidget:") -> {
                val id = key.removePrefix("syswidget:").toLongOrNull() ?: return
                val dao = db.systemWidgetDao()
                val current = dao.getAll().firstOrNull { it.id == id } ?: return
                dao.upsert(current.copy(page = page, row = row, col = col))
            }
        }
    }

    suspend fun renameFolder(id: Long, name: String) {
        db.folderDao().rename(id, name.ifBlank { "Folder" })
    }

    suspend fun setAppHidden(packageName: String, hidden: Boolean) {
        val dao = db.appLayoutDao()
        val existing = dao.getAll().firstOrNull { it.packageName == packageName }
        if (existing == null) {
            dao.upsert(
                com.btsoftware.launcher.data.db.AppLayoutEntity(
                    packageName = packageName,
                    hidden = hidden
                )
            )
        } else {
            dao.setHidden(packageName, hidden)
        }
    }

    /** Create a glass folder containing [packageName]. */
    suspend fun createFolderWith(packageName: String) {
        val id = db.folderDao().upsert(
            com.btsoftware.launcher.data.db.FolderEntity(name = "Folder", page = 0)
        )
        db.appLayoutDao().assignToFolder(listOf(packageName), id)
    }

    /** Drag-and-drop: file [packageName] into the existing [folderId]. */
    suspend fun addToFolder(folderId: Long, packageName: String) {
        db.appLayoutDao().assignToFolder(listOf(packageName), folderId)
    }

    /** Place a built-in widget at the first free cell of [page]. */
    suspend fun addNativeWidget(kind: com.btsoftware.launcher.data.model.NativeWidgetKind, page: Int) {
        val grid = config.value.gridMode
        val dao = db.nativeWidgetDao()
        val existing = db.systemWidgetDao().getAll().filter { it.page == page }
        val layouts = db.appLayoutDao().getAll().filter { it.page == page && it.row >= 0 }
        val native = dao.getAll().filter { it.page == page }

        val occupied = Array(grid.rows) { BooleanArray(grid.cols) }
        fun mark(r: Int, c: Int, spanR: Int, spanC: Int) {
            for (rr in r until minOf(r + spanR, grid.rows)) {
                for (cc in c until minOf(c + spanC, grid.cols)) occupied[rr][cc] = true
            }
        }
        layouts.forEach { mark(it.row, it.col, 1, 1) }
        existing.forEach { mark(it.row, it.col, it.spanRows, it.spanCols) }
        native.forEach { mark(it.row, it.col, it.spanRows, it.spanCols) }

        val spanC = 2.coerceAtMost(grid.cols)
        val spanR = 2.coerceAtMost(grid.rows)
        var placed = false
        run outer@{
            for (r in 0..(grid.rows - spanR)) {
                for (c in 0..(grid.cols - spanC)) {
                    var free = true
                    for (rr in r until r + spanR) {
                        for (cc in c until c + spanC) {
                            if (occupied[rr][cc]) free = false
                        }
                    }
                    if (free) {
                        dao.upsert(
                            com.btsoftware.launcher.data.db.NativeWidgetEntity(
                                kind = kind.name,
                                page = page,
                                row = r,
                                col = c,
                                spanCols = spanC,
                                spanRows = spanR
                            )
                        )
                        placed = true
                        return@outer
                    }
                }
            }
        }
        if (!placed) {
            dao.upsert(
                com.btsoftware.launcher.data.db.NativeWidgetEntity(
                    kind = kind.name,
                    page = page,
                    row = 0,
                    col = 0,
                    spanCols = spanC,
                    spanRows = spanR
                )
            )
        }
    }

    suspend fun removeNativeWidget(id: Long) {
        db.nativeWidgetDao().delete(id)
    }

    fun onTrimMemory(level: Int) {
        appRepository.trimIcons(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            appScope.launch { monitor.selfRefresh() }
        }
    }
}

/** Nullable global access for receivers/services. */
@Volatile
var LauncherGraphOrNull: LauncherGraph? = null
    internal set

val Context.launcherGraph: LauncherGraph
    get() = checkNotNull(LauncherGraphOrNull) { "LauncherGraph not initialised" }

/** Explicit accessor for composables/services that already hold a context. */
fun requireGraph(): LauncherGraph =
    checkNotNull(LauncherGraphOrNull) { "LauncherGraph not initialised" }
