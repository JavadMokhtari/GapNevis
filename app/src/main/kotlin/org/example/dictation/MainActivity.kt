// SPDX-License-Identifier: GPL-3.0-or-later
package org.example.dictation

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.example.dictation.ui.AppTheme
import org.example.dictation.ui.Root

class MainActivity : ComponentActivity() {
    /** Bumped on each return, to look again at what was changed in system settings. */
    private var resumes by mutableStateOf(0)

    /** An audio file shared to the app. */
    private var incoming by mutableStateOf<Uri?>(null)

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(Localization.wrap(newBase))

    override fun onResume() {
        super.onResume()
        resumes++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) take(intent)
        val settings = Settings(this)
        setContent { AppTheme { Root(settings, resumes, incoming) { incoming = null } } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
    }

    private fun take(intent: Intent) {
        if (intent.action != Intent.ACTION_SEND) return
        val uri = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
        // Only content URIs: a file path could point into this app's own private storage.
        incoming = uri?.takeIf { it.scheme == "content" }
    }
}
