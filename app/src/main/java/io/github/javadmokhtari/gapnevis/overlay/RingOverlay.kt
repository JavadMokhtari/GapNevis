package io.github.javadmokhtari.gapnevis.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.WindowManager
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The five buttons around the recording button. Each has its own window, so touches in the gaps
 * reach the app underneath. [context] must be the accessibility service.
 * Icons and labels are passed in, so this file does not depend on the app's R class.
 */
class RingOverlay(
    private val context: Context,
    private val assets: Assets,
    private val onAction: (RingAction) -> Unit,
) {
    class Assets(
        val cancel: Drawable,
        val copy: Drawable,
        val translate: Drawable,
        val mic: Drawable,
        val target: Drawable,
        val cancelLabel: String,
        val copyLabel: String,
        val translateLabel: String,
        val voiceLabel: (code: String) -> String,
        val targetLabel: (code: String) -> String,
    )

    data class State(
        val voiceCode: String,
        val targetCode: String,
        val translateOn: Boolean,
        /** False when the voice language has no translation. The button then explains on tap. */
        val translateAvailable: Boolean,
    )

    private val windows = context.getSystemService(WindowManager::class.java)
    private val buttons = linkedMapOf<RingAction, RingButtonView>()
    private var colors: OverlayStyle.RingColors? = null

    val isShown: Boolean get() = buttons.isNotEmpty()

    /** [ring] comes from [RingLayout.place] in absolute screen pixels. */
    fun show(ring: Ring, state: State, colors: OverlayStyle.RingColors, diameterPx: Float) {
        hide()
        this.colors = colors
        val touch = (OverlayStyle.TOUCH_DP * context.resources.displayMetrics.density).roundToInt()
        RingAction.values().zip(ring.items).forEach { (action, spot) ->
            val button = RingButtonView(context)
            button.diameterPx = diameterPx
            button.setOnClickListener { onAction(action) }
            windows.addView(button, params(touch, spot))
            buttons[action] = button
        }
        update(state)
    }

    fun update(state: State) {
        val palette = colors ?: return
        val plain = RingButtonView.Look(palette.surface, palette.content, palette.outline)
        val translating = state.translateOn && state.translateAvailable
        buttons.forEach { (action, button) ->
            when (action) {
                RingAction.CANCEL -> {
                    button.look = plain.copy(icon = assets.cancel, content = palette.danger)
                    button.contentDescription = assets.cancelLabel
                }
                RingAction.COPY -> {
                    button.look = plain.copy(icon = assets.copy)
                    button.contentDescription = assets.copyLabel
                }
                RingAction.TRANSLATE -> {
                    button.look = if (translating) {
                        plain.copy(icon = assets.translate, fill = palette.accent, content = palette.onAccent)
                    } else {
                        plain.copy(icon = assets.translate)
                    }
                    button.checked = translating
                    button.alpha = if (state.translateAvailable) 1f else DIMMED
                    button.contentDescription = assets.translateLabel
                }
                RingAction.VOICE_LANGUAGE -> {
                    button.look = plain.copy(code = short(state.voiceCode), badge = assets.mic)
                    button.contentDescription = assets.voiceLabel(state.voiceCode)
                }
                RingAction.TARGET_LANGUAGE -> {
                    button.look = plain.copy(code = short(state.targetCode), badge = assets.target)
                    button.isEnabled = translating
                    button.alpha = if (translating) 1f else DIMMED
                    button.contentDescription = assets.targetLabel(state.targetCode)
                }
            }
        }
    }

    fun hide() {
        buttons.values.forEach { windows.removeView(it) }
        buttons.clear()
    }

    private fun short(code: String) =
        code.substringBefore('-').substringBefore('_').uppercase(Locale.ROOT)

    // Gravity.LEFT on purpose: positions are absolute and must not mirror in Persian.
    @SuppressLint("RtlHardcoded")
    private fun params(size: Int, centre: Spot) = WindowManager.LayoutParams(
        size,
        size,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        x = (centre.x - size / 2f).roundToInt()
        y = (centre.y - size / 2f).roundToInt()
    }

    private companion object {
        const val DIMMED = 0.4f
    }
}
