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

    private val idle = Runnable { release() }

    // Used on the worker thread only.
    private var loaded: Pair<List<Pack>, Translator>? = null

    fun installed(source: String, target: String) =
        TranslationCatalog.partsFor(source, target).all(installer::isInstalled)

    /** [done] gets null if the job was cancelled. */
    fun translate(
        steps: List<TranslationPlan.Step>,
        target: String,
        tone: Tone,
        fast: Boolean,
        partial: (String) -> Unit,
        done: (Result<Output?>) -> Unit,
    ): Job {
        val job = Job()
        main.removeCallbacks(idle)
        worker.execute {
            val result = runCatching {
                var all = ""
                var loading = 0L
                var working = 0L
                for (step in steps) {
                    if (job.cancelled) return@runCatching null
                    if (step.source == null) {
                        all = TextSplice.join(all, step.text)
                        continue
                    }
                    val begin = SystemClock.elapsedRealtime()
                    val translator = load(TranslationCatalog.partsFor(step.source, target))
                    val ready = SystemClock.elapsedRealtime()
                    val earlier = all
                    val listener = object : TranslationListener {
                        override fun partial(text: String): Boolean {
                            val sofar = TextSplice.join(earlier, text)
                            if (text.isNotEmpty()) main.post { if (!job.cancelled) partial(sofar) }
                            return !job.cancelled
                        }
                    }
                    val translated = translator.translate(step.text, tone, if (fast) 1u else 4u, listener)
                        ?: return@runCatching null
                    all = TextSplice.join(earlier, translated)
                    loading += ready - begin
                    working += SystemClock.elapsedRealtime() - ready
                }
                Output(all, loading, working)
            }
            main.post {
                main.removeCallbacks(idle)
                main.postDelayed(idle, IDLE_MS)
                done(result)
            }
        }
        return job
    }

    fun translate(
        source: String,
        target: String,
        text: String,
        tone: Tone,
        fast: Boolean,
        partial: (String) -> Unit,
        done: (Result<Output?>) -> Unit,
    ) = translate(listOf(TranslationPlan.Step(source, text)), target, tone, fast, partial, done)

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
    fun release() {
        main.removeCallbacks(idle)
        if (!worker.isShutdown) worker.execute(::free)
    }

    fun close() {
        release()
        worker.shutdown()
    }

    private companion object {
        /** Long enough for a follow-up, short enough not to hold the memory. */
        const val IDLE_MS = 20_000L
    }
}
