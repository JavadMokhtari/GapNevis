package io.github.javadmokhtari.gapnevis.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.View
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/** The pill shown at the top while dragging. Set [armed] when the button is over it. */
@SuppressLint("ViewConstructor")
class DismissTargetView(
    context: Context,
    private val bin: Drawable,
    private val label: String,
    private val colors: OverlayStyle.RingColors,
    font: Typeface = Typeface.DEFAULT_BOLD,
) : View(context) {
    var armed = false
        set(value) {
            if (field == value) return
            field = value
            scaleX = if (value) 1.1f else 1f
            scaleY = scaleX
            if (value) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = font
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14f, resources.displayMetrics)
    }
    private val iconSize = 22f * density
    private val gap = 8f * density
    private val side = 20f * density
    private val pillWidth = side * 2 + iconSize + gap + textPaint.measureText(label)
    private val pillHeight = max(48f * density, textPaint.textSize * 2.4f)

    init {
        contentDescription = label
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // Room for the armed scale and the shadow, so neither is clipped by the window.
        setMeasuredDimension(ceil(pillWidth * 1.2f).toInt(), ceil(pillHeight * 1.3f).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val left = (width - pillWidth) / 2f
        val top = (height - pillHeight) / 2f
        val content = if (armed) OverlayStyle.WHITE else colors.content
        paint.color = if (armed) colors.danger else colors.surface
        paint.setShadowLayer(6f * density, 0f, 2f * density, 0x40000000)
        canvas.drawRoundRect(left, top, left + pillWidth, top + pillHeight, pillHeight / 2, pillHeight / 2, paint)
        paint.clearShadowLayer()

        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        val iconLeft = if (rtl) left + pillWidth - side - iconSize else left + side
        val iconTop = (height - iconSize) / 2f
        bin.setTint(content)
        bin.setBounds(
            iconLeft.roundToInt(),
            iconTop.roundToInt(),
            (iconLeft + iconSize).roundToInt(),
            (iconTop + iconSize).roundToInt(),
        )
        bin.draw(canvas)

        textPaint.color = content
        val textLeft = if (rtl) left + side else iconLeft + iconSize + gap
        canvas.drawText(label, textLeft, height / 2f - (textPaint.ascent() + textPaint.descent()) / 2f, textPaint)
    }
}
