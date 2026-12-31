// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {
    @Test
    fun filtersApps() {
        assertFalse(AppFilter.allows(false, setOf("chat"), "chat", "me"))
        assertTrue(AppFilter.allows(false, setOf("chat"), "notes", "me"))
        assertFalse(AppFilter.allows(true, setOf("chat"), "notes", "me"))
        assertTrue(AppFilter.allows(true, emptySet(), "me", "me"))
    }

    @Test
    fun aDismissedButtonReturnsForTheNextTyping() {
        val d = Dismissal(grace = 800)
        d.dismiss("a", keyboardOpen = true)
        assertTrue(d.hides(true, true, "a", 0))
        assertTrue(d.hides(true, false, null, 50)) // an unresolved field
        assertTrue(d.hides(false, true, "a", 100)) // the keyboard blinks
        assertTrue(d.hides(true, true, "a", 300))
        assertTrue(d.hides(false, true, "a", 1000)) // closed, the field keeps focus
        assertFalse(d.hides(true, true, "a", 2000)) // and opened again
        d.dismiss("a", keyboardOpen = false)
        assertTrue(d.hides(false, true, "a", 3000))
        assertFalse(d.hides(true, true, "b", 3100))
    }

    @Test
    fun smallButtonsFanOutTowardTheFreeSide() {
        val area = Bounds(0, 0, 1000, 2000)
        assertEquals(listOf(Point(900, 1400), Point(800, 1500)), Ring.centres(Point(900, 1500), 100, 2, 40, area))
        assertEquals(listOf(Point(100, 150), Point(200, 50)), Ring.centres(Point(100, 50), 100, 2, 40, area))
    }

    @Test
    fun stepsThroughInstalledLanguages() {
        val list = QuickLanguages.list("en", listOf("en"), listOf("en", "fa"), setOf("en", "fa"))
        assertEquals(listOf("en", "fa"), list)
        assertEquals("fa", QuickLanguages.next("en", list))
        assertEquals("en", QuickLanguages.next("fa", list))
    }
}
