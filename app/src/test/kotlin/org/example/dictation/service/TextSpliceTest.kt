// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextSpliceTest {
    @Test
    fun fillsAnEmptyFieldAndAppendsWhenTheSelectionIsUnknown() {
        assertEquals(Splice("Hello", 5), TextSplice.splice("", -1, -1, "Hello"))
        assertEquals(Splice("Hi. There", 9), TextSplice.splice("Hi.", -1, -1, "There"))
    }

    @Test
    fun replacesTheSelectionAndSpacesBothSides() {
        assertEquals(Splice("one two three", 7), TextSplice.splice("one XX three", 4, 6, "two"))
        assertEquals(Splice("one two three", 7), TextSplice.splice("one XX three", 6, 4, "two"))
        assertEquals(Splice("one two three", 7), TextSplice.splice("one three", 3, 3, "two"))
        assertEquals(Splice("a big dog", 6), TextSplice.splice("a dog", 2, 2, "big"))
    }

    @Test
    fun addsNoSpaceAfterABracketOrBeforePunctuation() {
        assertEquals("(yes", TextSplice.splice("(", 1, 1, "yes").text)
        assertEquals("yes, sure", TextSplice.splice("yes", 3, 3, ", sure").text)
        assertEquals("line\nnext", TextSplice.splice("line\n", 5, 5, "next").text)
    }

    @Test
    fun writesChineseAndJapaneseWithoutSpaces() {
        assertEquals("你好世界", TextSplice.splice("你好", 2, 2, "世界").text)
        assertEquals("好。です", TextSplice.splice("好。", 2, 2, "です").text)
    }

    @Test
    fun knowsPersianPunctuationAndTheZeroWidthNonJoiner() {
        assertEquals("سلام، خوبی", TextSplice.splice("سلام", 4, 4, "، خوبی").text)
        assertEquals("می\u200Cشود", TextSplice.splice("می\u200C", 3, 3, "شود").text)
    }

    @Test
    fun loudnessRunsFromSilenceToFull() {
        assertEquals(0f, Level.of(ByteArray(320), 320))
        val loud = ByteArray(320) { if (it % 2 == 1) 0x40 else 0 }
        assertEquals(1f, Level.of(loud, 320))
        val soft = ByteArray(320) { if (it % 2 == 0) 100 else 0 }
        assertTrue(Level.of(soft, 320) in 0.05f..0.5f)
    }
}
