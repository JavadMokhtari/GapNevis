// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

import kotlin.math.pow

/** Colours derived from the one the user chose. All values are ARGB. */
object Palette {
    const val WHITE = -1
    const val BLACK = 0xFF000000.toInt()

    fun lighter(color: Int) = mix(color, WHITE, 0.18f)

    fun darker(color: Int) = mix(color, BLACK, 0.12f)

    fun alpha(color: Int, alpha: Int) = (color and 0x00FFFFFF) or (alpha shl 24)

    private fun mix(color: Int, with: Int, amount: Float): Int {
        fun channel(shift: Int): Int {
            val from = color shr shift and 0xFF
            return (from + ((with shr shift and 0xFF) - from) * amount).toInt() shl shift
        }
        return BLACK or channel(16) or channel(8) or channel(0)
    }

    private fun luminance(color: Int): Double {
        fun linear(shift: Int): Double {
            val c = (color shr shift and 0xFF) / 255.0
            return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linear(16) + 0.7152 * linear(8) + 0.0722 * linear(0)
    }

    /** The WCAG contrast ratio, from 1 to 21. */
    fun contrast(a: Int, b: Int): Double {
        val (dark, light) = listOf(luminance(a), luminance(b)).sorted()
        return (light + 0.05) / (dark + 0.05)
    }

    /** Black or white, whichever stays more readable across the gradient made from [color]. */
    fun onColor(color: Int): Int =
        listOf(WHITE, BLACK).maxBy { minOf(contrast(it, lighter(color)), contrast(it, darker(color))) }
}
