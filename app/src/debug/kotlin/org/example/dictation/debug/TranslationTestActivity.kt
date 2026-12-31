// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.debug

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import org.example.dictation.core.Tone
import org.example.dictation.models.InstallException
import org.example.dictation.models.LanguageName
import org.example.dictation.models.PackInstaller
import org.example.dictation.models.TranslationCatalog
import org.example.dictation.service.TranslationEngine
import java.io.File
import java.util.Locale
import kotlin.concurrent.thread

/** A plain screen for judging quality, speed and memory on a real phone. Not part of releases. */
class TranslationTestActivity : Activity() {
    private lateinit var installer: PackInstaller
    private lateinit var engine: TranslationEngine
    private lateinit var from: Spinner
    private lateinit var to: Spinner
    private lateinit var packs: TextView
    private lateinit var output: TextView
    private lateinit var stats: TextView
    private var job: TranslationEngine.Job? = null
    @Volatile private var stopDownload = false
    private var downloading = false

    private val codes = TranslationCatalog.languages

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val directory = File(noBackupFilesDir, "translation")
        installer = PackInstaller(directory)
        engine = TranslationEngine(installer)

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
        }
        fun <T : View> add(view: T) = view.also(column::addView)
        fun button(label: String, action: () -> Unit) = add(Button(this)).apply {
            text = label
            setOnClickListener { action() }
        }
        fun spinner(items: List<String>) = add(Spinner(this)).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, items)
        }
        val names = codes.map { "${LanguageName.base(it, Locale.ENGLISH)} ($it)" }
        from = spinner(names).apply { setSelection(codes.indexOf("fa")) }
        to = spinner(names).apply { setSelection(codes.indexOf("en")) }
        packs = add(TextView(this))
        button("Check packs", ::showPacks)
        button("Download from GitHub", ::download)
        button("Stop download") { stopDownload = true }
        button("Delete all translation packs") {
            if (!downloading) {
                engine.release()
                directory.listFiles()?.forEach { it.delete() }
                showPacks()
            }
        }
        val input = add(EditText(this)).apply {
            hint = "Type, or dictate with the floating button"
            minLines = 3
        }
        val tone = spinner(Tone.entries.map { it.name.lowercase() })
        val fast = add(CheckBox(this)).apply { text = "Fast (lower quality)" }
        button("Translate") { translate(input.text.toString(), Tone.entries[tone.selectedItemPosition], fast.isChecked) }
        button("Cancel") {
            job?.cancelled = true
            stats.text = "cancelled"
        }
        button("Unload model") {
            engine.release()
            stats.postDelayed({ stats.text = memory() }, 500)
        }
        output = add(TextView(this)).apply {
            textSize = 20f
            setTextIsSelectable(true)
        }
        stats = add(TextView(this))
        setContentView(
            ScrollView(this).apply {
                fitsSystemWindows = true
                addView(column)
            },
        )
        showPacks()
    }

    private fun pair(): Pair<String, String>? {
        val pair = codes[from.selectedItemPosition] to codes[to.selectedItemPosition]
        if (pair.first == pair.second) packs.text = "Choose two different languages"
        return pair.takeIf { it.first != it.second }
    }

    private fun showPacks() {
        val (source, target) = pair() ?: return
        val missing = TranslationCatalog.partsFor(source, target).filterNot(installer::isInstalled)
        val bytes = missing.sumOf { it.bytes - installer.partialBytes(it) }
        packs.text = if (missing.isEmpty()) "$source → $target: installed" else "$source → $target: ${megabytes(bytes)} to download"
    }

    private fun download() {
        val (source, target) = pair() ?: return
        if (downloading) return
        downloading = true
        stopDownload = false
        thread {
            val failure = runCatching {
                for (part in TranslationCatalog.partsFor(source, target)) {
                    if (installer.isInstalled(part)) continue
                    var shown = 0L
                    installer.install(part, TranslationCatalog.SOURCES.last(), { stopDownload }) { done ->
                        if (done - shown > 500_000) {
                            shown = done
                            runOnUiThread { packs.text = "${part.id}: ${megabytes(done)} of ${megabytes(part.bytes)}" }
                        }
                    }
                }
            }.exceptionOrNull()
            runOnUiThread {
                downloading = false
                showPacks()
                if (failure != null) {
                    val reason = (failure as? InstallException)?.reason?.name ?: failure.javaClass.simpleName
                    packs.text = "Download stopped: $reason. Start again to resume."
                }
            }
        }
    }

    private fun translate(text: String, tone: Tone, fast: Boolean) {
        val (source, target) = pair() ?: return
        job?.cancelled = true
        output.text = ""
        stats.text = "working…"
        job = engine.translate(source, target, text, tone, fast, { output.text = it }) { result ->
            result.onSuccess {
                if (it != null) {
                    output.text = it.text
                    stats.text = "load ${it.loadMillis} ms, translate ${it.translateMillis} ms\n${memory()}"
                }
            }.onFailure { stats.text = it.message }
        }
    }

    private fun memory() = File("/proc/self/status").readLines()
        .filter { it.startsWith("VmRSS") || it.startsWith("VmHWM") }
        .joinToString("\n") { it.replace("VmRSS:", "memory now").replace("VmHWM:", "memory peak") }

    private fun megabytes(bytes: Long) = String.format(Locale.ENGLISH, "%.1f MB", bytes / 1e6)

    override fun onDestroy() {
        job?.cancelled = true
        stopDownload = true
        engine.close()
        super.onDestroy()
    }
}
