// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

import android.accessibilityservice.AccessibilityService
import android.annotation.TargetApi
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.math.abs

/** In the order they are tried: typing at the cursor keeps formatting; replacing the text does not. */
enum class InsertMethod { INPUT_CONNECTION, SET_TEXT, PASTE }

/** What was just put into a field, for as long as the field still holds it. */
class Insertion(private val swap: (String?) -> Boolean) {
    /** Puts [text] where the insertion is, or with null restores what was there. False if the field changed. */
    fun replace(text: String?): Boolean = swap(text)
}

/** Puts a transcript at the cursor. Field contents are used here and nowhere else. */
class Inserter(private val service: AccessibilityService) {
    private val clipboard = service.getSystemService(ClipboardManager::class.java)

    /**
     * Tries each method in turn and returns the one that worked. Without a [field] node only the
     * input connection can be used.
     */
    fun insert(field: AccessibilityNodeInfo?, transcript: String, order: List<InsertMethod>): Insertion? {
        for (method in order) {
            val done = when (method) {
                InsertMethod.SET_TEXT -> field?.let { setText(it, transcript) }
                InsertMethod.INPUT_CONNECTION -> commit(transcript, field)
                InsertMethod.PASTE -> field?.let { paste(it, transcript) }
            }
            if (done != null) return done
        }
        return null
    }

    /** The selected text of [field], or all of it when nothing is selected. */
    fun read(field: AccessibilityNodeInfo): String {
        val all = content(field)
        val (start, end) = selection(field, all)
        return if (start < end) all.substring(start, end) else all
    }

    /**
     * Replaces what [read] returned with [text], unless the field has changed since [snapshot]
     * was taken with [whole].
     */
    fun replaceRead(field: AccessibilityNodeInfo, snapshot: String, text: String): Insertion? {
        if (!field.refresh() || content(field) != snapshot) return null
        val (start, end) = selection(field, snapshot)
        if (start < end) return insert(field, text, InsertMethod.entries)
        if (!write(field, text, text.length)) return null
        return restoring(field, text, snapshot, field.textSelectionStart, field.textSelectionEnd)
    }

    fun whole(field: AccessibilityNodeInfo): String = content(field)

    private fun selection(field: AccessibilityNodeInfo, text: String): Pair<Int, Int> {
        val a = field.textSelectionStart
        val b = field.textSelectionEnd
        if (a < 0 || b < 0) return 0 to 0
        return minOf(a, b, text.length) to minOf(maxOf(a, b), text.length)
    }

    /** Undoes by writing the field's earlier content back, while it still reads as [after]. */
    private fun restoring(field: AccessibilityNodeInfo, after: String, before: String, start: Int, end: Int) =
        Insertion { text ->
            if (!field.refresh() || content(field) != after) {
                false
            } else if (text == null) {
                write(field, before, if (start < 0) before.length else minOf(maxOf(start, end), before.length))
            } else {
                val splice = TextSplice.splice(before, start, end, text)
                write(field, splice.text, splice.cursor)
            }
        }

    /** Marked sensitive, so that Android 13+ does not preview the text. */
    fun copy(text: String) {
        val clip = ClipData.newPlainText("dictation", text)
        if (Build.VERSION.SDK_INT >= 33) {
            clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        }
        clipboard.setPrimaryClip(clip)
    }

    /** The real content: an empty field may report its hint as text. */
    private fun content(field: AccessibilityNodeInfo): String {
        val text = field.text?.toString().orEmpty()
        val isHint = field.isShowingHintText ||
            (field.textSelectionStart <= 0 && text == field.hintText?.toString())
        return if (isHint) "" else text
    }

    private fun supports(field: AccessibilityNodeInfo, action: Int) = field.actionList.any { it.id == action }

    private fun setText(field: AccessibilityNodeInfo, transcript: String): Insertion? {
        val before = content(field)
        val start = field.textSelectionStart
        val end = field.textSelectionEnd
        val splice = TextSplice.splice(before, start, end, transcript)
        if (!write(field, splice.text, splice.cursor)) return null
        return restoring(field, splice.text, before, start, end)
    }

