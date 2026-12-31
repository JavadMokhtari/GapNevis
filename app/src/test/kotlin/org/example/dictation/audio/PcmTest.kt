// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

class PcmTest {
    private fun tone(hz: Int, rate: Int) = FloatArray(rate) { (0.5 * sin(2 * PI * hz * it / rate)).toFloat() }

    private fun loudness(samples: FloatArray) =
        sqrt(samples.copyOfRange(200, samples.size - 200).map { it.toDouble() * it }.average())

    /** Fed in uneven pieces, as a decoder delivers it. */
    private fun convert(input: FloatArray, rate: Int): FloatArray {
        val resampler = Resampler(rate, 16_000)
        val out = ArrayList<Float>()
        var at = 0
        while (at < input.size) {
            val end = minOf(at + 1237, input.size)
            resampler.process(input.copyOfRange(at, end)).forEach { out.add(it) }
            at = end
        }
        resampler.process(FloatArray(0), last = true).forEach { out.add(it) }
        return out.toFloatArray()
    }

    @Test
    fun resamplingKeepsLengthAndPitch() {
        for (rate in listOf(8_000, 22_050, 44_100, 48_000)) {
            val out = convert(tone(440, rate), rate)
            assertEquals("length at $rate", 16_000.0, out.size.toDouble(), 2.0)
            val expected = tone(440, 16_000)
            for (i in 200 until 15_800) assertEquals("sample $i at $rate", expected[i], out[i], 0.02f)
        }
    }

    @Test
    fun soundAboveTheNewLimitIsRemovedNotFolded() {
        assertTrue(loudness(convert(tone(12_000, 48_000), 48_000)) < 0.01)
    }

    @Test
    fun mixesChannelsAndWritesLittleEndian() {
        val stereo = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putShort(16384).putShort(0)
        stereo.flip()
        val mono = Pcm.mono(stereo, 2, float = false)
        assertEquals(0.25f, mono.single(), 0.0001f)
        assertArrayEquals(byteArrayOf(0, 32), Pcm.toBytes(mono))
    }
}
