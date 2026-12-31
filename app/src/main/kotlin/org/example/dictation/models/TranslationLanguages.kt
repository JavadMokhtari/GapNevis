// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.models

object TranslationLanguages {
    /** The translation code for a dictation code, or null if that language cannot be translated. */
    fun forSpeech(code: String): String? {
        // The translator's Kurdish is Sorani, written in the Arabic script.
        if (code == "ku-Kurmanji") return null
        return code.substringBefore('-').substringBefore('_').takeIf { it in TranslationCatalog.languages }
    }
}
