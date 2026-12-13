package com.btsoftware.launcher

import android.Manifest
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.btsoftware.launcher.core.LauncherGraphOrNull
import com.btsoftware.launcher.core.launcherGraph
import com.btsoftware.launcher.ui.home.HomeScreen
import com.btsoftware.launcher.ui.lock.LockScreenHost
import com.btsoftware.launcher.ui.settings.BTControlCenter
import com.btsoftware.launcher.ui.theme.BTLauncherTheme
import com.btsoftware.launcher.ui.wallpaper.WallpaperStudio

private sealed interface LauncherScreen {
    data object Home : LauncherScreen
    data object ControlCenter : LauncherScreen
    data object WallpaperStudio : LauncherScreen
}

/**
 * MainActivity — the home surface.
 *
 * - Hides the default system status bar with BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
 *   so swiping down from the very top edge still opens the native HyperOS
 *   notification shade.
 * - Renders the live system wallpaper directly behind the Compose canvas via
 *   the framework Theme.Wallpaper.NoTitleBar theme (zero memory overhead).
 * - Swaps between the home canvas, BT Control Center, Wallpaper Studio and
 *   the secure lock-screen host.
 */
class MainActivity : ComponentActivity() {

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        LauncherGraphOrNull?.widgetManager?.onPickResult(
            requestCode = requestCode,
            resultCode = resultCode,
            data = data
        ) { /* placed — Room flow re-renders the grid automatically */ }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Custom status bar mode: hide system bars, transient reveal by swipe.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideSystemBars()

        val graph = launcherGraph
        graph.widgetManager.startListening()

        requestLauncherPermissions()

        setContent {
            BTLauncherTheme {
                Surface(Modifier.fillMaxSize(), color = Color.Transparent) {
                    LauncherRoot(activity = this)
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onDestroy() {
        if (isFinishing) {
            runCatching { LauncherGraphOrNull?.widgetManager?.stopListening() }
        }
        super.onDestroy()
    }

    /**
     * Custom status-bar mode always hides the system status bar. When the
     * user enables Clean Mode (Control Center → Sidebar & Gestures) the
     * navigation bar is hidden too — no admin/accessibility permission is
     * required for this; a swipe from the edge transiently reveals it.
     */
    private fun hideSystemBars() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        val cleanMode = runCatching { launcherGraph.config.value.cleanModeEnabled }
            .getOrDefault(false)
        controller.hide(WindowInsetsCompat.Type.statusBars())
        if (cleanMode) {
            controller.hide(WindowInsetsCompat.Type.navigationBars())
        } else {
            controller.show(WindowInsetsCompat.Type.navigationBars())
        }
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    private fun requestLauncherPermissions() {
        val needed = buildList {
            add(Manifest.permission.CAMERA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
            add(Manifest.permission.READ_PHONE_STATE)
            add(Manifest.permission.READ_CONTACTS)
        }.filter {
            checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        }
        if (needed.isEmpty()) return
        val launcher = registerForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { /* results apply immediately to the live modules */ }
        launcher.launch(needed.toTypedArray())
    }
}

// ---------------------------------------------------------------------------
// Root composable: home / control center / wallpaper studio / lock screen
// ---------------------------------------------------------------------------

@Composable
private fun LauncherRoot(activity: MainActivity) {
    val context = activity as Context
    val graph = remember { context.launcherGraph }

    var screen by remember { mutableStateOf<LauncherScreen>(LauncherScreen.Home) }
    var keyguardLocked by remember { mutableStateOf(isKeyguardLocked(context)) }

    // Track keyguard state across screen off / user present / resume.
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_USER_PRESENT -> keyguardLocked = false
                    Intent.ACTION_SCREEN_OFF -> keyguardLocked = isKeyguardLocked(context)
                    Intent.ACTION_SCREEN_ON -> keyguardLocked = isKeyguardLocked(context)
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        context.registerReceiver(receiver, filter)

        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                keyguardLocked = isKeyguardLocked(context)
            }
        }
        activity.lifecycle.addObserver(observer)

        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
            activity.lifecycle.removeObserver(observer)
        }
    }

    // Re-dispatch any action queued while the keyguard was dismissing.
    LaunchedEffect(keyguardLocked) {
        if (!keyguardLocked) {
            com.btsoftware.launcher.services.BTLauncherAccessibilityService.pendingAction.value
                ?.let { action ->
                    com.btsoftware.launcher.services.BTLauncherAccessibilityService.pendingAction.value = null
                    action()
                }
        }
    }

    when {
        keyguardLocked -> LockScreenHost()

        screen == LauncherScreen.ControlCenter -> BTControlCenter(
            onClose = { screen = LauncherScreen.Home },
            onOpenWallpaperStudio = { screen = LauncherScreen.WallpaperStudio }
        )

        screen == LauncherScreen.WallpaperStudio -> WallpaperStudio(
            onClose = { screen = LauncherScreen.Home }
        )

        else -> HomeScreen(
            onOpenControlCenter = { screen = LauncherScreen.ControlCenter },
            onOpenWallpaperStudio = { screen = LauncherScreen.WallpaperStudio }
        )
    }
}

private fun isKeyguardLocked(context: Context): Boolean = runCatching {
    val kg = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
    kg.isKeyguardLocked
}.getOrDefault(false)
