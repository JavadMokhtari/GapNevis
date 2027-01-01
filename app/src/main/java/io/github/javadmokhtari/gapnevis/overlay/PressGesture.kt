package io.github.javadmokhtari.gapnevis.overlay

import kotlin.math.hypot

/**
 * Turns one touch into exactly one of tap, long press or drag. No Android code.
 * The caller starts a long-press timer on [onDown] and reports it with [onLongPressTimeout].
 */
class PressGesture(private val slop: Float) {
    enum class Result { NONE, TAP, LONG_PRESS, DRAG_START, DRAG, DRAG_END, DRAG_CANCEL }

    private enum class State { IDLE, PRESSED, DRAGGING, DONE }

    private var state = State.IDLE
    private var startX = 0f
    private var startY = 0f

    fun onDown(x: Float, y: Float) {
        state = State.PRESSED
        startX = x
        startY = y
    }

    fun onMove(x: Float, y: Float): Result = when (state) {
        State.PRESSED ->
            if (hypot(x - startX, y - startY) > slop) {
                state = State.DRAGGING
                Result.DRAG_START
            } else {
                Result.NONE
            }
        State.DRAGGING -> Result.DRAG
        else -> Result.NONE
    }

    fun onLongPressTimeout(): Result {
        if (state != State.PRESSED) return Result.NONE
        state = State.DONE
        return Result.LONG_PRESS
    }

    fun onUp(): Result {
        val result = when (state) {
            State.PRESSED -> Result.TAP
            State.DRAGGING -> Result.DRAG_END
            else -> Result.NONE
        }
        state = State.IDLE
        return result
    }

    fun onCancel(): Result {
        val result = if (state == State.DRAGGING) Result.DRAG_CANCEL else Result.NONE
        state = State.IDLE
        return result
    }
}
