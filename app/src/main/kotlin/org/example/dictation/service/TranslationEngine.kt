// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.service

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.example.dictation.core.Tone
import org.example.dictation.core.TranslationListener
import org.example.dictation.core.Translator
import org.example.dictation.models.Pack
import org.example.dictation.models.PackInstaller
import org.example.dictation.models.TranslationCatalog
import java.util.concurrent.Executors

/**
 * Translates on its own thread, keeping one direction loaded until [release].
 * Call from the main thread; callbacks arrive there.
 */
class TranslationEngine(private val installer: PackInstaller) {
    class Job {
        @Volatile var cancelled = false
    }

    class Output(val text: String, val loadMillis: Long, val translateMillis: Long)

    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    // Used on the worker thread only.
    private var loaded: Pair<List<Pack>, Translator>? = null

    /** [done] gets null if the job was cancelled. */
    fun translate(
        source: String,
        target: String,
        text: String,
        tone: Tone,
        fast: Boolean,
        partial: (String) -> Unit,
        done: (Result<Output?>) -> Unit,
    ): Job {
        val job = Job()
        worker.execute {
            val result = runCatching {
                if (job.cancelled) return@runCatching null
                val begin = SystemClock.elapsedRealtime()
                val translator = load(TranslationCatalog.partsFor(source, target))
                val ready = SystemClock.elapsedRealtime()
                val listener = object : TranslationListener {
                    override fun partial(text: String): Boolean {
                        if (text.isNotEmpty()) main.post { if (!job.cancelled) partial(text) }
                        return !job.cancelled
                    }
                }
                translator.translate(text, tone, if (fast) 1u else 4u, listener)
                    ?.let { Output(it, ready - begin, SystemClock.elapsedRealtime() - ready) }
            }
            main.post { done(result) }
        }
        return job
    }

    private fun load(parts: List<Pack>): Translator {
        loaded?.let { (current, translator) -> if (current == parts) return translator }
        free()
        check(parts.all(installer::isInstalled)) { "translation packs are not installed" }
        val path = parts.map { installer.modelFile(it).path }
        val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
        return Translator.load(path[0], path[1], path[2], path[3], path[4], threads.toUInt())
            .also { loaded = parts to it }
    }

    private fun free() {
        loaded?.second?.close()
        loaded = null
    }

    /** Frees the model once running jobs are over. */
    fun release() = worker.execute(::free)

    fun close() {
        release()
        worker.shutdown()
    }
}
