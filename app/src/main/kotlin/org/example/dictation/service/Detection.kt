// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

import android.text.InputType

/** A screen rectangle in pixels. */
data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top

    fun union(other: Bounds) = Bounds(
        minOf(left, other.left), minOf(top, other.top),
        maxOf(right, other.right), maxOf(bottom, other.bottom),
    )
}

enum class Field { NONE, TEXT, PASSWORD }

sealed interface KeyboardState {
    data object Hidden : KeyboardState

    /** Dictation is offered only when [field] is [Field.TEXT]. */
    data class Shown(val keyboard: Bounds?, val field: Field, val app: String?) : KeyboardState
}

object Detection {
    /** All input method windows that are large enough to be a keyboard, as one rectangle. */
    fun keyboard(imeWindows: List<Bounds>, minHeight: Int): Bounds? =
        imeWindows.filter { it.height >= minHeight && it.width > 0 }.reduceOrNull(Bounds::union)

    /** A keyboard reaching below the screen is still sliding in or out. */
    fun inTransit(keyboard: Bounds, screenBottom: Int, tolerance: Int) =
        keyboard.bottom > screenBottom + tolerance

    /**
     * The input type is checked as well as the node's flag, because the flag only says that
     * characters are masked: it turns false while "show password" is on.
     */
    fun isPassword(flagged: Boolean, inputType: Int): Boolean {
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return flagged || when (inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT ->
                variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    /**
     * The field as the keyboard's input connection describes it. This is known even while a
     * browser has not yet built the accessibility tree of its page.
     */
    fun editorField(inputType: Int): Field = when {
        inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_NULL -> Field.NONE
        isPassword(false, inputType) -> Field.PASSWORD
        else -> Field.TEXT
    }

    /** A password according to either source wins. Otherwise either source can vouch for text. */
    fun combine(node: Field, editor: Field): Field = when {
        node == Field.PASSWORD || editor == Field.PASSWORD -> Field.PASSWORD
        node == Field.TEXT || editor == Field.TEXT -> Field.TEXT
        else -> Field.NONE
    }

}

/** Trailing debounce that a steady stream of events cannot postpone for ever. */
class Debounce(private val quiet: Long = 100, private val maxWait: Long = 400) {
    private var since = -1L

    /** The delay with which to (re)schedule the action for an event arriving at [now]. */
    fun delayFrom(now: Long): Long {
        if (since < 0) since = now
        return minOf(quiet, since + maxWait - now).coerceAtLeast(0)
    }

    fun fired() {
        since = -1
    }
}

/** Password fields stay password fields, even after "show password" changes their input type. */
class PasswordMemory(private val limit: Int = 16) {
    private val seen = LinkedHashSet<Int>()

    fun isPassword(fieldId: Int, looksLikePassword: Boolean): Boolean {
        if (looksLikePassword) {
            seen.add(fieldId)
            if (seen.size > limit) seen.remove(seen.first())
        }
        return fieldId in seen
    }
}
