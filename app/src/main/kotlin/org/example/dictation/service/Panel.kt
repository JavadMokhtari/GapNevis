// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.example.dictation.R

private fun Context.dp(value: Int) = (value * resources.displayMetrics.density).toInt()

/** Colours and shapes shared by the panel and the result bar. */
private class Look(val context: Context) {
    private val night = isNight(context)
    val surface = if (night) 0xFF1E1E22.toInt() else 0xFFF6F6F9.toInt()
    val raised = if (night) 0xFF2C2C32.toInt() else 0xFFFFFFFF.toInt()
    val ink = if (night) 0xFFF2F2F5.toInt() else 0xFF1B1B1F.toInt()
    val faint = if (night) 0xFFA8A8B0.toInt() else 0xFF5F5F66.toInt()

    fun shape(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = context.dp(radius).toFloat()
    }

    fun touchable(color: Int, radius: Int) =
        RippleDrawable(ColorStateList.valueOf(Palette.alpha(ink, 0x30)), shape(color, radius), shape(-1, radius))

    fun text(size: Float, color: Int = ink) = TextView(context).apply {
        textSize = size
        setTextColor(color)
        typeface = resources.getFont(R.font.vazirmatn_regular) // Persian and Latin
    }

    /** A text button, never smaller than 48dp. */
    fun button(color: Int = raised, action: () -> Unit) = text(15f).apply {
        gravity = Gravity.CENTER
        minHeight = context.dp(48)
        minWidth = context.dp(48)
        setPadding(context.dp(14), context.dp(4), context.dp(14), context.dp(4))
        background = touchable(color, 24)
        isClickable = true
        isFocusable = true
        accessibilityDelegate = AsButton
        setOnClickListener { action() }
    }

    fun icon(icon: Int, name: String, action: () -> Unit) = ImageButton(context).apply {
        setImageResource(icon)
        imageTintList = ColorStateList.valueOf(ink)
        background = touchable(raised, 28)
        contentDescription = name
        setOnClickListener { action() }
    }

    private object AsButton : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.className = android.widget.Button::class.java.name
        }
    }
}

/**
 * The dictation panel, drawn over the keyboard: languages, live text, and the record button with
 * Cancel, Copy and Translate around it. [context] carries the app's interface language.
 */
class Panel(context: Context, private val label: (Int) -> String, color: Int, private val actions: Actions) {
    interface Actions {
        fun onRecord()
        fun onCancel()
        fun onCopy()
        fun onTranslate(on: Boolean)
        fun onSwap()
        fun onPickSource()
        fun onPickTarget()
        fun onTranslateField()
    }

    private val look = Look(context)
    private val rtl = context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
    private val source = look.button(action = actions::onPickSource)
    private val target = look.button(action = actions::onPickTarget)
    private val words = look.text(17f).apply { setPadding(context.dp(8), 0, context.dp(8), 0) }
    private val scroll = ScrollView(context)
    private val wave = WaveButton(context, label).apply {
        this.color = color
        setOnClickListener { actions.onRecord() }
    }
    private val copy = look.icon(R.drawable.ic_copy, label(R.string.bubble_copy), actions::onCopy)
    private val toggle = look.button { actions.onTranslate(!translate) }
    private val fieldButton = look.button(action = actions::onTranslateField).apply { text = label(R.string.panel_translate_field) }
    private val body = column(context)
    private val chooser = column(context).apply { visibility = View.GONE }
    private val accent = color

    val view: LinearLayout = column(context).apply {
        layoutDirection = context.resources.configuration.layoutDirection
        gravity = Gravity.CENTER
        setPadding(context.dp(12), context.dp(10), context.dp(12), context.dp(10))
        background = GradientDrawable().apply {
            setColor(look.surface)
            val r = context.dp(24).toFloat()
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        }
        // Touches between the controls must not reach the keys underneath.
        isClickable = true
    }

    var translate = false
        set(value) {
            field = value
            toggle.text = label(if (value) R.string.panel_translate_on else R.string.panel_translate_off)
            toggle.background = look.touchable(if (value) accent else look.raised, 24)
            toggle.setTextColor(if (value) Palette.onColor(accent) else look.ink)
            toggle.isSelected = value
            target.alpha = if (value) 1f else 0.55f
        }

    var phase = Phase.IDLE
        set(value) {
            field = value
            wave.phase = value
            copy.isEnabled = value == Phase.RECORDING
            copy.alpha = if (copy.isEnabled) 1f else 0.4f
            fieldButton.visibility = if (value == Phase.IDLE) View.VISIBLE else View.GONE
        }

