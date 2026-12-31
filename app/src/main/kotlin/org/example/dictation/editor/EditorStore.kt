// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.editor

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.example.dictation.R
import org.example.dictation.Settings
import org.example.dictation.SileroVad
import org.example.dictation.audio.AudioFile
import org.example.dictation.audio.BytesSource
import org.example.dictation.audio.PcmSource
import org.example.dictation.core.AudioStream
import org.example.dictation.core.Engine
import org.example.dictation.models.PackCatalog
import org.example.dictation.models.PackInstaller
import org.example.dictation.service.Recorder
import org.example.dictation.service.TextSplice
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The text of the Transcribe screen and the job filling it. Lives as long as the process, so that
 * rotating or leaving the screen loses nothing. Public members are for the main thread.
 */
object EditorStore {
    sealed interface Status {
        data object Idle : Status
        data class Recording(val seconds: Int, val level: Float) : Status
        data object Working : Status
    }

    var value by mutableStateOf(TextFieldValue())
        private set
    var status by mutableStateOf<Status>(Status.Idle)
        private set

    /** A string resource to show once. */
    var message by mutableStateOf<Int?>(null)

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val disk = Executors.newSingleThreadExecutor()
    private var draft: File? = null
    private var recorder: Recorder? = null
    private var stop = AtomicBoolean()

    private val write = Runnable {
        val text = value.text
        val file = draft ?: return@Runnable
        disk.execute {
            runCatching {
                if (text.isEmpty()) {
                    file.delete()
                } else {
                    val next = File(file.path + ".new")
                    next.writeText(text)
                    next.renameTo(file)
                }
            }
        }
    }

    fun init(context: Context) {
        val file = File(context.noBackupFilesDir, "draft.txt")
        draft = file
        val text = runCatching { file.readText() }.getOrDefault("")
        value = TextFieldValue(text, TextRange(text.length))
    }

    fun edit(next: TextFieldValue) {
        val changed = next.text != value.text
        value = next
        if (changed) {
            main.removeCallbacks(write)
            main.postDelayed(write, 500)
        }
    }

    private class Model(val file: File, val language: String)

    private fun model(context: Context): Model? {
        val selection = Settings(context).selection ?: return null
        val pack = PackCatalog.packs.find { it.id == selection.packId } ?: return null
        val installer = PackInstaller(PackInstaller.directoryIn(context.noBackupFilesDir))
        return if (installer.isInstalled(pack)) Model(installer.modelFile(pack), selection.language) else null
    }

    /** Records up to ten minutes. The caller has checked the microphone permission. */
    fun record(context: Context) {
        if (status != Status.Idle) return
        val model = model(context) ?: run { message = R.string.need_language; return }
        val app = context.applicationContext
        val began = SystemClock.elapsedRealtime()
        status = Status.Recording(0, 0f)
        recorder = Recorder(
            main,
            onLevel = {
                if (status is Status.Recording) {
                    status = Status.Recording(((SystemClock.elapsedRealtime() - began) / 1000).toInt(), it)
                }
            },
            onFinished = { outcome ->
                recorder = null
                status = Status.Idle
                when {
                    outcome == Recorder.Outcome.Silenced -> message = R.string.mic_busy
                    outcome !is Recorder.Outcome.Audio -> message = R.string.mic_failed
                    outcome.pcm.size < Recorder.BYTES_PER_SECOND / 3 -> message = R.string.too_short
                    else -> run(app, model, atCursor = true) { BytesSource(outcome.pcm) }
                }
            },
            onAudio = {},
            maxBytes = Recorder.BYTES_PER_SECOND * 600,
        ).also { it.start() }
    }

    fun finishRecording() {
        recorder?.stop()
        status = Status.Working
    }

    fun transcribe(context: Context, uri: Uri) {
        if (status != Status.Idle) {
            message = R.string.editor_busy
            return
        }
        val model = model(context) ?: run { message = R.string.need_language; return }
        val app = context.applicationContext
        run(app, model, atCursor = false) { AudioFile(app, uri) }
    }

    /** A recording goes in at the cursor; a file is added at the end as it is decoded. */
    private fun run(context: Context, model: Model, atCursor: Boolean, open: () -> PcmSource) {
        status = Status.Working
        val cancelled = AtomicBoolean()
        stop = cancelled
        val heard = StringBuilder() // main thread only
        worker.execute {
            val error = runCatching {
                if (cancelled.get()) return@runCatching
                var broken: Throwable? = null
                open().use { source ->
                    val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
                    Engine.load(model.file.path, SileroVad.extract(context).path, threads.toUInt()).use { engine ->
                        engine.transcribeStream(model.language, object : AudioStream {
                            override fun read(): ByteArray =
                                if (cancelled.get()) {
                                    ByteArray(0)
                                } else {
                                    runCatching { source.read() }.onFailure { broken = it }.getOrDefault(ByteArray(0))
                                }

                            override fun text(piece: String): Boolean {
                                main.post {
                                    if (cancelled.get()) return@post
                                    if (!atCursor) append(piece, first = heard.isEmpty())
                                    heard.append(piece)
                                }
                                return !cancelled.get()
                            }
                        })
                    }
                }
                broken?.let { throw it }
            }.exceptionOrNull()
            main.post {
                if (cancelled.get()) return@post
                if (atCursor && heard.isNotEmpty()) {
                    val splice = TextSplice.splice(value.text, value.selection.start, value.selection.end, heard.toString())
                    value = TextFieldValue(splice.text, TextRange(splice.cursor))
                }
                status = Status.Idle
                if (error != null) {
                    message = if (atCursor) R.string.transcription_failed else R.string.editor_file_error
                } else if (heard.isBlank()) {
                    message = R.string.no_speech
                }
                write.run()
            }
        }
    }

    private fun append(piece: String, first: Boolean) {
        val gap = if (first && value.text.isNotEmpty() && !value.text.endsWith('\n')) "\n" else ""
        val text = value.text + gap + piece
        edit(TextFieldValue(text, TextRange(text.length)))
    }

    fun cancel() {
        stop.set(true)
        recorder?.cancel()
        recorder = null
        status = Status.Idle
        write.run()
    }

    /** Returns what was there, for undo. */
    fun clear(): TextFieldValue = value.also {
        value = TextFieldValue()
        write.run()
    }

    fun restore(old: TextFieldValue) {
        value = old
        write.run()
    }
}
