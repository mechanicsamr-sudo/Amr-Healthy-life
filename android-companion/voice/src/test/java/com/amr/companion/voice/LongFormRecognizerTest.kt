package com.amr.companion.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LongFormRecognizerTest {
    private fun pcm(vararg samples: Int): ByteArray = ByteArray(samples.size * 2).also { b ->
        samples.forEachIndexed { i, s -> b[2 * i] = (s and 0xff).toByte(); b[2 * i + 1] = ((s shr 8) and 0xff).toByte() }
    }

    @Test fun silenceIsZero() = assertEquals(0f, LongFormRecognizer.pcmLevel(pcm(0, 0, 0, 0), 8))

    @Test fun louderIsHigherAndCapped() {
        val quiet = LongFormRecognizer.pcmLevel(pcm(300, -300, 300, -300), 8)
        val loud = LongFormRecognizer.pcmLevel(pcm(12000, -12000, 12000, -12000), 8)
        val max = LongFormRecognizer.pcmLevel(pcm(32767, -32768, 32767, -32768), 8)
        assertTrue(quiet in 0f..1f && loud > quiet)
        assertEquals(1f, max)
    }

    @Test fun readsLittleEndianSigned() {
        // -1 in little endian is 0xFF 0xFF; must not be read as 65535 (which would be loud).
        assertEquals(0f, LongFormRecognizer.pcmLevel(pcm(-1, -1, -1, -1), 8))
    }
}
