package su.neit.vaiwu.survival

import su.neit.vaiwu.CozySoundSynth
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Pure-Kotlin cozy JRPG background music synthesizer for Survival arenas.
 *
 * Generates seamless looping 8-bar / 16-beat tracks tailored to each
 * [SurvivalMapKind] using warm triangle bass, plucked harp/celesta arpeggios,
 * singing flute/bell melodies, and soft brushed percussion.
 *
 * Reverb tail wraps cyclically around the loop length so the seam is inaudible.
 */
internal object SurvivalMusicSynth {
    const val SampleRate = CozySoundSynth.SampleRate

    /** Renders little-endian PCM16 mono loop bytes for [mapKind]. */
    fun renderLoopPcm16(mapKind: SurvivalMapKind, sampleRate: Int = SampleRate): ByteArray {
        val samples = when (mapKind) {
            SurvivalMapKind.StoneRuins -> renderRuinsTheme(sampleRate)
            SurvivalMapKind.TwilightForest -> renderForestTheme(sampleRate)
        }
        return floatToPcm16(samples)
    }

    /** Renders a complete WAV file ready for Android MediaPlayer looping. */
    fun renderLoopWav(mapKind: SurvivalMapKind, sampleRate: Int = SampleRate): ByteArray =
        CozySoundSynth.wrapWav(renderLoopPcm16(mapKind, sampleRate), sampleRate)

    /**
     * Stone Ruins: energetic mystic JRPG theme in D Dorian (124 BPM, 8 bars = 32 beats).
     * Chord progression: Dm -> C -> Bb -> A7 -> Dm -> F -> Gm -> A7.
     */
    private fun renderRuinsTheme(sr: Int): FloatArray {
        val bpm = 124.0
        val beatSec = 60.0 / bpm
        val totalBeats = 32
        val totalSamples = (totalBeats * beatSec * sr).roundToInt()
        val buf = FloatArray(totalSamples)

        // 8 bars of MIDI chord voicings (bass + 3-note arp)
        val bassNotes = intArrayOf(50, 48, 46, 45, 50, 53, 55, 45) // D3, C3, Bb2, A2, D3, F3, G3, A2
        val chords = arrayOf(
            intArrayOf(62, 65, 69, 74), // Dm
            intArrayOf(60, 64, 67, 72), // C
            intArrayOf(58, 62, 65, 70), // Bb
            intArrayOf(57, 61, 64, 69), // A
            intArrayOf(62, 65, 69, 74), // Dm
            intArrayOf(65, 69, 72, 77), // F
            intArrayOf(67, 70, 74, 79), // Gm
            intArrayOf(64, 69, 73, 76), // A7
        )

        // 32 beats (64 eighth-note steps) of soaring ruins lead melody (-1 = rest)
        val melody = intArrayOf(
            74, -1, 77, 79, 81, -1, 79, 77,
            76, -1, 79, 76, 72, -1, 74, -1,
            70, -1, 74, 77, 74, -1, 72, 70,
            69, -1, 73, 76, 73, -1, -1, -1,
            74, -1, 77, 81, 86, -1, 84, 81,
            81, -1, 79, 77, 72, -1, 77, -1,
            79, -1, 77, 74, 70, -1, 74, 77,
            76, -1, 73, 76, 81, -1, 76, -1,
        )

        for (bar in 0 until 8) {
            val barBeat = bar * 4.0
            val bassFreq = midiToFreq(bassNotes[bar])
            // Driving syncopated bass on beats 0, 1.5, 2, 3
            mixBassNote(buf, sr, (barBeat + 0.0) * beatSec, beatSec * 1.1, bassFreq, 0.24f)
            mixBassNote(buf, sr, (barBeat + 1.5) * beatSec, beatSec * 0.55, bassFreq * 1.5, 0.16f)
            mixBassNote(buf, sr, (barBeat + 2.0) * beatSec, beatSec * 1.0, bassFreq, 0.22f)
            mixBassNote(buf, sr, (barBeat + 3.0) * beatSec, beatSec * 0.8, bassFreq * 1.5, 0.17f)

            // 16th-note harp arpeggios
            val chord = chords[bar]
            for (step in 0 until 8) {
                val note = chord[step % chord.size]
                mixPluckNote(
                    buf = buf,
                    sr = sr,
                    startSec = (barBeat + step * 0.5) * beatSec,
                    durSec = beatSec * 0.9,
                    freq = midiToFreq(note),
                    amp = if (step % 2 == 0) 0.13f else 0.095f,
                )
            }

            // Soft kick & brushed snare/hat
            for (b in 0 until 4) {
                val t = (barBeat + b) * beatSec
                if (b == 0 || b == 2) {
                    mixSoftKick(buf, sr, t, 0.18f)
                } else {
                    mixSoftShaker(buf, sr, t, 0.055f, seed = bar * 17 + b * 5)
                }
                mixSoftShaker(buf, sr, t + beatSec * 0.5, 0.032f, seed = bar * 31 + b * 9)
            }
        }

        // Melody layer (warm flute-bell hybrid)
        for (i in melody.indices) {
            val note = melody[i]
            if (note < 0) continue
            val isHeld = (i + 1 < melody.size && melody[i + 1] < 0)
            val dur = beatSec * (if (isHeld) 1.05 else 0.52)
            mixFluteLead(buf, sr, i * 0.5 * beatSec, dur, midiToFreq(note), 0.18f)
        }

        applyCyclicEcho(buf, sr, delaySec = beatSec * 0.75, feedback = 0.20f)
        softLimit(buf, gain = 0.85f)
        return buf
    }

