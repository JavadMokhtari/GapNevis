// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation.models

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateMapOf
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

    private lateinit var installer: PackInstaller
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val cancels = HashMap<String, AtomicBoolean>()
    val states = mutableStateMapOf<String, PackState>()

    fun init(context: Context) {
        installer = PackInstaller(PackInstaller.directoryIn(context.noBackupFilesDir))
        PackCatalog.packs.forEach { states[it.id] = idle(it, null) }
    }

    fun download(pack: Pack, source: String) {
        if (pack.id in cancels) return
        val cancel = AtomicBoolean()
        cancels[pack.id] = cancel
        states[pack.id] = PackState.Queued
        worker.execute {
            var reported = 0L
            val failure = try {
                installer.install(pack, source, cancel::get) { bytes ->
                    if (bytes - reported >= PROGRESS_STEP || bytes == pack.bytes || bytes < reported) {
                        reported = bytes
                        main.post { states[pack.id] = PackState.Downloading(bytes) }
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
                cancels.remove(pack.id)
                states[pack.id] = idle(pack, failure.takeUnless { it == InstallException.Reason.CANCELLED })
            }
        }
    }

    fun cancel(pack: Pack) {
        cancels[pack.id]?.set(true)
    }

    fun delete(pack: Pack) {
        if (pack.id in cancels) return
        installer.delete(pack)
        states[pack.id] = idle(pack, null)
    }

    private fun idle(pack: Pack, failure: InstallException.Reason?) =
        if (installer.isInstalled(pack)) PackState.Installed
        else PackState.Idle(installer.partialBytes(pack), failure)
}
