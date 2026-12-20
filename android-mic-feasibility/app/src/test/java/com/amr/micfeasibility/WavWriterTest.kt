package com.amr.micfeasibility

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WavWriterTest {
    @Test
    fun headerAndSamplesAreValidPcm16Mono() {
        val f = File.createTempFile("wavtest", ".wav")
        val w = WavWriter(f, 16_000)
        val s = ShortArray(1600) { (it - 800).toShort() }
        w.write(s, s.size)
        w.write(s, 100)
        w.close()
        val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        val dataBytes = (1600 + 100) * 2
        assertEquals(44 + dataBytes, f.length().toInt())
        assertEquals("RIFF", String(f.readBytes(), 0, 4))
        assertEquals(36 + dataBytes, b.getInt(4))
        assertEquals("WAVE", String(f.readBytes(), 8, 4))
        assertEquals(1, b.getShort(20).toInt())        // PCM
        assertEquals(1, b.getShort(22).toInt())        // mono
        assertEquals(16_000, b.getInt(24))             // sample rate
        assertEquals(32_000, b.getInt(28))             // byte rate
        assertEquals(16, b.getShort(34).toInt())       // bits
        assertEquals(dataBytes, b.getInt(40))
        assertEquals((-800).toShort(), b.getShort(44)) // first sample
        assertEquals(799.toShort(), b.getShort(44 + 1599 * 2))
        f.delete()
    }

    @Test
    fun headerIsPatchedOnFlushSoKilledFilesStayPlayable() {
        val f = File.createTempFile("wavtest", ".wav")
        val w = WavWriter(f, 16_000)
        val s = ShortArray(16_000 * 6) { 1 }   // 6 s > 5 s auto-flush threshold
        w.write(s, s.size)
        // Not closed: simulate process death after the auto-flush.
        val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(s.size * 2, b.getInt(40))
        w.close(); f.delete()
    }

    @Test
    fun durationFormat() {
        assertEquals("01:00:05", Format.duration(3_605_000))
        assertEquals("00:00:00", Format.duration(999))
        assertEquals("n/a", Format.pct(1, 0))
        assertEquals("50%", Format.pct(1, 2))
    }
}
