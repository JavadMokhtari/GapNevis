package io.github.javadmokhtari.gapnevis.language

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguagePairTest {
    // "ku" has a speech pack but no translation; "de" the reverse.
    private val rules = LanguagePairRules(
        voice = listOf("fa", "en", "ku"),
        translatable = listOf("en", "fa", "de"),
    )

    @Test
    fun pickingTheTargetAsVoiceLanguageSwaps() {
        assertEquals(LanguagePair("en", "fa"), rules.pickSource(LanguagePair("fa", "en"), "en"))
    }

    @Test
    fun pickingTheVoiceLanguageAsTargetSwaps() {
        assertEquals(LanguagePair("en", "fa"), rules.pickTarget(LanguagePair("fa", "en"), "fa"))
    }

    @Test
    fun aTargetWithoutASpeechPackDoesNotBecomeTheVoiceLanguage() {
        assertEquals(LanguagePair("en", "fa"), rules.pickTarget(LanguagePair("fa", "de"), "fa"))
    }

    @Test
    fun theOnlyVoiceLanguageCannotBeTheTarget() {
        val one = LanguagePairRules(listOf("fa"), listOf("en", "fa"))
        val pair = LanguagePair("fa", "en")
        assertEquals(pair, one.pickTarget(pair, "fa"))
        assertFalse(one.canPickTarget(pair, "fa"))
    }

    @Test
    fun repairsAStoredPair() {
        assertEquals(LanguagePair("fa", "en"), rules.repair("fa", "fa"))
        assertEquals(LanguagePair("fa", "en"), rules.repair("xx", null))
        assertNull(LanguagePairRules(emptyList(), listOf("en")).repair("fa", "en"))
    }

    @Test
    fun scriptVariantsAreOneLanguage() {
        assertTrue(sameLanguage("zh-Hans", "zh-Hant"))
    }

    @Test
    fun anUntranslatableVoiceLanguage() {
        val pair = LanguagePair("ku", "en")
        assertFalse(rules.canTranslate(pair))
        assertNull(rules.swap(pair))
    }
}
