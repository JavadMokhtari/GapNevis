// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

/** A field's new content and where the cursor goes. */
data class Splice(val text: String, val cursor: Int)

object TextSplice {
    private const val OPENING = "([{“‘«„/@#\u200C"
    private const val CLOSING = ".,;:!?)]}%…،؛؟»"

    /** [insert] with the spaces it needs between the code points around the cursor. */
    fun pad(insert: String, before: Int?, after: Int?): String {
        if (insert.isEmpty()) return insert
        val first = insert.codePointAt(0)
        val last = insert.codePointBefore(insert.length)
        val lead = before != null && !Character.isWhitespace(before) && OPENING.none { it.code == before } &&
            CLOSING.none { it.code == first } && !unspaced(before) && !unspaced(first)
        val trail = after != null && Character.isLetterOrDigit(after) && !unspaced(after) && !unspaced(last)
        return (if (lead) " " else "") + insert + (if (trail) " " else "")
    }

    /** [next] after [text], spaced as it would be in a field. */
    fun join(text: String, next: String): String =
        text + pad(next, if (text.isEmpty()) null else text.codePointBefore(text.length), null)

    /** Replaces the selection with [insert]. An unknown selection (-1) means the end. */
    fun splice(current: String, selectionStart: Int, selectionEnd: Int, insert: String): Splice {
        val known = selectionStart >= 0 && selectionEnd >= 0
        val start = if (known) minOf(selectionStart, selectionEnd, current.length) else current.length
        val end = if (known) minOf(maxOf(selectionStart, selectionEnd), current.length) else current.length
        val padded = pad(
            insert,
            if (start > 0) current.codePointBefore(start) else null,
            if (end < current.length) current.codePointAt(end) else null,
        )
        return Splice(current.substring(0, start) + padded + current.substring(end), start + padded.length)
    }

    /** Scripts and punctuation that are written without spaces between words. */
    private fun unspaced(codePoint: Int): Boolean {
        if (codePoint in 0x3000..0x303F || codePoint in 0xFF00..0xFF60) return true
        return when (Character.UnicodeScript.of(codePoint)) {
            Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA,
            Character.UnicodeScript.THAI, Character.UnicodeScript.LAO, Character.UnicodeScript.KHMER,
            Character.UnicodeScript.MYANMAR,
            -> true
            else -> false
        }
    }
}
