// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import org.example.dictation.R
import kotlin.math.abs
import kotlin.math.sin

enum class Phase { IDLE, RECORDING, TRANSCRIBING }

const val RECORDING_RED = 0xFFC5221F.toInt()

/** The main button's colour: the chosen one, or the system's accent from Android 12. */
fun bubbleColor(context: Context, chosen: Int): Int = when {
    chosen != 0 -> chosen
    Build.VERSION.SDK_INT >= 31 -> context.getColor(android.R.color.system_accent1_600)
    else -> context.getColor(R.color.brand)
}

fun isNight(context: Context) =
    context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

private fun Canvas.icon(drawable: Drawable, cx: Float, cy: Float, size: Float, color: Int) {
    drawable.setTint(color)
    val half = size / 2
    drawable.setBounds((cx - half).toInt(), (cy - half).toInt(), (cx + half).toInt(), (cy + half).toInt())
    drawable.draw(this)
}

private fun Paint.gradient(color: Int, size: Float) {
    this.color = Color.BLACK
    shader = LinearGradient(0f, 0f, size, size, Palette.lighter(color), Palette.darker(color), Shader.TileMode.CLAMP)
}

/** A soft glow from [inner] (a fraction of the view's radius) outwards. */
private fun Paint.halo(color: Int, cx: Float, cy: Float, radius: Float, inner: Float, strength: Int) {
    this.color = Color.BLACK
    val edge = Palette.alpha(color, 0)
    val near = Palette.alpha(color, strength)
    shader = RadialGradient(cx, cy, radius, intArrayOf(near, near, edge), floatArrayOf(0f, inner, 1f), Shader.TileMode.CLAMP)
}

/** The small floating microphone. */
class BubbleView(context: Context, private val label: (Int) -> String) : View(context) {
    enum class Move { OTHER_SIDE, HIGHER, LOWER, HIDE }

    var onMove: (Move) -> Unit = {}
    var color = bubbleColor(context, 0)
        set(value) {
            field = value
            invalidate()
        }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mic = context.getDrawable(R.drawable.ic_mic)!!.mutate()

    init {
        contentDescription = label(R.string.bubble_start)
        isClickable = true
        isFocusable = true
    }

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    private val moves = listOf(
        Triple(R.id.bubble_move_side, R.string.bubble_move_side, Move.OTHER_SIDE),
        Triple(R.id.bubble_move_up, R.string.bubble_move_up, Move.HIGHER),
        Triple(R.id.bubble_move_down, R.string.bubble_move_down, Move.LOWER),
        Triple(R.id.bubble_hide, R.string.bubble_hide, Move.HIDE),
    )

    // Dragging is not possible with a screen reader, so the same moves are offered as actions.
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        moves.forEach { (id, text) -> info.addAction(AccessibilityNodeInfo.AccessibilityAction(id, label(text))) }
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        val move = moves.find { it.first == action } ?: return super.performAccessibilityAction(action, arguments)
        onMove(move.third)
        return true
    }

    override fun onDraw(canvas: Canvas) {
        val radius = width / 2f
        paint.gradient(color, width.toFloat())
        canvas.drawCircle(radius, radius, radius, paint)
        canvas.icon(mic, radius, radius, width * 0.6f, Palette.onColor(color))
    }
}

/** The idle button's glow, in its own window that takes no touches. */
class HaloView(context: Context) : View(context) {
    var color = bubbleColor(context, 0)
        set(value) {
            field = value
            invalidate()
        }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        val radius = width / 2f
        paint.halo(color, radius, radius, radius, 0.55f, 0x66)
        canvas.drawCircle(radius, radius, radius, paint)
    }
}

/** The panel's centre button: microphone, sound-wave bars while recording, or a spinner. */
class WaveButton(context: Context, private val label: (Int) -> String) : View(context) {
    var color = bubbleColor(context, 0)
        set(value) {
            field = value
            invalidate()
        }
    var phase = Phase.IDLE
        set(value) {
            field = value
            level = 0f
            contentDescription = label(
                when (value) {
                    Phase.IDLE -> R.string.bubble_start
                    Phase.RECORDING -> R.string.bubble_stop
                    Phase.TRANSCRIBING -> R.string.bubble_working
                },
            )
            invalidate()
        }
    private var level = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mic = context.getDrawable(R.drawable.ic_mic)!!.mutate()

    init {
        phase = Phase.IDLE
        isClickable = true
        isFocusable = true
    }

    fun level(value: Float) {
        // Follows a rise at once and a fall gently, so the bars do not flicker.
        level = maxOf(value, level * 0.8f)
        invalidate()
    }

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    override fun onDraw(canvas: Canvas) {
        val centre = width / 2f
        val radius = width * 0.39f
        val fill = if (phase == Phase.RECORDING) RECORDING_RED else color
        // False when the user has turned animations off.
        val moving = ValueAnimator.areAnimatorsEnabled()
        val glow = if (phase == Phase.RECORDING && moving) 0.82f + 0.18f * level else 0.9f
        paint.halo(fill, centre, centre, centre * glow, 0.75f, if (phase == Phase.RECORDING) 0x80 else 0x50)
        canvas.drawCircle(centre, centre, centre * glow, paint)
        paint.gradient(fill, width.toFloat())
        canvas.drawCircle(centre, centre, radius, paint)
        val front = Palette.onColor(fill)
        paint.shader = null
        paint.color = front
        when (phase) {
            Phase.IDLE -> canvas.icon(mic, centre, centre, radius, front)
            Phase.RECORDING -> {
                val bar = radius * 0.13f
                val time = if (moving) SystemClock.uptimeMillis() / 140.0 else 0.0
                for (i in -2..2) {
                    val shape = 1f - 0.22f * abs(i)
                    val wave = if (moving) 0.7f + 0.3f * sin(time + i * 1.7).toFloat() else 1f
                    val half = bar / 2 + radius * 0.5f * level * shape * wave
                    val x = centre + i * bar * 2
                    canvas.drawRoundRect(x - bar / 2, centre - half, x + bar / 2, centre + half, bar / 2, bar / 2, paint)
                }
                if (moving && isShown) postInvalidateOnAnimation()
            }
            Phase.TRANSCRIBING -> {
                paint.style = Paint.Style.STROKE
                paint.strokeCap = Paint.Cap.ROUND
                paint.strokeWidth = radius / 7f
                val angle = if (moving) (SystemClock.uptimeMillis() % 1000) * 0.36f else 0f
                val arc = radius * 0.4f
                canvas.drawArc(centre - arc, centre - arc, centre + arc, centre + arc, angle, 270f, false, paint)
                paint.style = Paint.Style.FILL
                if (moving && isShown) postInvalidateOnAnimation()
            }
        }
    }
}

/** Where the floating button is dragged to be put away. */
class BinView(context: Context) : View(context) {
    var armed = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val icon = context.getDrawable(R.drawable.ic_delete)!!.mutate()

    override fun onDraw(canvas: Canvas) {
        val inset = if (armed) 0f else height * 0.08f
        paint.color = if (armed) Palette.alpha(RECORDING_RED, 0xE0) else 0x99202024.toInt()
        val corner = height * 0.36f
        canvas.drawRoundRect(inset, inset, width - inset, height - inset, corner, corner, paint)
        canvas.icon(icon, width / 2f, height / 2f, height * (if (armed) 0.52f else 0.44f), Color.WHITE)
    }
}
