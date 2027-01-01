package io.github.javadmokhtari.gapnevis.translation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TextPiecesTest {
    private fun translatable(input: String, max: Int) =
        TextPieces.split(input, max).filter { it.translate }.map { it.text }

    private fun joined(input: String, max: Int) =
        TextPieces.split(input, max).joinToString("") { it.text }

    @Test
    fun keepsLineBreaksAndSpacing() {
        val input = "Hi there.\n\n  Bye.  "
        assertEquals(input, joined(input, 200))
        assertEquals(listOf("Hi there.", "Bye."), translatable(input, 200))
    }

    @Test
    fun cutsLongLinesAtSentenceEnds() {
        val input = "One two. Three four. Five six."
        assertEquals(input, joined(input, 12))
        assertEquals(listOf("One two.", "Three four.", "Five six."), translatable(input, 12))
    }

    @Test
    fun leavesBareNumbersUntranslated() {
        assertEquals(emptyList<String>(), translatable("1,250\n---", 200))
    }

    @Test
    fun addsASpaceBetweenSentencesThatHadNone() {
        val pieces = TextPieces.split("你好。再见。", 3)
        val result = TextPieces.rebuild(pieces) { if (it == "你好。") "Hello." else "Bye." }
        assertEquals("Hello. Bye.", result)
    }

    @Test
    fun neverSplitsASurrogatePair() {
        val input = "ab\uD83D\uDE00cd"
        assertEquals(input, joined(input, 3))
        assertFalse(TextPieces.split(input, 3).any { it.text.first().isLowSurrogate() })
    }
}
