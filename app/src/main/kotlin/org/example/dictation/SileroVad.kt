// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation

import android.content.Context
import java.io.File

/** The engine reads models from files, so the bundled VAD is copied out of the APK once. */
object SileroVad {
    private const val ASSET = "silero_vad.onnx"

    fun extract(context: Context): File {
        val target = File(context.noBackupFilesDir, ASSET)
        val bytes = context.assets.open(ASSET).use { it.readBytes() }
        if (!target.exists() || !target.readBytes().contentEquals(bytes)) {
            val partial = File(target.path + ".part")
            partial.writeBytes(bytes)
            check(partial.renameTo(target)) { "cannot install $ASSET" }
        }
        return target
    }
}
