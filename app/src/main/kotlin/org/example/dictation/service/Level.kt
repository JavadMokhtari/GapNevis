// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

import kotlin.math.log10
import kotlin.math.sqrt

object Level {
    private const val FLOOR_DB = -55.0
    private const val CEILING_DB = -15.0

    /** Loudness of 16-bit little-endian PCM from 0 to 1, on a decibel scale. */
    fun of(pcm: ByteArray, length: Int): Float {
        val samples = length / 2
        var sum = 0.0
        for (i in 0 until samples) {
            val sample = (pcm[2 * i + 1].toInt() shl 8) or (pcm[2 * i].toInt() and 0xFF)
            sum += sample.toDouble() * sample
        }
        if (sum == 0.0) return 0f
        val db = 20 * log10(sqrt(sum / samples) / 32768)
        return ((db - FLOOR_DB) / (CEILING_DB - FLOOR_DB)).coerceIn(0.0, 1.0).toFloat()
    }
}
