package com.btsoftware.launcher.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.btsoftware.launcher.data.model.BatteryStyle
import com.btsoftware.launcher.data.model.GridMode
import com.btsoftware.launcher.data.model.IconMask
import com.btsoftware.launcher.data.model.LauncherConfig
import com.btsoftware.launcher.data.model.SidebarSide
import com.btsoftware.launcher.data.model.SidebarUtility
import com.btsoftware.launcher.data.model.ThemeName
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "bt_launcher_prefs")

/**
 * LauncherPreferencesRepository — every BT Control Center setting persisted
 * through androidx.datastore.preferences as an immutable [LauncherConfig].
 */
class LauncherPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME = stringPreferencesKey("theme")
        val GRID_MODE = stringPreferencesKey("grid_mode")
        val ICON_MASK = stringPreferencesKey("icon_mask")
        val ICON_PACK = stringPreferencesKey("icon_pack")
        val BATTERY_STYLE = stringPreferencesKey("battery_style")

        // Modules
        val ISLAND_ENABLED = booleanPreferencesKey("island_enabled")
        val LOCK_ISLAND_ENABLED = booleanPreferencesKey("lock_island_enabled")
        val SIDEBAR_ENABLED = booleanPreferencesKey("sidebar_enabled")
        val BATTERY_BAR_ENABLED = booleanPreferencesKey("battery_bar_enabled")
        val CHARGING_ALARM_ENABLED = booleanPreferencesKey("charging_alarm_enabled")
        val TARGET_CHARGE = intPreferencesKey("target_charge_percent")
        val PERF_MONITOR_ENABLED = booleanPreferencesKey("perf_monitor_enabled")
        val COMMAND_BAR_ENABLED = booleanPreferencesKey("command_bar_enabled")

        // Sidebar & gestures
        val SIDEBAR_SIDE = stringPreferencesKey("sidebar_side")
        val SIDEBAR_PILL_WIDTH = floatPreferencesKey("sidebar_pill_width")
        val SIDEBAR_PILL_HEIGHT = floatPreferencesKey("sidebar_pill_height")
        val SIDEBAR_PILL_OPACITY = floatPreferencesKey("sidebar_pill_opacity")
        val SIDEBAR_PILL_OFFSET = floatPreferencesKey("sidebar_pill_offset")
        val SIDEBAR_TINT = stringPreferencesKey("sidebar_tint")
        val SIDEBAR_OVERLAY = booleanPreferencesKey("sidebar_overlay")
        val CLEAN_MODE = booleanPreferencesKey("clean_mode")
        val DOUBLE_TAP_LOCK = booleanPreferencesKey("double_tap_lock")
        val DRAWER_SENSITIVITY = floatPreferencesKey("drawer_sensitivity")
        val QUICK_UTILS = stringSetPreferencesKey("quick_utils")

        // Dock + themes
        val DOCK_PACKAGES = stringPreferencesKey("dock_packages")
        val AUTO_MONO = booleanPreferencesKey("auto_mono")
        val MONO_START_H = intPreferencesKey("mono_start_h")
        val MONO_START_M = intPreferencesKey("mono_start_m")
        val MONO_END_H = intPreferencesKey("mono_end_h")
        val MONO_END_M = intPreferencesKey("mono_end_m")

        // Vault
        val VAULT_PIN = stringPreferencesKey("vault_pin")
        val BIOMETRIC_UNLOCK = booleanPreferencesKey("biometric_unlock")
    }

    val config: Flow<LauncherConfig> = context.dataStore.data.map { p ->
        LauncherConfig(
            theme = p[Keys.THEME]?.let { runCatching { ThemeName.valueOf(it) }.getOrNull() }
                ?: ThemeName.TACTILE_GLASS_HUD,
            gridMode = p[Keys.GRID_MODE]?.let { runCatching { GridMode.valueOf(it) }.getOrNull() }
                ?: GridMode.FOUR_BY_FIVE,
            iconMask = p[Keys.ICON_MASK]?.let { runCatching { IconMask.valueOf(it) }.getOrNull() }
                ?: IconMask.ROUNDED_SQUARE,
            batteryStyle = p[Keys.BATTERY_STYLE]?.let { runCatching { BatteryStyle.valueOf(it) }.getOrNull() }
                ?: BatteryStyle.BOLD_NUMERIC_PILL,

            islandEnabled = p[Keys.ISLAND_ENABLED] ?: true,
            lockIslandEnabled = p[Keys.LOCK_ISLAND_ENABLED] ?: true,
            edgeSidebarEnabled = p[Keys.SIDEBAR_ENABLED] ?: true,
            batteryBarEnabled = p[Keys.BATTERY_BAR_ENABLED] ?: true,
            chargingAlarmEnabled = p[Keys.CHARGING_ALARM_ENABLED] ?: true,
            targetChargePercent = p[Keys.TARGET_CHARGE] ?: 85,
            performanceMonitorEnabled = p[Keys.PERF_MONITOR_ENABLED] ?: true,
            commandBarEnabled = p[Keys.COMMAND_BAR_ENABLED] ?: true,

            sidebarSide = p[Keys.SIDEBAR_SIDE]?.let { runCatching { SidebarSide.valueOf(it) }.getOrNull() }
                ?: SidebarSide.RIGHT,
            sidebarPillWidthDp = p[Keys.SIDEBAR_PILL_WIDTH] ?: 5f,
            sidebarPillHeightDp = p[Keys.SIDEBAR_PILL_HEIGHT] ?: 72f,
            sidebarPillOpacity = p[Keys.SIDEBAR_PILL_OPACITY] ?: 0.9f,
            sidebarPillOffset = p[Keys.SIDEBAR_PILL_OFFSET] ?: 0f,
            sidebarTint = p[Keys.SIDEBAR_TINT] ?: "ACCENT",
            sidebarOverlayMode = p[Keys.SIDEBAR_OVERLAY] ?: false,
            cleanModeEnabled = p[Keys.CLEAN_MODE] ?: false,
            doubleTapToLock = p[Keys.DOUBLE_TAP_LOCK] ?: true,
            drawerSensitivity = p[Keys.DRAWER_SENSITIVITY] ?: 1f,
            quickUtilities = p[Keys.QUICK_UTILS]
                ?.mapNotNull { v -> runCatching { SidebarUtility.valueOf(v) }.getOrNull() }?.toSet()
                ?: SidebarUtility.values().toSet(),

            dockPackages = p[Keys.DOCK_PACKAGES]?.split(",")?.filter { it.isNotBlank() }
                ?: listOf(
                    "com.android.dialer",
                    "com.google.android.apps.messaging",
                    "com.whatsapp",
                    "com.android.camera"
                ),
            autoMonochromeEnabled = p[Keys.AUTO_MONO] ?: false,
            monoStartHour = p[Keys.MONO_START_H] ?: 3,
            monoStartMinute = p[Keys.MONO_START_M] ?: 0,
            monoEndHour = p[Keys.MONO_END_H] ?: 5,
            monoEndMinute = p[Keys.MONO_END_M] ?: 30,

            vaultPin = p[Keys.VAULT_PIN] ?: "",
            biometricUnlockEnabled = p[Keys.BIOMETRIC_UNLOCK] ?: true
        )
    }

    suspend fun getIconPack(): String? =
        context.dataStore.data.first()[Keys.ICON_PACK]

    suspend fun setTheme(value: ThemeName) = edit { it[Keys.THEME] = value.name }
    suspend fun setGridMode(value: GridMode) = edit { it[Keys.GRID_MODE] = value.name }
    suspend fun setIconMask(value: IconMask) = edit { it[Keys.ICON_MASK] = value.name }
    suspend fun setIconPack(value: String?) = edit {
        if (value == null) it.remove(Keys.ICON_PACK) else it[Keys.ICON_PACK] = value
    }
    suspend fun setBatteryStyle(value: BatteryStyle) = edit { it[Keys.BATTERY_STYLE] = value.name }

    suspend fun setModule(key: ModuleKey, enabled: Boolean) = edit {
        when (key) {
            ModuleKey.ISLAND -> it[Keys.ISLAND_ENABLED] = enabled
            ModuleKey.LOCK_ISLAND -> it[Keys.LOCK_ISLAND_ENABLED] = enabled
            ModuleKey.SIDEBAR -> it[Keys.SIDEBAR_ENABLED] = enabled
            ModuleKey.BATTERY_BAR -> it[Keys.BATTERY_BAR_ENABLED] = enabled
            ModuleKey.CHARGING_ALARM -> it[Keys.CHARGING_ALARM_ENABLED] = enabled
            ModuleKey.PERF_MONITOR -> it[Keys.PERF_MONITOR_ENABLED] = enabled
            ModuleKey.COMMAND_BAR -> it[Keys.COMMAND_BAR_ENABLED] = enabled
        }
    }

    suspend fun setTargetCharge(percent: Int) = edit {
        it[Keys.TARGET_CHARGE] = percent.coerceIn(75, 100)
    }

    suspend fun setSidebarSide(side: SidebarSide) = edit { it[Keys.SIDEBAR_SIDE] = side.name }
    suspend fun setSidebarPill(widthDp: Float, heightDp: Float, opacity: Float) = edit {
        it[Keys.SIDEBAR_PILL_WIDTH] = widthDp
        it[Keys.SIDEBAR_PILL_HEIGHT] = heightDp
        it[Keys.SIDEBAR_PILL_OPACITY] = opacity
    }
    suspend fun setSidebarPillOffset(offset: Float) = edit {
        it[Keys.SIDEBAR_PILL_OFFSET] = offset.coerceIn(-0.45f, 0.45f)
    }

    suspend fun setSidebarTint(tint: String) = edit { it[Keys.SIDEBAR_TINT] = tint }
    suspend fun setCleanMode(enabled: Boolean) = edit { it[Keys.CLEAN_MODE] = enabled }
    suspend fun setSidebarOverlay(enabled: Boolean) = edit { it[Keys.SIDEBAR_OVERLAY] = enabled }
    suspend fun setDoubleTapLock(enabled: Boolean) = edit { it[Keys.DOUBLE_TAP_LOCK] = enabled }
    suspend fun setDrawerSensitivity(value: Float) = edit { it[Keys.DRAWER_SENSITIVITY] = value }
    suspend fun setQuickUtilities(values: Set<SidebarUtility>) = edit {
        it[Keys.QUICK_UTILS] = values.map { u -> u.name }.toSet()
    }
    suspend fun setDockPackages(values: List<String>) = edit {
        it[Keys.DOCK_PACKAGES] = values.joinToString(",")
    }
    suspend fun setAutoMonochrome(
        enabled: Boolean,
        startH: Int = 3,
        startM: Int = 0,
        endH: Int = 5,
        endM: Int = 30
    ) = edit {
        it[Keys.AUTO_MONO] = enabled
        it[Keys.MONO_START_H] = startH
        it[Keys.MONO_START_M] = startM
        it[Keys.MONO_END_H] = endH
        it[Keys.MONO_END_M] = endM
    }
    suspend fun setVaultPin(pin: String) = edit { it[Keys.VAULT_PIN] = pin }
    suspend fun setBiometricUnlock(enabled: Boolean) = edit { it[Keys.BIOMETRIC_UNLOCK] = enabled }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.dataStore.edit(block)
    }

    enum class ModuleKey {
        ISLAND, LOCK_ISLAND, SIDEBAR, BATTERY_BAR, CHARGING_ALARM, PERF_MONITOR, COMMAND_BAR
    }
}