    /**
     * Twilight Forest: enchanting woodland adventure theme in E minor / G major (116 BPM, 8 bars).
     * Chord progression: Em -> C -> G -> D -> Em -> C -> Am7 -> B7.
     */
    private fun renderForestTheme(sr: Int): FloatArray {
        val bpm = 116.0
        val beatSec = 60.0 / bpm
        val totalBeats = 32
        val totalSamples = (totalBeats * beatSec * sr).roundToInt()
        val buf = FloatArray(totalSamples)

        val bassNotes = intArrayOf(52, 48, 55, 50, 52, 48, 45, 47) // E3, C3, G3, D3, E3, C3, A2, B2
        val chords = arrayOf(
            intArrayOf(64, 67, 71, 76), // Em
            intArrayOf(60, 64, 67, 72), // C
            intArrayOf(62, 67, 71, 74), // G
            intArrayOf(62, 66, 69, 74), // D
            intArrayOf(64, 67, 71, 76), // Em
            intArrayOf(60, 64, 67, 72), // C
            intArrayOf(60, 64, 67, 69), // Am7
            intArrayOf(63, 66, 71, 75), // B7
        )

        val melody = intArrayOf(
            76, -1, 79, 83, 81, -1, 79, 76,
            79, -1, 76, 72, 76, -1, -1, -1,
            74, -1, 79, 83, 86, -1, 83, 79,
            81, -1, 78, 74, 78, -1, -1, -1,
            76, -1, 79, 83, 88, -1, 86, 83,
            84, -1, 79, 76, 79, -1, 76, -1,
            72, -1, 76, 79, 81, -1, 79, 76,
            75, -1, 78, 83, 78, -1, -1, -1,
        )

        for (bar in 0 until 8) {
            val barBeat = bar * 4.0
            val bassFreq = midiToFreq(bassNotes[bar])
            // Warm walking forest bass
            mixBassNote(buf, sr, (barBeat + 0.0) * beatSec, beatSec * 1.6, bassFreq, 0.22f)
            mixBassNote(buf, sr, (barBeat + 2.0) * beatSec, beatSec * 1.4, bassFreq * 1.25, 0.16f)
            mixBassNote(buf, sr, (barBeat + 3.5) * beatSec, beatSec * 0.5, bassFreq * 1.5, 0.14f)

            // Celesta / music-box forest arpeggio
            val chord = chords[bar]
            val pattern = intArrayOf(0, 1, 2, 3, 2, 1, 3, 2)
            for (step in 0 until 8) {
                val note = chord[pattern[step]]
                mixCelestaNote(
                    buf = buf,
                    sr = sr,
                    startSec = (barBeat + step * 0.5) * beatSec,
                    durSec = beatSec * 1.1,
                    freq = midiToFreq(note),
                    amp = if (step % 2 == 0) 0.12f else 0.085f,
                )
            }

            // Light woodland pulse (soft kick + gentle shaker)
            mixSoftKick(buf, sr, (barBeat + 0.0) * beatSec, 0.15f)
            mixSoftKick(buf, sr, (barBeat + 2.5) * beatSec, 0.11f)
            for (step in 0 until 8) {
                if (step % 2 == 1) {
                    mixSoftShaker(buf, sr, (barBeat + step * 0.5) * beatSec, 0.036f, seed = bar * 23 + step * 7)
                }
            }
        }

        for (i in melody.indices) {
            val note = melody[i]
            if (note < 0) continue
            val isHeld = (i + 1 < melody.size && melody[i + 1] < 0)
            val dur = beatSec * (if (isHeld) 1.15 else 0.55)
            mixFluteLead(buf, sr, i * 0.5 * beatSec, dur, midiToFreq(note), 0.17f)
        }

        applyCyclicEcho(buf, sr, delaySec = beatSec * 0.75, feedback = 0.24f)
        softLimit(buf, gain = 0.84f)
        return buf
    }

