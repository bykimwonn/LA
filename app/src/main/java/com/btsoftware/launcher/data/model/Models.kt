package com.btsoftware.launcher.data.model

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap

/**
 * Immutable UI state models for BT Launcher.
 *
 * Every model is annotated with @Immutable so Compose can skip recomposition
 * of any subtree whose state did not change — a hard requirement for the
 * sub-16ms frame budget on Redmi 14C (Helio G81-class hardware).
 */

/** Smart category assigned to each installed app for the App Vault drawer. */
enum class AppCategory(val label: String) {
    ALL("All"),
    AI_DEV("AI & Dev"),
    STUDY("Study"),
    TOOLS("Tools"),
    MEDIA("Media"),
    SOCIAL("Social")
}

/** A single installed, launchable application. */
@Immutable
data class AppInfo(
    val key: String,
    val label: String,
    val packageName: String,
    val activityName: String,
    val icon: ImageBitmap? = null,
    val isHidden: Boolean = false,
    val category: AppCategory = AppCategory.ALL,
    val badgeCount: Int = 0,
    val isPinnedToDock: Boolean = false
) {
    /** Stable identity used as a Compose key. */
    val id: String get() = key

    /** True when this app is a first-party BT app (protected by BT Shield). */
    val isBtApp: Boolean
        get() = packageName.startsWith("com.btsoftware") ||
            label.contains("BT", ignoreCase = false)
}

/** A translucent frosted-glass folder holding child apps. */
@Immutable
data class FolderItem(
    val id: Long,
    val name: String,
    val apps: List<AppInfo>,
    val badgeCount: Int,
    val previewIcons: List<ImageBitmap> = emptyList(),
    val page: Int = 0,
    val row: Int = -1,
    val col: Int = -1
)

/** Live battery / charging telemetry for the monitor, island and widgets. */
@Immutable
data class BatteryTelemetry(
    val percent: Int = 50,
    val isCharging: Boolean = false,
    val isPluggedIn: Boolean = false,
    val currentMa: Int = 0,
    val voltageMv: Int = 0,
    val wattageW: Float = 0f,
    val temperatureC: Float = 25f,
    val targetPercent: Int = 85,
    val chargeAlarmFired: Boolean = false,
    val statusText: String = "Discharging"
) {
    val chargingWattageText: String get() = String.format("%.1f W", wattageW)
}

/** Live system performance sample for the cleaner widget / BT Shield tab. */
@Immutable
data class PerfMetrics(
    val ramUsedMb: Long = 0,
    val ramTotalMb: Long = 0,
    val ramUsedPercent: Int = 0,
    val batteryTempC: Float = 25f,
    val cpuTempC: Float = 25f,
    val junkCacheMb: Long = 0,
    val isThermalWarning: Boolean = false
) {
    val ramText: String
        get() = "${ramUsedMb / 1024} MB / ${ramTotalMb / 1024} MB"
}

/** Grid geometry presets for the hybrid home canvas. */
enum class GridMode(val cols: Int, val rows: Int, val label: String) {
    FOUR_BY_FIVE(4, 5, "4 × 5"),
    FOUR_BY_SIX(4, 6, "4 × 6"),
    FIVE_BY_SIX(5, 6, "5 × 6")
}

/** Adaptive icon mask shapes. */
enum class IconMask(val label: String) {
    SQUIRCLE("Squircle"),
    CIRCLE("Circle"),
    ROUNDED_SQUARE("Rounded Square"),
    TEARDROP("Teardrop")
}

/** Custom top status-bar battery indicator styles. */
enum class BatteryStyle(val label: String) {
    BOLD_NUMERIC_PILL("Bold Numeric Pill"),
    RING_GAUGE("Ring Gauge"),
    MINIMALIST_TEXT("Minimalist Text"),
    HIDDEN("Hidden")
}

/** BT Island states. */
enum class IslandState { SLEEP, MINIMAL, EXPANDED }

/** What is currently pushing content into BT Island (priority order). */
enum class IslandContent { NONE, MEDIA, CALL, CHARGING, ALERT, THERMAL }

/** Side the Edge Sidebar is anchored to. */
enum class SidebarSide { LEFT, RIGHT }

/** Instant switchable themes. */
enum class ThemeName(val label: String) {
    TACTILE_GLASS_HUD("Tactile Glass HUD"),
    AMOLED_STEALTH("AMOLED Stealth"),
    CYBER_DEV_TERMINAL("Cyber Dev Terminal"),
    MATERIAL_YOU_DYNAMIC("Material You Dynamic"),
    MONOCHROME_STUDY_FOCUS("Monochrome Study Focus")
}

/** Quick hardware utilities available in the Edge Sidebar bottom slot. */
enum class SidebarUtility(val label: String) {
    FLASHLIGHT("Flashlight"),
    MINI_CALCULATOR("Mini Calculator"),
    WIFI_PANEL("Wi-Fi / Hotspot"),
    SCREEN_LOCK("Screen Lock")
}

/** A pinned middle-slot sidebar app. */
@Immutable
data class SidebarApp(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap?,
    val slotIndex: Int
)

