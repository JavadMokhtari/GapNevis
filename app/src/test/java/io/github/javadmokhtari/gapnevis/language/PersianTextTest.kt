package io.github.javadmokhtari.gapnevis.language

import org.junit.Assert.assertEquals
import org.junit.Test

class PersianTextTest {
    @Test
    fun usesPersianLetters() {
        assertEquals(
            "\u0639\u0644\u06CC \u06A9\u062A\u0627\u0628",
            PersianText.normalize("\u0639\u0644\u064A \u0643\u062A\u0627\u0628"),
        )
    }

    @Test
    fun usesPersianPunctuationAfterPersianWords() {
        assertEquals("\u062E\u0648\u0628\u06CC\u061F", PersianText.normalize("\u062E\u0648\u0628\u06CC?"))
        assertEquals("\u06CC\u06A9\u060C \u062F\u0648", PersianText.normalize("\u06CC\u06A9, \u062F\u0648"))
    }

    @Test
    fun leavesLatinTextAndNumbersAlone() {
        assertEquals("Wi-Fi, ok?", PersianText.normalize("Wi-Fi, ok?"))
        assertEquals("\u0642\u06CC\u0645\u062A 1,250", PersianText.normalize("\u0642\u06CC\u0645\u062A 1,250"))
    }
}
