// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationCatalogTest {
    @Test
    fun aPairNeedsOnlyItsOwnFiles() {
        val parts = TranslationCatalog.partsFor("fa", "en")
        assertEquals(listOf("core", "fa", "fa_in", "en", "en_out"), parts.map { it.id })
        assertTrue(parts.sumOf { it.bytes } in 46_000_000..48_000_000)
        assertEquals("fa_in.ttpack.gz", parts[2].fileName)
        val back = TranslationCatalog.partsFor("en", "fa")
        assertEquals(setOf("core", "fa", "en"), parts.map { it.id }.intersect(back.map { it.id }.toSet()))
    }

    @Test
    fun everyDictationLanguageHasATranslationCodeOrIsKnownNotTo() {
        val without = PackCatalog.packs.flatMap { it.languages }.distinct()
            .filter { TranslationLanguages.forSpeech(it) == null }
        assertEquals(listOf("ku-Kurmanji"), without)
    }

    @Test
    fun everyLanguageHasAllItsFiles() {
        val languages = TranslationCatalog.languages
        assertEquals(82, languages.size)
        for (code in languages) TranslationCatalog.partsFor(code, if (code == "en") "fa" else "en")
    }
}