    // --- Cyclic additive instruments (wrap cleanly around loop length) ---

    private fun mixBassNote(buf: FloatArray, sr: Int, startSec: Double, durSec: Double, freq: Double, amp: Float) {
        val len = buf.size
        val start = (startSec * sr).roundToInt()
        val count = (durSec * sr).roundToInt().coerceAtLeast(1)
        for (i in 0 until count) {
            val t = i.toDouble() / sr
            val env = adsr(t, attack = 0.014, decay = durSec * 0.85, total = durSec)
            val phase = 2.0 * PI * freq * t
            val wave = sin(phase) * 0.75 + triangle(phase) * 0.25
            val idx = Math.floorMod(start + i, len)
            buf[idx] += (wave * env * amp).toFloat()
        }
    }

    private fun mixPluckNote(buf: FloatArray, sr: Int, startSec: Double, durSec: Double, freq: Double, amp: Float) {
        val len = buf.size
        val start = (startSec * sr).roundToInt()
        val count = (durSec * sr).roundToInt().coerceAtLeast(1)
        for (i in 0 until count) {
            val t = i.toDouble() / sr
            val env = adsr(t, attack = 0.005, decay = durSec * 0.42, total = durSec)
            val phase = 2.0 * PI * freq * t
            val overtoneEnv = exp(-t * 14.0)
            val wave = sin(phase) * 0.72 + sin(phase * 2.0) * (0.24 * overtoneEnv) + sin(phase * 3.0) * (0.10 * overtoneEnv)
            val idx = Math.floorMod(start + i, len)
            buf[idx] += (wave * env * amp).toFloat()
        }
    }

    private fun mixCelestaNote(buf: FloatArray, sr: Int, startSec: Double, durSec: Double, freq: Double, amp: Float) {
        val len = buf.size
        val start = (startSec * sr).roundToInt()
        val count = (durSec * sr).roundToInt().coerceAtLeast(1)
        for (i in 0 until count) {
            val t = i.toDouble() / sr
            val env = adsr(t, attack = 0.006, decay = durSec * 0.48, total = durSec)
            val phase = 2.0 * PI * freq * t
            val bell = exp(-t * 10.0)
            val wave = sin(phase) * 0.78 + sin(phase * 2.0) * (0.18 * bell) + sin(phase * 4.0) * (0.06 * bell)
            val idx = Math.floorMod(start + i, len)
            buf[idx] += (wave * env * amp).toFloat()
        }
    }