/** The five built-in native Compose widgets. */
enum class NativeWidgetKind(val label: String) {
    BATTERY_MONITOR("Battery & Charging Monitor"),
    PERFORMANCE_CLEANER("System Performance & Cleaner"),
    BT_PLAYER_DECK("BT Player Mini-Deck"),
    SPEED_DIAL("BT Phone Speed-Dial"),
    FOCUS_TIMER("Focus Timer & Math Scratchpad")
}

/** A widget placed on a home grid page. */
@Immutable
data class NativeWidgetModel(
    val id: Long,
    val kind: NativeWidgetKind,
    val page: Int,
    val row: Int,
    val col: Int,
    val spanCols: Int,
    val spanRows: Int
)

/** A standard third-party AppWidget placed on a home page. */
@Immutable
data class SystemWidgetModel(
    val id: Long,
    val appWidgetId: Int,
    val page: Int,
    val row: Int,
    val col: Int,
    val spanCols: Int,
    val spanRows: Int,
    val label: String
)

/** Immutable snapshot of a placed home item used by the grid renderer. */
/**
 * Smart folder tiles span 2×2 grid cells so they read as prominent grouped
 * containers instead of scattering single icons (design/home-folders.jpg).
 */
const val FOLDER_SPAN: Int = 2

sealed interface HomeItem {
    val page: Int
    val row: Int
    val col: Int

    @Immutable
    data class App(override val page: Int, override val row: Int, override val col: Int, val app: AppInfo) : HomeItem

    @Immutable
    data class Folder(override val page: Int, override val row: Int, override val col: Int, val folder: FolderItem) : HomeItem

    @Immutable
    data class Widget(override val page: Int, override val row: Int, override val col: Int, val widget: NativeWidgetModel) : HomeItem

    @Immutable
    data class SystemWidget(override val page: Int, override val row: Int, override val col: Int, val widget: SystemWidgetModel) : HomeItem
}

/** Root launcher configuration derived from DataStore preferences. */
@Immutable
data class LauncherConfig(
    val theme: ThemeName = ThemeName.TACTILE_GLASS_HUD,
    val gridMode: GridMode = GridMode.FOUR_BY_FIVE,
    val iconMask: IconMask = IconMask.ROUNDED_SQUARE,
    val batteryStyle: BatteryStyle = BatteryStyle.BOLD_NUMERIC_PILL,

    // Modules (BT Control Center → tab 1)
    val islandEnabled: Boolean = true,
    val lockIslandEnabled: Boolean = true,
    val edgeSidebarEnabled: Boolean = true,
    val batteryBarEnabled: Boolean = true,
    val chargingAlarmEnabled: Boolean = true,
    val targetChargePercent: Int = 85,
    val performanceMonitorEnabled: Boolean = true,
    val commandBarEnabled: Boolean = true,

    // Sidebar & gestures (tab 2)
    val sidebarSide: SidebarSide = SidebarSide.RIGHT,
    val sidebarPillWidthDp: Float = 5f,
    val sidebarPillHeightDp: Float = 72f,
    val sidebarPillOpacity: Float = 0.9f,
    val sidebarPillOffset: Float = 0f,
    val sidebarTint: String = "ACCENT",
    val sidebarOverlayMode: Boolean = false,
    val cleanModeEnabled: Boolean = false,
    val doubleTapToLock: Boolean = true,
    val drawerSensitivity: Float = 1f,
    val quickUtilities: Set<SidebarUtility> = SidebarUtility.values().toSet(),

    // Dock + themes
    val dockPackages: List<String> = listOf(
        "com.android.dialer",
        "com.google.android.apps.messaging",
        "com.whatsapp",
        "com.android.camera"
    ),
    val autoMonochromeEnabled: Boolean = false,
    val monoStartHour: Int = 3,
    val monoStartMinute: Int = 0,
    val monoEndHour: Int = 5,
    val monoEndMinute: Int = 30,

    // Vault
    val vaultPin: String = "",
    val biometricUnlockEnabled: Boolean = true
)

/** Colour tokens for the active theme. */
@Immutable
data class ThemeTokens(
    val name: ThemeName,
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val accent: Color,
    val accentAlt: Color,
    val outline: Color,
    val isLight: Boolean = false,
    val scrimAlpha: Float = 0.62f
)

/** Live media session state surfaced by BT Island and the Mini-Deck widget. */
@Immutable
data class MediaUiState(
    val packageName: String = "",
    val appLabel: String = "",
    val title: String = "",
    val artist: String = "",
    val albumArt: ImageBitmap? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L
) {
    val hasSession: Boolean get() = title.isNotEmpty()
}

/** Live call state surfaced by BT Island. */
enum class CallState { IDLE, RINGING, OFFHOOK }

@Immutable
data class CallUiState(
    val state: CallState = CallState.IDLE,
    val number: String = "",
    val isIncoming: Boolean = false
)

/** Result of a 1-Tap Boost & Clean run. */
@Immutable
data class BoostResult(
    val freedBytes: Long,
    val killedCount: Int,
    val protectedCount: Int
) {
    val freedText: String
        get() {
            val mb = freedBytes / (1024.0 * 1024.0)
            return if (mb >= 1000) String.format("%.1f GB", mb / 1024) else String.format("%.0f MB", mb)
        }
}

/** One row in the BT Shield classification table. */
@Immutable
data class ShieldEntry(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap?,
    val isProtected: Boolean,
    val isRunning: Boolean,
    val userLocked: Boolean
)
