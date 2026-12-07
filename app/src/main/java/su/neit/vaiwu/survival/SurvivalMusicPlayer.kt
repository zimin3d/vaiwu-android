package su.neit.vaiwu.survival

import android.media.AudioAttributes
import android.media.MediaPlayer
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Plays looping synthesized cozy JRPG background music during Survival runs.
 *
 * Renders each map's loop WAV lazily into `cacheDir/survival_bgm_v1/` on a
 * background thread, loops it cleanly via [MediaPlayer], ducks volume gently
 * during Level-Up/Pause overlays, and respects the app's global sound toggle.
 */
class SurvivalMusicPlayer(private val cacheDir: File) {
    private val lock = Any()
    private val closed = AtomicBoolean(false)

    @Volatile
    private var enabled: Boolean = true

    @Volatile
    private var activeMap: SurvivalMapKind? = null

    @Volatile
    private var ducked: Boolean = false

    private var mediaPlayer: MediaPlayer? = null
    private var loadedMap: SurvivalMapKind? = null

    fun setEnabled(value: Boolean) {
        enabled = value
        synchronized(lock) {
            if (!value) {
                pauseInternal()
            } else {
                val map = activeMap
                if (map != null) {
                    startOrResumeLocked(map)
                }
            }
        }
    }

    /** Starts or switches looping BGM for [mapKind]. Safe to call from the UI thread. */
    fun play(mapKind: SurvivalMapKind, duck: Boolean = false) {
        if (closed.get()) return
        activeMap = mapKind
        ducked = duck
        if (!enabled) {
            synchronized(lock) { pauseInternal() }
            return
        }
        synchronized(lock) {
            startOrResumeLocked(mapKind)
        }
    }

    /** Lowers or restores volume (e.g. during Level-Up or Pause overlays). */
    fun setDucked(value: Boolean) {
        ducked = value
        synchronized(lock) {
            val vol = if (value) DuckedVolume else NormalVolume
            try {
                mediaPlayer?.setVolume(vol, vol)
            } catch (_: Throwable) {
                // Ignore transient MediaPlayer state errors.
            }
        }
    }

    /** Stops Survival BGM (when exiting Survival or going to background). */
    fun stop() {
        activeMap = null
        synchronized(lock) {
            releasePlayerLocked()
        }
    }

    fun close() {
        closed.set(true)
        activeMap = null
        synchronized(lock) {
            releasePlayerLocked()
        }
    }

    private fun startOrResumeLocked(mapKind: SurvivalMapKind) {
        val current = mediaPlayer
        if (current != null && loadedMap == mapKind) {
            val vol = if (ducked) DuckedVolume else NormalVolume
            try {
                current.setVolume(vol, vol)
                if (!current.isPlaying) current.start()
                return
            } catch (_: Throwable) {
                releasePlayerLocked()
            }
        } else {
            releasePlayerLocked()
        }

        Thread({
            if (closed.get() || !enabled || activeMap != mapKind) return@Thread
            try {
                val dir = File(cacheDir, CacheSubdir)
                dir.mkdirs()
                val wavFile = File(dir, "bgm_${mapKind.name.lowercase()}.wav")
                if (!wavFile.isFile || wavFile.length() < 44L) {
                    wavFile.writeBytes(SurvivalMusicSynth.renderLoopWav(mapKind))
                }
                synchronized(lock) {
                    if (closed.get() || !enabled || activeMap != mapKind) return@synchronized
                    releasePlayerLocked()
                    val mp = MediaPlayer().apply {
                        setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_GAME)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                .build(),
                        )
                        setDataSource(wavFile.absolutePath)
                        isLooping = true
                        prepare()
                        val vol = if (ducked) DuckedVolume else NormalVolume
                        setVolume(vol, vol)
                        start()
                    }
                    mediaPlayer = mp
                    loadedMap = mapKind
                }
            } catch (_: Throwable) {
                // Degrade silently to no BGM on storage/audio errors.
            }
        }, "vaiwu-survival-bgm").apply {
            isDaemon = true
            start()
        }
    }

    private fun pauseInternal() {
        try {
            if (mediaPlayer?.isPlaying == true) {
                mediaPlayer?.pause()
            }
        } catch (_: Throwable) {
            // Ignore state errors.
        }
    }

    private fun releasePlayerLocked() {
        try {
            mediaPlayer?.stop()
        } catch (_: Throwable) {
            // Ignore if not started.
        }
        try {
            mediaPlayer?.release()
        } catch (_: Throwable) {
            // Ignore release races.
        }
        mediaPlayer = null
        loadedMap = null
    }

    private companion object {
        const val CacheSubdir = "survival_bgm_v2"
        const val NormalVolume = 0.36f
        const val DuckedVolume = 0.14f
    }
}
