// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

import org.example.dictation.models.TranslationLanguages

/** One stretch of speech, in the dictation language it was spoken in. */
data class Spoken(val language: String, val text: String)

object TranslationPlan {
    /** A piece of text to translate from [source], or to keep as it is when [source] is null. */
    data class Step(val source: String?, val text: String)

    /** [steps], and whether any language among them cannot be translated at all. */
    data class Plan(val steps: List<Step>, val unsupported: Boolean) {
        val sources get() = steps.mapNotNull { it.source }.distinct()
    }

    fun of(parts: List<Spoken>, target: String): Plan {
        var unsupported = false
        val steps = mutableListOf<Step>()
        for (part in parts.filter { it.text.isNotBlank() }) {
            val code = TranslationLanguages.forSpeech(part.language)
            if (code == null) unsupported = true
            val source = code?.takeIf { it != target }
            val last = steps.lastOrNull()
            // Neighbours in one language are translated together, so sentences keep their context.
            if (last != null && last.source == source) {
                steps[steps.lastIndex] = Step(source, TextSplice.join(last.text, part.text))
            } else {
                steps += Step(source, part.text)
            }
        }
        return Plan(steps, unsupported)
    }

    private val ARABIC_SCRIPT = setOf("ar", "fa", "ku", "ps", "ur")

    fun usesArabicScript(language: String) = language in ARABIC_SCRIPT

    /**
     * Which way to translate text already in a field: the chosen pair, turned round when the
     * text's script shows that it is in the target language.
     */
    fun direction(text: String, source: String, target: String): Pair<String, String> {
        val letters = text.filter(Char::isLetter)
        if (letters.isEmpty()) return source to target
        val arabic = letters.count { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.ARABIC }
        val isArabic = arabic * 2 > letters.length
        val wrong = isArabic != usesArabicScript(source) && isArabic == usesArabicScript(target)
        return if (wrong) target to source else source to target
    }
}
