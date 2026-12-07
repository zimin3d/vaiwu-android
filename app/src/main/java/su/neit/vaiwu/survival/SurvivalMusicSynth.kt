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
 * Generates seamless looping 32-bar / 128-beat (~62–66s) multi-section tracks
 * (A -> A' -> B Bridge -> C Breakdown & Turnaround) tailored to each
 * [SurvivalMapKind] using warm triangle bass, sustained string pads, plucked
 * harp/celesta arpeggios, singing flute/bell melodies, and soft brushed
 * percussion.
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
            SurvivalMapKind.AncientLabyrinth -> renderLabyrinthTheme(sampleRate)
        }
        return floatToPcm16(samples)
    }

    /**
     * Ancient Labyrinth: echoing mysterious dungeon theme in C minor / Phrygian
     * (120 BPM, 32 bars = 128 beats = 64.0 seconds).
     */
    private fun renderLabyrinthTheme(sr: Int): FloatArray {
        val bpm = 120.0
        val beatSec = 60.0 / bpm
        val totalBars = 32
        val totalSamples = (totalBars * 4 * beatSec * sr).roundToInt()
        val buf = FloatArray(totalSamples)

        val bassNotes = intArrayOf(
            48, 46, 44, 43, 48, 51, 53, 43,
            48, 46, 44, 43, 44, 46, 50, 43,
            51, 46, 48, 44, 53, 51, 50, 43,
            48, 43, 44, 46, 53, 48, 44, 43,
        )
        val chords = arrayOf(
            intArrayOf(60, 63, 67, 72), intArrayOf(58, 62, 65, 70), intArrayOf(56, 60, 63, 68), intArrayOf(55, 59, 62, 67),
            intArrayOf(60, 63, 67, 72), intArrayOf(63, 67, 70, 75), intArrayOf(65, 68, 72, 77), intArrayOf(59, 62, 67, 71),
            intArrayOf(60, 63, 67, 72), intArrayOf(58, 62, 65, 70), intArrayOf(56, 60, 63, 68), intArrayOf(55, 59, 62, 67),
            intArrayOf(56, 60, 63, 68), intArrayOf(58, 62, 65, 70), intArrayOf(62, 65, 68, 74), intArrayOf(59, 62, 67, 71),
            intArrayOf(63, 67, 70, 75), intArrayOf(58, 62, 65, 70), intArrayOf(60, 63, 67, 72), intArrayOf(56, 60, 63, 68),
            intArrayOf(65, 68, 72, 77), intArrayOf(63, 67, 70, 75), intArrayOf(62, 65, 68, 74), intArrayOf(59, 62, 67, 71),
            intArrayOf(60, 63, 67, 72), intArrayOf(55, 59, 62, 67), intArrayOf(56, 60, 63, 68), intArrayOf(58, 62, 65, 70),
            intArrayOf(65, 68, 72, 77), intArrayOf(60, 63, 67, 72), intArrayOf(56, 60, 63, 68), intArrayOf(59, 62, 67, 71),
        )
        val melody = intArrayOf(
            72, -1, 75, 79, 77, -1, 75, 74, 74, -1, 70, 74, 77, -1, 75, -1,
            72, -1, 75, 72, 68, -1, 72, -1, 71, -1, 74, 79, 74, -1, -1, -1,
            72, -1, 75, 79, 84, -1, 82, 79, 79, -1, 77, 75, 74, -1, 75, -1,
            77, -1, 75, 72, 68, -1, 72, 75, 74, -1, 71, 74, 79, -1, 74, -1,
            72, 75, 79, -1, 82, -1, 79, 77, 74, -1, 77, 82, 80, -1, 77, -1,
            75, -1, 72, 68, 72, 75, 77, 75, 74, -1, 71, 67, 71, -1, 74, -1,
            75, -1, 79, 80, 84, -1, 80, 79, 77, -1, 82, 79, 77, -1, 74, -1,
            77, 79, 80, -1, 79, 77, 75, 72, 74, -1, 79, 77, 74, -1, 71, -1,
            79, -1, 82, 84, 87, -1, 84, 82, 82, -1, 79, 77, 74, -1, 77, -1,
            75, -1, 79, 84, 82, -1, 79, 75, 77, -1, 75, 72, 75, -1, 79, -1,
            80, -1, 84, 87, 84, -1, 82, 80, 79, -1, 82, 79, 75, -1, 79, -1,
            77, -1, 80, 82, 84, -1, 80, 77, 79, -1, 83, 79, 74, -1, -1, -1,
            72, -1, -1, 75, 79, -1, -1, 77, 74, -1, -1, 71, 74, -1, -1, -1,
            72, -1, -1, 68, 72, -1, 75, -1, 74, -1, 77, -1, 82, -1, 77, -1,
            77, -1, 80, 79, 77, -1, 75, 72, 79, -1, 75, 77, 79, -1, 84, -1,
            80, -1, 79, 75, 72, -1, 75, 77, 74, -1, 71, 74, 79, -1, 74, -1,
        )

        for (bar in 0 until totalBars) {
            val barBeat = bar * 4.0
            val bassFreq = midiToFreq(bassNotes[bar])
            val chord = chords[bar]
            val isEcho = bar in 24..27
            if (bar >= 8) {
                val padAmp = if (isEcho) 0.10f else 0.075f
                mixWarmPad(buf, sr, barBeat * beatSec, beatSec * 4.0, midiToFreq(chord[0]), padAmp)
                mixWarmPad(buf, sr, barBeat * beatSec, beatSec * 4.0, midiToFreq(chord[2]), padAmp * 0.75f)
            }
            if (isEcho) {
                mixBassNote(buf, sr, barBeat * beatSec, beatSec * 3.7, bassFreq, 0.19f)
            } else {
                mixBassNote(buf, sr, barBeat * beatSec, beatSec * 1.2, bassFreq, 0.23f)
                mixBassNote(buf, sr, (barBeat + 1.5) * beatSec, beatSec * 0.55, bassFreq * 1.5, 0.15f)
                mixBassNote(buf, sr, (barBeat + 2.0) * beatSec, beatSec * 1.1, bassFreq, 0.21f)
                mixBassNote(buf, sr, (barBeat + 3.0) * beatSec, beatSec * 0.85, bassFreq * 1.5, 0.16f)
            }
            for (step in 0 until 8) {
                val note = chord[step % chord.size]
                mixCelestaNote(buf, sr, (barBeat + step * 0.5) * beatSec, beatSec * 1.0, midiToFreq(note), if (step % 2 == 0) 0.11f else 0.08f)
            }
            if (!isEcho) {
                for (b in 0 until 4) {
                    val t = (barBeat + b) * beatSec
                    if (b == 0 || b == 2) mixSoftKick(buf, sr, t, 0.17f) else mixSoftShaker(buf, sr, t, 0.048f, seed = bar * 29 + b * 11)
                }
            }
        }
        for (i in melody.indices) {
            val note = melody[i]
            if (note < 0) continue
            val isHeld = (i + 1 < melody.size && melody[i + 1] < 0)
            mixFluteLead(buf, sr, i * 0.5 * beatSec, beatSec * (if (isHeld) 1.1 else 0.54), midiToFreq(note), 0.17f)
        }
        applyCyclicEcho(buf, sr, delaySec = beatSec * 0.75, feedback = 0.26f)
        softLimit(buf, gain = 0.84f)
        return buf
    }

    /** Renders a complete WAV file ready for Android MediaPlayer looping. */
    fun renderLoopWav(mapKind: SurvivalMapKind, sampleRate: Int = SampleRate): ByteArray =
        CozySoundSynth.wrapWav(renderLoopPcm16(mapKind, sampleRate), sampleRate)

    /**
     * Stone Ruins: energetic mystic JRPG theme in D Dorian / D minor
     * (124 BPM, 32 bars = 128 beats ≈ 61.9 seconds).
     * Form: A (0..7) -> A' with strings & chimes (8..15) -> B Heroic Bridge (16..23) -> C Breakdown & Build (24..31).
     */
    private fun renderRuinsTheme(sr: Int): FloatArray {
        val bpm = 124.0
        val beatSec = 60.0 / bpm
        val totalBars = 32
        val totalBeats = totalBars * 4
        val totalSamples = (totalBeats * beatSec * sr).roundToInt()
        val buf = FloatArray(totalSamples)

        val bassNotes = intArrayOf(
            // A (0..7): Dm, C, Bb, A7, Dm, F, Gm, A7
            50, 48, 46, 45, 50, 53, 55, 45,
            // A' (8..15): Dm, C, Bb, A7, Bb, C, Gm, A7
            50, 48, 46, 45, 46, 48, 55, 45,
            // B Bridge (16..23): F, C, Gm, Dm, Bb, F, Gm, A7
            53, 48, 55, 50, 46, 53, 55, 45,
            // C Breakdown & Turnaround (24..31): Dm, Am, Bb, C, Gm, Dm, Bb, A7
            50, 45, 46, 48, 55, 50, 46, 45,
        )
        val chords = arrayOf(
            // A
            intArrayOf(62, 65, 69, 74), // Dm
            intArrayOf(60, 64, 67, 72), // C
            intArrayOf(58, 62, 65, 70), // Bb
            intArrayOf(57, 61, 64, 69), // A
            intArrayOf(62, 65, 69, 74), // Dm
            intArrayOf(65, 69, 72, 77), // F
            intArrayOf(67, 70, 74, 79), // Gm
            intArrayOf(64, 69, 73, 76), // A7
            // A'
            intArrayOf(62, 65, 69, 74), // Dm
            intArrayOf(60, 64, 67, 72), // C
            intArrayOf(58, 62, 65, 70), // Bb
            intArrayOf(57, 61, 64, 69), // A
            intArrayOf(58, 62, 65, 70), // Bb
            intArrayOf(60, 64, 67, 72), // C
            intArrayOf(67, 70, 74, 79), // Gm
            intArrayOf(64, 69, 73, 76), // A7
            // B Bridge
            intArrayOf(65, 69, 72, 77), // F
            intArrayOf(60, 64, 67, 72), // C
            intArrayOf(67, 70, 74, 79), // Gm
            intArrayOf(62, 65, 69, 74), // Dm
            intArrayOf(58, 62, 65, 70), // Bb
            intArrayOf(65, 69, 72, 77), // F
            intArrayOf(67, 70, 74, 79), // Gm
            intArrayOf(64, 69, 73, 76), // A7
            // C Breakdown & Turnaround
            intArrayOf(62, 65, 69, 74), // Dm
            intArrayOf(60, 64, 69, 72), // Am
            intArrayOf(58, 62, 65, 70), // Bb
            intArrayOf(60, 64, 67, 72), // C
            intArrayOf(67, 70, 74, 79), // Gm
            intArrayOf(62, 65, 69, 74), // Dm
            intArrayOf(58, 62, 65, 70), // Bb
            intArrayOf(64, 69, 73, 76), // A7
        )

        // 32 bars * 8 eighth-note steps = 256 steps (-1 = rest)
        val melody = intArrayOf(
            // Section A (bars 0..7)
            74, -1, 77, 79, 81, -1, 79, 77,
            76, -1, 79, 76, 72, -1, 74, -1,
            70, -1, 74, 77, 74, -1, 72, 70,
            69, -1, 73, 76, 73, -1, -1, -1,
            74, -1, 77, 81, 86, -1, 84, 81,
            81, -1, 79, 77, 72, -1, 77, -1,
            79, -1, 77, 74, 70, -1, 74, 77,
            76, -1, 73, 76, 81, -1, 76, -1,
            // Section A' (bars 8..15) - ornamented & soaring resolution
            74, 77, 81, -1, 84, -1, 81, 79,
            76, -1, 79, 84, 83, -1, 79, -1,
            77, -1, 74, 70, 74, 77, 79, 77,
            76, -1, 73, 69, 73, -1, 76, -1,
            77, -1, 81, 82, 86, -1, 82, 81,
            79, -1, 84, 81, 79, -1, 76, -1,
            79, 81, 82, -1, 81, 79, 77, 74,
            76, -1, 81, 79, 76, -1, 73, -1,
            // Section B Heroic Bridge (bars 16..23)
            81, -1, 84, 86, 89, -1, 86, 84,
            84, -1, 81, 79, 76, -1, 79, -1,
            79, -1, 82, 86, 84, -1, 82, 79,
            81, -1, 77, 74, 77, -1, 81, -1,
            82, -1, 86, 89, 86, -1, 84, 82,
            81, -1, 84, 81, 77, -1, 81, -1,
            79, -1, 82, 84, 86, -1, 82, 79,
            81, -1, 85, 81, 76, -1, -1, -1,
            // Section C Atmospheric Breakdown & Buildback (bars 24..31)
            74, -1, -1, 77, 81, -1, -1, 79,
            76, -1, -1, 72, 76, -1, -1, -1,
            74, -1, -1, 70, 74, -1, 77, -1,
            76, -1, 79, -1, 84, -1, 79, -1,
            79, -1, 82, 81, 79, -1, 77, 74,
            81, -1, 77, 79, 81, -1, 86, -1,
            82, -1, 81, 77, 74, -1, 77, 79,
            76, -1, 73, 76, 81, -1, 76, -1,
        )

        for (bar in 0 until totalBars) {
            val barBeat = bar * 4.0
            val bassFreq = midiToFreq(bassNotes[bar])
            val chord = chords[bar]
            val isBreakdown = bar in 24..27
            val hasStrings = bar in 8..31
            val isBridge = bar in 16..23

            // Warm string pad swells in A', B, and C
            if (hasStrings) {
                val padAmp = if (isBreakdown) 0.095f else if (isBridge) 0.085f else 0.068f
                mixWarmPad(buf, sr, barBeat * beatSec, beatSec * 4.0, midiToFreq(chord[0]), padAmp)
                mixWarmPad(buf, sr, barBeat * beatSec, beatSec * 4.0, midiToFreq(chord[2]), padAmp * 0.78f)
            }

            // Bass layer (half-time sustained in breakdown, driving syncopated elsewhere)
            if (isBreakdown) {
                mixBassNote(buf, sr, (barBeat + 0.0) * beatSec, beatSec * 3.6, bassFreq, 0.19f)
            } else {
                mixBassNote(buf, sr, (barBeat + 0.0) * beatSec, beatSec * 1.1, bassFreq, 0.23f)
                mixBassNote(buf, sr, (barBeat + 1.5) * beatSec, beatSec * 0.55, bassFreq * 1.5, 0.15f)
                mixBassNote(buf, sr, (barBeat + 2.0) * beatSec, beatSec * 1.0, bassFreq, 0.21f)
                mixBassNote(buf, sr, (barBeat + 3.0) * beatSec, beatSec * 0.8, bassFreq * 1.5, 0.16f)
            }

            // Harp arpeggios (shifted pattern in Bridge & Breakdown for variety)
            val arpPattern = when {
                isBridge -> intArrayOf(0, 2, 1, 3, 2, 3, 1, 2)
                isBreakdown -> intArrayOf(0, 1, 2, 3, 2, 1, 0, 2)
                else -> intArrayOf(0, 1, 2, 3, 0, 1, 2, 3)
            }
            for (step in 0 until 8) {
                val note = chord[arpPattern[step]]
                val arpAmp = if (isBreakdown) 0.105f else if (step % 2 == 0) 0.125f else 0.09f
                mixPluckNote(
                    buf = buf,
                    sr = sr,
                    startSec = (barBeat + step * 0.5) * beatSec,
                    durSec = beatSec * (if (isBreakdown) 1.25 else 0.9),
                    freq = midiToFreq(note),
                    amp = arpAmp,
                )
            }

            // Sparkle celesta counter-chime on off-beats in A' and B Bridge
            if (bar in 8..23) {
                mixCelestaNote(
                    buf = buf,
                    sr = sr,
                    startSec = (barBeat + 1.0) * beatSec,
                    durSec = beatSec * 1.1,
                    freq = midiToFreq(chord[3] + 12),
                    amp = if (isBridge) 0.065f else 0.048f,
                )
                mixCelestaNote(
                    buf = buf,
                    sr = sr,
                    startSec = (barBeat + 3.0) * beatSec,
                    durSec = beatSec * 0.9,
                    freq = midiToFreq(chord[2] + 12),
                    amp = if (isBridge) 0.058f else 0.042f,
                )
            }

            // Percussion (drops kick during breakdown bars 24..27 for dynamic contrast)
            for (b in 0 until 4) {
                val t = (barBeat + b) * beatSec
                if (!isBreakdown) {
                    if (b == 0 || b == 2) {
                        mixSoftKick(buf, sr, t, if (isBridge) 0.19f else 0.17f)
                    } else {
                        mixSoftShaker(buf, sr, t, 0.052f, seed = bar * 17 + b * 5)
                    }
                    mixSoftShaker(buf, sr, t + beatSec * 0.5, 0.030f, seed = bar * 31 + b * 9)
                } else if (b == 1 || b == 3) {
                    mixSoftShaker(buf, sr, t, 0.028f, seed = bar * 13 + b * 7)
                }
            }
        }

        // Lead melody layer (warm flute-bell hybrid)
        for (i in melody.indices) {
            val note = melody[i]
            if (note < 0) continue
            val isHeld = (i + 1 < melody.size && melody[i + 1] < 0)
            val isLongHeld = isHeld && (i + 2 < melody.size && melody[i + 2] < 0)
            val dur = beatSec * when {
                isLongHeld -> 1.65
                isHeld -> 1.05
                else -> 0.52
            }
            val barIdx = i / 8
            val leadAmp = if (barIdx in 24..27) 0.155f else 0.175f
            mixFluteLead(buf, sr, i * 0.5 * beatSec, dur, midiToFreq(note), leadAmp)
        }

        applyCyclicEcho(buf, sr, delaySec = beatSec * 0.75, feedback = 0.21f)
        softLimit(buf, gain = 0.84f)
        return buf
    }

    /**
     * Twilight Forest: enchanting woodland adventure theme in E minor / G major
     * (116 BPM, 32 bars = 128 beats ≈ 66.2 seconds).
     * Form: A (0..7) -> A' with woodland strings (8..15) -> B Sunlit Glade (16..23) -> C Moonlit Clearing (24..31).
     */
    private fun renderForestTheme(sr: Int): FloatArray {
        val bpm = 116.0
        val beatSec = 60.0 / bpm
        val totalBars = 32
        val totalBeats = totalBars * 4
        val totalSamples = (totalBeats * beatSec * sr).roundToInt()
        val buf = FloatArray(totalSamples)

        val bassNotes = intArrayOf(
            // A (0..7): Em, C, G, D, Em, C, Am7, B7
            52, 48, 55, 50, 52, 48, 45, 47,
            // A' (8..15): Em, C, G, D, C, G, Am7, B7
            52, 48, 55, 50, 48, 55, 45, 47,
            // B Sunlit Glade (16..23): G, D, Em, Bm, C, G, Am7, D7
            55, 50, 52, 47, 48, 55, 45, 50,
            // C Moonlit Clearing (24..31): C, G, Am7, Em, C, Am7, D, B7
            48, 55, 45, 52, 48, 45, 50, 47,
        )
        val chords = arrayOf(
            // A
            intArrayOf(64, 67, 71, 76), // Em
            intArrayOf(60, 64, 67, 72), // C
            intArrayOf(62, 67, 71, 74), // G
            intArrayOf(62, 66, 69, 74), // D
            intArrayOf(64, 67, 71, 76), // Em
            intArrayOf(60, 64, 67, 72), // C
            intArrayOf(60, 64, 67, 69), // Am7
            intArrayOf(63, 66, 71, 75), // B7
            // A'
            intArrayOf(64, 67, 71, 76), // Em
            intArrayOf(60, 64, 67, 72), // C
            intArrayOf(62, 67, 71, 74), // G
            intArrayOf(62, 66, 69, 74), // D
            intArrayOf(60, 64, 67, 72), // C
            intArrayOf(62, 67, 71, 74), // G
            intArrayOf(60, 64, 67, 69), // Am7
            intArrayOf(63, 66, 71, 75), // B7
            // B Sunlit Glade
            intArrayOf(62, 67, 71, 74), // G
            intArrayOf(62, 66, 69, 74), // D
            intArrayOf(64, 67, 71, 76), // Em
            intArrayOf(62, 66, 71, 74), // Bm
            intArrayOf(60, 64, 67, 72), // C
            intArrayOf(62, 67, 71, 74), // G
            intArrayOf(60, 64, 67, 69), // Am7
            intArrayOf(62, 66, 69, 72), // D7
            // C Moonlit Clearing
            intArrayOf(60, 64, 67, 72), // C
            intArrayOf(62, 67, 71, 74), // G
            intArrayOf(60, 64, 67, 69), // Am7
            intArrayOf(64, 67, 71, 76), // Em
            intArrayOf(60, 64, 67, 72), // C
            intArrayOf(60, 64, 67, 69), // Am7
            intArrayOf(62, 66, 69, 74), // D
            intArrayOf(63, 66, 71, 75), // B7
        )

        val melody = intArrayOf(
            // Section A (bars 0..7)
            76, -1, 79, 83, 81, -1, 79, 76,
            79, -1, 76, 72, 76, -1, -1, -1,
            74, -1, 79, 83, 86, -1, 83, 79,
            81, -1, 78, 74, 78, -1, -1, -1,
            76, -1, 79, 83, 88, -1, 86, 83,
            84, -1, 79, 76, 79, -1, 76, -1,
            72, -1, 76, 79, 81, -1, 79, 76,
            75, -1, 78, 83, 78, -1, -1, -1,
            // Section A' (bars 8..15)
            76, 79, 83, -1, 86, -1, 83, 81,
            79, -1, 84, 83, 79, -1, 76, -1,
            79, -1, 83, 86, 88, -1, 86, 83,
            81, -1, 83, 81, 78, -1, -1, -1,
            84, -1, 83, 79, 76, -1, 79, 84,
            83, -1, 79, 74, 79, -1, -1, -1,
            81, -1, 79, 76, 72, -1, 76, 79,
            78, -1, 83, 81, 78, -1, 75, -1,
            // Section B Sunlit Glade Chorus (bars 16..23)
            83, -1, 86, 88, 91, -1, 88, 86,
            86, -1, 83, 81, 78, -1, 81, -1,
            83, -1, 79, 76, 79, -1, 83, 86,
            83, -1, 81, 78, 74, -1, -1, -1,
            84, -1, 88, 86, 84, -1, 83, 79,
            83, -1, 86, 83, 79, -1, 83, -1,
            81, -1, 84, 83, 81, -1, 79, 76,
            78, -1, 81, 86, 81, -1, -1, -1,
            // Section C Moonlit Clearing & Turnaround (bars 24..31)
            79, -1, -1, 84, 83, -1, -1, 79,
            79, -1, -1, 83, 86, -1, -1, -1,
            81, -1, -1, 79, 76, -1, 79, -1,
            76, -1, 79, -1, 83, -1, -1, -1,
            84, -1, 83, 79, 76, -1, 79, 81,
            79, -1, 76, 72, 76, -1, 79, -1,
            78, -1, 81, 83, 86, -1, 83, 81,
            78, -1, 75, 78, 83, -1, 78, -1,
        )

        for (bar in 0 until totalBars) {
            val barBeat = bar * 4.0
            val bassFreq = midiToFreq(bassNotes[bar])
            val chord = chords[bar]
            val isClearing = bar in 24..27
            val hasStrings = bar in 8..31
            val isChorus = bar in 16..23

            // Lush woodland string pad in A', B, C
            if (hasStrings) {
                val padAmp = if (isClearing) 0.10f else if (isChorus) 0.088f else 0.07f
                mixWarmPad(buf, sr, barBeat * beatSec, beatSec * 4.0, midiToFreq(chord[0]), padAmp)
                mixWarmPad(buf, sr, barBeat * beatSec, beatSec * 4.0, midiToFreq(chord[2]), padAmp * 0.78f)
            }

            // Warm walking forest bass (sustained in Moonlit Clearing)
            if (isClearing) {
                mixBassNote(buf, sr, (barBeat + 0.0) * beatSec, beatSec * 3.8, bassFreq, 0.18f)
            } else {
                mixBassNote(buf, sr, (barBeat + 0.0) * beatSec, beatSec * 1.6, bassFreq, 0.21f)
                mixBassNote(buf, sr, (barBeat + 2.0) * beatSec, beatSec * 1.4, bassFreq * 1.25, 0.15f)
                mixBassNote(buf, sr, (barBeat + 3.5) * beatSec, beatSec * 0.5, bassFreq * 1.5, 0.13f)
            }

            // Celesta / music-box arpeggio + harp layer in Chorus & Clearing
            val pattern = when {
                isChorus -> intArrayOf(0, 2, 3, 2, 1, 2, 3, 1)
                isClearing -> intArrayOf(0, 1, 2, 3, 2, 1, 0, 1)
                else -> intArrayOf(0, 1, 2, 3, 2, 1, 3, 2)
            }
            for (step in 0 until 8) {
                val note = chord[pattern[step]]
                mixCelestaNote(
                    buf = buf,
                    sr = sr,
                    startSec = (barBeat + step * 0.5) * beatSec,
                    durSec = beatSec * (if (isClearing) 1.35 else 1.1),
                    freq = midiToFreq(note),
                    amp = if (step % 2 == 0) 0.115f else 0.08f,
                )
                if (isChorus && step % 2 == 0) {
                    mixPluckNote(
                        buf = buf,
                        sr = sr,
                        startSec = (barBeat + step * 0.5) * beatSec,
                        durSec = beatSec * 0.95,
                        freq = midiToFreq(chord[step / 2]),
                        amp = 0.075f,
                    )
                }
            }

            // Light woodland pulse (silenced kick during Moonlit Clearing)
            if (!isClearing) {
                mixSoftKick(buf, sr, (barBeat + 0.0) * beatSec, if (isChorus) 0.16f else 0.14f)
                mixSoftKick(buf, sr, (barBeat + 2.5) * beatSec, if (isChorus) 0.12f else 0.10f)
                for (step in 0 until 8) {
                    if (step % 2 == 1) {
                        mixSoftShaker(buf, sr, (barBeat + step * 0.5) * beatSec, 0.034f, seed = bar * 23 + step * 7)
                    }
                }
            } else {
                mixSoftShaker(buf, sr, (barBeat + 1.0) * beatSec, 0.022f, seed = bar * 19 + 3)
                mixSoftShaker(buf, sr, (barBeat + 3.0) * beatSec, 0.022f, seed = bar * 19 + 9)
            }
        }

        for (i in melody.indices) {
            val note = melody[i]
            if (note < 0) continue
            val isHeld = (i + 1 < melody.size && melody[i + 1] < 0)
            val isLongHeld = isHeld && (i + 2 < melody.size && melody[i + 2] < 0)
            val dur = beatSec * when {
                isLongHeld -> 1.75
                isHeld -> 1.15
                else -> 0.55
            }
            val barIdx = i / 8
            val leadAmp = if (barIdx in 24..27) 0.15f else 0.168f
            mixFluteLead(buf, sr, i * 0.5 * beatSec, dur, midiToFreq(note), leadAmp)
        }

        applyCyclicEcho(buf, sr, delaySec = beatSec * 0.75, feedback = 0.24f)
        softLimit(buf, gain = 0.83f)
        return buf
    }

    // --- Cyclic additive instruments (wrap cleanly around loop length) ---

    private fun mixWarmPad(buf: FloatArray, sr: Int, startSec: Double, durSec: Double, freq: Double, amp: Float) {
        val len = buf.size
        val start = (startSec * sr).roundToInt()
        val count = (durSec * sr).roundToInt().coerceAtLeast(1)
        val attack = (durSec * 0.22).coerceAtMost(0.45)
        val release = (durSec * 0.24).coerceAtMost(0.50)
        for (i in 0 until count) {
            val t = i.toDouble() / sr
            val a = if (t < attack) t / attack else 1.0
            val r = if (t > durSec - release) ((durSec - t) / release).coerceIn(0.0, 1.0) else 1.0
            val env = (a * r).coerceIn(0.0, 1.0)
            val p1 = 2.0 * PI * freq * t
            val p2 = 2.0 * PI * (freq * 1.003) * t
            val wave = sin(p1) * 0.55 + sin(p2) * 0.30 + triangle(p1) * 0.15
            val idx = Math.floorMod(start + i, len)
            buf[idx] += (wave * env * amp).toFloat()
        }
    }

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
