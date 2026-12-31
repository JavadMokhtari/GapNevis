// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SetupTest {
    @Test
    fun theDisclosureComesBeforeEverythingElse() {
        assertEquals(SetupStep.DISCLOSURE, Setup.step(false, true, true, true))
    }

    @Test
    fun stepsFollowWhatIsStillMissing() {
        assertEquals(SetupStep.MICROPHONE, Setup.step(true, false, false, false))
        assertEquals(SetupStep.SERVICE, Setup.step(true, true, false, true))
        assertEquals(SetupStep.LANGUAGE, Setup.step(true, true, true, false))
        assertEquals(SetupStep.DONE, Setup.step(true, true, true, true))
    }
}
