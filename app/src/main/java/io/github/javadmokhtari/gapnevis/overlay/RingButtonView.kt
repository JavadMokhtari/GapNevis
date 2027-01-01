package io.github.javadmokhtari.gapnevis.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.math.roundToInt

/** One round button of the ring. The view is the touch target; the circle drawn in it is smaller. */
@SuppressLint("ViewConstructor")
class RingButtonView(context: Context) : View(context) {
    data class Look(
        val fill: Int,
        val content: Int,
        val outline: Int,
        val icon: Drawable? = null,
        val code: String? = null,
        val badge: Drawable? = null,
    )

    var diameterPx = 0f

    /** Null for a plain button, true or false for a toggle. */
    var checked: Boolean? = null

    var look: Look? = null
        set(value) {
            field = value
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    init {
        isClickable = true
        isFocusable = true
    }

    override fun setPressed(pressed: Boolean) {
        super.setPressed(pressed)
        val scale = if (pressed) 0.92f else 1f
        scaleX = scale
        scaleY = scale
    }

    override fun onDraw(canvas: Canvas) {
        val current = look ?: return
        val x = width / 2f
        val y = height / 2f
        val radius = diameterPx / 2f
        drawDisc(canvas, x, y, radius, current)
        current.icon?.let { drawIcon(canvas, it, x, y, diameterPx * OverlayStyle.ICON_FRACTION, current.content) }
        current.code?.let {
            textPaint.color = current.content
            // Sized with the button, not the font setting, because the circle cannot grow.
            textPaint.textSize = diameterPx * 0.36f
            canvas.drawText(it, x, y - (textPaint.ascent() + textPaint.descent()) / 2f, textPaint)
        }
        current.badge?.let {
            val badgeX = x + radius * 0.7f
            val badgeY = y + radius * 0.7f
            val badgeRadius = radius * 0.38f
            drawDisc(canvas, badgeX, badgeY, badgeRadius, current)
            drawIcon(canvas, it, badgeX, badgeY, badgeRadius * 1.4f, current.content)
        }
    }

    @Suppress("DEPRECATION") // setChecked(Boolean) is the only form before API 36.
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        val on = checked
        info.className = if (on == null) "android.widget.Button" else "android.widget.Switch"
        if (on != null) {
            info.isCheckable = true
            info.setChecked(on)
        }
    }

    private fun drawDisc(canvas: Canvas, x: Float, y: Float, radius: Float, current: Look) {
        paint.style = Paint.Style.FILL
        paint.color = current.fill
        paint.setShadowLayer(radius * 0.18f, 0f, radius * 0.08f, 0x33000000)
        canvas.drawCircle(x, y, radius, paint)
        paint.clearShadowLayer()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = resources.displayMetrics.density
        paint.color = current.outline
        canvas.drawCircle(x, y, radius, paint)
    }

    private fun drawIcon(canvas: Canvas, icon: Drawable, x: Float, y: Float, size: Float, color: Int) {
        val half = size / 2f
        icon.setTint(color)
        icon.setBounds(
            (x - half).roundToInt(),
            (y - half).roundToInt(),
            (x + half).roundToInt(),
            (y + half).roundToInt(),
        )
        icon.draw(canvas)
    }
}
