// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.models

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateMapOf
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

sealed interface PackState {
    data object Installed : PackState
    data object Queued : PackState
    data class Downloading(val bytes: Long) : PackState
    /** Not installed. [partialBytes] > 0 means a download can be resumed. */
    data class Idle(val partialBytes: Long, val failure: InstallException.Reason?) : PackState
}

/**
 * Process-wide download queue, one pack at a time. There is deliberately no foreground service:
 * if the system interrupts a download, the partial file is resumed later.
 * Public members are for the main thread.
 */
object ModelStore {
    private const val PROGRESS_STEP = 256 * 1024L

    private lateinit var speech: PackInstaller
    private lateinit var translation: PackInstaller
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val cancels = HashMap<String, AtomicBoolean>()
    val states = mutableStateMapOf<String, PackState>()

    fun init(context: Context) {
        speech = PackInstaller(PackInstaller.directoryIn(context.noBackupFilesDir))
        translation = PackInstaller(File(context.noBackupFilesDir, "translation"))
        (PackCatalog.packs + TranslationCatalog.parts).forEach { states[key(it)] = idle(it, null) }
    }

    /** Translation files share ids with speech packs ("fa"), so their keys carry the format. */
    fun key(pack: Pack) = if (pack.format == "tzf") pack.id else "${pack.format}:${pack.id}"

    private fun installer(pack: Pack) = if (pack.format == "tzf") speech else translation

    /** Where to try, in order. A custom mirror serves speech and translation files alike. */
    private fun sources(pack: Pack, chosen: String) =
        if (pack.format != "tzf" && chosen == ModelSource.DEFAULT) TranslationCatalog.SOURCES else listOf(chosen)

    private fun fetch(pack: Pack, chosen: String, cancel: AtomicBoolean, progress: (Long) -> Unit) {
        val sources = sources(pack, chosen)
        for ((index, source) in sources.withIndex()) {
            try {
                return installer(pack).install(pack, source, cancel::get, progress)
            } catch (e: InstallException) {
                if (e.reason != InstallException.Reason.SERVER || index == sources.lastIndex) throw e
            }
        }
    }

    fun download(pack: Pack, source: String) {
        if (key(pack) in cancels) return
        val cancel = AtomicBoolean()
        cancels[key(pack)] = cancel
        states[key(pack)] = PackState.Queued
        worker.execute {
            var reported = 0L
            val failure = try {
                fetch(pack, source, cancel) { bytes ->
                    if (bytes - reported >= PROGRESS_STEP || bytes == pack.bytes || bytes < reported) {
                        reported = bytes
                        main.post { states[key(pack)] = PackState.Downloading(bytes) }
                    }
                }
                null
            } catch (e: InstallException) {
                e.reason
            } catch (e: IOException) {
                InstallException.Reason.INTERRUPTED
            } catch (e: RuntimeException) {
                InstallException.Reason.SERVER
            }
            main.post {
                cancels.remove(key(pack))
                states[key(pack)] = idle(pack, failure.takeUnless { it == InstallException.Reason.CANCELLED })
            }
        }
    }

    fun cancel(pack: Pack) {
        cancels[key(pack)]?.set(true)
    }

    fun delete(pack: Pack) {
        if (key(pack) in cancels) return
        installer(pack).delete(pack)
        states[key(pack)] = idle(pack, null)
    }

    private fun idle(pack: Pack, failure: InstallException.Reason?) =
        if (installer(pack).isInstalled(pack)) PackState.Installed
        else PackState.Idle(installer(pack).partialBytes(pack), failure)
}
