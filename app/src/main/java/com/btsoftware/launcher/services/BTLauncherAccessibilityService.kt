package com.btsoftware.launcher.services

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * BTLauncherAccessibilityService — powers one-tap Screen Lock
 * (GLOBAL_ACTION_LOCK_SCREEN) from the Edge Sidebar and lock-screen flow,
 * plus Home/Recents global actions. Optional user-approved background
 * force-stop assistance during boosts.
 */
class BTLauncherAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _connected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (instance === this) instance = null
        _connected.value = false
        super.onDestroy()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (instance === this) instance = null
        _connected.value = false
        return super.onUnbind(intent)
    }

    /** One-tap secure screen lock (API 23+). */
    fun lockScreen() {
        runCatching { performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) }
    }

    fun goHome() {
        runCatching { performGlobalAction(GLOBAL_ACTION_HOME) }
    }

    fun openRecents() {
        runCatching { performGlobalAction(GLOBAL_ACTION_RECENTS) }
    }

    fun takeScreenshotCompat() {
        // GLOBAL_ACTION_TAKE_SCREENSHOT is API 30+; guard for minSdk 26.
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            runCatching { performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) }
        }
    }

    companion object {
        @Volatile
        var instance: BTLauncherAccessibilityService? = null
            private set

        private val _connected = MutableStateFlow(false)
        val connected: StateFlow<Boolean> = _connected.asStateFlow()

        fun requestUnlockAndRun(
            activity: android.app.Activity,
            onGranted: () -> Unit
        ) {
            val kg = activity.getSystemService(android.content.Context.KEYGUARD_SERVICE)
                as android.app.KeyguardManager
            if (!kg.isKeyguardLocked) {
                onGranted()
            } else {
                kg.requestDismissKeyguard(activity, null)
                // requestDismissKeyguard has no completion callback; the
                // activity resumes unlocked and MainActivity re-dispatches.
                pendingAction.value = onGranted
            }
        }

        /** Action queued while the keyguard is being dismissed. */
        val pendingAction = MutableStateFlow<(() -> Unit)?>(null)
    }
}
