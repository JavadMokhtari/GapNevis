package io.github.javadmokhtari.gapnevis.language

/** Voice (source) and translation (target) language. The two are never the same language. */
data class LanguagePair(val source: String, val target: String) {
    init {
        require(!sameLanguage(source, target)) { "source and target are the same language: $source, $target" }
    }
}

/** Script variants such as "zh-Hans" and "zh-Hant" count as one language. */
fun sameLanguage(a: String, b: String): Boolean = baseOf(a).equals(baseOf(b), ignoreCase = true)

private fun baseOf(code: String) = code.substringBefore('-').substringBefore('_')

/**
 * @param voice languages with an installed speech pack, preferred first
 * @param translatable languages the translator handles, preferred first
 */
class LanguagePairRules(
    private val voice: List<String>,
    private val translatable: List<String>,
) {
    /** Repairs a stored pair, e.g. after a pack was deleted. Null if no valid pair exists. */
    fun repair(source: String?, target: String?): LanguagePair? {
        val sources = (listOfNotNull(source?.takeIf { it in voice }) + voice).distinct()
        for (candidate in sources) {
            val other = target?.takeIf { it in translatable && !sameLanguage(it, candidate) }
                ?: translatable.firstOrNull { !sameLanguage(it, candidate) }
            if (other != null) return LanguagePair(candidate, other)
        }
        return null
    }

    /** Picking the target as the voice language moves the old voice language to the target. */
    fun pickSource(current: LanguagePair, code: String): LanguagePair {
        if (code !in voice) return current
        if (!sameLanguage(code, current.target)) return LanguagePair(code, current.target)
        val target = current.source.takeIf { it in translatable && !sameLanguage(it, code) }
            ?: translatable.firstOrNull { !sameLanguage(it, code) }
            ?: return current
        return LanguagePair(code, target)
    }

    /**
     * Picking the voice language as the target makes the old target the voice language,
     * or another installed one if the old target has no speech pack.
     */
    fun pickTarget(current: LanguagePair, code: String): LanguagePair {
        if (code !in translatable) return current
        if (!sameLanguage(code, current.source)) return LanguagePair(current.source, code)
        val source = current.target.takeIf { it in voice && !sameLanguage(it, code) }
            ?: voice.firstOrNull { !sameLanguage(it, code) }
            ?: return current
        return LanguagePair(source, code)
    }

    /** False when [code] is the only voice language, so the picker should disable it. */
    fun canPickTarget(current: LanguagePair, code: String): Boolean =
        pickTarget(current, code).target == code

    /** The pair exchanged, or null if either side cannot take the other role. */
    fun swap(current: LanguagePair): LanguagePair? =
        if (current.target in voice && current.source in translatable) {
            LanguagePair(current.target, current.source)
        } else {
            null
        }

    /** False for voice languages the translator lacks. */
    fun canTranslate(current: LanguagePair): Boolean = current.source in translatable
}
