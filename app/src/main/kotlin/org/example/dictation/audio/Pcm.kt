// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.audio

import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** 16 kHz mono signed 16-bit little-endian audio, piece by piece; an empty piece ends it. */
interface PcmSource : Closeable {
    fun read(): ByteArray
}

/** A recording that is already in memory. */
class BytesSource(private val pcm: ByteArray) : PcmSource {
    private var at = 0

    override fun read(): ByteArray {
        val end = minOf(at + 32_000, pcm.size)
        return pcm.copyOfRange(at, end).also { at = end }
    }

    override fun close() {}
}

object Pcm {
    /** Averages the channels of interleaved 16-bit or float samples. */
    fun mono(data: ByteBuffer, channels: Int, float: Boolean): FloatArray {
        val bytes = data.slice().order(ByteOrder.LITTLE_ENDIAN)
        if (float) {
            val samples = bytes.asFloatBuffer()
            return FloatArray(samples.limit() / channels) { i ->
                var sum = 0f
                for (c in 0 until channels) sum += samples.get(i * channels + c)
                sum / channels
            }
        }
        val samples = bytes.asShortBuffer()
        return FloatArray(samples.limit() / channels) { i ->
            var sum = 0f
            for (c in 0 until channels) sum += samples.get(i * channels + c)
            sum / channels / 32768f
        }
    }

    fun toBytes(samples: FloatArray): ByteArray {
        val out = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach { out.putShort((it * 32768f).roundToInt().coerceIn(-32768, 32767).toShort()) }
        return out.array()
    }
}

/** Streaming windowed-sinc resampler for mono audio; filters out what would alias. */
class Resampler(private val from: Int, private val to: Int) {
    private val step = from.toDouble() / to
    private val cutoff = minOf(1.0, to.toDouble() / from) * 0.92
    private val half = ceil(8 / cutoff).toInt()

    // The filter, tabulated at PHASES positions between two input samples.
    private val table = Array(PHASES) { phase ->
        FloatArray(2 * half) { k ->
            val x = phase.toDouble() / PHASES + half - 1 - k
            val window = 0.5 + 0.5 * cos(PI * x / half)
            val sinc = if (x == 0.0) 1.0 else sin(PI * cutoff * x) / (PI * cutoff * x)
            (cutoff * sinc * window).toFloat()
        }
    }
    private var buffer = FloatArray(half)
    private var at = half.toDouble() // where the next output sample lies in the buffer

    fun process(input: FloatArray, last: Boolean = false): FloatArray {
        if (from == to) return input
        buffer = buffer.copyOf(buffer.size + input.size + if (last) half else 0).also {
            input.copyInto(it, buffer.size)
        }
        val out = FloatArray(((buffer.size - at) / step).toInt().coerceAtLeast(0) + 2)
        var count = 0
        while (at.toInt() + half < buffer.size && (!last || at < buffer.size - half)) {
            val i = at.toInt()
            val taps = table[((at - i) * PHASES).toInt()]
            var sum = 0f
            for (k in taps.indices) sum += taps[k] * buffer[i - half + 1 + k]
            out[count++] = sum
            at += step
        }
        val used = (at.toInt() - half).coerceIn(0, buffer.size)
        buffer = buffer.copyOfRange(used, buffer.size)
        at -= used
        return out.copyOf(count)
    }

    private companion object {
        const val PHASES = 256
    }
}
