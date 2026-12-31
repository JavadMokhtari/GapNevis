// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.example.dictation.core.Engine
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Needs an arm64 device and the model from scripts/fetch-test-model.sh. */
@RunWith(AndroidJUnit4::class)
class TranscribeSampleTest {
    @Test
    fun transcribesTheBundledSample() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val testAssets = instrumentation.context.assets
        val app = instrumentation.targetContext

        val model = File(app.cacheDir, "test.tzf")
        testAssets.open("en-ru-uk.tzf").use { input -> model.outputStream().use(input::copyTo) }
        try {
            val pcm = wavPcm(testAssets.open("jfk.wav").use { it.readBytes() })
            Engine.load(model.path, SileroVad.extract(app).path, 4u).use { engine ->
                val plain = engine.transcribe(pcm, "en").lowercase()
                    .filter { it.isLetterOrDigit() || it == ' ' }
                assertTrue("unexpected transcript", "ask not what your country can do for you" in plain)
            }
        } finally {
            model.delete()
        }
    }

    /** The bytes of the WAV file's `data` chunk. */
    private fun wavPcm(wav: ByteArray): ByteArray {
        val header = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        var at = 12
        while (true) {
            val size = header.getInt(at + 4)
            if (String(wav, at, 4, Charsets.US_ASCII) == "data") return wav.copyOfRange(at + 8, at + 8 + size)
            at += 8 + size + (size and 1)
        }
    }
}
