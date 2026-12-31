// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

import org.junit.Assert.assertEquals
import org.junit.Test

class PlacementTest {
    private val placement = Placement(Bounds(0, 80, 1000, 2000), size = 100, margin = 20)
    private val keyboard = Bounds(0, 1200, 1000, 2000)

    @Test
    fun sitsAboveTheKeyboardOnTheChosenSide() {
        assertEquals(Point(880, 1080), placement.position(keyboard, Anchor(onRight = true, gap = 20)))
        assertEquals(Point(20, 800), placement.position(keyboard, Anchor(onRight = false, gap = 300)))
    }

    @Test
    fun dragStaysOnScreenAndOffTheKeys() {
        assertEquals(Point(900, 1100), placement.clamp(keyboard, 5000, 5000))
        assertEquals(Point(0, 80), placement.clamp(keyboard, -50, -50))
    }

    @Test
    fun aDroppedBubbleSnapsToTheNearerSideAndKeepsItsHeight() {
        assertEquals(Anchor(onRight = false, gap = 300), placement.anchorFor(keyboard, Point(400, 800)))
        assertEquals(Anchor(onRight = true, gap = 0), placement.anchorFor(keyboard, Point(460, 1100)))
    }

    @Test
    fun aKeyboardAtTheTopOfTheScreenDoesNotPushTheBubbleOff() {
        val floating = Bounds(100, 100, 900, 600)
        assertEquals(Point(880, 80), placement.position(floating, Anchor(onRight = true, gap = 20)))
    }
}
