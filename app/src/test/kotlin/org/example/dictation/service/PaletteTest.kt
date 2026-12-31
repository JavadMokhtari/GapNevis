// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaletteTest {
    @Test
    fun theIconStaysReadableOnAnyColour() {
        val steps = 0..255 step 15
        for (r in steps) for (g in steps) for (b in steps) {
            val color = Palette.BLACK or (r shl 16) or (g shl 8) or b
            val on = Palette.onColor(color)
            // 3:1 is the WCAG minimum for icons.
            for (end in listOf(Palette.lighter(color), Palette.darker(color))) {
                assertTrue("%06X".format(color and 0xFFFFFF), Palette.contrast(on, end) >= 3.0)
            }
        }
    }

    @Test
    fun picksTheObviousSide() {
        assertEquals(Palette.WHITE, Palette.onColor(0xFF1B1B1F.toInt()))
        assertEquals(Palette.BLACK, Palette.onColor(0xFFFFE082.toInt()))
    }
}
