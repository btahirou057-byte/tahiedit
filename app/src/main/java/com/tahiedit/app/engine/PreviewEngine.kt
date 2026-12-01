package com.tahiedit.app.engine

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.Size
import androidx.media3.transformer.CompositionPlayer
import com.tahiedit.app.TahiApp
import com.tahiedit.app.model.Project
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Real-time preview of a project with Media3's CompositionPlayer: the same per-clip effects as the
 * export, rendered on a Surface (from a TextureView so the editor can animate it).
 *
 * A CompositionPlayer accepts a single composition, so when the edit changes a fresh player is
 * created and resumed at the same position.
 */
class PreviewEngine(private val context: Context) {

    private val handler = Handler(Looper.getMainLooper())
    private var player: CompositionPlayer? = null
    private var surface: Surface? = null
    private var surfaceSize = Size(1, 1)
    private var currentKey: String? = null
    private var project: Project? = null
    private var pendingRebuild: Runnable? = null

    private val _position = MutableStateFlow(0L)
    val position: StateFlow<Long> = _position
    private val _playing = MutableStateFlow(false)
    val playing: StateFlow<Boolean> = _playing
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    private val _buffering = MutableStateFlow(false)
    val buffering: StateFlow<Boolean> = _buffering

    private var durationMs = 0L
    private var lastSeekMs = 0L

    val shortSide: Int = if (TahiApp.isLowMemoryDevice(context)) 480 else 720

    private val ticker = object : Runnable {
        override fun run() {
            val p = player
            if (p != null && _playing.value) {
                val pos = p.currentPosition
                _position.value = pos.coerceIn(0, durationMs)
                if (p.playbackState == Player.STATE_ENDED || pos >= durationMs - 20) {
                    p.pause()
                    _playing.value = false
                }
            }
            handler.postDelayed(this, 33)
        }
    }

    init {
        handler.post(ticker)
    }

    /** Called on every project change; rebuilds the player only when the preview is affected. */
    fun update(p: Project) {
        project = p
        durationMs = p.durationMs
        val key = previewKey(p)
        if (key == currentKey) return
        val first = currentKey == null
        currentKey = key
        pendingRebuild?.let { handler.removeCallbacks(it) }
        if (p.clips.isEmpty()) {
            releasePlayer()
            _position.value = 0
            return
        }
        val r = Runnable { rebuild() }
        pendingRebuild = r
        handler.postDelayed(r, if (first) 0 else 350)
    }

    /** Only what the CompositionPlayer renders (overlays are drawn by the editor UI). */
    private fun previewKey(p: Project): String = buildString {
        append(p.aspect.name).append(p.canvas.hashCode()).append(p.muteClips)
        p.clips.forEach { c ->
            append('|').append(c.copy(id = "", transitionOut = com.tahiedit.app.model.Transition(), animation = com.tahiedit.app.model.ClipAnimation.NONE, name = "", transform = com.tahiedit.app.model.Keyframe(0, 0f, 0f), keyframes = emptyList()).hashCode())
        }
        append("#")
        p.audio.forEach { append(it.copy(name = "", beatsMs = emptyList()).hashCode()).append(',') }
    }

    private fun rebuild() {
        val p = project ?: return
        if (p.clips.isEmpty()) return
        val wasPlaying = _playing.value
        val pos = _position.value.coerceIn(0, (p.durationMs - 1).coerceAtLeast(0))
        releasePlayer()
        _error.value = null
        val (w, h) = p.aspect.sizeFor(shortSide)
        val composition = try {
            CompositionFactory.build(context, p, CompositionFactory.Options(w, h, 30, forExport = false))
        } catch (e: Exception) {
            _error.value = e.message
            return
        }
        try {
            val np = CompositionPlayer.Builder(context).build()
            np.addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    Log.e(TAG, "Preview error", error)
                    _error.value = "Aperçu indisponible pour un des médias (${error.errorCodeName})."
                    _playing.value = false
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    _buffering.value = playbackState == Player.STATE_BUFFERING
                    if (playbackState == Player.STATE_ENDED) _playing.value = false
                }
            })
            np.setComposition(composition)
            surface?.let { np.setVideoSurface(it, surfaceSize) }
            np.prepare()
            np.seekTo(pos)
            np.playWhenReady = wasPlaying
            player = np
        } catch (e: Exception) {
            Log.e(TAG, "Cannot create preview", e)
            _error.value = "Aperçu indisponible : ${e.message}"
        }
    }

    fun setSurface(s: Surface?, width: Int, height: Int) {
        surfaceSize = Size(width.coerceAtLeast(1), height.coerceAtLeast(1))
        val old = surface
        surface = s
        val p = player ?: return
        if (s != null) p.setVideoSurface(s, surfaceSize) else if (old != null) runCatching { p.clearVideoSurface(old) }
    }

    fun togglePlay() {
        if (_playing.value) pause() else play()
    }

    fun play() {
        val p = player ?: return
        if (_position.value >= durationMs - 50) seekTo(0)
        p.play()
        _playing.value = true
    }

    fun pause() {
        player?.pause()
        _playing.value = false
    }

    fun seekTo(ms: Long) {
        val t = ms.coerceIn(0, durationMs.coerceAtLeast(0))
        _position.value = t
        // Avoid flooding the player while the user scrubs the timeline.
        if (kotlin.math.abs(t - lastSeekMs) < 15) return
        lastSeekMs = t
        player?.seekTo(t)
    }

    fun setScrubbing(enabled: Boolean) {
        runCatching { player?.isScrubbingModeEnabled = enabled }
        if (enabled) pause()
    }

    private fun releasePlayer() {
        player?.let {
            surface?.let { s -> runCatching { it.clearVideoSurface(s) } }
            it.release()
        }
        player = null
    }

    fun release() {
        pendingRebuild?.let { handler.removeCallbacks(it) }
        handler.removeCallbacks(ticker)
        releasePlayer()
    }

    companion object {
        private const val TAG = "PreviewEngine"
    }
}
