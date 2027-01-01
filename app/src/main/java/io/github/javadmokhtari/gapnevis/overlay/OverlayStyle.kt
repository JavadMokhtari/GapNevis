package io.github.javadmokhtari.gapnevis.overlay

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** Sizes in dp and colours as ARGB for the floating button. No Android code. */
object OverlayStyle {
    const val ACTIVE_SCALE = 1.15f
    const val ICON_FRACTION = 0.55f
    const val HALO_IDLE_DP = 4f
    const val HALO_PEAK_DP = 8f
    const val TOUCH_DP = 48f
    const val RING_GAP_DP = 6f

    val WHITE = -1
    val INK = 0xFF14151C.toInt()
    private val BLACK = 0xFF000000.toInt()

    data class Gradient(val start: Int, val end: Int, val content: Int)

    data class RingColors(
        val surface: Int,
        val content: Int,
        val outline: Int,
        val danger: Int,
        val accent: Int,
        val onAccent: Int,
    )

    /** One size for all ring buttons, smaller than the main button at any user-chosen size. */
    fun ringDiameter(mainDp: Float): Float = min(40f, mainDp * 0.72f)

    fun activeDiameter(idleDp: Float): Float = idleDp * ACTIVE_SCALE

    /** Lighter at the top left, deeper at the bottom right, from the user's colour. */
    fun gradient(base: Int): Gradient = Gradient(
        start = mix(base, WHITE, 0.22f),
        end = mix(base, BLACK, 0.18f),
        content = if (contrast(base, WHITE) >= 3.0) WHITE else INK,
    )

    fun ringColors(dark: Boolean, base: Int) = RingColors(
        surface = if (dark) 0xFF23242E.toInt() else WHITE,
        content = if (dark) 0xFFECEDF6.toInt() else 0xFF1F2233.toInt(),
        outline = if (dark) 0x26FFFFFF else 0x17000000,
        danger = if (dark) 0xFFFF7178.toInt() else 0xFFD92D3A.toInt(),
        accent = base,
        onAccent = gradient(base).content,
    )

    fun mix(a: Int, b: Int, t: Float): Int {
        fun channel(shift: Int): Int {
            val from = (a shr shift) and 0xFF
            val to = (b shr shift) and 0xFF
            return (from + (to - from) * t).roundToInt() shl shift
        }
        return (0xFF shl 24) or channel(16) or channel(8) or channel(0)
    }

    fun luminance(color: Int): Double {
        fun linear(shift: Int): Double {
            val c = ((color shr shift) and 0xFF) / 255.0
            return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linear(16) + 0.7152 * linear(8) + 0.0722 * linear(0)
    }

    fun contrast(a: Int, b: Int): Double {
        val first = luminance(a)
        val second = luminance(b)
        return (max(first, second) + 0.05) / (min(first, second) + 0.05)
    }
}
