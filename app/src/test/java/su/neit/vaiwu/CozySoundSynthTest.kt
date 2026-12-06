package su.neit.vaiwu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CozySoundSynthTest {

    @Test
    fun rendersNonEmptyPcm16ForEverySfxIdAndRejectsInvalidIds() {
        for (id in 0 until Sfx.Count) {
            val pcm = CozySoundSynth.renderPcm16(id)
            assertNotNull("SFX $id should render", pcm)
            assertTrue("SFX $id must have non-empty even byte count", pcm!!.isNotEmpty() && pcm.size % 2 == 0)
            val gain = CozySoundSynth.gainFor(id)
            assertTrue("SFX $id gain must be in (0, 1]", gain > 0f && gain <= 1f)
        }
        assertNull(CozySoundSynth.renderPcm16(-1))
        assertNull(CozySoundSynth.renderPcm16(Sfx.Count))
    }

    @Test
    fun wrapWavProducesValidRiffWaveHeader() {
        val pcm = CozySoundSynth.renderPcm16(Sfx.Tap)!!
        val wav = CozySoundSynth.wrapWav(pcm, CozySoundSynth.SampleRate)
        assertEquals(44 + pcm.size, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(wav, 12, 4, Charsets.US_ASCII))
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))
    }
}
