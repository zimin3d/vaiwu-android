package su.neit.vaiwu

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.SoundPool
import java.io.File
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

/**
 * Plays synthesized cozy JRPG sound effects with low-latency polyphonic mixing.
 *
 * When [cacheDir] is provided, renders the 20 short WAV clips lazily into
 * `cacheDir/cozy_sfx_v1/` and plays them through Android's [SoundPool] (up to 6
 * simultaneous voices, per-role volume, and subtle ±4.5% pitch variation for
 * rapid hits/taps so repetitive feedback never feels fatiguing). Falls back to
 * a non-blocking [AudioTrack] worker if SoundPool is unavailable.
 */
class SoundPlayer(private val cacheDir: File? = null) {
    @Volatile
    var enabled: Boolean = true

    private val closed = AtomicBoolean(false)
    private val lock = Any()

    // SoundPool path (preferred low-latency polyphonic mixer)
    private var soundPool: SoundPool? = null
    private val soundIds = ConcurrentHashMap<Int, Int>()
    private val loadedSoundIds = ConcurrentHashMap.newKeySet<Int>()
    private val pendingPlayAfterLoad = ConcurrentHashMap<Int, Boolean>()
    private val prepStarted = AtomicBoolean(false)

    // Fallback AudioTrack worker when cacheDir is null or SoundPool fails
    private val pending = ArrayBlockingQueue<Int>(MaxPending)
    private val cache = ConcurrentHashMap<Int, ByteArray>()
    private var worker: Thread? = null

    /** Queues [effect] for immediate playback. Safe to call from the UI thread. */
    fun play(effect: Int) {
        if (!enabled || closed.get() || effect !in 0 until Sfx.Count) return
        if (cacheDir != null) {
            playViaSoundPool(effect)
            return
        }
        if (!pending.offer(effect)) {
            pending.poll()
            pending.offer(effect)
        }
        ensureWorker()
    }

    /** Stops accepting effects and releases native audio resources. */
    fun close() {
        closed.set(true)
        pending.clear()
        pendingPlayAfterLoad.clear()
        synchronized(lock) {
            worker?.interrupt()
            worker = null
            try {
                soundPool?.release()
            } catch (_: Throwable) {
                // Ignore release races during shutdown.
            }
            soundPool = null
        }
        soundIds.clear()
        loadedSoundIds.clear()
    }

    private fun playViaSoundPool(effect: Int) {
        val pool = ensureSoundPool() ?: return
        val soundId = soundIds[effect]
        if (soundId != null && soundId in loadedSoundIds) {
            playLoadedStream(pool, soundId, effect)
        } else {
            pendingPlayAfterLoad[effect] = true
            ensurePreloadThread(pool)
        }
    }

    private fun ensureSoundPool(): SoundPool? {
        soundPool?.let { return it }
        synchronized(lock) {
            if (closed.get()) return null
            soundPool?.let { return it }
            val pool = try {
                SoundPool.Builder()
                    .setMaxStreams(MaxStreams)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                    .build()
            } catch (_: Throwable) {
                return null
            }
            pool.setOnLoadCompleteListener { sp, sampleId, status ->
                if (status != 0 || closed.get()) return@setOnLoadCompleteListener
                loadedSoundIds.add(sampleId)
                val effect = soundIds.entries.firstOrNull { it.value == sampleId }?.key ?: return@setOnLoadCompleteListener
                if (pendingPlayAfterLoad.remove(effect) == true && enabled) {
                    playLoadedStream(sp, sampleId, effect)
                }
            }
            soundPool = pool
            return pool
        }
    }

    private fun ensurePreloadThread(pool: SoundPool) {
        if (!prepStarted.compareAndSet(false, true)) return
        val dir = File(cacheDir, SfxCacheSubdir)
        Thread({
            if (closed.get()) return@Thread
            try {
                dir.mkdirs()
                for (effect in 0 until Sfx.Count) {
                    if (closed.get()) return@Thread
                    val wavFile = File(dir, "sfx_$effect.wav")
                    if (!wavFile.isFile || wavFile.length() < WavHeaderBytes) {
                        val pcm = SoundSynth.render(effect) ?: continue
                        val wav = CozySoundSynth.wrapWav(pcm, SoundSynth.SampleRate)
                        wavFile.writeBytes(wav)
                    }
                    val sid = pool.load(wavFile.absolutePath, 1)
                    if (sid > 0) {
                        soundIds[effect] = sid
                    }
                }
            } catch (_: Throwable) {
                // Degrade silently to no audio on storage/audio errors.
            }
        }, "vaiwu-sfx-load").apply {
            isDaemon = true
            start()
        }
    }

    private fun playLoadedStream(pool: SoundPool, soundId: Int, effect: Int) {
        val gain = CozySoundSynth.gainFor(effect)
        val rate = if (CozySoundSynth.supportsPitchVariation(effect)) {
            1.0f + (Random.nextFloat() * 2f - 1f) * PitchJitter
        } else {
            1.0f
        }
        try {
            pool.play(soundId, gain, gain, 1, 0, rate)
        } catch (_: Throwable) {
            // Ignore transient AudioFlinger errors.
        }
    }

    // --- Fallback AudioTrack worker ---

    private fun ensureWorker() {
        if (closed.get()) return
        synchronized(lock) {
            val current = worker
            if (current != null && current.isAlive) return
            val thread = Thread(::drain, "vaiwu-sfx")
            thread.isDaemon = true
            worker = thread
            thread.start()
        }
    }

    private fun drain() {
        while (!closed.get()) {
            val effect = try {
                pending.poll(WorkerIdleMs, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                return
            } ?: continue
            if (!enabled) continue
            val pcm = renderCached(effect) ?: continue
            if (pcm.isEmpty()) continue
            playNow(pcm)
        }
    }

    private fun renderCached(effect: Int): ByteArray? {
        cache[effect]?.let { return it }
        val rendered = try {
            SoundSynth.render(effect)
        } catch (_: Throwable) {
            null
        } ?: return null
        if (rendered.isNotEmpty()) {
            cache.putIfAbsent(effect, rendered)
        }
        return rendered
    }

    private fun playNow(pcm: ByteArray) {
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SoundSynth.SampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size)
                .build()
        } catch (_: Throwable) {
            return
        }
        try {
            track.write(pcm, 0, pcm.size)
            track.play()
            val durationMs = pcm.size.toLong() * MsPerSecond / (SoundSynth.SampleRate * Pcm16BytesPerSample)
            Thread.sleep(durationMs + TailMs)
        } catch (_: InterruptedException) {
            // Closing: fall through and release the track.
        } catch (_: Throwable) {
            // A route change can kill playback; the effect is simply skipped.
        } finally {
            try {
                track.stop()
            } catch (_: Throwable) {
            }
            try {
                track.release()
            } catch (_: Throwable) {
            }
        }
    }

    private companion object {
        const val MaxStreams = 6
        const val PitchJitter = 0.045f
        const val SfxCacheSubdir = "cozy_sfx_v1"
        const val WavHeaderBytes = 44L
        const val MaxPending = 6
        const val WorkerIdleMs = 500L
        const val TailMs = 30L
        const val MsPerSecond = 1_000L
        const val Pcm16BytesPerSample = 2L
    }
}