    private fun mixFluteLead(buf: FloatArray, sr: Int, startSec: Double, durSec: Double, freq: Double, amp: Float) {
        val len = buf.size
        val start = (startSec * sr).roundToInt()
        val count = (durSec * sr).roundToInt().coerceAtLeast(1)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / sr
            val vibDepth = if (t > 0.08) ((t - 0.08) * 3.0).coerceAtMost(1.0) * 0.0045 else 0.0
            val instFreq = freq * (1.0 + sin(2.0 * PI * 5.2 * t) * vibDepth)
            phase += 2.0 * PI * instFreq / sr
            val env = fluteEnvelope(t, total = durSec)
            val wave = sin(phase) * 0.78 + sin(phase * 2.0) * 0.16 + triangle(phase) * 0.06
            val idx = Math.floorMod(start + i, len)
            buf[idx] += (wave * env * amp).toFloat()
        }
    }

    private fun mixSoftKick(buf: FloatArray, sr: Int, startSec: Double, amp: Float) {
        val len = buf.size
        val start = (startSec * sr).roundToInt()
        val dur = 0.13
        val count = (dur * sr).roundToInt()
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / sr
            val freq = 48.0 + 72.0 * exp(-t * 28.0)
            phase += 2.0 * PI * freq / sr
            val env = adsr(t, attack = 0.004, decay = 0.045, total = dur)
            val idx = Math.floorMod(start + i, len)
            buf[idx] += (sin(phase) * env * amp).toFloat()
        }
    }

    private fun mixSoftShaker(buf: FloatArray, sr: Int, startSec: Double, amp: Float, seed: Int) {
        val len = buf.size
        val start = (startSec * sr).roundToInt()
        val dur = 0.048
        val count = (dur * sr).roundToInt()
        var s = (seed * 1103515245 + 12345) and 0x7FFFFFFF
        var prev = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / sr
            s = (s * 1103515245 + 12345) and 0x7FFFFFFF
            val raw = (s.toDouble() / 0x3FFFFFFF) - 1.0
            val hp = raw - prev * 0.65
            prev = raw
            val env = adsr(t, attack = 0.004, decay = 0.016, total = dur)
            val idx = Math.floorMod(start + i, len)
            buf[idx] += (hp * env * amp).toFloat()
        }
    }

    private fun applyCyclicEcho(buf: FloatArray, sr: Int, delaySec: Double, feedback: Float) {
        val len = buf.size
        val delay = (delaySec * sr).roundToInt().coerceIn(1, len - 1)
        val wet = FloatArray(len)
        for (i in 0 until len) {
            val src1 = Math.floorMod(i - delay, len)
            val src2 = Math.floorMod(i - delay * 2, len)
            wet[i] = buf[src1] * feedback + buf[src2] * (feedback * 0.45f)
        }
        for (i in 0 until len) {
            buf[i] += wet[i]
        }
    }

    private fun softLimit(buf: FloatArray, gain: Float) {
        for (i in buf.indices) {
            buf[i] = (tanh((buf[i] * gain).toDouble()) * 0.72).toFloat()
        }
    }

    private fun midiToFreq(midi: Int): Double = 440.0 * 2.0.pow((midi - 69) / 12.0)

    private fun triangle(phase: Double): Double {
        val norm = ((phase / (2.0 * PI)) % 1.0 + 1.0) % 1.0
        return when {
            norm < 0.25 -> norm * 4.0
            norm < 0.75 -> 2.0 - norm * 4.0
            else -> norm * 4.0 - 4.0
        }
    }

    private fun adsr(t: Double, attack: Double, decay: Double, total: Double): Double {
        val a = if (t < attack) t / attack else 1.0
        val d = exp(-(t - attack).coerceAtLeast(0.0) / decay.coerceAtLeast(0.001))
        val fadeOut = if (t > total - 0.012) ((total - t) / 0.012).coerceIn(0.0, 1.0) else 1.0
        return (a * d * fadeOut).coerceIn(0.0, 1.0)
    }

    private fun fluteEnvelope(t: Double, total: Double): Double {
        val attack = 0.028
        val release = 0.065
        val a = if (t < attack) t / attack else 1.0
        val r = if (t > total - release) ((total - t) / release).coerceIn(0.0, 1.0) else 1.0
        return (a * r).coerceIn(0.0, 1.0)
    }

    private fun floatToPcm16(samples: FloatArray): ByteArray {
        val out = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            val s = (samples[i].coerceIn(-1f, 1f) * 32767f).roundToInt().coerceIn(-32768, 32767)
            out[i * 2] = (s and 0xFF).toByte()
            out[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
        }
        return out
    }
}