    init {
        val arrow = look.text(18f, look.faint).apply {
            text = if (rtl) "←" else "→"
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val swap = look.icon(R.drawable.ic_swap, label(R.string.panel_swap), actions::onSwap)
        body.addView(row(context, source to null, arrow to null, target to null, swap to context.dp(48)))
        words.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_NONE
        scroll.addView(words)
        body.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, words.lineHeight * 3))
        val cancel = look.icon(R.drawable.ic_close, label(R.string.bubble_cancel), actions::onCancel)
        body.addView(row(context, cancel to context.dp(56), wave to context.dp(112), copy to context.dp(56), gap = 20))
        body.addView(row(context, toggle to null, fieldButton to null))
        view.addView(body)
        view.addView(chooser)
        phase = Phase.IDLE
        translate = false
        show(null)
    }

    private fun column(context: Context) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
    }

    /** Views side by side; a null size wraps the content. */
    private fun row(context: Context, vararg items: Pair<View, Int?>, gap: Int = 6) = LinearLayout(context).apply {
        gravity = Gravity.CENTER
        for ((child, size) in items) {
            addView(
                child,
                LinearLayout.LayoutParams(size ?: WRAP_CONTENT, size ?: WRAP_CONTENT).apply {
                    marginStart = context.dp(gap / 2)
                    marginEnd = context.dp(gap / 2)
                },
            )
        }
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(4) }
    }

    fun languages(from: String, to: String) {
        source.text = from
        target.text = to
        source.contentDescription = "${label(R.string.panel_from)} $from"
        target.contentDescription = "${label(R.string.panel_to)} $to"
    }

    /** The words heard or translated so far; null shows what to do next. */
    fun show(text: String?) {
        val hint = if (phase == Phase.RECORDING) R.string.panel_listening else R.string.panel_hint
        words.text = text ?: label(hint)
        words.setTextColor(if (text == null) look.faint else look.ink)
        words.gravity = if (text == null) Gravity.CENTER_HORIZONTAL else Gravity.START
        // Live words would make TalkBack talk over the person dictating.
        words.importantForAccessibility =
            if (phase == Phase.RECORDING) View.IMPORTANT_FOR_ACCESSIBILITY_NO else View.IMPORTANT_FOR_ACCESSIBILITY_YES
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    /** A short message that screen readers announce. */
    fun status(message: Int) {
        show(label(message))
        view.announceForAccessibility(label(message))
    }

    fun level(value: Float) = wave.level(value)

    /** Shows a list in place of the panel's controls until one item, or Back, is tapped. */
    fun choose(items: List<Pair<String, () -> Unit>>) {
        val context = view.context
        val list = column(context)
        fun entry(name: String, action: () -> Unit) {
            val button = look.button {
                chooser.visibility = View.GONE
                body.visibility = View.VISIBLE
                action()
            }
            button.text = name
            list.addView(button, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(4) })
        }
        entry(label(R.string.back)) {}
        items.forEach { (name, action) -> entry(name, action) }
        chooser.removeAllViews()
        chooser.addView(ScrollView(context).apply { addView(list) }, LinearLayout.LayoutParams(MATCH_PARENT, maxOf(body.height, context.dp(240))))
        body.visibility = View.GONE
        chooser.visibility = View.VISIBLE
    }
}

/** A small bar offering to take back what was just put into the field. */
class ResultBar(context: Context, label: (Int) -> String, undo: () -> Unit, original: (() -> Unit)?, close: () -> Unit) {
    private val look = Look(context)

    val view = LinearLayout(context).apply {
        layoutDirection = context.resources.configuration.layoutDirection
        gravity = Gravity.CENTER
        setPadding(context.dp(8), context.dp(4), context.dp(8), context.dp(4))
        background = look.shape(look.surface, 28)
        elevation = context.dp(6).toFloat()
        fun add(child: View, size: Int? = null) = addView(
            child,
            LinearLayout.LayoutParams(size ?: WRAP_CONTENT, size ?: WRAP_CONTENT).apply { marginStart = context.dp(8) },
        )
        add(look.button(action = undo).apply { text = label(R.string.result_undo) })
        if (original != null) add(look.button(action = original).apply { text = label(R.string.result_original) })
        add(look.icon(R.drawable.ic_close, label(R.string.result_close), close), context.dp(48))
    }
}
