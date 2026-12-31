// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.TextView
import org.example.dictation.R
import org.example.dictation.Settings
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Owns the overlay windows: the main button, the small buttons around it, the text preview and
 * the bin. Each is its own window, so nothing transparent ever blocks the app underneath.
 */
class BubbleController(
    private val service: AccessibilityService,
    private val label: (Int) -> String,
    private val listener: Listener,
) {
    interface Listener {
        fun onTap(view: View)
        fun onCancel()
        fun onCopy()
        fun onLanguage()
        fun onDismiss()
    }

    private val windows = service.getSystemService(WindowManager::class.java)
    private val prefs = service.getSharedPreferences("bubble", Context.MODE_PRIVATE)
    private val settings = Settings(service)
    private var view: BubbleView? = null

    /** The keyboard, or null when a field has focus without one. */
    private var keyboard: Bounds? = null
    private var dragging = false
    private var pill: TextView? = null
    private var bin: ChipView? = null
    private val chips = mutableListOf<ChipView>()
    private val params = window(0, 0)
    private val pillParams = window(0, 0).apply { flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE }

    var phase = Phase.IDLE
        set(value) {
            field = value
            view?.phase = value
            if (value == Phase.IDLE) preview(null)
            layoutChips()
        }

    /** Two letters for the language button; empty hides it. */
    var language = ""
        set(value) {
            if (field == value) return
            field = value
            layoutChips()
        }

    private fun window(width: Int, height: Int) = WindowManager.LayoutParams(
        width, height,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        if (Build.VERSION.SDK_INT >= 30) {
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
    }

    fun level(value: Float) {
        view?.level(value)
    }

    fun show(keyboardBounds: Bounds?) {
        keyboard = keyboardBounds
        if (dragging) return
        val size = dp(settings.bubbleSize)
        params.width = size
        params.height = size
        move(placement().position(floor(), anchor()))
        val bubble = view ?: BubbleView(service, label).also {
            it.phase = phase
            it.setOnClickListener(listener::onTap)
            it.setOnTouchListener(Drag())
            it.onMove = ::nudge
            windows.addView(it, params)
            view = it
        }
        bubble.color = bubbleColor(service, settings.bubbleColor)
        layoutChips()
    }

    /** Applies a changed size or colour to a button that is on screen. */
    fun refresh() {
        if (view != null) show(keyboard)
    }

    fun hide() {
        preview(null)
        removeChips()
        removeBin()
        dragging = false
        view?.let { windows.removeView(it) }
        view = null
    }

    private fun removeChips() {
        chips.forEach { windows.removeView(it) }
        chips.clear()
    }

    private fun layoutChips() {
        removeChips()
        if (view == null || dragging || phase == Phase.IDLE) return
        val wanted = mutableListOf<Triple<Int, Int, () -> Unit>>(
            Triple(R.drawable.ic_close, R.string.bubble_cancel, listener::onCancel),
            Triple(R.drawable.ic_copy, R.string.bubble_copy, listener::onCopy),
        )
        if (phase == Phase.RECORDING && language.isNotEmpty()) {
            wanted += Triple(0, R.string.bubble_language, listener::onLanguage)
        }
        val small = dp(CHIP_DP)
        val centre = Point(params.x + params.width / 2, params.y + params.height / 2)
        val radius = maxOf(params.width / 2 + dp(38), dp(68))
        val places = Ring.centres(centre, radius, wanted.size, small, area())
        wanted.zip(places).forEach { (item, at) ->
            val (icon, name, action) = item
            val chip = ChipView(service, if (icon == 0) null else service.getDrawable(icon)!!.mutate())
            chip.text = language
            chip.contentDescription = label(name)
            chip.setOnClickListener { action() }
            windows.addView(chip, window(small, small).apply { x = at.x - small / 2; y = at.y - small / 2 })
            chips += chip
        }
    }

    /** Shows the newest words in a pill beside the button; null removes it. */
    fun preview(text: String?) {
        if (text.isNullOrEmpty() || view == null || dragging) {
            pill?.let { windows.removeView(it) }
            pill = null
            return
        }
        val words = pill ?: newPill()
        words.text = text
        if (pill == null) {
            placePill()
            windows.addView(words, pillParams)
            pill = words
        }
    }

    private fun newPill() = TextView(service).apply {
        val night = isNight(service)
        background = GradientDrawable().apply {
            setColor(if (night) 0xF02B2B30.toInt() else 0xF0F2F2F7.toInt())
            cornerRadius = dp(PILL_DP) / 2f
        }
        setTextColor(if (night) 0xFFFFFFFF.toInt() else 0xFF1B1B1F.toInt())
        typeface = resources.getFont(R.font.vazirmatn_regular) // Persian and Latin
        textSize = 15f
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(14), 0, dp(14), 0)
        setSingleLine()
        ellipsize = TextUtils.TruncateAt.START
        maxWidth = screenWidth() - 2 * dp(MARGIN_DP)
        // Updating words would make TalkBack talk over the person dictating.
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Above the ring of small buttons, or below the button when there is no room. */
    private fun placePill() {
        val onRight = params.x + params.width / 2 >= screenWidth() / 2
        pillParams.width = WindowManager.LayoutParams.WRAP_CONTENT
        pillParams.height = dp(PILL_DP)
        pillParams.gravity = Gravity.TOP or if (onRight) Gravity.RIGHT else Gravity.LEFT
        pillParams.x = dp(MARGIN_DP)
        val ringTop = params.y + params.height / 2 - maxOf(params.width / 2 + dp(38), dp(68)) - dp(CHIP_DP) / 2
        val above = ringTop - dp(PILL_DP) - dp(MARGIN_DP)
        pillParams.y = if (above >= area().top) above else params.y + params.height + dp(MARGIN_DP)
    }

    private fun metrics() = DisplayMetrics().also {
        @Suppress("DEPRECATION")
        windows.defaultDisplay.getRealMetrics(it)
    }

    private fun screenWidth(): Int =
        if (Build.VERSION.SDK_INT >= 30) windows.maximumWindowMetrics.bounds.width() else metrics().widthPixels

    /** The physical bottom edge of the display. */
    fun screenBottom(): Int =
        if (Build.VERSION.SDK_INT >= 30) windows.maximumWindowMetrics.bounds.bottom else metrics().heightPixels

    /** The screen without system bars and cutouts. */
    private fun area(): Bounds {
        if (Build.VERSION.SDK_INT < 30) return metrics().let { Bounds(0, dp(24), it.widthPixels, it.heightPixels) }
        val metrics = windows.maximumWindowMetrics
        val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
        )
        val b = metrics.bounds
        return Bounds(b.left + insets.left, b.top + insets.top, b.right - insets.right, b.bottom - insets.bottom)
    }

    /** What the button sits above: the keyboard, or the bottom of the screen. */
    private fun floor() = keyboard ?: area().let { Bounds(it.left, it.bottom, it.right, it.bottom) }

    private fun placement() = Placement(area(), dp(settings.bubbleSize), dp(MARGIN_DP))

    private fun dp(value: Int) = (value * service.resources.displayMetrics.density).toInt()

    /** Positions are remembered per orientation, and separately with and without a keyboard. */
    private fun key() = (if (keyboard == null) "free_" else "") + screenWidth().let { if (it > screenBottom()) "land" else "port" }

    private fun anchor() = Anchor(
        prefs.getBoolean("right_${key()}", true),
        dp(prefs.getInt("gap_${key()}", if (keyboard == null) 96 else MARGIN_DP)),
    )

    private fun save(anchor: Anchor) {
        prefs.edit()
            .putBoolean("right_${key()}", anchor.onRight)
            .putInt("gap_${key()}", (anchor.gap / service.resources.displayMetrics.density).toInt())
            .apply()
    }

    private fun move(point: Point) {
        params.x = point.x
        params.y = point.y
        view?.let { windows.updateViewLayout(it, params) }
        pill?.let {
            placePill()
            windows.updateViewLayout(it, pillParams)
        }
    }

    private fun binCentre() = area().let { Point((it.left + it.right) / 2, it.top + dp(56)) }

    private fun showBin() {
        val size = dp(64)
        val centre = binCentre()
        val target = ChipView(service, service.getDrawable(R.drawable.ic_delete)!!.mutate())
        windows.addView(target, window(size, size).apply { x = centre.x - size / 2; y = centre.y - size / 2 })
        bin = target
    }

    private fun removeBin() {
        bin?.let { windows.removeView(it) }
        bin = null
    }

    private fun drop() {
        dragging = false
        val dismissed = bin?.armed == true
        removeBin()
        if (dismissed) return listener.onDismiss()
        val anchor = placement().anchorFor(floor(), Point(params.x, params.y))
        save(anchor)
        move(placement().position(floor(), anchor))
        layoutChips()
    }

    /** The screen reader's substitute for dragging. */
    private fun nudge(step: BubbleView.Move) {
        val now = anchor()
        val wanted = when (step) {
            BubbleView.Move.OTHER_SIDE -> now.copy(onRight = !now.onRight)
            BubbleView.Move.HIGHER -> now.copy(gap = now.gap + dp(STEP_DP))
            BubbleView.Move.LOWER -> now.copy(gap = maxOf(0, now.gap - dp(STEP_DP)))
            BubbleView.Move.HIDE -> return listener.onDismiss()
        }
        val point = placement().position(floor(), wanted)
        save(placement().anchorFor(floor(), point))
        move(point)
        layoutChips()
    }

    /** Moves the button once the finger passes the touch slop; a shorter touch is a click. */
    private inner class Drag : View.OnTouchListener {
        private val slop = ViewConfiguration.get(service).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            val dx = event.rawX - downX
            val dy = event.rawY - downY
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!dragging && (abs(dx) > slop || abs(dy) > slop)) {
                        dragging = true
                        removeChips()
                        preview(null)
                        showBin()
                    }
                    if (dragging) {
                        move(placement().clamp(floor(), startX + dx.toInt(), startY + dy.toInt()))
                        val c = binCentre()
                        val away = hypot((params.x + params.width / 2 - c.x).toFloat(), (params.y + params.height / 2 - c.y).toFloat())
                        // Only a real drag can arm the bin, even if the button started next to it.
                        bin?.armed = away < dp(72) && hypot(dx, dy) > dp(48)
                    }
                }
                MotionEvent.ACTION_UP -> if (dragging) drop() else v.performClick()
                MotionEvent.ACTION_CANCEL -> if (dragging) {
                    bin?.armed = false
                    drop()
                }
            }
            return true
        }
    }

    private companion object {
        const val CHIP_DP = 48
        const val MARGIN_DP = 8
        const val PILL_DP = 36
        const val STEP_DP = 64
    }
}
