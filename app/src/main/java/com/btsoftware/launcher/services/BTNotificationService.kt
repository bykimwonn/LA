package com.btsoftware.launcher.services

import android.app.Notification
import android.content.ComponentName
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * BTNotificationService — live unread badges for the home grid/folders and
 * the custom status bar, plus the MediaSessionManager access gate used by
 * BT Island / BT Player Mini-Deck.
 *
 * Unregistered by the system (or disabled in BT Control Center → Modules)
 * means zero callbacks: disabled features hold no active listener memory.
 */
class BTNotificationService : NotificationListenerService() {

    private val activePackages = mutableSetOf<String>()

    override fun onListenerConnected() {
        instance = this
        publish()
        // Seed with whatever is already posted.
        runCatching {
            activeNotifications?.forEach { sbn -> onNotificationPosted(sbn) }
        }
    }

    override fun onListenerDisconnected() {
        if (instance === this) instance = null
        badges.value = emptyMap()
        activePackages.clear()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (sbn.isOngoing) return
        val key = sbn.key
        if (key in postedKeys) return
        postedKeys.add(key)
        counts[sbn.packageName] = (counts[sbn.packageName] ?: 0) + 1
        activePackages.add(sbn.packageName)
        publish()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?, reason: Int) {
        if (sbn == null) return
        val key = sbn.key
        if (postedKeys.remove(key)) {
            val current = (counts[sbn.packageName] ?: 1) - 1
            if (current <= 0) {
                counts.remove(sbn.packageName)
                activePackages.remove(sbn.packageName)
            } else {
                counts[sbn.packageName] = current
            }
            publish()
        }
    }

    private fun publish() {
        badges.value = HashMap(counts)
        visiblePackages.value = activePackages.toSet()
    }

    companion object {
        /** The enabled listener instance (null when permission is revoked). */
        @Volatile
        var instance: BTNotificationService? = null
            private set

        /** packageName → unread non-ongoing notification count. */
        private val counts = HashMap<String, Int>()
        private val postedKeys = HashSet<String>()

        private val _badges = MutableStateFlow<Map<String, Int>>(emptyMap())
        val badges: StateFlow<Map<String, Int>> = _badges.asStateFlow()

        private val _visiblePackages = MutableStateFlow<Set<String>>(emptySet())
        val visiblePackages: StateFlow<Set<String>> = _visiblePackages.asStateFlow()

        /** ComponentName used to register the MediaSessionManager listener. */
        fun component(context: android.content.Context): ComponentName =
            ComponentName(context, BTNotificationService::class.java)

        val badgesInternal: MutableStateFlow<Map<String, Int>> get() = _badges
        val visibleInternal: MutableStateFlow<Set<String>> get() = _visiblePackages

        /** Clear everything (used when the listener is disabled). */
        fun reset() {
            counts.clear()
            postedKeys.clear()
            _badges.value = emptyMap()
            _visiblePackages.value = emptySet()
        }
    }
}
