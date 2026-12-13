package com.btsoftware.launcher

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import com.btsoftware.launcher.core.LauncherGraph
import com.btsoftware.launcher.core.LauncherGraphOrNull
import com.btsoftware.launcher.monitor.ChargingCheckReceiver

/**
 * Application entry point. Initialises the dependency graph, the BT Alerts
 * notification channel, and implements ComponentCallbacks2.onTrimMemory to
 * purge non-visible icon cache entries automatically when backgrounded.
 */
class BTLauncherApp : Application() {

    override fun onCreate() {
        super.onCreate()
        instance = this
        LauncherGraphOrNull = LauncherGraph(this).also { it.launch() }
        registerChargingCheckReceiver()
        createAlertsChannel()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        LauncherGraphOrNull?.onTrimMemory(level)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        LauncherGraphOrNull?.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
    }

    private fun createAlertsChannel() {
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            val channel = android.app.NotificationChannel(
                BT_SYSTEM_MONITOR_CHANNEL,
                getString(R.string.bt_alerts_channel),
                android.app.NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = getString(R.string.bt_alerts_channel_desc)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun registerChargingCheckReceiver() {
        runCatching {
            val receiver = ChargingCheckReceiver()
            val filter = android.content.IntentFilter().apply {
                addAction(android.content.Intent.ACTION_POWER_CONNECTED)
                addAction(android.content.Intent.ACTION_POWER_DISCONNECTED)
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(receiver, filter, RECEIVER_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(receiver, filter)
            }
        }
    }

    companion object {
        const val BT_SYSTEM_MONITOR_CHANNEL = "bt_alerts"

        @Volatile
        lateinit var instance: BTLauncherApp
            private set

        fun from(context: Context): BTLauncherApp =
            context.applicationContext as BTLauncherApp
    }
}
