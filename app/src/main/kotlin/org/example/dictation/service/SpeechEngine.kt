// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.example.dictation.core.Engine
import org.example.dictation.core.LiveSession
import java.util.concurrent.ConcurrentLinkedQueue
import java.io.File
import java.util.concurrent.Executors

/**
 * Loads a model when first needed and frees it after a minute without use.
 * All engine work runs on one thread; public functions are for the main thread.
 */
class SpeechEngine(private val vad: () -> File) {
    private class Preview {
        /** Audio that arrived before the model was ready. */
        val backlog = ConcurrentLinkedQueue<ByteArray>()

        @Volatile var session: LiveSession? = null
        @Volatile var failure: String? = null

        /** Sends the waiting audio and returns the text so far. One thread at a time. */
        @Synchronized
        fun drain(session: LiveSession): String? {
            var text: String? = null
            while (true) {
                val next = backlog.poll() ?: return text
                // stopPreview() may close the session while audio is still arriving.
                text = runCatching { session.push(next) }.getOrNull()
            }
        }
    }

    @Volatile private var preview: Preview? = null

    class Transcript(val text: String, val parts: List<Spoken>, val loadMillis: Long, val decodeMillis: Long)

    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var engine: Engine? = null // worker thread only
    private var loaded: String? = null // worker thread only
    private var loadMillis = 0L // worker thread only
    private val unload = Runnable { if (!worker.isShutdown) worker.execute(::release) }

    /** Starts loading while the user is still speaking. */
    fun prepare(model: File) {
        main.removeCallbacks(unload)
        // A failure shows up again, and is reported, in transcribe().
        worker.execute { runCatching { load(model) } }
    }

    /** Loads the model and starts decoding the audio given to [feed]. */
    fun startPreview(model: File, language: String) {
        main.removeCallbacks(unload)
        val next = Preview()
        preview = next
        worker.execute {
            runCatching { load(model).live(language) }
                .onSuccess { next.session = it }
                .onFailure { next.failure = describe(it) }
        }
    }

    /** For the recording thread. Returns the text so far, or null while there is none. */
    fun feed(pcm: ByteArray): String? {
        val current = preview ?: return null
        current.backlog.add(pcm)
        return current.session?.let(current::drain)
    }

    /** Ends the preview and hands [done] everything it heard, on the main thread. */
    fun finishPreview(done: (String) -> Unit) {
        val current = preview ?: return
        preview = null
        worker.execute {
            val text = current.session?.let { session ->
                val heard = runCatching {
                    current.drain(session)
                    session.finish()
                }
                runCatching { session.close() }
                heard.getOrNull()
            }.orEmpty()
            main.post { done(text) }
        }
    }

    /** Frees the processor ahead of the second pass. Reports why the preview failed, if it did. */
    fun stopPreview(): String? {
        val current = preview ?: return null
        preview = null
        worker.execute {
            current.session?.let {
                it.stop()
                it.close()
            }
        }
        return current.failure
    }

    /** Frees the model now, after any work already queued. */
    fun releaseNow() {
        main.removeCallbacks(unload)
        unload.run()
    }

    /** Starts the countdown to unloading. */
    fun idle() {
        main.removeCallbacks(unload)
        main.postDelayed(unload, IDLE_MILLIS)
    }

    /** Part of a recording that was spoken in one language. */
    class Stretch(val model: File, val language: String, val pcm: ByteArray)

    fun transcribe(stretches: List<Stretch>, done: (Result<Transcript>) -> Unit) {
        main.removeCallbacks(unload)
        worker.execute {
            val result = runCatching {
                val parts = mutableListOf<Spoken>()
                var decodeMillis = 0L
                for (stretch in stretches) {
                    val ready = load(stretch.model)
                    val start = SystemClock.elapsedRealtime()
                    parts += Spoken(stretch.language, ready.transcribe(stretch.pcm, stretch.language).trim())
                    decodeMillis += SystemClock.elapsedRealtime() - start
                }
                val text = parts.fold("") { all, part -> TextSplice.join(all, part.text) }
                Transcript(text, parts, loadMillis, decodeMillis)
            }
            main.post {
                idle()
                done(result)
            }
        }
    }

    fun close() {
        stopPreview()
        main.removeCallbacks(unload)
        worker.execute(::release)
        worker.shutdown()
    }

    private fun load(model: File): Engine {
        val key = "${model.path}:${model.length()}"
        engine?.takeIf { loaded == key }?.let { return it }
        release()
        val start = SystemClock.elapsedRealtime()
        val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
        val fresh = Engine.load(model.path, vad().path, threads.toUInt())
        loadMillis = SystemClock.elapsedRealtime() - start
        engine = fresh
        loaded = key
        return fresh
    }

    private fun release() {
        engine?.close()
        engine = null
        loaded = null
    }

    private companion object {
        const val IDLE_MILLIS = 60_000L
    }
}

/** An error and its causes. Engine errors never contain audio or text. */
fun describe(error: Throwable): String {
    val text = StringBuilder()
    var current: Throwable? = error
    var depth = 0
    while (current != null && depth++ < 3) {
        if (text.isNotEmpty()) text.append(" <- ")
        text.append(current.javaClass.simpleName).append(": ").append(current.message?.take(200))
        current = current.cause
    }
    return text.toString()
}
