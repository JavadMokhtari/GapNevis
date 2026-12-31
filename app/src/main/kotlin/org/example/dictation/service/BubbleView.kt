// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import org.example.dictation.R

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

private fun Canvas.icon(drawable: Drawable, width: Int, height: Int, size: Int, color: Int) {
    drawable.setTint(color)
    drawable.setBounds((width - size) / 2, (height - size) / 2, (width + size) / 2, (height + size) / 2)
    drawable.draw(this)
}

/** The round main button: microphone, stop with a live level halo, or a spinner. */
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
    private val stop = context.getDrawable(R.drawable.ic_stop)!!.mutate()
    private var level = 0f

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

    init {
        phase = Phase.IDLE
        isClickable = true
        isFocusable = true
    }

    fun level(value: Float) {
        level = value
        invalidate()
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
        val fill = if (phase == Phase.RECORDING) RECORDING_RED else color
        val front = if (Color.luminance(fill) > 0.5f) Color.BLACK else Color.WHITE
        paint.style = Paint.Style.FILL
        paint.color = fill
        canvas.drawCircle(radius, radius, radius, paint)
        when (phase) {
            Phase.IDLE -> canvas.icon(mic, width, height, width / 2, front)
            Phase.RECORDING -> {
                paint.color = 0x50FFFFFF
                canvas.drawCircle(radius, radius, radius * (0.55f + 0.42f * level), paint)
                canvas.icon(stop, width, height, width / 2, front)
            }
            Phase.TRANSCRIBING -> {
                paint.color = front
                paint.style = Paint.Style.STROKE
                paint.strokeCap = Paint.Cap.ROUND
                paint.strokeWidth = width / 14f
                val angle = (SystemClock.uptimeMillis() % 1000) * 0.36f
                canvas.drawArc(width * .3f, width * .3f, width * .7f, width * .7f, angle, 270f, false, paint)
                postInvalidateOnAnimation()
            }
        }
    }
}

/** A small neutral button (or the bin) with an icon or a two-letter label. */
class ChipView(context: Context, private val icon: Drawable?) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    var text = ""
        set(value) {
            field = value
            invalidate()
        }

    /** The bin turns red while the button is over it. */
    var armed = false
        set(value) {
            field = value
            invalidate()
        }

    init {
        isClickable = true
        isFocusable = true
    }

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    override fun onDraw(canvas: Canvas) {
        val night = isNight(context)
        val back = if (armed) RECORDING_RED else if (night) 0xFF2B2B30.toInt() else Color.WHITE
        val front = if (armed || night) Color.WHITE else 0xFF1B1B1F.toInt()
        val radius = width / 2f
        val line = resources.displayMetrics.density
        paint.style = Paint.Style.FILL
        paint.color = back
        canvas.drawCircle(radius, radius, radius - line, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = line
        paint.color = 0x66808080
        canvas.drawCircle(radius, radius, radius - line, paint)
        if (icon != null) {
            canvas.icon(icon, width, height, width / 2, front)
        } else {
            paint.style = Paint.Style.FILL
            paint.color = front
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = width * 0.34f
            canvas.drawText(text, radius, radius - (paint.ascent() + paint.descent()) / 2, paint)
        }
    }
}
