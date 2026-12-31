// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation

import android.app.Application
import org.example.dictation.editor.EditorStore
import org.example.dictation.models.ModelStore

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        ModelStore.init(this)
        EditorStore.init(this)
    }
}
