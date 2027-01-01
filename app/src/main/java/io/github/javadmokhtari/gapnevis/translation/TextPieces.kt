package io.github.javadmokhtari.gapnevis.translation

/** A slice of the input. Joining every [text] in order gives the input back exactly. */
data class Piece(val text: String, val translate: Boolean)

/** Splits text for translation without losing line breaks, spacing or lines of bare numbers. */
object TextPieces {
    private const val SPACELESS_STOPS = "。！？"
    private const val SPACED_STOPS = ".!?…؟۔।"
    private val lineBreak = Regex("\r?\n")

    fun split(input: String, maxChars: Int): List<Piece> {
        require(maxChars >= 2)
        val pieces = mutableListOf<Piece>()
        var start = 0
        for (match in lineBreak.findAll(input)) {
            addLine(input.substring(start, match.range.first), maxChars, pieces)
            pieces.add(Piece(match.value, false))
            start = match.range.last + 1
        }
        addLine(input.substring(start), maxChars, pieces)
        return pieces
    }

    fun rebuild(pieces: List<Piece>, translate: (String) -> String): String {
        val out = StringBuilder()
        var afterTranslated = false
        for (piece in pieces) {
            val text = if (piece.translate) translate(piece.text) else piece.text
            // Sentences cut from text without spaces need one in the translation.
            if (piece.translate && afterTranslated && out.isNotEmpty() && out.last() !in SPACELESS_STOPS) {
                out.append(' ')
            }
            out.append(text)
            afterTranslated = piece.translate
        }
        return out.toString()
    }

    private fun addLine(line: String, maxChars: Int, pieces: MutableList<Piece>) {
        fun add(text: String) {
            if (text.isNotEmpty()) pieces.add(Piece(text, text.any { it.isLetter() }))
        }
        val lead = line.takeWhile { it.isWhitespace() }
        add(lead)
        var rest = line.substring(lead.length).trimEnd()
        val trail = line.substring(lead.length + rest.length)
        while (rest.length > maxChars) {
            val head = rest.substring(0, cutPoint(rest, maxChars)).trimEnd()
            val tail = rest.substring(head.length)
            val gap = tail.takeWhile { it.isWhitespace() }
            add(head)
            add(gap)
            rest = tail.substring(gap.length)
        }
        add(rest)
        add(trail)
    }

    /** The last sentence end within [max], else the last space, else [max] itself. */
    private fun cutPoint(text: String, max: Int): Int {
        var sentence = 0
        var space = 0
        for (i in 0 until max) {
            val c = text[i]
            if (c in SPACELESS_STOPS || (c in SPACED_STOPS && text[i + 1].isWhitespace())) {
                sentence = i + 1
            } else if (c.isWhitespace()) {
                space = i
            }
        }
        return when {
            sentence > 0 -> sentence
            space > 0 -> space
            text[max - 1].isHighSurrogate() -> max - 1
            else -> max
        }
    }
}
