// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.ui

enum class SetupStep { DISCLOSURE, MICROPHONE, SERVICE, LANGUAGE, DONE }

/** The step is derived from the device's real state, so it advances by itself. */
object Setup {
    fun step(disclosed: Boolean, microphone: Boolean, service: Boolean, language: Boolean) = when {
        !disclosed -> SetupStep.DISCLOSURE // always first: nothing is requested before it
        !microphone -> SetupStep.MICROPHONE
        !service -> SetupStep.SERVICE
        !language -> SetupStep.LANGUAGE
        else -> SetupStep.DONE
    }
}
