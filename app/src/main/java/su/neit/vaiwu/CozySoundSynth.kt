package su.neit.vaiwu

import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin

/**
 * Warm, polyphonic "cozy JRPG" DSP synthesizer replacing the harsh square-wave
 * buzzer beeps from the ESP32 firmware.
 *
 * Uses soft sine/triangle partials, smooth ADSR envelopes (zero click),
 * gentle low-pass filtered noise bursts for tactile hits/splashes, and subtle
 * slapback resonance. Pure Kotlin so every effect is deterministic and tested
 * on JVM without requiring Android audio hardware.
 */
internal object CozySoundSynth {
    const val SampleRate = 22_050

    /** Relative loudness per effect so repetitive UI/pickup sounds stay gentle. */
    fun gainFor(effect: Int): Float = when (effect) {
        Sfx.Tap -> 0.42f
        Sfx.Hit -> 0.55f
        Sfx.Crit -> 0.72f
        Sfx.Magic -> 0.68f
        Sfx.Hurt -> 0.62f
        Sfx.Win, Sfx.PlayStart, Sfx.Encounter -> 0.75f
        Sfx.Note1, Sfx.Note2, Sfx.Note3, Sfx.Note4 -> 0.72f
        else -> 0.65f
    }

    /** True for rapid-fire effects that benefit from subtle ±4.5% pitch randomization. */
    fun supportsPitchVariation(effect: Int): Boolean = when (effect) {
        Sfx.Tap, Sfx.Hit, Sfx.Feed -> true
        else -> false
    }

    /** Renders little-endian PCM16 mono samples for [effect], or null if out of range. */
    fun renderPcm16(effect: Int, sampleRate: Int = SampleRate): ByteArray? {
        if (effect !in 0 until Sfx.Count || sampleRate < 8_000 || sampleRate > 96_000) return null
        val samples = when (effect) {
            Sfx.Tap -> renderSoftTap(sampleRate)
            Sfx.Feed -> renderFeedChime(sampleRate)
            Sfx.PlayStart -> renderArpeggio(sampleRate, doubleArrayOf(523.25, 659.25, 783.99), 0.055, 0.16)
            Sfx.Win -> renderArpeggio(sampleRate, doubleArrayOf(523.25, 659.25, 783.99, 987.77, 1046.50), 0.065, 0.28)
            Sfx.Lose -> renderWarmSlide(sampleRate, doubleArrayOf(392.0, 311.13, 261.63), 0.11, 0.22)
            Sfx.Wash -> renderBubbles(sampleRate)
            Sfx.Toilet -> renderSparkleSweep(sampleRate)
            Sfx.Talk -> renderTalkChirp(sampleRate)
            Sfx.Sick -> renderWarmSlide(sampleRate, doubleArrayOf(329.63, 293.66), 0.12, 0.22)
            Sfx.Death -> renderWarmSlide(sampleRate, doubleArrayOf(293.66, 246.94, 196.0), 0.16, 0.34)
            Sfx.Note1 -> renderMarimbaNote(sampleRate, 523.25) // C5
            Sfx.Note2 -> renderMarimbaNote(sampleRate, 587.33) // D5
            Sfx.Note3 -> renderMarimbaNote(sampleRate, 659.25) // E5
            Sfx.Note4 -> renderMarimbaNote(sampleRate, 783.99) // G5
            Sfx.Alarm -> renderArpeggio(sampleRate, doubleArrayOf(659.25, 880.0, 659.25, 880.0), 0.10, 0.18)
            Sfx.Hit -> renderSoftHit(sampleRate, crit = false)
            Sfx.Crit -> renderSoftHit(sampleRate, crit = true)
            Sfx.Magic -> renderMagicHarp(sampleRate)
            Sfx.Hurt -> renderHurtThud(sampleRate)
            Sfx.Encounter -> renderArpeggio(sampleRate, doubleArrayOf(440.0, 523.25, 659.25, 880.0), 0.055, 0.22)
            else -> return null
        }
        return floatToPcm16(samples)
    }

    /** Wraps raw PCM16 mono bytes in a standard 44-byte RIFF/WAVE container for SoundPool loading. */
    fun wrapWav(pcm16: ByteArray, sampleRate: Int = SampleRate): ByteArray {
        val out = ByteArrayOutputStream(44 + pcm16.size)
        val byteRate = sampleRate * 2
        val chunkSize = 36 + pcm16.size
        out.write("RIFF".toByteArray(Charsets.US_ASCII))
        writeIntLE(out, chunkSize)
        out.write("WAVE".toByteArray(Charsets.US_ASCII))
        out.write("fmt ".toByteArray(Charsets.US_ASCII))
        writeIntLE(out, 16) // PCM fmt chunk size
        writeShortLE(out, 1) // AudioFormat = PCM
        writeShortLE(out, 1) // NumChannels = 1 (mono)
        writeIntLE(out, sampleRate)
        writeIntLE(out, byteRate)
        writeShortLE(out, 2) // BlockAlign
        writeShortLE(out, 16) // BitsPerSample
        out.write("data".toByteArray(Charsets.US_ASCII))
        writeIntLE(out, pcm16.size)
        out.write(pcm16)
        return out.toByteArray()
    }

