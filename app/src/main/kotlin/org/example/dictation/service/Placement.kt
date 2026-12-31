// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

/** Where the user likes the bubble: a screen side, and a distance above the keyboard. */
data class Anchor(val onRight: Boolean, val gap: Int)

data class Point(val x: Int, val y: Int)

/** All values are screen pixels. [area] is the screen without system bars and cutouts. */
class Placement(private val area: Bounds, private val size: Int, private val margin: Int) {
    fun position(keyboard: Bounds, anchor: Anchor): Point {
        val x = if (anchor.onRight) area.right - size - margin else area.left + margin
        return Point(x, clampY(keyboard.top - anchor.gap - size, keyboard))
    }

    /** Keeps a dragged bubble on screen and off the keys. */
    fun clamp(keyboard: Bounds, x: Int, y: Int) =
        Point(x.coerceIn(area.left, maxOf(area.left, area.right - size)), clampY(y, keyboard))

    /** Snaps a dropped bubble to the nearer side. */
    fun anchorFor(keyboard: Bounds, point: Point) = Anchor(
        onRight = point.x + size / 2 >= (area.left + area.right) / 2,
        gap = maxOf(0, keyboard.top - point.y - size),
    )

    // A floating keyboard near the top of the screen leaves no room above; overlapping it is accepted.
    private fun clampY(y: Int, keyboard: Bounds) = y.coerceIn(area.top, maxOf(area.top, keyboard.top - size))
}
