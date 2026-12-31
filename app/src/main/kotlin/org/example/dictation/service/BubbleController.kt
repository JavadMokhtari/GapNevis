// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import org.example.dictation.Settings
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Owns the overlay windows: the floating button and its glow, the panel, the result bar and the
 * bin. The glow and the bin take no touches, so nothing transparent blocks the app underneath.
 */
class BubbleController(
    private val service: AccessibilityService,
    private val label: (Int) -> String,
    private val listener: Listener,
) {
    interface Listener {
        fun onTap(view: View)
        fun onLongPress(view: View)
        fun onDismiss()
    }

    private val windows = service.getSystemService(WindowManager::class.java)
    private val prefs = service.getSharedPreferences("bubble", Context.MODE_PRIVATE)
    private val settings = Settings(service)
    private val main = Handler(Looper.getMainLooper())
    private var view: BubbleView? = null
    private var halo: HaloView? = null
    private var panel: View? = null
    private var result: View? = null
    private val expire = Runnable { hideResult() }

    /** The keyboard, or null when a field has focus without one. */
    private var keyboard: Bounds? = null
    private var dragging = false
    private var bin: BinView? = null
    private val params = window(0, 0)
    private val haloParams = window(0, 0).apply { flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE }

    private fun window(width: Int, height: Int, unlimited: Boolean = true) = WindowManager.LayoutParams(
        width, height,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            if (unlimited) WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS else 0,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        if (Build.VERSION.SDK_INT >= 30) {
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
    }

    /** Shows the floating button, unless the panel is open in its place. */
    fun show(keyboardBounds: Bounds?) {
        keyboard = keyboardBounds
        if (dragging || panel != null) return
        val size = dp(settings.bubbleSize)
        params.width = size
        params.height = size
        haloParams.width = size * 8 / 5
        haloParams.height = size * 8 / 5
        place(placement().position(floor(), anchor()))
        val color = bubbleColor(service, settings.bubbleColor)
        val bubble = view ?: BubbleView(service, label).also {
            // The glow first, so that it lies under the button.
            val glow = HaloView(service)
            windows.addView(glow, haloParams)
            halo = glow
            it.setOnClickListener(listener::onTap)
            it.setOnLongClickListener { pressed ->
                listener.onLongPress(pressed)
                true
            }
            it.setOnTouchListener(Drag())
            it.onMove = ::nudge
            windows.addView(it, params)
            view = it
        }
        bubble.color = color
        halo?.color = color
    }

    /** Applies a changed size or colour to a button that is on screen. */
    fun refresh() {
        if (view != null) show(keyboard)
    }

    fun hideButton() {
        removeBin()
        dragging = false
        view?.let { windows.removeView(it) }
        view = null
        halo?.let { windows.removeView(it) }
        halo = null
    }

    fun hide() {
        hideResult()
        closePanel()
        hideButton()
    }

    /** Puts [content] over the keyboard, or at the bottom of the screen, in place of the button. */
    fun openPanel(content: View) {
        hideButton()
        hideResult()
        closePanel()
        fitPanel(content)
        windows.addView(content, panelParams())
        panel = content
    }

    fun closePanel() {
        panel?.let { windows.removeView(it) }
        panel = null
    }

    /** After a rotation, or when the keyboard changes size. */
    fun refitPanel() {
        val content = panel ?: return
        fitPanel(content)
        windows.updateViewLayout(content, panelParams())
    }

    private fun panelParams() =
        window(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT, unlimited = false)
            .apply { gravity = Gravity.BOTTOM }

    /** At least as tall as the keyboard, so that no keys peek out, and clear of the system bars. */
    private fun fitPanel(content: View) {
        var left = 0
        var right = 0
        var bottom = 0
        if (Build.VERSION.SDK_INT >= 30) {
            val insets = windows.maximumWindowMetrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
            )
            left = insets.left
            right = insets.right
            bottom = insets.bottom
        }
        content.setPadding(dp(12) + left, dp(10), dp(12) + right, dp(10) + bottom)
        content.minimumHeight = keyboard?.let { maxOf(0, screenBottom() - it.top) } ?: 0
    }

    /** Shows [content] where the keyboard's suggestions are, so that the field stays visible. */
    fun showResult(content: View) {
        hideResult()
        val place = window(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, unlimited = false)
        place.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        place.y = keyboard?.top ?: (area().bottom - dp(72))
        windows.addView(content, place)
        result = content
        var millis = RESULT_MS
        if (Build.VERSION.SDK_INT >= 29) {
            // Longer for people who have asked Android for more time to act.
            millis = service.getSystemService(AccessibilityManager::class.java).getRecommendedTimeoutMillis(
                millis, AccessibilityManager.FLAG_CONTENT_CONTROLS,
            )
        }
        main.postDelayed(expire, millis.toLong())
    }

    fun hideResult() {
        main.removeCallbacks(expire)
        result?.let { windows.removeView(it) }
        result = null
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

    private fun place(point: Point) {
        params.x = point.x
        params.y = point.y
        haloParams.x = point.x - (haloParams.width - params.width) / 2
        haloParams.y = point.y - (haloParams.height - params.height) / 2
        halo?.let { windows.updateViewLayout(it, haloParams) }
        view?.let { windows.updateViewLayout(it, params) }
    }

    private fun binCentre() = area().let { Point((it.left + it.right) / 2, it.top + dp(56)) }

    private fun showBin() {
        val centre = binCentre()
        val width = dp(150)
        val height = dp(72)
        val target = BinView(service)
        val place = window(width, height).apply {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            x = centre.x - width / 2
            y = centre.y - height / 2
        }
        windows.addView(target, place)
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
        place(placement().position(floor(), anchor))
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
        place(point)
    }

    /** A drag moves the button, a press held still opens the panel, a short touch is a click. */
    private inner class Drag : View.OnTouchListener {
        private val slop = ViewConfiguration.get(service).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var held = false
        private var pressed: View? = null
        private val hold = Runnable {
            held = true
            pressed?.performLongClick()
        }

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            val dx = event.rawX - downX
            val dy = event.rawY - downY
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    held = false
                    pressed = v
                    main.postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!held && !dragging && (abs(dx) > slop || abs(dy) > slop)) {
                        main.removeCallbacks(hold)
                        dragging = true
                        showBin()
                    }
                    if (dragging) {
                        place(placement().clamp(floor(), startX + dx.toInt(), startY + dy.toInt()))
                        val c = binCentre()
                        val away = hypot((params.x + params.width / 2 - c.x).toFloat(), (params.y + params.height / 2 - c.y).toFloat())
                        // Only a real drag can arm the bin, even if the button started next to it.
                        bin?.armed = away < dp(72) && hypot(dx, dy) > dp(48)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    main.removeCallbacks(hold)
                    if (dragging) drop() else if (!held) v.performClick()
                }
                MotionEvent.ACTION_CANCEL -> {
                    main.removeCallbacks(hold)
                    if (dragging) {
                        bin?.armed = false
                        drop()
                    }
                }
            }
            return true
        }
    }

    private companion object {
        const val MARGIN_DP = 8
        const val STEP_DP = 64
        const val RESULT_MS = 8000
    }
}
