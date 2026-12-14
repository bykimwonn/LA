package com.btsoftware.launcher.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Process
import android.os.UserManager
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.btsoftware.launcher.data.db.AppLayoutEntity
import com.btsoftware.launcher.data.db.AppLayoutDao
import com.btsoftware.launcher.data.db.FolderDao
import com.btsoftware.launcher.data.db.FolderEntity
import com.btsoftware.launcher.data.model.AppCategory
import com.btsoftware.launcher.data.model.AppInfo
import com.btsoftware.launcher.data.model.FolderItem
import com.btsoftware.launcher.data.model.IconMask
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * AppRepository — reactive app discovery + bounded icon cache.
 *
 * - LauncherApps.Callback reacts to installs/updates/removals instantly.
 * - Icons are downsampled to the exact grid pixel size on Dispatchers.IO and
 *   kept in an LruCache capped at 12% of the available app heap.
 * - Grid coordinates, folders, hidden apps and custom labels live in Room.
 */
class AppRepository(
    context: Context,
    private val layoutDao: AppLayoutDao,
    private val folderDao: FolderDao
) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Packages pinned to the dock — auto-sort never files them into folders. */
    @Volatile
    var dockFilter: Set<String> = emptySet()
    private val launcherApps =
        appContext.getSystemService(Context.LAUNCHER_APPS_SERVICE) as android.content.pm.LauncherApps
    private val userManager = appContext.getSystemService(Context.USER_SERVICE) as UserManager
    private val packageManager = appContext.packageManager

    /** Target icon size in px: 52.dp grid slot rendered at xxhdpi≈ 156px, capped. */
    var iconSizePx: Int = 156

    // ---- Bounded icon cache: 12% of available app heap ---------------------
    private val iconCache: LruCache<String, ImageBitmap> by lazy {
        val maxKb = (Runtime.getRuntime().maxMemory() / 1024).toInt()
        val cacheKb = (maxKb * 12) / 100
        object : LruCache<String, ImageBitmap>(cacheKb) {
            override fun sizeOf(key: String, value: ImageBitmap): Int =
                (value.width * value.height * 4) / 1024
        }
    }

    private val _apps = MutableStateFlow<List<AppInfo>>(emptyList())
    val apps: StateFlow<List<AppInfo>> = _apps.asStateFlow()

    private val _folders = MutableStateFlow<List<FolderItem>>(emptyList())
    val folders: StateFlow<List<FolderItem>> = _folders.asStateFlow()

    private val _layouts = MutableStateFlow<Map<String, AppLayoutEntity>>(emptyMap())
    val layouts: StateFlow<Map<String, AppLayoutEntity>> = _layouts.asStateFlow()

    private val badgeCounts = ConcurrentHashMap<String, Int>()
    private val iconPacks = ConcurrentHashMap<String, IconPackManager.PackIcon>()
    private var packManager: IconPackManager? = null

    /** Currently applied icon-pack package (null = stock launcher icons). */
    private val _iconPack = MutableStateFlow<String?>(null)
    val iconPack: kotlinx.coroutines.flow.StateFlow<String?> = _iconPack
    private var iconMask: IconMask = IconMask.SQUIRCLE

    private val callback = object : android.content.pm.LauncherApps.Callback() {
        override fun onPackageAdded(packageName: String, user: android.os.UserHandle) {
            scope.launch { refresh() }
        }
        override fun onPackageRemoved(packageName: String, user: android.os.UserHandle) {
            scope.launch { refresh() }
        }
        override fun onPackageChanged(packageName: String, user: android.os.UserHandle) {
            scope.launch { refresh() }
        }
        override fun onPackagesAvailable(
            packageNames: Array<out String>,
            user: android.os.UserHandle,
            replacing: Boolean
        ) {
            scope.launch { refresh() }
        }

        override fun onPackagesUnavailable(
            packageNames: Array<out String>,
            user: android.os.UserHandle,
            replacing: Boolean
        ) {
            scope.launch { refresh() }
        }
    }

    init {
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : LifecycleEventObserver {
            override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
                when (event) {
                    Lifecycle.Event.ON_START -> onAppForeground()
                    Lifecycle.Event.ON_STOP -> onAppBackground()
                    else -> Unit
                }
            }
        })
        scope.launch {
            layoutDao.observeAll().collect { list ->
                _layouts.value = list.associateBy { it.packageName }
                // Mirror hidden flags + custom labels into the hot app list so
                // toggling "Hide app" reflects immediately without a rescan.
                val hiddenPkgs = list.filter { it.hidden }.map { it.packageName }.toSet()
                val overrides = list.mapNotNull { l -> l.labelOverride?.let { l.packageName to it } }.toMap()
                _apps.update { current ->
                    current.map { app ->
                        app.copy(
                            isHidden = app.packageName in hiddenPkgs,
                            label = overrides[app.packageName] ?: app.label
                        )
                    }
                }
            }
        }
        scope.launch {
            folderDao.observeAll().collect { rebuildFolders() }
        }
        scope.launch { refresh() }
    }

    fun onAppForeground() {
        launcherApps.registerCallback(callback, null)
        scope.launch { refresh() }
    }

    fun onAppBackground() {
        launcherApps.unregisterCallback(callback)
        // ComponentCallbacks2.onTrimMemory also trims; this is the belt-and-braces path.
        iconCache.trimToSize(iconCache.maxSize() / 2)
    }

    /** Purge non-visible icon cache entries (called from BTLauncherApp.onTrimMemory). */
    fun trimIcons(level: Int) {
        when (level) {
            ComponentCallbacks2Level.MODERATE -> iconCache.trimToSize(iconCache.maxSize() / 2)
            ComponentCallbacks2Level.COMPLETE -> iconCache.evictAll()
            else -> iconCache.trimToSize((iconCache.maxSize() * 3) / 4)
        }
    }

    fun setIconMask(mask: IconMask) {
        if (iconMask != mask) {
            iconMask = mask
            iconCache.evictAll()
            scope.launch { refresh() }
        }
    }

    fun setIconPack(packageName: String?) {
        if (_iconPack.value == packageName) return
        _iconPack.value = packageName
        iconPacks.clear()
        if (!packageName.isNullOrBlank()) {
            scope.launch {
                val manager = IconPackManager(appContext)
                val pack = manager.load(packageName)
                packManager = manager
                pack.componentIcons.forEach { (key, icon) -> iconPacks[key] = icon }
                iconCache.evictAll()
                refresh()
            }
        } else {
            packManager = null
            iconCache.evictAll()
            scope.launch { refresh() }
        }
    }

    /** Re-scan installed launcher activities and rebuild [apps]. */
    suspend fun refresh() = withContext(Dispatchers.IO) {
        val user = Process.myUserHandle()
        val entries = mutableListOf<AppInfo>()

        // Launchable activities: LauncherApps is the reactive, user-aware source.
        val activities = launcherApps.getActivityList(null, user)
        for (info in activities) {
            val pkg = info.activityInfo.packageName
            if (pkg == appContext.packageName) continue
            val label = runCatching {
                info.getLabel().toString()
            }.getOrDefault(info.activityInfo.name.substringAfterLast('.'))
            val layout = _layouts.value[pkg]
            entries += AppInfo(
                key = "$pkg/${info.activityInfo.name}",
                label = layout?.labelOverride ?: label,
                packageName = pkg,
                activityName = info.activityInfo.name,
                icon = null, // decoded lazily on first composition
                isHidden = layout?.hidden == true,
                category = categorize(pkg, label)
            )
        }

        // Custom labels + hidden flags from Room may not be loaded yet.
        val layouts = layoutDao.getAll()
        val hidden = layouts.filter { it.hidden }.map { it.packageName }.toSet()
        val labels = layouts.mapNotNull { l -> l.labelOverride?.let { l.packageName to it } }.toMap()
        val normalized = entries.map {
            it.copy(
                isHidden = it.packageName in hidden,
                label = labels[it.packageName] ?: it.label,
                badgeCount = badgeCounts[it.packageName] ?: 0
            )
        }.sortedWith(compareBy({ it.label.lowercase() }, { it.packageName }))

        // Prune layout rows for uninstalled non-hidden packages.
        layoutDao.pruneHiddenNotIn(normalized.map { it.packageName })

        // Smart folders: auto-file apps the user hasn't explicitly placed so
        // the home screen never scatters (idempotent — filed apps are skipped).
        autoSortIntoFolders(normalized, layouts)

        _apps.value = normalized
        rebuildFolders()
    }

    /**
     * Files every not-yet-placed, not-yet-filed app into its [SmartFolders]
     * folder. Runs on each refresh so newly installed apps are detected too.
     * Apps the user explicitly placed on the grid (row >= 0) are respected.
     */
    private suspend fun autoSortIntoFolders(
        apps: List<AppInfo>,
        layouts: List<com.btsoftware.launcher.data.db.AppLayoutEntity>
    ) {
        val inFolder = layouts.filter { it.folderId != null }.map { it.packageName }.toSet()
        val placed = layouts.filter { it.folderId == null && it.row >= 0 }
            .map { it.packageName }.toSet()
        val layoutByPkg = layouts.associateBy { it.packageName }

        val pending = linkedMapOf<String, MutableList<String>>()
        val dock = dockFilter
        for (app in apps) {
            if (app.isHidden || app.packageName in dock ||
                app.packageName in inFolder || app.packageName in placed
            ) continue
            val folderName = SmartFolders.folderNameFor(
                app.packageName, app.label, app.category
            ) ?: continue
            pending.getOrPut(folderName) { mutableListOf() }.add(app.packageName)
        }
        if (pending.isEmpty()) return

        val existing = folderDao.getAll().associateBy { it.name.trim().lowercase() }
        for ((folderName, packages) in pending) {
            val id = existing[folderName.trim().lowercase()]?.id
                ?: folderDao.upsert(
                    com.btsoftware.launcher.data.db.FolderEntity(name = folderName, page = 0)
                )
            // Keep folders MIUI-compact: never auto-file past 6 apps —
            // the rest stay on the home pages for the user to arrange.
            val capacity = 6 - layouts.count { it.folderId == id }
            if (capacity <= 0) continue
            val filing = packages.take(capacity)
            // UPDATE only touches existing rows — apps that were never placed
            // have no layout row yet, so insert one with the folder attached.
            val withRow = filing.filter { layoutByPkg.containsKey(it) }
            val withoutRow = filing.filter { !layoutByPkg.containsKey(it) }
            if (withRow.isNotEmpty()) layoutDao.assignToFolder(withRow, id)
            for (pkg in withoutRow) {
                layoutDao.upsert(
                    com.btsoftware.launcher.data.db.AppLayoutEntity(
                        packageName = pkg,
                        folderId = id
                    )
                )
            }
        }
    }

    /** Move an app out of its folder onto the first free home cell. */
    suspend fun moveOutOfFolderToHome(pkg: String, rows: Int, cols: Int) =
        withContext(Dispatchers.IO) {
            val all = layoutDao.getAll()
            val folders = folderDao.getAll()
            val maxPage = maxOf(
                all.maxOfOrNull { it.page } ?: 0,
                folders.maxOfOrNull { it.page } ?: 0
            )
            val pageCount = maxOf(3, maxPage + 1)
            val occupied = Array(pageCount) { Array(rows) { BooleanArray(cols) } }
            fun occupy(p: Int, r: Int, c: Int, sc: Int, sr: Int) {
                if (p !in 0 until pageCount) return
                for (rr in r until minOf(r + sr, rows)) {
                    for (cc in c until minOf(c + sc, cols)) occupied[p][rr][cc] = true
                }
            }
            for (l in all) {
                if (l.folderId == null && l.row >= 0 && l.col >= 0) {
                    occupy(l.page, l.row, l.col, 1, 1)
                }
            }
            for (f in folders) {
                if (f.row >= 0 && f.col >= 0) occupy(f.page, f.row, f.col, 2, 2)
            }
            var spot: Triple<Int, Int, Int>? = null
            search@ for (p in 0 until pageCount) {
                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        if (!occupied[p][r][c]) {
                            spot = Triple(p, r, c)
                            break@search
                        }
                    }
                }
            }
            val (page, row, col) = spot ?: Triple(0, 0, 0)
            layoutDao.placeOnHome(pkg, page, row, col)
        }

    /** Show/hide an app across the whole launcher. */
    suspend fun hideApp(pkg: String, hidden: Boolean) = withContext(Dispatchers.IO) {
        layoutDao.setHidden(pkg, hidden)
    }

    /** Update unread badge counts coming from BTNotificationService. */
    fun updateBadges(counts: Map<String, Int>) {
        badgeCounts.clear()
        badgeCounts.putAll(counts)
        _apps.update { list ->
            list.map { it.copy(badgeCount = counts[it.packageName] ?: 0) }
        }
        scope.launch { rebuildFolders() }
    }

    private suspend fun rebuildFolders() = withContext(Dispatchers.Default) {
        val folderEntities = folderDao.getAll()
        val layouts = layoutDao.getAll().filter { it.folderId != null }
        val appsByPkg = _apps.value.associateBy { it.packageName }
        val result = folderEntities.map { entity ->
            val children = layouts.filter { it.folderId == entity.id }
                .sortedBy { it.sortOrder }
                .mapNotNull { appsByPkg[it.packageName] }
            FolderItem(
                id = entity.id,
                name = entity.name,
                apps = children,
                badgeCount = children.sumOf { it.badgeCount },
                previewIcons = children.take(9).mapNotNull { c -> c.icon ?: iconFor(c) },
                page = entity.page,
                row = entity.row,
                col = entity.col
            )
        }
        _folders.value = result
    }

    /** Resolve (and cache) the grid-sized icon for [app]. Safe on main thread. */
    fun iconFor(app: AppInfo): ImageBitmap? {
        app.icon?.let { return it }
        val cached = iconCache.get(app.packageName)
        if (cached != null) return cached
        val decoded = decodeIcon(app) ?: return null
        iconCache.put(app.packageName, decoded)
        return decoded
    }

    /** Synchronous icon decode used by [iconFor]; also callable off-main. */
    fun decodeIcon(app: AppInfo): ImageBitmap? = runCatching {
        packIcon(app.packageName)?.let { return it }
        // External icon pack component mapping (appfilter.xml).
        packManager?.iconFor(app.packageName, app.activityName, iconSizePx)
            ?.let { packed -> return maskIfRaw(packed) }
        val drawable: Drawable = appContext.packageManager.getApplicationIcon(app.packageName)
        drawableToBitmap(drawable, iconSizePx, iconMask)
    }.getOrNull()

    /** Fire-and-forget async icon warm-up (keeps composition jank-free). */
    fun warmIcon(app: AppInfo, onReady: (ImageBitmap) -> Unit) {
        scope.launch {
            val bmp = withContext(Dispatchers.IO) { decodeIcon(app) } ?: return@launch
            iconCache.put(app.packageName, bmp)
            withContext(Dispatchers.Main) { onReady(bmp) }
        }
    }

    private fun packIcon(pkg: String): ImageBitmap? {
        val packIcon = iconPacks[pkg] ?: return null
        return iconCache.get("pack:$pkg") ?: packIcon.bitmap?.also {
            iconCache.put("pack:$pkg", it)
        }
    }

    // ---- Helpers ----------------------------------------------------------

    /** Re-mask a raw pack bitmap so it matches the selected icon shape. */
    private fun maskIfRaw(packed: ImageBitmap): ImageBitmap {
        val bitmap = android.graphics.Bitmap.createBitmap(
            iconSizePx, iconSizePx, android.graphics.Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(bitmap)
        val path = maskPath(iconMask, iconSizePx.toFloat(), iconSizePx.toFloat())
        canvas.save()
        canvas.clipPath(path)
        val src = packed.asAndroidBitmap()
        val dst = android.graphics.Rect(0, 0, iconSizePx, iconSizePx)
        canvas.drawBitmap(src, null, dst, null)
        canvas.restore()
        return bitmap.asImageBitmap()
    }

    private fun drawableToBitmap(drawable: Drawable, size: Int, mask: IconMask): ImageBitmap {
        val bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val path = maskPath(mask, size.toFloat(), size.toFloat())
        canvas.save()
        canvas.clipPath(path)
        when (drawable) {
            is AdaptiveIconDrawable -> {
                // Flatten adaptive icon: background layer + foreground inset 20%.
                drawable.background?.setBounds(0, 0, size, size)
                drawable.background?.draw(canvas)
                val inset = (size * 0.20f).toInt()
                drawable.foreground?.setBounds(inset, inset, size - inset, size - inset)
                drawable.foreground?.draw(canvas)
            }
            else -> {
                val w = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth else size
                val h = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight else size
                val scale = minOf(size.toFloat() / w, size.toFloat() / h)
                val dw = (w * scale).toInt()
                val dh = (h * scale).toInt()
                val left = (size - dw) / 2
                val top = (size - dh) / 2
                drawable.setBounds(left, top, left + dw, top + dh)
                drawable.draw(canvas)
            }
        }
        canvas.restore()
        return bitmap.asImageBitmap()
    }

    companion object {
        /** Builds the clipping path for each adaptive icon mask shape. */
        fun maskPath(mask: IconMask, w: Float, h: Float): Path {
            val path = Path()
            val min = minOf(w, h)
            when (mask) {
                IconMask.CIRCLE -> path.addOval(RectF(0f, 0f, w, h), Path.Direction.CW)
                IconMask.ROUNDED_SQUARE -> {
                    val r = min * 0.20f
                    path.addRoundRect(RectF(0f, 0f, w, h), r, r, Path.Direction.CW)
                }
                IconMask.SQUIRCLE -> {
                    // Superellipse approximation with cubic segments (n ≈ 4).
                    val cx = w / 2f
                    val cy = h / 2f
                    val rx = w / 2f
                    val ry = h / 2f
                    val k = 0.5523f
                    path.moveTo(cx, 0f)
                    path.cubicTo(cx + rx * k, 0f, w, cy - ry * k, w, cy)
                    path.cubicTo(w, cy + ry * k, cx + rx * k, h, cx, h)
                    path.cubicTo(cx - rx * k, h, 0f, cy + ry * k, 0f, cy)
                    path.cubicTo(0f, cy - ry * k, cx - rx * k, 0f, cx, 0f)
                    path.close()
                    // Tighten corners slightly for a real squircle feel.
                    val r = min * 0.28f
                    val tighten = Path().apply {
                        addRoundRect(RectF(0f, 0f, w, h), r, r, Path.Direction.CW)
                    }
                    path.op(tighten, Path.Op.INTERSECT)
                }
                IconMask.TEARDROP -> {
                    val r = min * 0.5f
                    val tail = min * 0.18f
                    path.moveTo(0f, r)
                    path.quadTo(0f, 0f, r, 0f)
                    path.lineTo(w - r - tail, 0f)
                    path.quadTo(w, 0f, w, r + tail)
                    path.lineTo(w, h - r)
                    path.quadTo(w, h, w - r, h)
                    path.lineTo(r, h)
                    path.quadTo(0f, h, 0f, h - r)
                    path.close()
                }
            }
            return path
        }

        /** Heuristic smart categorisation for the App Vault drawer. */
        fun categorize(packageName: String, label: String): AppCategory {
            val pkg = packageName.lowercase()
            val name = label.lowercase()
            return when {
                listOf("ai", "dev", "studio", "code", "termux", "github", "kotlin", "android")
                    .any { it in pkg || it in name } -> AppCategory.AI_DEV
                listOf("study", "learn", "school", "edu", "dictionary", "wikipedia", "notes", "flashcard")
                    .any { it in pkg || it in name } -> AppCategory.STUDY
                listOf("media", "music", "video", "player", "gallery", "photo", "camera", "netflix", "youtube", "spotify")
                    .any { it in pkg || it in name } -> AppCategory.MEDIA
                listOf("whatsapp", "telegram", "twitter", "instagram", "facebook", "social", "chat", "messenger")
                    .any { it in pkg || it in name } -> AppCategory.SOCIAL
                listOf("tools", "calculator", "file", "manager", "settings", "clock", "weather", "browser", "vpn")
                    .any { it in pkg || it in name } -> AppCategory.TOOLS
                else -> AppCategory.TOOLS
            }
        }

        /** T9 + subsequence fuzzy match used by the Command Palette. */
        fun matches(query: String, target: String): Boolean {
            if (query.isBlank()) return true
            val q = query.trim().lowercase()
            val t = target.lowercase()
            if (t.startsWith(q)) return true
            if (t.contains(q)) return true
            // T9: translate query to digits and compare against the target's T9 form.
            val t9Query = q.map { t9Key(it) }.filter { it != '0' }.joinToString("")
            if (t9Query.isNotEmpty() && t9Query.length <= t.length) {
                val t9Target = t.map { t9Key(it) }
                var qi = 0
                for (ch in t9Target) {
                    if (qi < t9Query.length && ch == t9Query[qi]) qi++
                }
                if (qi == t9Query.length) return true
            }
            // Subsequence fuzzy match (e.g. "wup" → WhatsApp).
            var idx = 0
            for (ch in t) {
                if (idx < q.length && ch == q[idx]) idx++
            }
            return idx == q.length
        }

        fun t9Key(c: Char): Char = when (c) {
            in 'a'..'c' -> '2'
            in 'd'..'f' -> '3'
            in 'g'..'i' -> '4'
            in 'j'..'l' -> '5'
            in 'm'..'o' -> '6'
            in 'p'..'s' -> '7'
            in 't'..'v' -> '8'
            in 'w'..'z' -> '9'
            else -> c
        }

        /** Launch a resolved app through LauncherApps (user-aware). */
        fun launch(context: Context, app: AppInfo) {
            runCatching {
                val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE)
                    as android.content.pm.LauncherApps
                val componentName = ComponentName(app.packageName, app.activityName)
                val intent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    component = componentName
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                }
                context.startActivity(intent)
            }.onFailure {
                runCatching {
                    val pm = context.packageManager
                    val launch = pm.getLaunchIntentForPackage(app.packageName)
                    if (launch != null) {
                        launch.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        context.startActivity(launch)
                    }
                }
            }
        }

        /** Launch a raw package (sidebar/dock fallback). */
        fun launchPackage(context: Context, packageName: String) {
            val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            if (intent != null) {
                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                runCatching { context.startActivity(intent) }
            }
        }
    }

    /** Local mirror of ComponentCallbacks2 levels (avoids importing android content in tests). */
    private object ComponentCallbacks2Level {
        const val MODERATE = 20
        const val COMPLETE = 80
    }
}
