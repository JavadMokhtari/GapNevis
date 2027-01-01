package io.github.javadmokhtari.gapnevis.overlay

import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RingLayoutTest {
    private val itemHalf = 24f
    private val centerHalf = 32f
    private val gap = 6f
    private val slack = 0.01f

    private fun place(x: Float, y: Float, width: Float = 360f, height: Float = 640f) =
        RingLayout.place(Spot(x, y), 0f, 0f, width, height, 5, itemHalf, centerHalf, gap)

    private fun distance(a: Spot, b: Spot) = hypot(a.x - b.x, a.y - b.y)

    @Test
    fun buttonsStayOnScreenAndNeverOverlap() {
        for (column in 0..45) {
            for (row in 0..80) {
                val ring = place(column * 8f, row * 8f)
                ring.items.forEachIndexed { i, item ->
                    assertTrue(item.x >= itemHalf - slack && item.x <= 360f - itemHalf + slack)
                    assertTrue(item.y >= itemHalf - slack && item.y <= 640f - itemHalf + slack)
                    assertTrue(distance(item, ring.center) >= itemHalf + centerHalf + gap - slack)
                    for (other in ring.items.drop(i + 1)) {
                        assertTrue(distance(item, other) >= 2 * itemHalf + gap - slack)
                    }
                }
            }
        }
    }

    @Test
    fun opensTowardTheMiddle() {
        val atRight = place(320f, 320f)
        val atLeft = place(40f, 320f)
        assertTrue(atRight.items.all { it.x <= atRight.center.x + slack })
        assertTrue(atLeft.items.all { it.x >= atLeft.center.x - slack })
    }

    @Test
    fun theButtonStaysPutWhenThereIsRoom() {
        assertEquals(Spot(320f, 320f), place(320f, 320f).center)
    }
}
