// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

import android.accessibilityservice.AccessibilityService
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

/** Puts a transcript at the cursor. Field contents are used here and nowhere else. */
class Inserter(private val service: AccessibilityService) {
    private val clipboard = service.getSystemService(ClipboardManager::class.java)

    /**
     * Tries each method in turn and returns the one that worked. Without a [field] node only the
     * input connection can be used.
     */
    fun insert(field: AccessibilityNodeInfo?, transcript: String, order: List<InsertMethod>): InsertMethod? {
        for (method in order) {
            val done = when (method) {
                InsertMethod.SET_TEXT -> field != null && setText(field, transcript)
                InsertMethod.INPUT_CONNECTION -> commit(transcript, field)
                InsertMethod.PASTE -> field != null && paste(field, transcript)
            }
            if (done) return method
        }
        return null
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

    private fun setText(field: AccessibilityNodeInfo, transcript: String): Boolean {
        if (!supports(field, AccessibilityNodeInfo.ACTION_SET_TEXT)) return false
        // Node text is cut off at 100 000 characters; writing it back would delete the rest.
        if ((field.text?.length ?: 0) >= 99_000) return false
        val splice = TextSplice.splice(content(field), field.textSelectionStart, field.textSelectionEnd, transcript)
        val text = Bundle()
        text.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, splice.text)
        if (!field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, text)) return false
        field.refresh()
        val cursor = Bundle()
        cursor.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, splice.cursor)
        cursor.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, splice.cursor)
        field.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, cursor)
        return true
    }

    /** Android 13+: commits through the field's input connection, as a keyboard does. */
    private fun commit(transcript: String, field: AccessibilityNodeInfo?): Boolean {
        if (Build.VERSION.SDK_INT < 33) return false
        val input = service.inputMethod ?: return false
        if (!input.currentInputStarted) return false
        if (Detection.isPassword(false, input.currentInputEditorInfo?.inputType ?: 0)) return false
        val connection = input.currentInputConnection ?: return false
        val around = connection.getSurroundingText(2, 2, 0)
        // No answer can mean a dead connection, and a commit would be lost without a trace.
        if (around == null && field != null && supports(field, AccessibilityNodeInfo.ACTION_SET_TEXT)) return false
        var before: Int? = null
        var after: Int? = null
        if (around != null) {
            val text = around.text
            val start = minOf(around.selectionStart, around.selectionEnd)
            val end = maxOf(around.selectionStart, around.selectionEnd)
            if (start > 0) before = Character.codePointBefore(text, start)
            if (end in 0 until text.length) after = Character.codePointAt(text, end)
        }
        connection.commitText(TextSplice.pad(transcript, before, after), 1, null)
        return true
    }

    private fun paste(field: AccessibilityNodeInfo, transcript: String): Boolean {
        if (!supports(field, AccessibilityNodeInfo.ACTION_PASTE)) return false
        // A background app can read the clipboard only up to Android 9, so only there can it be restored.
        val previous = if (Build.VERSION.SDK_INT < 29) clipboard.primaryClip else null
        val current = content(field)
        val splice = TextSplice.splice(current, field.textSelectionStart, field.textSelectionEnd, transcript)
        val start = field.textSelectionStart
        val end = field.textSelectionEnd
        val replaced = if (start >= 0 && end >= 0) abs(end - start) else 0
        val added = splice.text.length - current.length + replaced
        copy(splice.text.substring(maxOf(0, splice.cursor - added), splice.cursor))
        if (!field.performAction(AccessibilityNodeInfo.ACTION_PASTE)) return false
        main.removeCallbacksAndMessages(null)
        main.postDelayed({
            if (previous != null) {
                clipboard.setPrimaryClip(previous)
            } else {
                clipboard.clearPrimaryClip() // do not leave dictated text behind
            }
        }, 1000)
        return true
    }

    private companion object {
        /** Shared, so that a later paste cancels an earlier one's pending clipboard clean-up. */
        val main = Handler(Looper.getMainLooper())
    }
}