    // --- Sound recipes ---

    private fun renderSoftTap(sr: Int): FloatArray {
        val dur = 0.042
        val n = (sr * dur).toInt()
        val buf = FloatArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / sr
            val freq = 540.0 - 170.0 * (t / dur)
            phase += 2.0 * PI * freq / sr
            val env = smoothEnvelope(t, attack = 0.003, decay = 0.011, total = dur)
            buf[i] = (sin(phase) * 0.8 + sin(phase * 2.0) * 0.15).toFloat() * env * 0.55f
        }
        return buf
    }

    private fun renderFeedChime(sr: Int): FloatArray {
        val dur = 0.26
        val buf = FloatArray((sr * dur).toInt())
        mixBellNote(buf, sr, startSec = 0.0, durSec = 0.14, freq = 587.33, amp = 0.45f)
        mixBellNote(buf, sr, startSec = 0.065, durSec = 0.19, freq = 880.0, amp = 0.50f)
        return buf
    }

    private fun renderArpeggio(sr: Int, freqs: DoubleArray, stepSec: Double, noteDur: Double): FloatArray {
        val total = stepSec * (freqs.size - 1) + noteDur + 0.06
        val buf = FloatArray((sr * total).toInt())
        freqs.forEachIndexed { idx, f ->
            mixBellNote(buf, sr, startSec = idx * stepSec, durSec = noteDur, freq = f, amp = 0.42f)
        }
        return addGentleEcho(buf, sr, delaySec = 0.045, wet = 0.18f)
    }

    private fun renderWarmSlide(sr: Int, freqs: DoubleArray, stepSec: Double, noteDur: Double): FloatArray {
        val total = stepSec * (freqs.size - 1) + noteDur + 0.04
        val buf = FloatArray((sr * total).toInt())
        freqs.forEachIndexed { idx, f ->
            mixWarmTriangle(buf, sr, startSec = idx * stepSec, durSec = noteDur, freq = f, amp = 0.44f)
        }
        return buf
    }

    private fun renderBubbles(sr: Int): FloatArray {
        val dur = 0.30
        val buf = FloatArray((sr * dur).toInt())
        val starts = doubleArrayOf(0.0, 0.055, 0.115, 0.175)
        val baseFreqs = doubleArrayOf(380.0, 510.0, 440.0, 620.0)
        for (b in starts.indices) {
            val startIdx = (starts[b] * sr).toInt()
            val len = (0.085 * sr).toInt()
            var phase = 0.0
            for (i in 0 until len) {
                val idx = startIdx + i
                if (idx >= buf.size) break
                val t = i.toDouble() / sr
                val frac = t / 0.085
                val freq = baseFreqs[b] * (1.0 + 0.85 * frac)
                phase += 2.0 * PI * freq / sr
                val env = smoothEnvelope(t, attack = 0.004, decay = 0.025, total = 0.085)
                buf[idx] += (sin(phase) * env * 0.42).toFloat()
            }
        }
        return buf
    }

    private fun renderSparkleSweep(sr: Int): FloatArray {
        val freqs = doubleArrayOf(659.25, 783.99, 1046.50, 1318.51)
        return renderArpeggio(sr, freqs, stepSec = 0.042, noteDur = 0.14)
    }

    private fun renderTalkChirp(sr: Int): FloatArray {
        val dur = 0.16
        val n = (sr * dur).toInt()
        val buf = FloatArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / sr
            val freq = if (t < 0.075) 520.0 + 180.0 * (t / 0.075) else 660.0 - 90.0 * ((t - 0.075) / 0.085)
            phase += 2.0 * PI * freq / sr
            val env = smoothEnvelope(t, attack = 0.008, decay = 0.055, total = dur)
            buf[i] = (sin(phase) * 0.78 + sin(phase * 2.0) * 0.18).toFloat() * env * 0.48f
        }
        return buf
    }

    private fun renderMarimbaNote(sr: Int, freq: Double): FloatArray {
        val dur = 0.24
        val buf = FloatArray((sr * dur).toInt())
        mixBellNote(buf, sr, startSec = 0.0, durSec = dur, freq = freq, amp = 0.62f)
        return buf
    }

    private fun renderSoftHit(sr: Int, crit: Boolean): FloatArray {
        val dur = if (crit) 0.22 else 0.095
        val n = (sr * dur).toInt()
        val buf = FloatArray(n)
        var phase = 0.0
        var lcg = 0x12345678L
        var lpNoise = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / sr
            // Warm punchy body drop (175 Hz -> 52 Hz)
            val freq = 52.0 + 123.0 * exp(-t * 36.0)
            phase += 2.0 * PI * freq / sr
            val bodyEnv = smoothEnvelope(t, attack = 0.002, decay = 0.024, total = 0.09)
            val body = sin(phase) * bodyEnv * 0.68

            // Gentle low-pass filtered impact transient
            lcg = (lcg * 1664525L + 1013904223L) and 0xFFFFFFFFL
            val white = (lcg.toDouble() / 0x80000000L) - 1.0
            lpNoise = lpNoise * 0.78 + white * 0.22
            val noiseEnv = exp(-t * 75.0)
            buf[i] = (body + lpNoise * noiseEnv * 0.30).toFloat()
        }
        if (crit) {
            mixBellNote(buf, sr, startSec = 0.012, durSec = 0.18, freq = 880.0, amp = 0.36f)
            mixBellNote(buf, sr, startSec = 0.042, durSec = 0.17, freq = 1318.51, amp = 0.34f)
        }
        return buf
    }

    private fun renderMagicHarp(sr: Int): FloatArray {
        val freqs = doubleArrayOf(587.33, 880.0, 1174.66, 1479.98)
        return renderArpeggio(sr, freqs, stepSec = 0.04, noteDur = 0.22)
    }

    private fun renderHurtThud(sr: Int): FloatArray {
        val dur = 0.15
        val n = (sr * dur).toInt()
        val buf = FloatArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / sr
            val freq = 145.0 - 75.0 * (t / dur)
            phase += 2.0 * PI * freq / sr
            val env = smoothEnvelope(t, attack = 0.005, decay = 0.045, total = dur)
            buf[i] = (sin(phase) * 0.85 + sin(phase * 1.5) * 0.15).toFloat() * env * 0.58f
        }
        return buf
    }

    // --- Synthesis primitives ---

    private fun mixBellNote(buf: FloatArray, sr: Int, startSec: Double, durSec: Double, freq: Double, amp: Float) {
        val start = (startSec * sr).toInt()
        val len = (durSec * sr).toInt()
        val w1 = 2.0 * PI * freq / sr
        val w2 = 2.0 * PI * (freq * 2.0) / sr
        val w3 = 2.0 * PI * (freq * 3.0) / sr
        for (i in 0 until len) {
            val idx = start + i
            if (idx >= buf.size) break
            val t = i.toDouble() / sr
            val env = smoothEnvelope(t, attack = 0.004, decay = durSec * 0.35, total = durSec)
            val shimmer = exp(-t * 16.0)
            val sample = sin(w1 * i) * 0.78 + sin(w2 * i) * 0.18 * shimmer + sin(w3 * i) * 0.06 * shimmer
            buf[idx] += (sample * env * amp).toFloat()
        }
    }

    private fun mixWarmTriangle(buf: FloatArray, sr: Int, startSec: Double, durSec: Double, freq: Double, amp: Float) {
        val start = (startSec * sr).toInt()
        val len = (durSec * sr).toInt()
        val w = 2.0 * PI * freq / sr
        for (i in 0 until len) {
            val idx = start + i
            if (idx >= buf.size) break
            val t = i.toDouble() / sr
            val env = smoothEnvelope(t, attack = 0.008, decay = durSec * 0.45, total = durSec)
            // Softened triangle via first 2 odd harmonics
            val sample = sin(w * i) * 0.88 - sin(w * 3.0 * i) * 0.10
            buf[idx] += (sample * env * amp).toFloat()
        }
    }

    private fun addGentleEcho(src: FloatArray, sr: Int, delaySec: Double, wet: Float): FloatArray {
        val delaySamples = (delaySec * sr).toInt()
        if (delaySamples <= 0 || delaySamples >= src.size) return src
        val out = src.copyOf()
        for (i in delaySamples until out.size) {
            out[i] += src[i - delaySamples] * wet
        }
        return out
    }

    private fun smoothEnvelope(t: Double, attack: Double, decay: Double, total: Double): Float {
        if (t < 0.0 || t >= total) return 0f
        val atk = if (attack > 0.0 && t < attack) t / attack else 1.0
        val tailStart = (total - 0.012).coerceAtLeast(attack)
        val tail = if (t > tailStart) ((total - t) / (total - tailStart)).coerceIn(0.0, 1.0) else 1.0
        val dec = if (decay > 0.0) exp(-(t - attack).coerceAtLeast(0.0) / decay) else 1.0
        return (atk * dec * tail).toFloat()
    }

    private fun floatToPcm16(samples: FloatArray): ByteArray {
        val bytes = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            // Soft tanh-like saturation keeps peaks warm without harsh digital clipping
            val s = samples[i].coerceIn(-1.2f, 1.2f)
            val soft = (s / (1f + kotlin.math.abs(s) * 0.25f)).coerceIn(-0.98f, 0.98f)
            val v = (soft * 32767f).toInt().coerceIn(-32768, 32767)
            bytes[i * 2] = (v and 0xFF).toByte()
            bytes[i * 2 + 1] = ((v ushr 8) and 0xFF).toByte()
        }
        return bytes
    }

    private fun writeIntLE(out: ByteArrayOutputStream, v: Int) {
        out.write(v and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 24) and 0xFF)
    }

    private fun writeShortLE(out: ByteArrayOutputStream, v: Int) {
        out.write(v and 0xFF)
        out.write((v ushr 8) and 0xFF)
    }
}
