package su.neit.vaiwu

/**
 * Renders the game's sound effects using [CozySoundSynth] (warm polyphonic
 * JRPG DSP synthesis). Falls back to the legacy native chiptune renderer only
 * if needed. No audio assets are required: PCM16 mono buffers are generated
 * deterministically on demand and handed to [SoundPlayer].
 */
object SoundSynth {
    const val SampleRate = CozySoundSynth.SampleRate

    /**
     * Returns little-endian PCM16 mono for [effect], or null if the id is invalid.
     */
    fun render(effect: Int): ByteArray? = CozySoundSynth.renderPcm16(effect, SampleRate)
}