    private fun write(field: AccessibilityNodeInfo, value: String, cursor: Int): Boolean {
        if (!supports(field, AccessibilityNodeInfo.ACTION_SET_TEXT)) return false
        // Node text is cut off at 100 000 characters; writing it back would delete the rest.
        if ((field.text?.length ?: 0) >= 99_000) return false
        val text = Bundle()
        text.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        if (!field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, text)) return false
        field.refresh()
        val position = Bundle()
        position.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, cursor)
        position.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, cursor)
        field.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, position)
        return true
    }

    /** Android 13+: commits through the field's input connection, as a keyboard does. */
    private fun commit(transcript: String, field: AccessibilityNodeInfo?): Insertion? {
        if (Build.VERSION.SDK_INT < 33) return null
        val input = service.inputMethod ?: return null
        if (!input.currentInputStarted) return null
        if (Detection.isPassword(false, input.currentInputEditorInfo?.inputType ?: 0)) return null
        val connection = input.currentInputConnection ?: return null
        val around = connection.getSurroundingText(2, 2, 0)
        // No answer can mean a dead connection, and a commit would be lost without a trace.
        if (around == null && field != null && supports(field, AccessibilityNodeInfo.ACTION_SET_TEXT)) return null
        var before: Int? = null
        var after: Int? = null
        if (around != null) {
            val text = around.text
            val start = minOf(around.selectionStart, around.selectionEnd)
            val end = maxOf(around.selectionStart, around.selectionEnd)
            if (start > 0) before = Character.codePointBefore(text, start)
            if (end in 0 until text.length) after = Character.codePointAt(text, end)
        }
        val padded = TextSplice.pad(transcript, before, after)
        val replaced = around?.let {
            it.text.substring(minOf(it.selectionStart, it.selectionEnd), maxOf(it.selectionStart, it.selectionEnd))
        }.orEmpty()
        connection.commitText(padded, 1, null)
        val editor = input.currentInputEditorInfo
        val owner = editor?.packageName to editor?.fieldId
        return Insertion { text -> takeBack(owner, padded, text?.let { TextSplice.pad(it, before, after) } ?: replaced) }
    }

    /** Swaps [inserted], if it is still right before the cursor of the same field, for [text]. */
    @TargetApi(33)
    private fun takeBack(owner: Pair<String?, Int?>, inserted: String, text: String): Boolean {
        val input = service.inputMethod ?: return false
        val editor = input.currentInputEditorInfo
        if (!input.currentInputStarted || (editor?.packageName to editor?.fieldId) != owner) return false
        val connection = input.currentInputConnection ?: return false
        val now = connection.getSurroundingText(inserted.length, 0, 0) ?: return false
        if (now.selectionStart != now.selectionEnd || !now.text.substring(0, now.selectionStart).endsWith(inserted)) return false
        connection.deleteSurroundingText(inserted.length, 0)
        connection.commitText(text, 1, null)
        return true
    }

    private fun paste(field: AccessibilityNodeInfo, transcript: String): Insertion? {
        if (!supports(field, AccessibilityNodeInfo.ACTION_PASTE)) return null
        // A background app can read the clipboard only up to Android 9, so only there can it be restored.
        val previous = if (Build.VERSION.SDK_INT < 29) clipboard.primaryClip else null
        val current = content(field)
        val splice = TextSplice.splice(current, field.textSelectionStart, field.textSelectionEnd, transcript)
        val start = field.textSelectionStart
        val end = field.textSelectionEnd
        val replaced = if (start >= 0 && end >= 0) abs(end - start) else 0
        val added = splice.text.length - current.length + replaced
        copy(splice.text.substring(maxOf(0, splice.cursor - added), splice.cursor))
        if (!field.performAction(AccessibilityNodeInfo.ACTION_PASTE)) return null
        main.removeCallbacksAndMessages(null)
        main.postDelayed({
            if (previous != null) {
                clipboard.setPrimaryClip(previous)
            } else {
                clipboard.clearPrimaryClip() // do not leave dictated text behind
            }
        }, 1000)
        return restoring(field, splice.text, current, start, end)
    }

    private companion object {
        /** Shared, so that a later paste cancels an earlier one's pending clipboard clean-up. */
        val main = Handler(Looper.getMainLooper())
    }
}
