package com.btsoftware.launcher.overlay

import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Binder
import android.os.IBinder
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.btsoftware.launcher.core.launcherGraph
import com.btsoftware.launcher.data.model.SidebarSide
import com.btsoftware.launcher.ui.sidebar.EdgeSidebar
import com.btsoftware.launcher.ui.theme.BTLauncherTheme

/**
 * Global overlay mode for the Edge Sidebar (Settings → Modules). Runs a
 * TYPE_APPLICATION_OVERLAY window so the sidebar can be swiped open from
 * inside any running third-party app. Requires SYSTEM_ALERT_WINDOW.
 */
class SidebarOverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var overlayView: ComposeView? = null
    private var owner: ComposeServiceOwner? = null
    private val binder = LocalBinder()

    inner class LocalBinder : Binder()

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (overlayView == null) showOverlay()
        return START_STICKY
    }

    private fun showOverlay() {
        if (!android.provider.Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager = wm
        val config = launcherGraph.config.value
        val side = config.sidebarSide

        val lifecycleOwner = ComposeServiceOwner().also {
            owner = it
            it.create()
        }

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeViewModelStoreOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(lifecycleOwner)
            setContent {
                BTLauncherTheme {
                    EdgeSidebar(
                        config = config,
                        overlayMode = true,
                        onDismissOverlay = { stopSelf() }
                    )
                }
            }
        }

        val widthPx = (resources.displayMetrics.density * 28f).toInt()
        val params = WindowManager.LayoutParams(
            widthPx,
            WindowManager.LayoutParams.MATCH_PARENT,
            if (side == SidebarSide.RIGHT) Gravity.END else Gravity.START,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        )

        runCatching { wm.addView(view, params) }
            .onSuccess { overlayView = view }
            .onFailure {
                owner?.dispose()
                owner = null
                stopSelf()
            }
    }

    private fun removeOverlay() {
        val wm = windowManager
        val view = overlayView
        if (wm != null && view != null) {
            runCatching { wm.removeView(view) }
        }
        overlayView = null
        owner?.dispose()
        owner = null
    }

    override fun onDestroy() {
        removeOverlay()
        super.onDestroy()
    }

    /**
     * Minimal lifecycle host so a ComposeView can live inside a plain Service
     * window (Services are not LifecycleOwners).
     */
    private class ComposeServiceOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val controller = SavedStateRegistryController.create(this)

        override val lifecycle: Lifecycle get() = registry
        override val viewModelStore: ViewModelStore = ViewModelStore()
        override val savedStateRegistry: SavedStateRegistry get() = controller.savedStateRegistry

        fun create() {
            controller.performRestore(null)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }

        fun dispose() {
            registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            viewModelStore.clear()
        }
    }

    companion object {
        fun start(context: android.content.Context) {
            val intent = Intent(context, SidebarOverlayService::class.java)
            runCatching { context.startService(intent) }
        }

        fun stop(context: android.content.Context) {
            val intent = Intent(context, SidebarOverlayService::class.java)
            runCatching { context.stopService(intent) }
        }
    }
}
