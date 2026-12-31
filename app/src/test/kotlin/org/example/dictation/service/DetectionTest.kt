// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

import android.text.InputType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetectionTest {
    @Test
    fun joinsKeyboardWindowsAndIgnoresSlivers() {
        val strip = Bounds(0, 1400, 1080, 1600)
        val keys = Bounds(0, 1600, 1080, 2340)
        val sliver = Bounds(0, 2300, 1080, 2340)
        assertEquals(Bounds(0, 1400, 1080, 2340), Detection.keyboard(listOf(keys, strip, sliver), 192))
        assertNull(Detection.keyboard(listOf(sliver), 192))
        assertNull(Detection.keyboard(emptyList(), 192))
    }

    @Test
    fun recognisesEveryKindOfPasswordField() {
        val text = InputType.TYPE_CLASS_TEXT
        listOf(
            text or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            text or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            text or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
        ).forEach { assertTrue("type $it", Detection.isPassword(false, it)) }
        assertTrue(Detection.isPassword(true, 0))
        assertFalse(Detection.isPassword(false, text))
        assertFalse(Detection.isPassword(false, text or InputType.TYPE_TEXT_VARIATION_URI))
        assertFalse(Detection.isPassword(false, InputType.TYPE_CLASS_NUMBER))
    }

    @Test
    fun seesThroughAKeyboardThatIsStillSliding() {
        // Positions reported by a real phone with a 2340 px screen.
        fun moving(top: Int, bottom: Int) = Detection.inTransit(Bounds(0, top, 1080, bottom), 2340, 12)
        assertFalse(moving(1349, 2340))
        assertFalse(moving(1352, 2343))
        assertTrue(moving(1363, 2354))
        assertTrue(moving(1818, 2809))
    }

    @Test
    fun recognisesAWebFieldFromItsInputConnection() {
        // What Chrome reports for a contenteditable element, such as a chat prompt.
        val editable = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT or
            InputType.TYPE_TEXT_FLAG_MULTI_LINE
        val password = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
        assertEquals(Field.TEXT, Detection.editorField(editable))
        assertEquals(Field.PASSWORD, Detection.editorField(password))
        assertEquals(Field.NONE, Detection.editorField(InputType.TYPE_NULL))
    }

    @Test
    fun passwordWinsAndEitherSourceCanVouchForText() {
        assertEquals(Field.TEXT, Detection.combine(Field.NONE, Field.TEXT))
        assertEquals(Field.TEXT, Detection.combine(Field.TEXT, Field.NONE))
        assertEquals(Field.PASSWORD, Detection.combine(Field.TEXT, Field.PASSWORD))
        assertEquals(Field.PASSWORD, Detection.combine(Field.PASSWORD, Field.TEXT))
        assertEquals(Field.NONE, Detection.combine(Field.NONE, Field.NONE))
    }

    @Test
    fun remembersAPasswordFieldAfterItIsRevealed() {
        val memory = PasswordMemory(limit = 2)
        assertTrue(memory.isPassword(7, true))
        assertTrue(memory.isPassword(7, false))
        assertFalse(memory.isPassword(8, false))
        memory.isPassword(9, true)
        memory.isPassword(10, true)
        assertFalse(memory.isPassword(7, false))
    }

    @Test
    fun debounceWaitsForQuietButNotForEver() {
        val debounce = Debounce(quiet = 100, maxWait = 400)
        assertEquals(100, debounce.delayFrom(1000))
        assertEquals(100, debounce.delayFrom(1250))
        assertEquals(50, debounce.delayFrom(1350))
        assertEquals(0, debounce.delayFrom(1500))
        debounce.fired()
        assertEquals(100, debounce.delayFrom(1500))
    }
}
