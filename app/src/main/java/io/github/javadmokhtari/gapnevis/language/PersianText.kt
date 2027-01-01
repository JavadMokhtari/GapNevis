package io.github.javadmokhtari.gapnevis.language

/** Clean-up for model output. Apply only when the text is known to be Persian. */
object PersianText {
    // Arabic yeh, alef maksura and kaf become their Persian forms.
    private val letters = mapOf('\u064A' to '\u06CC', '\u0649' to '\u06CC', '\u0643' to '\u06A9')

    // Latin comma, question mark and semicolon become Persian ones after a Persian word.
    private val punctuation = mapOf(',' to '\u060C', '?' to '\u061F', ';' to '\u061B')

    fun normalize(text: String): String {
        val out = StringBuilder(text.length)
        var previous = ' '
        for (original in text) {
            var c = letters[original] ?: original
            if (isLetter(previous)) c = punctuation[c] ?: c
            out.append(c)
            // Vowel marks and spaces do not change which word the punctuation follows.
            if (!c.isWhitespace() && c !in '\u064B'..'\u065F') previous = c
        }
        return out.toString()
    }

    private fun isLetter(c: Char) = c in '\u0621'..'\u064A' || c in '\u066E'..'\u06D3'
}
