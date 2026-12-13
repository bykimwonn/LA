package com.btsoftware.launcher.services

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import androidx.compose.ui.graphics.asImageBitmap
import com.btsoftware.launcher.data.model.MediaUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * MediaHub — MediaSessionManager-backed live media state for BT Island and
 * the BT Player Mini-Deck widget. Requires BTNotificationService to be the
 * active notification listener (the system gate for getActiveSessions).
 *
 * Every listener registered here is removed in [stop] so a disabled module
 * consumes 0 CPU / 0 listener memory.
 */
object MediaHub {

    private val _state = MutableStateFlow(MediaUiState())
    val state: StateFlow<MediaUiState> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var sessionManager: MediaSessionManager? = null
    private var controller: MediaController? = null
    private var positionJob: Job? = null
    private var sessionListener: MediaSessionManager.OnActiveSessionsChangedListener? = null
    private var controllerCallback: MediaController.Callback? = null
    private var running = false

    fun start(context: Context) {
        if (running) return
        val appContext = context.applicationContext
        val msm = runCatching {
            appContext.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        }.getOrNull() ?: return
        sessionManager = msm
        running = true

        val listener = MediaSessionManager.OnActiveSessionsChangedListener { sessions ->
            attach(sessions)
        }
        sessionListener = listener
        runCatching {
            msm.addOnActiveSessionsChangedListener(
                listener,
                BTNotificationService.component(appContext)
            )
            attach(msm.getActiveSessions(BTNotificationService.component(appContext)))
        }
        startPositionTicker()
    }

    fun stop() {
        if (!running) return
        running = false
        val msm = sessionManager
        val listener = sessionListener
        if (msm != null && listener != null) {
            runCatching { msm.removeOnActiveSessionsChangedListener(listener) }
        }
        sessionListener = null
        sessionManager = null
        detachController()
        positionJob?.cancel(); positionJob = null
        _state.value = MediaUiState()
    }

    private fun attach(sessions: List<MediaController>?) {
        detachController()
        val active = sessions?.firstOrNull { c ->
            val st = c.playbackState?.state
            st == PlaybackState.STATE_PLAYING ||
                st == PlaybackState.STATE_PAUSED ||
                st == PlaybackState.STATE_BUFFERING
        } ?: sessions?.firstOrNull() ?: return
        controller = active
        val callback = object : MediaController.Callback() {
            override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
            override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
            override fun onSessionDestroyed() = publish()
        }
        controllerCallback = callback
        runCatching { active.registerCallback(callback) }
        publish()
    }

    private fun detachController() {
        val c = controller
        val cb = controllerCallback
        if (c != null && cb != null) runCatching { c.unregisterCallback(cb) }
        controller = null
        controllerCallback = null
    }

    private fun publish() {
        val c = controller ?: run {
            _state.value = MediaUiState()
            return
        }
        val meta = c.metadata
        val playback = c.playbackState
        _state.value = MediaUiState(
            packageName = c.packageName ?: "",
            appLabel = runCatching {
                c.packageName?.let { pkg ->
                    com.btsoftware.launcher.core.LauncherGraphOrNull
                        ?.appRepository?.apps?.value?.firstOrNull { it.packageName == pkg }?.label
                } ?: ""
            }.getOrDefault(""),
            title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "",
            artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: "",
            albumArt = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?.asImageBitmapSafe(),
            isPlaying = playback?.state == PlaybackState.STATE_PLAYING,
            positionMs = playback?.position ?: 0L,
            durationMs = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0 } ?: 0L
        )
    }

    private fun startPositionTicker() {
        positionJob?.cancel()
        positionJob = scope.launch {
            while (isActive) {
                val s = _state.value
                if (s.isPlaying) publish()
                delay(500)
            }
        }
    }

    // ---- Transport controls ------------------------------------------------

    fun playPause() {
        val c = controller ?: return
        val playing = _state.value.isPlaying
        runCatching {
            if (playing) c.transportControls.pause() else c.transportControls.play()
        }
        // Optimistic update; the callback confirms.
        _state.value = _state.value.copy(isPlaying = !playing)
    }

    fun next() {
        runCatching { controller?.transportControls?.skipToNext() }
    }

    fun previous() {
        runCatching { controller?.transportControls?.skipToPrevious() }
    }

    fun seekTo(positionMs: Long) {
        runCatching { controller?.transportControls?.seekTo(positionMs) }
        _state.value = _state.value.copy(positionMs = positionMs)
    }

    private fun android.graphics.Bitmap.asImageBitmapSafe() = asImageBitmap()
}
