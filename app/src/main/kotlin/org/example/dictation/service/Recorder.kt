// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import java.io.ByteArrayOutputStream

/**
 * One recording of 16 kHz mono PCM, held in memory only. It runs inside the accessibility
 * service, which has microphone access without a foreground service.
 * Callbacks arrive on [main]; none after [cancel].
 */
class Recorder(
    private val main: Handler,
    private val onLevel: (Float) -> Unit,
    private val onFinished: (Outcome) -> Unit,
    /** Each piece of audio as it arrives, on the recording thread. */
    private val onAudio: (ByteArray) -> Unit,
    private val maxBytes: Int = BYTES_PER_SECOND * 120,
) {
    sealed interface Outcome {
        class Audio(val pcm: ByteArray) : Outcome

        /** Android fed us silence, usually because a call or another app holds the microphone. */
        data object Silenced : Outcome
        data object Failed : Outcome
    }

    @Volatile private var stopping = false
    @Volatile private var cancelled = false

    fun start() {
        object : Thread("recorder") {
            override fun run() {
                val outcome = try {
                    capture()
                } catch (e: RuntimeException) {
                    Outcome.Failed
                }
                main.post { if (!cancelled) onFinished(outcome) }
            }
        }.start()
    }

    fun stop() {
        stopping = true
    }

    fun cancel() {
        cancelled = true
        stopping = true
    }

    // The caller has checked RECORD_AUDIO.
    @Suppress("MissingPermission")
    private fun capture(): Outcome {
        val minimum = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum, RATE),
        )
        try {
            if (record.state != AudioRecord.STATE_INITIALIZED) return Outcome.Failed
            record.startRecording()
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) return Outcome.Failed
            val audio = ByteArrayOutputStream()
            val chunk = ByteArray(RATE / 10) // 50 ms
            var silenced = false
            var heard = false
            while (!stopping && audio.size() < maxBytes) {
                val count = record.read(chunk, 0, chunk.size)
                if (count < 0) return Outcome.Failed
                audio.write(chunk, 0, count)
                onAudio(chunk.copyOf(count))
                if (!heard) heard = (0 until count).any { chunk[it] != 0.toByte() }
                val level = Level.of(chunk, count)
                main.post { if (!cancelled) onLevel(level) }
                if (Build.VERSION.SDK_INT >= 29 && record.activeRecordingConfiguration?.isClientSilenced == true) {
                    silenced = true
                }
            }
            // A brief silencing must not throw away everything that was said.
            return if (silenced && !heard) Outcome.Silenced else Outcome.Audio(audio.toByteArray())
        } finally {
            record.release()
        }
    }

    companion object {
        const val RATE = 16000
        const val BYTES_PER_SECOND = RATE * 2
    }
}
