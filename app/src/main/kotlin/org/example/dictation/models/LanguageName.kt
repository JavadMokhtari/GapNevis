// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.models

import java.util.Locale

/** Readable names for tinyasr's language codes, some of which are not standard tags. */
object LanguageName {
    private val variants = mapOf(
        "latn" to "Latin", "Latn" to "Latin", "Cyrl" to "Cyrillic", "Deva" to "Devanagari",
        "Hans" to "Simplified", "Hant" to "Traditional", "Hira" to "Hiragana",
        "Kana" to "Katakana", "Latin-Russian" to "Mixed",
    )

    private val persianVariants = mapOf(
        "latn" to "لاتین", "Latn" to "لاتین", "Cyrl" to "سیریلیک", "Deva" to "دیواناگری",
        "Hans" to "ساده", "Hant" to "سنتی", "Hira" to "هیراگانا", "Kana" to "کاتاکانا",
        "Latin-Russian" to "ترکیبی", "Levantine" to "شامی", "Gulf" to "خلیجی",
        "Kurmanji" to "کرمانجی", "Sorani" to "سورانی", "Bokmål" to "بوکمل", "Nynorsk" to "نی‌نُشک",
    )

    fun base(code: String, locale: Locale = Locale.getDefault()): String {
        val language = code.takeWhile { it != '-' && it != '_' }
        return Locale.forLanguageTag(language).getDisplayLanguage(locale)
            .replaceFirstChar { it.titlecase(locale) }
    }

    fun full(code: String, locale: Locale = Locale.getDefault()): String {
        val variant = code.dropWhile { it != '-' && it != '_' }.drop(1)
        if (variant.isEmpty()) return base(code, locale)
        val named = if (locale.language == "fa") persianVariants[variant] else variants[variant]
        val label = named ?: if (variant.length == 2) {
            Locale.Builder().setRegion(variant).build().getDisplayCountry(locale)
        } else {
            variant
        }
        return "${base(code, locale)} ($label)"
    }

    fun title(pack: Pack, locale: Locale = Locale.getDefault()): String =
        pack.languages.map { base(it, locale) }.distinct().joinToString(", ")
}
