package com.btsoftware.launcher.monitor

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Process
import com.btsoftware.launcher.data.AppRepository
import com.btsoftware.launcher.data.LauncherPreferencesRepository
import com.btsoftware.launcher.data.model.BoostResult
import com.btsoftware.launcher.data.model.ShieldEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * BT Shield — protected-apps whitelist and the 1-Tap Boost & Clean optimizer.
 *
 * MANDATORY DEFAULT PROTECTION RULE:
 * Any package starting with `com.btsoftware` OR containing "BT" in its app
 * label (BT Phone, BT Player, BT Lockdown, BT Chart, BT AI, BT Remote,
 * BT Learning …) is locked into the BT Shield Protected list by default and
 * is NEVER killed, stopped or cleared during automatic or 1-tap boosts.
 */
class BTShieldManager(
    private val context: Context,
    private val appRepository: AppRepository,
    private val monitor: BTSystemMonitor,
    private val prefs: LauncherPreferencesRepository
) {

    private val _entries = MutableStateFlow<List<ShieldEntry>>(emptyList())
    val entries: StateFlow<List<ShieldEntry>> = _entries.asStateFlow()

    /** User overrides: packages explicitly force-killed despite protection. */
    private val userUnlocked = mutableSetOf<String>()

    private val activityManager: ActivityManager =
        context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager

    // -----------------------------------------------------------------------
    // Classification
    // -----------------------------------------------------------------------

    /** The mandatory default protection rule. */
    fun isProtectedByDefault(packageName: String, label: String): Boolean =
        packageName.startsWith("com.btsoftware") || label.contains("BT")

    fun isProtected(packageName: String, label: String): Boolean {
        if (packageName in userUnlocked) return false
        return isProtectedByDefault(packageName, label)
    }

    /** Full scan of installed user apps → shield table. */
    suspend fun scan(): List<ShieldEntry> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val running = mutableSetOf<String>()
        val procs = activityManager.runningAppProcesses
        if (procs != null) {
            for (proc in procs) {
                val important =
                    proc.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE ||
                        proc.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
                if (important) {
                    proc.processName?.substringBefore(':')?.let { name -> running.add(name) }
                }
            }
        }

        appRepository.apps.value
            .filter { it.packageName != context.packageName }
            .map { app ->
                ShieldEntry(
                    packageName = app.packageName,
                    label = app.label,
                    icon = appRepository.iconFor(app),
                    isProtected = isProtected(app.packageName, app.label),
                    isRunning = app.packageName in running,
                    userLocked = app.packageName in userUnlocked
                )
            }
            .sortedWith(
                compareByDescending<ShieldEntry> { it.isProtected }
                    .thenBy { it.label.lowercase() }
            )
            .also { _entries.value = it }
    }

    /** Explicitly allow the user to stop a protected app from Process Manager. */
    fun unlockForStop(packageName: String) {
        userUnlocked.add(packageName)
    }

    fun reLock(packageName: String) {
        userUnlocked.remove(packageName)
    }

    // -----------------------------------------------------------------------
    // 1-Tap Boost & Clean
    // -----------------------------------------------------------------------

    /**
     * 1. Clears temporary launcher/external cache directories (exact MB freed).
     * 2. Skips all BT Shield protected apps completely.
     * 3. Stops only the non-protected background apps selected by the user.
     */
    suspend fun boost(selectedKillable: Set<String> = emptySet()): BoostResult =
        withContext(Dispatchers.Default) {
            // 1. Cache directories we legitimately own.
            var freed = monitor.clearCaches()

            // 2/3. Kill only explicitly selected, non-protected packages.
            val killable = selectedKillable.filter { pkg ->
                val label = appRepository.apps.value
                    .firstOrNull { it.packageName == pkg }?.label ?: pkg
                !isProtected(pkg, label) && pkg != context.packageName
            }
            var killed = 0
            for (pkg in killable) {
                runCatching {
                    activityManager.killBackgroundProcesses(pkg)
                    killed++
                }
            }

            // Memory pressure relief for the launcher itself.
            Runtime.getRuntime().gc()

            // Protected count reported in the island/toast summary.
            val protectedCount = appRepository.apps.value.count {
                isProtected(it.packageName, it.label)
            }

            BoostResult(
                freedBytes = freed,
                killedCount = killed,
                protectedCount = protectedCount
            )
        }

    /** Refresh cached perf numbers after a boost. */
    fun noteRefresh() {
        monitor.selfRefresh()
    }

    companion object {
        /** Default heavy background apps pre-selected in the cleaner tab. */
        val HEAVY_HINTS = listOf(
            "games", "video", "stream", "shop", "social", "news", "browser"
        )
    }
}
