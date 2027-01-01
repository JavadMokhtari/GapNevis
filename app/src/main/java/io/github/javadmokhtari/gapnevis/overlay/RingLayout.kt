package io.github.javadmokhtari.gapnevis.overlay

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** The buttons around the recording button, from the top of the arc to the bottom. */
enum class RingAction { CANCEL, COPY, TRANSLATE, VOICE_LANGUAGE, TARGET_LANGUAGE }

data class Spot(val x: Float, val y: Float)

data class Ring(val center: Spot, val items: List<Spot>)

/** Ring geometry. All values are in pixels. */
object RingLayout {
    /** The smallest radius at which the buttons clear each other and the centre by [gap]. */
    fun radius(count: Int, itemHalf: Float, centerHalf: Float, gap: Float): Float {
        val besideCenter = centerHalf + itemHalf + gap
        if (count < 2) return besideCenter
        val halfStep = PI / (2 * (count - 1))
        return max(besideCenter, ((2 * itemHalf + gap) / (2 * sin(halfStep))).toFloat())
    }

    /**
     * A half circle opening toward the middle of the screen. Near an edge the whole ring,
     * centre included, slides just far enough to stay inside the given bounds.
     */
    fun place(
        anchor: Spot,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        count: Int,
        itemHalf: Float,
        centerHalf: Float,
        gap: Float,
    ): Ring {
        val r = radius(count, itemHalf, centerHalf, gap)
        val opensLeft = anchor.x > (left + right) / 2
        val back = max(centerHalf, itemHalf)
        val front = r + itemHalf
        val x = fit(
            anchor.x,
            left + (if (opensLeft) front else back),
            right - (if (opensLeft) back else front),
        )
        val y = fit(anchor.y, top + front, bottom - front)
        val side = if (opensLeft) -1f else 1f
        val items = List(count) { i ->
            val angle = if (count == 1) 0.0 else PI * i / (count - 1) - PI / 2
            Spot(x + side * r * cos(angle).toFloat(), y + r * sin(angle).toFloat())
        }
        return Ring(Spot(x, y), items)
    }

    private fun fit(value: Float, low: Float, high: Float): Float =
        if (low > high) (low + high) / 2 else value.coerceIn(low, high)
}
