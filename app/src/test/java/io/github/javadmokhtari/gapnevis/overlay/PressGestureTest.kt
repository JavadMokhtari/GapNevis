package io.github.javadmokhtari.gapnevis.overlay

import io.github.javadmokhtari.gapnevis.overlay.PressGesture.Result
import org.junit.Assert.assertEquals
import org.junit.Test

class PressGestureTest {
    private val gesture = PressGesture(slop = 10f)

    @Test
    fun smallJitterIsStillATap() {
        gesture.onDown(0f, 0f)
        assertEquals(Result.NONE, gesture.onMove(4f, 4f))
        assertEquals(Result.TAP, gesture.onUp())
    }

    @Test
    fun aLongPressNeverAlsoTaps() {
        gesture.onDown(0f, 0f)
        assertEquals(Result.LONG_PRESS, gesture.onLongPressTimeout())
        assertEquals(Result.NONE, gesture.onMove(50f, 0f))
        assertEquals(Result.NONE, gesture.onUp())
    }

    @Test
    fun aDragNeverTapsOrLongPresses() {
        gesture.onDown(0f, 0f)
        assertEquals(Result.DRAG_START, gesture.onMove(20f, 0f))
        assertEquals(Result.NONE, gesture.onLongPressTimeout())
        assertEquals(Result.DRAG, gesture.onMove(30f, 0f))
        assertEquals(Result.DRAG_END, gesture.onUp())
    }

    @Test
    fun aCancelledDragIsNotADrop() {
        gesture.onDown(0f, 0f)
        gesture.onMove(20f, 0f)
        assertEquals(Result.DRAG_CANCEL, gesture.onCancel())
    }
}
