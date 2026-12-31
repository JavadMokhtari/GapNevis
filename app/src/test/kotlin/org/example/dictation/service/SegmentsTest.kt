// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SegmentsTest {
    private val pcm = ByteArray(100) { it.toByte() }

    private fun Segments<String>.describe(audio: ByteArray = pcm) = split(audio).map { it.value to it.pcm.size }

    @Test
    fun speechBeforeASwitchKeepsItsLanguage() {
        val segments = Segments("fa", minBytes = 10)
        segments.add(40)
        assertTrue(segments.switch("en"))
        segments.add(60)
        assertEquals(listOf("fa" to 40, "en" to 60), segments.describe())
        assertArrayEquals(pcm, segments.split(pcm).map { it.pcm }.reduce(ByteArray::plus))
    }

    @Test
    fun aVeryShortStretchJoinsTheNewLanguage() {
        val segments = Segments("fa", minBytes = 10)
        segments.add(4)
        assertFalse(segments.switch("en"))
        segments.add(96)
        assertEquals(listOf("en" to 100), segments.describe())
    }

    @Test
    fun switchingStraightBackMakesOneStretch() {
        val segments = Segments("fa", minBytes = 10)
        segments.add(40)
        segments.switch("en")
        segments.add(4)
        segments.switch("fa")
        segments.add(56)
        assertEquals(listOf("fa" to 100), segments.describe())
    }

    @Test
    fun aVeryShortTailStaysWithTheStretchBeforeIt() {
        val segments = Segments("fa", minBytes = 10)
        segments.add(96)
        segments.switch("en")
        segments.add(4)
        assertEquals(listOf("fa" to 100), segments.describe())
    }

    @Test
    fun cutsOnWholeSamples() {
        val segments = Segments("fa", minBytes = 10)
        segments.add(41)
        segments.switch("en")
        segments.add(59)
        assertEquals(listOf("fa" to 40, "en" to 60), segments.describe())
    }

    @Test
    fun liveTextJoinsWithOneSpace() {
        assertEquals("one two", TextSplice.join("one", "two"))
        assertEquals("two", TextSplice.join("", "two"))
        assertEquals("one", TextSplice.join("one", ""))
    }
}
