package su.neit.vaiwu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AssistantTtsRoutingTest {

    @Test
    fun resolveSpeechEndpointUsesVaiwuServiceForUnifiedKeys() {
        assertEquals(
            "$VAIWU_SERVICE_BASE_URL/v1/audio/speech",
            resolveSpeechEndpoint("vw_test_key_12345"),
        )
        assertEquals(
            "$VAIWU_SERVICE_BASE_URL/v1/audio/speech",
            resolveSpeechEndpoint("  vw_trimmed_key  "),
        )
    }

    @Test
    fun resolveSpeechEndpointReturnsNullForLegacyOrBlankKeys() {
        assertNull(resolveSpeechEndpoint(""))
        assertNull(resolveSpeechEndpoint("   "))
        assertNull(resolveSpeechEndpoint("sk-or-v1-legacy-openrouter-key"))
    }
}
