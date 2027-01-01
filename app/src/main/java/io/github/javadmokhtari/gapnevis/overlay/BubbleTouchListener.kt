package io.github.javadmokhtari.gapnevis.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration

/** Tap, long press and drag for the main button. TalkBack gets the same tap and long press. */
class BubbleTouchListener(
    context: Context,
    private val onTap: () -> Unit,
    private val onLongPress: () -> Unit,
    private val onDragStart: () -> Unit,
    private val onDrag: (dx: Float, dy: Float) -> Unit,
    private val onDragEnd: (cancelled: Boolean) -> Unit,
) : View.OnTouchListener {
    private val gesture = PressGesture(ViewConfiguration.get(context).scaledTouchSlop.toFloat())
    private var downX = 0f
    private var downY = 0f
    private var longPress: Runnable? = null

    fun attach(view: View) {
        view.setOnClickListener { onTap() }
        view.setOnLongClickListener {
            onLongPress()
            true
        }
        view.setOnTouchListener(this)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouch(view: View, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                release(view)
                downX = event.rawX
                downY = event.rawY
                gesture.onDown(downX, downY)
                view.isPressed = true
                val task = Runnable {
                    if (gesture.onLongPressTimeout() == PressGesture.Result.LONG_PRESS) {
                        view.isPressed = false
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        onLongPress()
                    }
                }
                longPress = task
                view.postDelayed(task, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> {
                val result = gesture.onMove(event.rawX, event.rawY)
                if (result == PressGesture.Result.DRAG_START) {
                    release(view)
                    onDragStart()
                }
                if (result == PressGesture.Result.DRAG_START || result == PressGesture.Result.DRAG) {
                    onDrag(event.rawX - downX, event.rawY - downY)
                }
            }
            MotionEvent.ACTION_UP -> {
                release(view)
                when (gesture.onUp()) {
                    PressGesture.Result.TAP -> view.performClick()
                    PressGesture.Result.DRAG_END -> onDragEnd(false)
                    else -> Unit
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                release(view)
                if (gesture.onCancel() == PressGesture.Result.DRAG_CANCEL) onDragEnd(true)
            }
        }
        return true
    }

    private fun release(view: View) {
        longPress?.let { view.removeCallbacks(it) }
        longPress = null
        view.isPressed = false
    }
}
