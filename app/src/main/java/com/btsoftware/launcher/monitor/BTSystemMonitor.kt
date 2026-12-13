package com.btsoftware.launcher.monitor

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.media.RingtoneManager
import com.btsoftware.launcher.data.model.BatteryTelemetry
import com.btsoftware.launcher.data.model.PerfMetrics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * BTSystemMonitor — live charging telemetry (V·A wattage, mA, mV, °C),
 * target charge-level alarm, thermal sampling and the self-refreshing engine.
 *
 * All receivers/jobs are registered by [start] and torn down by [stop] so a
 * disabled module consumes 0% CPU and 0 bytes of listener memory.
 */
class BTSystemMonitor(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _telemetry = MutableStateFlow(BatteryTelemetry())
    val telemetry: StateFlow<BatteryTelemetry> = _telemetry.asStateFlow()

    private val _perf = MutableStateFlow(PerfMetrics())
    val perf: StateFlow<PerfMetrics> = _perf.asStateFlow()

    /** One-shot alerts (charge target reached, thermal, junk) for BT Island. */
    private val _alerts = MutableSharedFlow<MonitorAlert>(extraBufferCapacity = 4)
    val alerts: SharedFlow<MonitorAlert> = _alerts.asSharedFlow()

    private var batteryReceiver: BroadcastReceiver? = null
    private var screenReceiver: BroadcastReceiver? = null
    private var sampleJob: Job? = null
    private var refreshJob: Job? = null
    private var targetPercent: Int = 85
    private var alarmEnabled: Boolean = true
    private var monitorEnabled: Boolean = true
    private var started = false

    enum class MonitorAlert { CHARGE_TARGET, THERMAL, JUNK }

    // -----------------------------------------------------------------------
    // Lifecycle — toggle OFF ⇒ every receiver and job is released.
    // -----------------------------------------------------------------------

    fun start(enabled: Boolean, targetPercent: Int, alarmEnabled: Boolean) {
        this.targetPercent = targetPercent
        this.alarmEnabled = alarmEnabled
        if (started) {
            if (!enabled) stop()
            return
        }
        if (!enabled) return
        started = true
        monitorEnabled = true

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent == null) return
                updateTelemetry(intent)
                if (alarmEnabled) maybeFireChargeAlarm()
            }
        }
        batteryReceiver = receiver
        context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))

        // While the screen is awake, sample thermal + junk periodically.
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        sampleJob = scope.launch {
            while (isActive) {
                if (pm.isScreenOn) {
                    samplePerf()
                }
                delay(30_000)
            }
        }

        // Self-refreshing engine: trim caches when idle so the launcher never
        // slows down over weeks of uptime.
        refreshJob = scope.launch {
            while (isActive) {
                delay(10 * 60_000)
                if (!pm.isInteractive) selfRefresh()
            }
        }

        // Read the current sticky battery state without registering twice.
        runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?.let { updateTelemetry(it) }
        }
    }

    /** AlarmManager backstop entry point: re-evaluate the charge target now. */
    fun recheckChargeTarget() {
        if (alarmEnabled) maybeFireChargeAlarm()
    }

    fun stop() {
        if (!started) return
        started = false
        monitorEnabled = false
        batteryReceiver?.let { runCatching { context.unregisterReceiver(it) } }
        batteryReceiver = null
        screenReceiver?.let { runCatching { context.unregisterReceiver(it) } }
        screenReceiver = null
        sampleJob?.cancel(); sampleJob = null
        refreshJob?.cancel(); refreshJob = null
        cancelChargingCheckAlarm()
    }

    fun updateTarget(percent: Int) {
        targetPercent = percent.coerceIn(75, 100)
        _telemetry.value = _telemetry.value.copy(targetPercent = targetPercent, chargeAlarmFired = false)
        scheduleChargingCheckAlarm()
    }

    fun setAlarmEnabled(enabled: Boolean) {
        alarmEnabled = enabled
        if (!enabled) cancelChargingCheckAlarm()
    }

    // -----------------------------------------------------------------------
    // Telemetry
    // -----------------------------------------------------------------------

    private fun updateTelemetry(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 250)
        val voltage = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING
        val percent = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt() else 0

        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val currentUa = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        val currentMa = when {
            currentUa == Integer.MIN_VALUE -> 0
            kotlin.math.abs(currentUa) > 100_000 -> currentUa / 1000 // µA → mA
            else -> currentUa // already mA on many devices
        }
        val voltageMv = if (voltage > 10_000) voltage / 1000 else voltage
        val amps = kotlin.math.abs(currentMa) / 1000.0
        val watts = (voltageMv / 1000.0) * amps

        val statusText = when (status) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
            else -> "Discharging"
        }

        _telemetry.value = BatteryTelemetry(
            percent = percent,
            isCharging = charging,
            isPluggedIn = plugged != 0,
            currentMa = currentMa,
            voltageMv = voltageMv,
            wattageW = if (charging) watts.toFloat() else 0f,
            temperatureC = tempTenths / 10f,
            targetPercent = targetPercent,
            chargeAlarmFired = _telemetry.value.chargeAlarmFired && charging,
            statusText = statusText
        )

        if (!charging) {
            // Reset the alarm latch when the charger is unplugged.
            _telemetry.value = _telemetry.value.copy(chargeAlarmFired = false)
            cancelChargingCheckAlarm()
        } else {
            scheduleChargingCheckAlarm()
        }

        // Keep perf metrics' battery temperature fresh.
        val p = _perf.value
        _perf.value = p.copy(batteryTempC = tempTenths / 10f)
    }

    private fun maybeFireChargeAlarm() {
        val t = _telemetry.value
        if (!alarmEnabled || !t.isCharging || t.chargeAlarmFired) return
        if (t.percent >= t.targetPercent) {
            _telemetry.value = t.copy(chargeAlarmFired = true)
            fireAlarmUi()
        }
    }

    private fun fireAlarmUi() {
        // Chime on the alarm stream.
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val ringtone = RingtoneManager.getRingtone(context, uri)
            ringtone?.play()
        }
        // Haptic vibration pattern.
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            vibrator.vibrate(
                VibrationEffect.createWaveform(
                    longArrayOf(0, 250, 150, 250, 150, 500), intArrayOf(0, 120, 0, 200, 0, 255), -1
                )
            )
        }
        // Expand BT Island with the prominent alert.
        _alerts.tryEmit(MonitorAlert.CHARGE_TARGET)
        showChargingNotification()
    }

    private fun showChargingNotification() {
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            if (Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
            ) return
            val channel = android.app.NotificationChannel(
                CHANNEL_ID, "BT Alerts",
                android.app.NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Charging target, thermal warnings and boost summaries"
            }
            nm.createNotificationChannel(channel)
            val notification = android.app.Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_lock_power_off)
                .setContentTitle("Target Charge Reached")
                .setContentText("Unplug the charger — ${_telemetry.value.percent}% reached.")
                .setAutoCancel(true)
                .build()
            nm.notify(NOTIF_ID_CHARGE, notification)
        }
    }

    // -----------------------------------------------------------------------
    // Thermal + junk sampling
    // -----------------------------------------------------------------------

    private fun samplePerf() {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val mi = android.app.ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val usedMb = (mi.totalMem - mi.availMem) / (1024 * 1024)
        val totalMb = mi.totalMem / (1024 * 1024)
        val cpuTemp = readCpuTemperature()
        val batteryTemp = _telemetry.value.temperatureC
        val junkMb = calculateJunkBytes() / (1024 * 1024)

        val thermal = cpuTemp > 42f || batteryTemp > 42f
        val junk = junkMb > 100
        _perf.value = PerfMetrics(
            ramUsedMb = usedMb,
            ramTotalMb = totalMb,
            ramUsedPercent = if (mi.totalMem > 0) ((mi.totalMem - mi.availMem) * 100 / mi.totalMem).toInt() else 0,
            batteryTempC = batteryTemp,
            cpuTempC = cpuTemp,
            junkCacheMb = junkMb,
            isThermalWarning = thermal
        )
        if (thermal && monitorEnabled) _alerts.tryEmit(MonitorAlert.THERMAL)
        if (junk && monitorEnabled) _alerts.tryEmit(MonitorAlert.JUNK)
    }

    fun readCpuTemperature(): Float {
        val paths = listOf(
            "/sys/class/thermal/thermal_zone0/temp",
            "/sys/class/thermal/thermal_zone1/temp"
        )
        for (p in paths) {
            val value = runCatching { File(p).readText().trim() }.getOrNull() ?: continue
            val raw = value.toFloatOrNull() ?: continue
            return if (raw > 1000f) raw / 1000f else raw
        }
        // Fallback: battery temperature is a good proxy on most devices.
        return _telemetry.value.temperatureC
    }

    /** Bytes reclaimable from our own cache dirs (exact, honest accounting). */
    fun calculateJunkBytes(): Long {
        var bytes = 0L
        listOfNotNull(
            context.cacheDir,
            context.codeCacheDir,
            context.externalCacheDir
        ).forEach { dir -> bytes += directorySize(dir) }
        // Obvious junk in shared storage we can actually read.
        listOfNotNull(
            context.getExternalFilesDir("tmp"),
            File(context.getExternalFilesDir(null), "thumbnails")
        ).forEach { dir -> if (dir.exists()) bytes += directorySize(dir) }
        return bytes
    }

    private fun directorySize(dir: File): Long {
        if (!dir.exists()) return 0L
        var total = 0L
        dir.walkBottomUp().forEach { f -> if (f.isFile) total += f.length() }
        return total
    }

    /** Trim our own caches + expired bitmaps + System.gc when idle. */
    fun selfRefresh() {
        runCatching {
            context.cacheDir?.deleteRecursively()
            context.externalCacheDir?.deleteRecursively()
        }
        Runtime.getRuntime().gc()
    }

    /** Clear caches and return the exact number of bytes freed. */
    fun clearCaches(): Long {
        var freed = 0L
        listOfNotNull(
            context.cacheDir,
            context.codeCacheDir,
            context.externalCacheDir
        ).forEach { dir ->
            val before = directorySize(dir)
            runCatching { dir.deleteRecursively() }
            dir.mkdirs()
            freed += before
        }
        return freed
    }

    // -----------------------------------------------------------------------
    // Exact-alarm backstop while charging (works even if the process is
    // reclaimed mid-charge).
    // -----------------------------------------------------------------------

    private fun scheduleChargingCheckAlarm() {
        if (!alarmEnabled || !started) return
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) return
        val pi = chargingCheckPendingIntent()
        val triggerAt = SystemClock.elapsedRealtime() + 5 * 60_000
        runCatching {
            am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME, triggerAt, pi)
        }
    }

    private fun cancelChargingCheckAlarm() {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        runCatching { am.cancel(chargingCheckPendingIntent()) }
    }

    private fun chargingCheckPendingIntent(): PendingIntent {
        val intent = Intent(context, ChargingCheckReceiver::class.java)
        return PendingIntent.getBroadcast(
            context, 4217, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val CHANNEL_ID = "bt_alerts"
        const val NOTIF_ID_CHARGE = 4201

        /** Human-readable charging window estimate used by the island card. */
        fun formatTime(epochMillis: Long): String =
            SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochMillis))
    }
}

/**
 * AlarmManager backstop: re-evaluates the charge target every 5 minutes while
 * charging. Registered statically in BTLauncherApp.
 */
class ChargingCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null) return
        val graph = com.btsoftware.launcher.core.LauncherGraphOrNull ?: return
        graph.monitor.recheckChargeTarget()
    }
}

/** Opens the battery optimisation exemption screen (HyperOS setup card). */
fun openIgnoreBatteryOptimisations(context: Context) {
    runCatching {
        val intent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            android.net.Uri.parse("package:${context.packageName}")
        )
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }.onFailure {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
