package io.github.javadmokhtari.gapnevis.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayStyleTest {
    @Test
    fun ringButtonsAreSmallerThanTheMainButtonAtEverySize() {
        for (main in listOf(48f, 56f, 64f, 80f)) assertTrue(OverlayStyle.ringDiameter(main) < main)
        assertEquals(40f, OverlayStyle.ringDiameter(56f), 0.01f)
    }

    @Test
    fun iconsStayReadableOnDarkAndLightColours() {
        assertEquals(OverlayStyle.WHITE, OverlayStyle.gradient(0xFF000000.toInt()).content)
        assertEquals(OverlayStyle.INK, OverlayStyle.gradient(OverlayStyle.WHITE).content)
    }

    @Test
    fun theGradientRunsFromLighterToDeeper() {
        val gradient = OverlayStyle.gradient(0xFF5B45E0.toInt())
        assertTrue(OverlayStyle.luminance(gradient.start) > OverlayStyle.luminance(gradient.end))
    }
}
