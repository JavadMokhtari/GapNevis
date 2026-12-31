// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

/**
 * Which value (the language) applies to each stretch of a recording. [add] is called as audio
 * arrives, on the recording thread; [switch] when the user changes language.
 */
class Segments<T>(first: T, private val minBytes: Int) {
    class Part<T>(val value: T, val pcm: ByteArray)

    private class Mark<T>(val start: Int, val value: T)

    private val marks = mutableListOf(Mark(0, first))
    private var size = 0

    @Synchronized
    fun add(bytes: Int) {
        size += bytes
    }

    /**
     * Uses [value] from here on. Returns false if the stretch that just ended was too short to
     * transcribe on its own, in which case it now belongs to [value].
     */
    @Synchronized
    fun switch(value: T): Boolean {
        val last = marks.last()
        val here = size and 1.inv() // a sample is two bytes
        if (here - last.start >= minBytes) {
            marks.add(Mark(here, value))
            return true
        }
        marks[marks.lastIndex] = Mark(last.start, value)
        // Switched away and straight back: the two stretches are one.
        if (marks.size > 1 && marks[marks.lastIndex - 1].value == value) marks.removeAt(marks.lastIndex)
        return false
    }

    /** Cuts [pcm] at the switches. A very short tail stays with the stretch before it. */
    @Synchronized
    fun split(pcm: ByteArray): List<Part<T>> {
        val used = if (marks.size > 1 && pcm.size - marks.last().start < minBytes) marks.dropLast(1) else marks
        return used.mapIndexed { i, mark ->
            val end = used.getOrNull(i + 1)?.start ?: pcm.size
            Part(mark.value, pcm.copyOfRange(minOf(mark.start, pcm.size), minOf(end, pcm.size)))
        }
    }
}
