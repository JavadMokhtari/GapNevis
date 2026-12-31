// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Which apps the button may appear over. The app itself is always allowed. */
object AppFilter {
    fun allows(onlyListed: Boolean, listed: Set<String>, app: String?, self: String): Boolean = when {
        app == self -> true
        onlyListed -> app != null && app in listed
        else -> app == null || app !in listed
    }
}

/**
 * The button dragged to the bin stays away until the user needs to type again: after the keyboard
 * (or, if there was none, the field) has been gone for [grace] ms, or in another app.
 */
class Dismissal(private val grace: Long = 800) {
    private var active = false
    private var app: String? = null
    private var hadKeyboard = false
    private var goneSince = -1L

    fun dismiss(currentApp: String?, keyboardOpen: Boolean) {
        active = true
        app = currentApp
        hadKeyboard = keyboardOpen
        goneSince = -1
    }

    fun clear() {
        active = false
    }

    /** Call on every look at the screen. True while the button must stay hidden. */
    fun hides(keyboardOpen: Boolean, hasField: Boolean, currentApp: String?, now: Long): Boolean {
        if (!active) return false
        // An unknown app (a page still loading) is not a different one.
        val elsewhere = currentApp != null && app != null && currentApp != app
        if (!keyboardOpen && (hadKeyboard || !hasField)) {
            if (goneSince < 0) goneSince = now
        } else if ((goneSince >= 0 && now - goneSince >= grace) || elsewhere) {
            active = false
        } else {
            goneSince = -1
        }
        return active
    }
}

/** Places the small buttons on a quarter circle around the main one, toward the free side. */
object Ring {
    /** Returns the centres of [count] buttons of size [small] around [centre]. */
    fun centres(centre: Point, radius: Int, count: Int, small: Int, area: Bounds): List<Point> {
        val sideways = if (centre.x > (area.left + area.right) / 2) -1 else 1
        val vertical = if (centre.y - radius - small / 2 >= area.top) -1 else 1
        return List(count) { i ->
            // From straight up (or down) round to straight sideways.
            val angle = if (count == 1) Math.PI / 4 else Math.PI / 2 * i / (count - 1)
            Point(
                centre.x + sideways * (radius * sin(angle)).roundToInt(),
                centre.y + vertical * (radius * cos(angle)).roundToInt(),
            )
        }
    }
}

/** The languages the language button steps through: recent ones first, only installed ones. */
object QuickLanguages {
    fun list(current: String, recent: List<String>, packLanguages: List<String>, installed: Set<String>): List<String> {
        val own = if (packLanguages.size <= 3) packLanguages else emptyList()
        return (listOf(current) + recent + own).distinct().filter { it in installed }.take(3).sorted()
    }

    fun next(current: String, list: List<String>): String =
        if (list.isEmpty()) current else list[(list.indexOf(current) + 1) % list.size]
}
