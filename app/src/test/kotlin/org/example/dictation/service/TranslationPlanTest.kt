// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

import org.example.dictation.service.TranslationPlan.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationPlanTest {
    @Test
    fun eachStretchIsTranslatedFromItsOwnLanguage() {
        val plan = TranslationPlan.of(
            listOf(Spoken("fa", "سلام"), Spoken("en", "see you"), Spoken("de", "bis bald")),
            target = "en",
        )
        assertEquals(listOf(Step("fa", "سلام"), Step(null, "see you"), Step("de", "bis bald")), plan.steps)
        assertEquals(listOf("fa", "de"), plan.sources)
        assertFalse(plan.unsupported)
    }

    @Test
    fun variantsMapAndNeighboursMerge() {
        val plan = TranslationPlan.of(listOf(Spoken("zh-Hans", "你好"), Spoken("zh-Hant", "再見")), "en")
        assertEquals(listOf(Step("zh", "你好再見")), plan.steps)
    }

    @Test
    fun whatCannotBeTranslatedIsKept() {
        val plan = TranslationPlan.of(listOf(Spoken("ku-Kurmanji", "silav"), Spoken("fa", " ")), "en")
        assertEquals(listOf(Step(null, "silav")), plan.steps)
        assertTrue(plan.unsupported)
    }

    @Test
    fun fieldTextInTheTargetScriptIsTranslatedBack() {
        assertEquals("fa" to "en", TranslationPlan.direction("سلام دنیا", "fa", "en"))
        assertEquals("fa" to "en", TranslationPlan.direction("سلام دنیا", "en", "fa"))
        assertEquals("en" to "fa", TranslationPlan.direction("Hello there", "fa", "en"))
        // The script cannot tell these apart, so the choice stands.
        assertEquals("en" to "de", TranslationPlan.direction("Guten Tag", "en", "de"))
        assertEquals("fa" to "ar", TranslationPlan.direction("سلام", "fa", "ar"))
        assertEquals("fa" to "en", TranslationPlan.direction("1234", "fa", "en"))
    }
}
